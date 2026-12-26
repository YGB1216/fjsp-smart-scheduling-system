"""Schedule legality validator and topological local right-shift repair engine."""

from __future__ import annotations

import heapq
from collections import defaultdict
from typing import Dict, List, Optional, Tuple

import numpy as np

from app.core.decoder import find_earliest_slot, insert_interval
from app.models.schemas import (
    ConflictItem,
    ObjectiveWeights,
    RepairResponse,
    ScheduleMetrics,
    ScheduledTaskDTO,
    UnavailableWindow,
    ValidationResult,
)

EPS = 1e-4


def validate_schedule(
    machines: List[str],
    tasks: List[ScheduledTaskDTO],
    unavailable_windows: Optional[List[UnavailableWindow]] = None,
    baseline_tasks: Optional[List[ScheduledTaskDTO]] = None,
) -> ValidationResult:
    """Validate zero precedence violation, zero machine overlap, zero unavailable overlap, valid machine & locks."""
    conflicts: List[ConflictItem] = []
    machine_set = set(machines)

    # 1. Machine eligibility checks
    for t in tasks:
        if machine_set and t.machine_code not in machine_set:
            conflicts.append(
                ConflictItem(
                    conflict_type="INVALID_MACHINE",
                    severity="ERROR",
                    message=f"工序 {t.order_no}-O{t.op_index} 分配了不存在的机台 {t.machine_code}",
                    order_no=t.order_no,
                    op_index=t.op_index,
                    machine_code=t.machine_code,
                )
            )
        elif t.candidates:
            valid_m = {c.machine_code for c in t.candidates}
            if t.machine_code not in valid_m:
                conflicts.append(
                    ConflictItem(
                        conflict_type="INVALID_MACHINE",
                        severity="ERROR",
                        message=f"工序 {t.order_no}-O{t.op_index} 不可在机台 {t.machine_code} 上加工 (可选: {sorted(valid_m)})",
                        order_no=t.order_no,
                        op_index=t.op_index,
                        machine_code=t.machine_code,
                    )
                )

    # 2. Job precedence constraint checks
    by_order: Dict[str, List[ScheduledTaskDTO]] = defaultdict(list)
    for t in tasks:
        by_order[t.order_no].append(t)

    for order_no, o_tasks in by_order.items():
        o_tasks.sort(key=lambda x: x.op_index)
        for i in range(1, len(o_tasks)):
            prev_t = o_tasks[i - 1]
            curr_t = o_tasks[i]
            if prev_t.end_time > curr_t.start_time + EPS:
                conflicts.append(
                    ConflictItem(
                        conflict_type="PRECEDENCE",
                        severity="ERROR",
                        message=(
                            f"工艺顺序冲突: {order_no}-O{prev_t.op_index} 完工时刻({prev_t.end_time:.2f}) "
                            f"晚于后继 O{curr_t.op_index} 开工时刻({curr_t.start_time:.2f})"
                        ),
                        order_no=curr_t.order_no,
                        op_index=curr_t.op_index,
                        machine_code=curr_t.machine_code,
                        related_order_no=prev_t.order_no,
                        related_op_index=prev_t.op_index,
                    )
                )

    # 3. Single-machine non-overlap checks
    by_machine: Dict[str, List[ScheduledTaskDTO]] = defaultdict(list)
    for t in tasks:
        by_machine[t.machine_code].append(t)

    for m_code, m_tasks in by_machine.items():
        m_tasks.sort(key=lambda x: (x.start_time, x.end_time, x.order_no, x.op_index))
        for i in range(1, len(m_tasks)):
            prev_t = m_tasks[i - 1]
            curr_t = m_tasks[i]
            if prev_t.end_time > curr_t.start_time + EPS:
                conflicts.append(
                    ConflictItem(
                        conflict_type="MACHINE_OVERLAP",
                        severity="ERROR",
                        message=(
                            f"单机时间重叠({m_code}): {prev_t.order_no}-O{prev_t.op_index}[{prev_t.start_time:.2f},{prev_t.end_time:.2f}] "
                            f"与 {curr_t.order_no}-O{curr_t.op_index}[{curr_t.start_time:.2f},{curr_t.end_time:.2f}] 重叠"
                        ),
                        order_no=curr_t.order_no,
                        op_index=curr_t.op_index,
                        machine_code=m_code,
                        related_order_no=prev_t.order_no,
                        related_op_index=prev_t.op_index,
                    )
                )

    # 4. Unavailable window (maintenance / fault) checks
    if unavailable_windows:
        win_by_m: Dict[str, List[UnavailableWindow]] = defaultdict(list)
        for w in unavailable_windows:
            if w.end_time > w.start_time:
                win_by_m[w.machine_code].append(w)

        for t in tasks:
            for w in win_by_m.get(t.machine_code, []):
                if t.start_time < w.end_time - EPS and t.end_time > w.start_time + EPS:
                    conflicts.append(
                        ConflictItem(
                            conflict_type="UNAVAILABLE_WINDOW",
                            severity="ERROR",
                            message=(
                                f"不可用时段冲突({t.machine_code}): {t.order_no}-O{t.op_index}[{t.start_time:.2f},{t.end_time:.2f}] "
                                f"与{w.window_type}窗口[{w.start_time:.2f},{w.end_time:.2f}]重叠"
                            ),
                            order_no=t.order_no,
                            op_index=t.op_index,
                            machine_code=t.machine_code,
                        )
                    )

    # 5. Locked operation immutability check (optional)
    if baseline_tasks:
        curr_map = {(t.order_no, t.op_index): t for t in tasks}
        for bt in baseline_tasks:
            if bt.locked:
                ct = curr_map.get((bt.order_no, bt.op_index))
                if ct is None:
                    conflicts.append(
                        ConflictItem(
                            conflict_type="LOCKED_VIOLATION",
                            severity="ERROR",
                            message=f"已锁定工序 {bt.order_no}-O{bt.op_index} 缺失",
                            order_no=bt.order_no,
                            op_index=bt.op_index,
                            machine_code=bt.machine_code,
                        )
                    )
                elif (
                    ct.machine_code != bt.machine_code
                    or abs(ct.start_time - bt.start_time) > 1e-3
                    or abs(ct.end_time - bt.end_time) > 1e-3
                ):
                    conflicts.append(
                        ConflictItem(
                            conflict_type="LOCKED_VIOLATION",
                            severity="ERROR",
                            message=(
                                f"已锁定工序 {bt.order_no}-O{bt.op_index} 被非法改动: "
                                f"原({bt.machine_code}, {bt.start_time:.2f}-{bt.end_time:.2f}) -> "
                                f"现({ct.machine_code}, {ct.start_time:.2f}-{ct.end_time:.2f})"
                            ),
                            order_no=bt.order_no,
                            op_index=bt.op_index,
                            machine_code=ct.machine_code,
                        )
                    )

    return ValidationResult(
        valid=(len(conflicts) == 0),
        conflict_count=len(conflicts),
        conflicts=conflicts,
    )


