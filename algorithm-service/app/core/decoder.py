"""Core FJSP internal representation, active insertion decoder, and multi-objective metrics."""

from __future__ import annotations

import math
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Tuple

import numpy as np

from app.models.schemas import (
    CandidateMachine,
    ObjectiveWeights,
    OrderInput,
    ScheduleMetrics,
    ScheduledTaskDTO,
    UnavailableWindow,
)


@dataclass
class OpSpec:
    global_idx: int
    job_idx: int
    order_id: Optional[int]
    order_no: str
    job_code: str
    op_index: int
    op_name: str
    release_time: float
    due_date: float
    priority_weight: float
    # List of (machine_idx, proc_time)
    candidates: List[Tuple[int, float]]
    cand_map: Dict[int, float] = field(default_factory=dict)

    def __post_init__(self) -> None:
        self.cand_map = {m: p for m, p in self.candidates}


@dataclass
class LockedInterval:
    machine_idx: int
    start_time: float
    end_time: float
    order_no: str
    op_index: int


@dataclass
class ProblemInstance:
    machines: List[str]
    machine_to_idx: Dict[str, int]
    orders: List[OrderInput]
    ops: List[OpSpec]
    job_ops: List[List[int]]  # job_idx -> ordered list of global_idx
    unavail_by_machine: Dict[int, List[Tuple[float, float]]]
    # Optional locked operations (global_idx -> (machine_idx, start_time, end_time))
    locked_ops: Dict[int, Tuple[int, float, float]] = field(default_factory=dict)
    # Optional baseline map for stability calculation: (order_no, op_index) -> (machine_idx, start_time)
    baseline_map: Dict[Tuple[str, int], Tuple[int, float]] = field(default_factory=dict)
    # Reference normalization scales (C_ref, T_ref, L_ref, S_ref)
    norm_scales: Tuple[float, float, float, float] = (1.0, 1.0, 1.0, 1.0)


def build_problem(
    machines: List[str],
    orders: List[OrderInput],
    unavailable_windows: Optional[List[UnavailableWindow]] = None,
    locked_tasks: Optional[List[ScheduledTaskDTO]] = None,
    baseline_tasks: Optional[List[ScheduledTaskDTO]] = None,
) -> ProblemInstance:
    """Compile Pydantic inputs into fast indexed structures for scheduling algorithms."""
    machine_list = list(dict.fromkeys(machines))
    # Ensure any machine referenced in operations is present
    for order in orders:
        for op in order.operations:
            for c in op.candidates:
                if c.machine_code not in machine_list:
                    machine_list.append(c.machine_code)

    m2i = {m: idx for idx, m in enumerate(machine_list)}

    ops: List[OpSpec] = []
    job_ops: List[List[int]] = []
    key_to_global: Dict[Tuple[str, int], int] = {}

    g_idx = 0
    for j_idx, order in enumerate(orders):
        sorted_ops = sorted(order.operations, key=lambda o: o.op_index)
        j_list: List[int] = []
        for op in sorted_ops:
            cands = [(m2i[c.machine_code], float(c.proc_time)) for c in op.candidates]
            spec = OpSpec(
                global_idx=g_idx,
                job_idx=j_idx,
                order_id=order.order_id,
                order_no=order.order_no,
                job_code=order.job_code,
                op_index=op.op_index,
                op_name=op.op_name or f"{order.job_code}-O{op.op_index}",
                release_time=float(order.release_time),
                due_date=float(order.due_date),
                priority_weight=float(order.priority_weight),
                candidates=cands,
            )
            ops.append(spec)
            j_list.append(g_idx)
            key_to_global[(order.order_no, op.op_index)] = g_idx
            g_idx += 1
        job_ops.append(j_list)

    unavail_by_m: Dict[int, List[Tuple[float, float]]] = {i: [] for i in range(len(machine_list))}
    if unavailable_windows:
        for w in unavailable_windows:
            if w.machine_code in m2i and w.end_time > w.start_time:
                unavail_by_m[m2i[w.machine_code]].append((float(w.start_time), float(w.end_time)))
    for m_i in unavail_by_m:
        unavail_by_m[m_i].sort()

    locked_ops: Dict[int, Tuple[int, float, float]] = {}
    if locked_tasks:
        for t in locked_tasks:
            key = (t.order_no, t.op_index)
            if key in key_to_global and t.machine_code in m2i:
                locked_ops[key_to_global[key]] = (m2i[t.machine_code], float(t.start_time), float(t.end_time))

    baseline_map: Dict[Tuple[str, int], Tuple[int, float]] = {}
    if baseline_tasks:
        for t in baseline_tasks:
            if t.machine_code in m2i:
                baseline_map[(t.order_no, t.op_index)] = (m2i[t.machine_code], float(t.start_time))

    # Reasonable default reference scales (refined before GA evolution)
    total_min_work = sum(min(p for _, p in op.candidates) for op in ops)
    c_ref = max(total_min_work / max(1, len(machine_list)) * 1.5, 1.0)
    t_ref = max(c_ref * max(1, len(orders)) * 0.3, 1.0)
    l_ref = max(c_ref * 0.35, 1.0)
    s_ref = 1.0

    return ProblemInstance(
        machines=machine_list,
        machine_to_idx=m2i,
        orders=orders,
        ops=ops,
        job_ops=job_ops,
        unavail_by_machine=unavail_by_m,
        locked_ops=locked_ops,
        baseline_map=baseline_map,
        norm_scales=(c_ref, t_ref, l_ref, s_ref),
    )


def find_earliest_slot(
    occupied: List[Tuple[float, float]],
    earliest_start: float,
    duration: float,
) -> float:
    """Find the earliest start >= earliest_start that does not overlap any sorted occupied interval."""
    eps = 1e-9
    t = earliest_start
    for s, e in occupied:
        if e <= t + eps:
            continue
        if t + duration <= s + eps:
            return t
        if e > t:
            t = e
    return t


def insert_interval(occupied: List[Tuple[float, float]], start: float, end: float) -> None:
    """Insert (start, end) into a sorted list of intervals."""
    idx = 0
    n = len(occupied)
    while idx < n and occupied[idx][0] < start:
        idx += 1
    occupied.insert(idx, (start, end))


def decode_chromosome(
    problem: ProblemInstance,
    os_seq: List[int],
    ms_sel: List[int],
    min_start_floor: float = 0.0,
) -> List[Tuple[int, int, float, float, float]]:
    """
    Active insertion decoding of an OS+MS dual-layer chromosome.
    - os_seq: list of job_idx (length = number of UNLOCKED operations, or ALL operations;
              locked ops are placed first as immutable reservations).
    - ms_sel: list of candidate-index per global_idx (length = len(problem.ops)).
    Returns list of tuples per global_idx: (global_idx, machine_idx, start_time, end_time, proc_time).
    """
    num_m = len(problem.machines)
    num_ops = len(problem.ops)

    # Pre-populate machine timelines with unavailable windows + locked operations
    occupied: List[List[Tuple[float, float]]] = [
        list(problem.unavail_by_machine.get(m, [])) for m in range(num_m)
    ]

    result: List[Optional[Tuple[int, int, float, float, float]]] = [None] * num_ops
    job_op_cursor: List[int] = [0] * len(problem.orders)
    job_ready_time: List[float] = [float(o.release_time) for o in problem.orders]

    # Place all locked operations first (strictly immutable)
    for g_idx, (m_idx, st, et) in problem.locked_ops.items():
        insert_interval(occupied[m_idx], st, et)
        result[g_idx] = (g_idx, m_idx, st, et, round(et - st, 6))

    # Advance cursors past prefix locked operations for each job
    for j_idx, g_list in enumerate(problem.job_ops):
        while job_op_cursor[j_idx] < len(g_list):
            g = g_list[job_op_cursor[j_idx]]
            if g in problem.locked_ops:
                _, _, et = problem.locked_ops[g]
                if et > job_ready_time[j_idx]:
                    job_ready_time[j_idx] = et
                job_op_cursor[j_idx] += 1
            else:
                break

    # Decode remaining unlocked operations in OS order
    for j_idx in os_seq:
        g_list = problem.job_ops[j_idx]
        # Skip any already locked ops if encountered
        while job_op_cursor[j_idx] < len(g_list) and g_list[job_op_cursor[j_idx]] in problem.locked_ops:
            g = g_list[job_op_cursor[j_idx]]
            _, _, et = problem.locked_ops[g]
            if et > job_ready_time[j_idx]:
                job_ready_time[j_idx] = et
            job_op_cursor[j_idx] += 1

        if job_op_cursor[j_idx] >= len(g_list):
            continue

        g_idx = g_list[job_op_cursor[j_idx]]
        job_op_cursor[j_idx] += 1

        op = problem.ops[g_idx]
        cand_pos = ms_sel[g_idx] % len(op.candidates)
        m_idx, proc_time = op.candidates[cand_pos]

        earliest = max(job_ready_time[j_idx], op.release_time, min_start_floor)
        st = find_earliest_slot(occupied[m_idx], earliest, proc_time)
        et = round(st + proc_time, 6)
        st = round(st, 6)

        insert_interval(occupied[m_idx], st, et)
        job_ready_time[j_idx] = et
        result[g_idx] = (g_idx, m_idx, st, et, proc_time)

    # Safety fallback in case OS missed any unlocked op
    for j_idx, g_list in enumerate(problem.job_ops):
        while job_op_cursor[j_idx] < len(g_list):
            g_idx = g_list[job_op_cursor[j_idx]]
            job_op_cursor[j_idx] += 1
            if result[g_idx] is not None:
                job_ready_time[j_idx] = max(job_ready_time[j_idx], result[g_idx][3])
                continue
            op = problem.ops[g_idx]
            cand_pos = ms_sel[g_idx] % len(op.candidates)
            m_idx, proc_time = op.candidates[cand_pos]
            earliest = max(job_ready_time[j_idx], op.release_time, min_start_floor)
            st = find_earliest_slot(occupied[m_idx], earliest, proc_time)
            et = round(st + proc_time, 6)
            st = round(st, 6)
            insert_interval(occupied[m_idx], st, et)
            job_ready_time[j_idx] = et
            result[g_idx] = (g_idx, m_idx, st, et, proc_time)

    return [r for r in result if r is not None]