def compute_metrics_from_tasks(
    machines: List[str],
    tasks: List[ScheduledTaskDTO],
    weights: Optional[ObjectiveWeights] = None,
    baseline_tasks: Optional[List[ScheduledTaskDTO]] = None,
) -> ScheduleMetrics:
    """Compute standardized ScheduleMetrics directly from a list of ScheduledTaskDTO."""
    w = weights or ObjectiveWeights()
    machine_list = list(dict.fromkeys(list(machines) + [t.machine_code for t in tasks]))
    machine_loads: Dict[str, float] = {m: 0.0 for m in machine_list}
    order_completion: Dict[str, float] = {}
    order_due: Dict[str, float] = {}
    order_weight: Dict[str, float] = {}
    makespan = 0.0

    for t in tasks:
        if t.end_time > makespan:
            makespan = t.end_time
        machine_loads[t.machine_code] = machine_loads.get(t.machine_code, 0.0) + t.proc_time
        if t.order_no not in order_completion or t.end_time > order_completion[t.order_no]:
            order_completion[t.order_no] = t.end_time
        order_due[t.order_no] = t.due_date
        order_weight[t.order_no] = t.priority_weight

    total_tardiness = 0.0
    on_time = 0
    for o_no, comp in order_completion.items():
        due = order_due.get(o_no, 0.0)
        tard = max(0.0, comp - due) if due > 0 else 0.0
        if tard <= 1e-6:
            on_time += 1
        total_tardiness += order_weight.get(o_no, 1.0) * tard

    num_m = len(machine_list)
    load_arr = np.array([machine_loads[m] for m in machine_list], dtype=float)
    load_std = float(np.std(load_arr)) if num_m > 0 else 0.0

    if makespan > 1e-9 and num_m > 0:
        avg_util = float(sum(machine_loads.values()) / (num_m * makespan) * 100.0)
        per_m_util = {m: round(machine_loads[m] / makespan * 100.0, 2) for m in machine_list}
    else:
        avg_util = 0.0
        per_m_util = {m: 0.0 for m in machine_list}

    disruption_rate = 0.0
    if baseline_tasks:
        base_map = {(b.order_no, b.op_index): b for b in baseline_tasks}
        compared = 0
        changed = 0
        for t in tasks:
            bt = base_map.get((t.order_no, t.op_index))
            if bt is not None:
                compared += 1
                if bt.machine_code != t.machine_code or abs(bt.start_time - t.start_time) > 1e-3:
                    changed += 1
        if compared > 0:
            disruption_rate = (changed / compared) * 100.0

    # Normalized weighted objective summary
    c_ref = max(sum(machine_loads.values()) / max(1, num_m), 1.0)
    t_ref = max(c_ref * max(1, len(order_completion)) * 0.3, 1.0)
    l_ref = max(c_ref * 0.35, 1.0)
    w_sum = max(w.w1_makespan + w.w2_tardiness + w.w3_load_balance, 1e-6)
    weighted_obj = (
        w.w1_makespan * (makespan / c_ref)
        + w.w2_tardiness * (total_tardiness / t_ref)
        + w.w3_load_balance * (load_std / l_ref)
    ) / w_sum

    return ScheduleMetrics(
        makespan=round(makespan, 2),
        total_tardiness=round(total_tardiness, 2),
        machine_utilization=round(avg_util, 2),
        load_std_dev=round(load_std, 2),
        disruption_rate=round(disruption_rate, 2),
        weighted_objective=round(weighted_obj, 4),
        machine_loads={m: round(machine_loads[m], 2) for m in machine_list},
        machine_utilizations=per_m_util,
        on_time_orders=on_time,
        total_orders=len(order_completion),
    )