def evaluate_decoded(
    problem: ProblemInstance,
    decoded: List[Tuple[int, int, float, float, float]],
    weights: ObjectiveWeights,
    include_stability: bool = False,
) -> Tuple[float, ScheduleMetrics]:
    """Compute Makespan, Total Weighted Tardiness, Machine Load StdDev, Utilization, Stability & Fitness."""
    num_m = len(problem.machines)
    machine_loads = [0.0] * num_m
    job_completion = [0.0] * len(problem.orders)
    makespan = 0.0

    for g_idx, m_idx, st, et, pt in decoded:
        op = problem.ops[g_idx]
        if et > makespan:
            makespan = et
        if et > job_completion[op.job_idx]:
            job_completion[op.job_idx] = et
        machine_loads[m_idx] += pt

    total_tardiness = 0.0
    on_time = 0
    for j_idx, order in enumerate(problem.orders):
        tard = max(0.0, job_completion[j_idx] - order.due_date)
        if tard <= 1e-6:
            on_time += 1
        total_tardiness += order.priority_weight * tard

    load_arr = np.array(machine_loads, dtype=float)
    load_std = float(np.std(load_arr)) if num_m > 0 else 0.0

    if makespan > 1e-9 and num_m > 0:
        avg_util = float(sum(machine_loads) / (num_m * makespan) * 100.0)
        per_m_util = {
            problem.machines[i]: round(machine_loads[i] / makespan * 100.0, 2)
            for i in range(num_m)
        }
    else:
        avg_util = 0.0
        per_m_util = {m: 0.0 for m in problem.machines}

    # Stability / disruption metrics vs baseline (for dynamic rescheduling)
    disruption_rate = 0.0
    stability_penalty = 0.0
    if problem.baseline_map:
        compared = 0
        changed = 0
        m_changed = 0
        time_shift_sum = 0.0
        for g_idx, m_idx, st, et, pt in decoded:
            op = problem.ops[g_idx]
            key = (op.order_no, op.op_index)
            if key in problem.baseline_map:
                compared += 1
                prev_m, prev_st = problem.baseline_map[key]
                m_diff = (m_idx != prev_m)
                t_diff = abs(st - prev_st)
                if m_diff or t_diff > 1e-4:
                    changed += 1
                if m_diff:
                    m_changed += 1
                time_shift_sum += t_diff
        if compared > 0:
            disruption_rate = (changed / compared) * 100.0
            m_change_ratio = m_changed / compared
            norm_time_shift = (time_shift_sum / compared) / max(makespan, 1.0)
            stability_penalty = 0.6 * m_change_ratio + 0.4 * norm_time_shift

    c_ref, t_ref, l_ref, _ = problem.norm_scales
    c_norm = makespan / max(c_ref, 1e-6)
    t_norm = total_tardiness / max(t_ref, 1e-6)
    l_norm = load_std / max(l_ref, 1e-6)

    w1 = weights.w1_makespan
    w2 = weights.w2_tardiness
    w3 = weights.w3_load_balance
    w4 = weights.w4_stability if include_stability else 0.0
    w_sum = max(w1 + w2 + w3 + w4, 1e-6)

    fitness = (w1 * c_norm + w2 * t_norm + w3 * l_norm + w4 * stability_penalty) / w_sum

    metrics = ScheduleMetrics(
        makespan=round(makespan, 2),
        total_tardiness=round(total_tardiness, 2),
        machine_utilization=round(avg_util, 2),
        load_std_dev=round(load_std, 2),
        disruption_rate=round(disruption_rate, 2),
        weighted_objective=round(fitness, 4),
        machine_loads={problem.machines[i]: round(machine_loads[i], 2) for i in range(num_m)},
        machine_utilizations=per_m_util,
        on_time_orders=on_time,
        total_orders=len(problem.orders),
    )
    return fitness, metrics