def repair_schedule(
    machines: List[str],
    tasks: List[ScheduledTaskDTO],
    unavailable_windows: Optional[List[UnavailableWindow]] = None,
    baseline_tasks: Optional[List[ScheduledTaskDTO]] = None,
    weights: Optional[ObjectiveWeights] = None,
) -> RepairResponse:
    """
    Topological local right-shift repair for manually dragged Gantt schedules.
    Preserves locked tasks and user's desired machine/time ordering as closely as possible
    while eliminating all precedence, single-machine overlap, and unavailable-window conflicts.
    """
    machine_list = list(dict.fromkeys(list(machines) + [t.machine_code for t in tasks]))
    occupied: Dict[str, List[Tuple[float, float]]] = {m: [] for m in machine_list}

    if unavailable_windows:
        for w in unavailable_windows:
            if w.end_time > w.start_time:
                if w.machine_code not in occupied:
                    occupied[w.machine_code] = []
                insert_interval(occupied[w.machine_code], float(w.start_time), float(w.end_time))

    base_map: Dict[Tuple[str, int], ScheduledTaskDTO] = {}
    if baseline_tasks:
        for b in baseline_tasks:
            base_map[(b.order_no, b.op_index)] = b

    # Organize tasks by order
    by_order: Dict[str, List[ScheduledTaskDTO]] = defaultdict(list)
    for t in tasks:
        by_order[t.order_no].append(t.model_copy(deep=True))
    for o_no in by_order:
        by_order[o_no].sort(key=lambda x: x.op_index)

    # Pre-place locked tasks
    repaired_map: Dict[Tuple[str, int], ScheduledTaskDTO] = {}
    for o_no, o_tasks in by_order.items():
        for t in o_tasks:
            if t.locked:
                if t.machine_code not in occupied:
                    occupied[t.machine_code] = []
                insert_interval(occupied[t.machine_code], float(t.start_time), float(t.end_time))
                repaired_map[(t.order_no, t.op_index)] = t

    # Priority queue for Kahn topological right-shift over precedence chains
    # Heap item: (desired_start_time, order_no, op_index, pos_in_order)
    cursor: Dict[str, int] = {o_no: 0 for o_no in by_order}
    order_ready: Dict[str, float] = {o_no: 0.0 for o_no in by_order}
    heap: List[Tuple[float, str, int, int]] = []

    def advance_and_push(o_no: str) -> None:
        o_tasks = by_order[o_no]
        while cursor[o_no] < len(o_tasks):
            t = o_tasks[cursor[o_no]]
            if t.locked:
                order_ready[o_no] = max(order_ready[o_no], float(t.end_time))
                cursor[o_no] += 1
            else:
                heapq.heappush(heap, (max(0.0, float(t.start_time)), o_no, t.op_index, cursor[o_no]))
                break

    for o_no in by_order:
        advance_and_push(o_no)

    shifted_count = 0

    while heap:
        desired_start, o_no, op_idx, pos = heapq.heappop(heap)
        t = by_order[o_no][pos]
        orig_m = t.machine_code
        orig_st = float(t.start_time)
        orig_et = float(t.end_time)

        # Ensure machine eligibility & match candidate processing time
        m_code = t.machine_code
        proc_time = float(t.proc_time)
        if t.candidates:
            cand_map = {c.machine_code: float(c.proc_time) for c in t.candidates}
            if m_code in cand_map:
                proc_time = cand_map[m_code]
            else:
                # Snap to fastest valid candidate machine
                best_c = min(t.candidates, key=lambda c: c.proc_time)
                m_code = best_c.machine_code
                proc_time = float(best_c.proc_time)

        if m_code not in occupied:
            occupied[m_code] = []

        earliest = max(desired_start, order_ready[o_no], 0.0)
        new_st = find_earliest_slot(occupied[m_code], earliest, proc_time)
        new_et = round(new_st + proc_time, 2)
        new_st = round(new_st, 2)

        insert_interval(occupied[m_code], new_st, new_et)
        order_ready[o_no] = new_et

        if m_code != orig_m or abs(new_st - orig_st) > 1e-3 or abs(new_et - orig_et) > 1e-3:
            shifted_count += 1

        t.machine_code = m_code
        t.proc_time = round(proc_time, 2)
        t.start_time = new_st
        t.end_time = new_et

        bt = base_map.get((t.order_no, t.op_index))
        if bt is not None:
            t.prev_machine_code = bt.machine_code
            t.prev_start_time = bt.start_time
            t.changed_flag = (bt.machine_code != m_code or abs(bt.start_time - new_st) > 1e-3)

        repaired_map[(t.order_no, t.op_index)] = t
        cursor[o_no] += 1
        advance_and_push(o_no)

    repaired_tasks = list(repaired_map.values())
    repaired_tasks.sort(key=lambda x: (x.start_time, x.machine_code, x.order_no, x.op_index))

    validation = validate_schedule(machine_list, repaired_tasks, unavailable_windows, baseline_tasks)
    metrics = compute_metrics_from_tasks(machine_list, repaired_tasks, weights, baseline_tasks)

    return RepairResponse(
        repaired_tasks=repaired_tasks,
        metrics=metrics,
        validation=validation,
        shifted_count=shifted_count,
    )