def decoded_to_dtos(
    problem: ProblemInstance,
    decoded: List[Tuple[int, int, float, float, float]],
) -> List[ScheduledTaskDTO]:
    """Convert decoded tuples into ScheduledTaskDTO list sorted by machine & start time."""
    dtos: List[ScheduledTaskDTO] = []
    for g_idx, m_idx, st, et, pt in decoded:
        op = problem.ops[g_idx]
        m_code = problem.machines[m_idx]
        key = (op.order_no, op.op_index)
        prev_m_code: Optional[str] = None
        prev_st: Optional[float] = None
        changed = False
        if key in problem.baseline_map:
            pm_idx, pst = problem.baseline_map[key]
            prev_m_code = problem.machines[pm_idx]
            prev_st = round(pst, 2)
            if pm_idx != m_idx or abs(st - pst) > 1e-4:
                changed = True
        elif problem.baseline_map:
            # New urgent order inserted during dynamic rescheduling
            changed = True

        dtos.append(
            ScheduledTaskDTO(
                order_id=op.order_id,
                order_no=op.order_no,
                job_code=op.job_code,
                op_index=op.op_index,
                op_name=op.op_name,
                machine_code=m_code,
                start_time=round(st, 2),
                end_time=round(et, 2),
                proc_time=round(pt, 2),
                priority_weight=op.priority_weight,
                due_date=op.due_date,
                locked=(g_idx in problem.locked_ops),
                changed_flag=changed,
                prev_machine_code=prev_m_code,
                prev_start_time=prev_st,
                candidates=[
                    CandidateMachine(machine_code=problem.machines[cm], proc_time=cp)
                    for cm, cp in op.candidates
                ],
            )
        )
    dtos.sort(key=lambda t: (t.start_time, t.machine_code, t.order_no, t.op_index))
    return dtos
