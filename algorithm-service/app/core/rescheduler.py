"""
Event-Driven Low-Disturbance Rolling Horizon Rescheduling Engine.

Supports three software-simulated shop-floor disturbance types at trigger time t_d:
1. MACHINE_FAULT : Unexpected machine breakdown over [t_d, t_d + fault_duration]
2. URGENT_ORDER  : High-priority rush order arrival at t_d
3. OP_OVERTIME   : Critical operation processing overrun (+extra_proc_time)

Compares:
- DYNAMIC_LOCAL  : Strictly locks completed & in-progress ops + preserves unaffected baseline ops
                   outside the conflict zone + optimizes remaining ops with stability penalty w4*S'_dev
- DYNAMIC_GLOBAL : Strictly locks completed & in-progress ops + reschedules all remaining ops from
                   scratch without stability penalty (for thesis quantitative comparison)
"""

from __future__ import annotations

import copy
import random
from collections import defaultdict
from typing import Dict, List, Optional, Set, Tuple

from app.core.decoder import ProblemInstance, build_problem, decoded_to_dtos
from app.core.genetic import Chromosome, solve_iga
from app.core.validator import compute_metrics_from_tasks, validate_schedule
from app.models.schemas import (
    ChangedTaskSummary,
    OrderInput,
    ReschedulePlanResult,
    RescheduleRequest,
    RescheduleResponse,
    ScheduledTaskDTO,
    UnavailableWindow,
)

EPS = 1e-4


def _build_baseline_chromosomes(
    problem: ProblemInstance,
    baseline_tasks: List[ScheduledTaskDTO],
    rng: random.Random,
    count: int = 12,
) -> List[Chromosome]:
    """Encode baseline schedule into OS+MS chromosome seeds plus small local perturbations."""
    base_by_key = {(t.order_no, t.op_index): t for t in baseline_tasks}
    # Build OS ordering from baseline start_time for unlocked ops
    unlocked_entries: List[Tuple[float, int, int]] = []
    ms_base = [0] * len(problem.ops)

    for g_idx, op in enumerate(problem.ops):
        bt = base_by_key.get((op.order_no, op.op_index))
        if bt is not None:
            # Match baseline machine candidate index if valid
            matched_c = 0
            for c_idx, (m_idx, _) in enumerate(op.candidates):
                if problem.machines[m_idx] == bt.machine_code:
                    matched_c = c_idx
                    break
            ms_base[g_idx] = matched_c
            if g_idx not in problem.locked_ops:
                unlocked_entries.append((bt.start_time, op.job_idx, op.op_index))
        else:
            # New urgent order op: choose shortest processing time machine
            best_c = min(range(len(op.candidates)), key=lambda c: op.candidates[c][1])
            ms_base[g_idx] = best_c
            if g_idx not in problem.locked_ops:
                # Place urgent order early in OS (around release_time)
                unlocked_entries.append((op.release_time - 0.5 / max(op.priority_weight, 1.0), op.job_idx, op.op_index))

    unlocked_entries.sort(key=lambda x: (x[0], x[2], x[1]))
    os_base = [entry[1] for entry in unlocked_entries]

    seeds: List[Chromosome] = [(list(os_base), list(ms_base))]
    n_os = len(os_base)
    unlocked_g = [g for g in range(len(problem.ops)) if g not in problem.locked_ops]

    for _ in range(max(0, count - 1)):
        os_p = list(os_base)
        ms_p = list(ms_base)
        if n_os >= 2:
            for _ in range(rng.randint(1, min(3, n_os // 2 + 1))):
                i, j = rng.sample(range(n_os), 2)
                os_p[i], os_p[j] = os_p[j], os_p[i]
        if unlocked_g:
            for g in rng.sample(unlocked_g, min(2, len(unlocked_g))):
                cands = problem.ops[g].candidates
                if len(cands) > 1:
                    ms_p[g] = rng.randrange(len(cands))
        seeds.append((os_p, ms_p))
    return seeds


def _extract_changed_tasks(
    baseline_tasks: List[ScheduledTaskDTO],
    new_tasks: List[ScheduledTaskDTO],
) -> List[ChangedTaskSummary]:
    """Compare new schedule against baseline to list all modified or newly added operations."""
    base_map = {(t.order_no, t.op_index): t for t in baseline_tasks}
    changes: List[ChangedTaskSummary] = []

    for t in new_tasks:
        key = (t.order_no, t.op_index)
        bt = base_map.get(key)
        if bt is None:
            changes.append(
                ChangedTaskSummary(
                    order_no=t.order_no,
                    op_index=t.op_index,
                    op_name=t.op_name,
                    change_type="NEW_ORDER",
                    prev_machine_code=None,
                    new_machine_code=t.machine_code,
                    prev_start_time=None,
                    new_start_time=t.start_time,
                    time_delta=0.0,
                )
            )
            continue

        m_changed = bt.machine_code != t.machine_code
        t_delta = round(t.start_time - bt.start_time, 2)
        t_changed = abs(t_delta) > 1e-3

        if m_changed and t_changed:
            ctype = "BOTH_CHANGED"
        elif m_changed:
            ctype = "MACHINE_CHANGED"
        elif t_changed:
            ctype = "TIME_SHIFTED"
        else:
            continue

        changes.append(
            ChangedTaskSummary(
                order_no=t.order_no,
                op_index=t.op_index,
                op_name=t.op_name,
                change_type=ctype,
                prev_machine_code=bt.machine_code,
                new_machine_code=t.machine_code,
                prev_start_time=bt.start_time,
                new_start_time=t.start_time,
                time_delta=t_delta,
            )
        )

    changes.sort(key=lambda c: (c.new_start_time, c.order_no, c.op_index))
    return changes


def _intervals_overlap(s1: float, e1: float, s2: float, e2: float) -> bool:
    return s1 < e2 - EPS and e1 > s2 + EPS


def run_reschedule(req: RescheduleRequest) -> RescheduleResponse:
    """Execute event-driven low-disturbance local rescheduling (and optional global comparison)."""
    dist = req.disturbance
    t_d = float(dist.trigger_time)
    orders: List[OrderInput] = [copy.deepcopy(o) for o in req.orders]
    unavail: List[UnavailableWindow] = [copy.deepcopy(w) for w in req.unavailable_windows]
    baseline_tasks: List[ScheduledTaskDTO] = [t.model_copy(deep=True) for t in req.baseline_tasks]

    baseline_metrics = compute_metrics_from_tasks(req.machines, baseline_tasks, req.weights)
    baseline_makespan = max(baseline_metrics.makespan, t_d + 10.0)
    horizon = req.rolling_horizon if req.rolling_horizon is not None else max(18.0, baseline_makespan * 0.45)

    # 1. Apply disturbance event & determine strictly locked (causality-immutable) tasks
    causality_locked: List[ScheduledTaskDTO] = []
    directly_affected_keys: Set[Tuple[str, int]] = set()
    affected_machines: Set[str] = set()

    if dist.event_type == "MACHINE_FAULT":
        if not dist.fault_machine_code or not dist.fault_duration:
            raise ValueError("MACHINE_FAULT requires fault_machine_code and fault_duration")
        fault_m = dist.fault_machine_code
        fault_start = t_d
        fault_end = round(t_d + float(dist.fault_duration), 2)
        unavail.append(
            UnavailableWindow(
                machine_code=fault_m,
                start_time=fault_start,
                end_time=fault_end,
                window_type="FAULT",
                reason=f"仿真突发故障停机 [{fault_start:.1f}, {fault_end:.1f}]",
            )
        )
        affected_machines.add(fault_m)

        for t in baseline_tasks:
            # Completed ops are strictly locked on ALL machines
            if t.end_time <= t_d + EPS:
                lt = t.model_copy(deep=True)
                lt.locked = True
                causality_locked.append(lt)
            # In-progress ops on healthy machines are strictly locked
            elif t.start_time < t_d - EPS and t.machine_code != fault_m:
                lt = t.model_copy(deep=True)
                lt.locked = True
                causality_locked.append(lt)
            else:
                # Task on fault machine overlapping fault window (including interrupted in-progress op)
                if t.machine_code == fault_m and (
                    _intervals_overlap(t.start_time, t.end_time, fault_start, fault_end)
                    or t.start_time <= fault_end + horizon * 0.5
                ):
                    directly_affected_keys.add((t.order_no, t.op_index))

    elif dist.event_type == "URGENT_ORDER":
        if dist.urgent_order is None:
            raise ValueError("URGENT_ORDER requires urgent_order payload")
        urgent = copy.deepcopy(dist.urgent_order)
        urgent.release_time = max(float(urgent.release_time), t_d)
        urgent.priority = "URGENT"
        urgent.priority_weight = max(float(urgent.priority_weight), 2.5)
        # Ensure unique order_no
        existing_nos = {o.order_no for o in orders}
        if urgent.order_no in existing_nos:
            urgent.order_no = f"{urgent.order_no}-RUSH"
        orders.append(urgent)

        for op in urgent.operations:
            directly_affected_keys.add((urgent.order_no, op.op_index))
            for c in op.candidates:
                affected_machines.add(c.machine_code)

        # ALL completed and in-progress baseline ops are strictly locked
        for t in baseline_tasks:
            if t.start_time < t_d - EPS:
                lt = t.model_copy(deep=True)
                lt.locked = True
                causality_locked.append(lt)

    elif dist.event_type == "OP_OVERTIME":
        if not dist.target_order_no or dist.target_op_index is None or not dist.extra_proc_time:
            raise ValueError("OP_OVERTIME requires target_order_no, target_op_index, and extra_proc_time")
        target_key = (dist.target_order_no, int(dist.target_op_index))
        extra = float(dist.extra_proc_time)

        # Update processing time in orders
        for o in orders:
            if o.order_no == dist.target_order_no:
                for op in o.operations:
                    if op.op_index == dist.target_op_index:
                        for c in op.candidates:
                            c.proc_time = round(float(c.proc_time) + extra, 2)

        target_bt = next((t for t in baseline_tasks if (t.order_no, t.op_index) == target_key), None)
        if target_bt is None:
            raise ValueError(f"Target operation {dist.target_order_no}-O{dist.target_op_index} not found in baseline")

        affected_machines.add(target_bt.machine_code)
        overtime_end = round(target_bt.end_time + extra, 2)

        for t in baseline_tasks:
            key = (t.order_no, t.op_index)
            if key == target_key:
                if t.start_time < t_d - EPS:
                    # Target op is already running -> lock its start & machine, extend end_time
                    lt = t.model_copy(deep=True)
                    lt.proc_time = round(lt.proc_time + extra, 2)
                    lt.end_time = round(lt.start_time + lt.proc_time, 2)
                    lt.locked = True
                    causality_locked.append(lt)
                else:
                    directly_affected_keys.add(key)
            elif t.start_time < t_d - EPS:
                lt = t.model_copy(deep=True)
                lt.locked = True
                causality_locked.append(lt)
            else:
                # Downstream or machine-conflicting ops
                if t.order_no == dist.target_order_no and t.op_index > dist.target_op_index:
                    directly_affected_keys.add(key)
                elif t.machine_code == target_bt.machine_code and t.start_time >= target_bt.start_time - EPS and t.start_time < overtime_end + horizon * 0.4:
                    directly_affected_keys.add(key)

    else:
        raise ValueError(f"Unsupported event_type: {dist.event_type}")

    causality_locked_keys = {(t.order_no, t.op_index) for t in causality_locked}

    # 2. Identify local rescheduling subset vs unaffected baseline ops to preserve in DYNAMIC_LOCAL
    # Expand affected set: any op in an order that has an earlier affected op is also unlocked (precedence safety)
    by_order_base: Dict[str, List[ScheduledTaskDTO]] = defaultdict(list)
    for t in baseline_tasks:
        by_order_base[t.order_no].append(t)
    for o_no in by_order_base:
        by_order_base[o_no].sort(key=lambda x: x.op_index)

    # Also unlock baseline ops on affected machines within rolling horizon [t_d, t_d + horizon]
    # for URGENT_ORDER or MACHINE_FAULT to give local optimizer room to absorb disturbance cleanly
    local_unlocked_keys: Set[Tuple[str, int]] = set(directly_affected_keys)
    for t in baseline_tasks:
        key = (t.order_no, t.op_index)
        if key in causality_locked_keys:
            continue
        if dist.event_type == "URGENT_ORDER":
            # Unlock a focused subset of ops on urgent order's candidate machines in early window
            if t.machine_code in affected_machines and t.start_time <= t_d + horizon * 0.6:
                local_unlocked_keys.add(key)
        elif dist.event_type == "MACHINE_FAULT":
            if t.machine_code == dist.fault_machine_code and t.start_time <= t_d + float(dist.fault_duration or 0) + horizon * 0.5:
                local_unlocked_keys.add(key)

    # Propagate downstream within each order: if op k is unlocked, ops > k in the same order are also unlocked
    # so no frozen downstream op can cause a precedence violation!
    for o_no, o_tasks in by_order_base.items():
        unlocked_seen = False
        for t in o_tasks:
            key = (t.order_no, t.op_index)
            if key in local_unlocked_keys:
                unlocked_seen = True
            elif unlocked_seen and key not in causality_locked_keys:
                local_unlocked_keys.add(key)

    # Also ensure no preserved op overlaps any unavailable window or causality-locked op
    def overlaps_unavail_or_locked(task: ScheduledTaskDTO) -> bool:
        for w in unavail:
            if w.machine_code == task.machine_code and _intervals_overlap(task.start_time, task.end_time, w.start_time, w.end_time):
                return True
        for lt in causality_locked:
            if lt.machine_code == task.machine_code and _intervals_overlap(task.start_time, task.end_time, lt.start_time, lt.end_time):
                return True
        return False

    for t in baseline_tasks:
        key = (t.order_no, t.op_index)
        if key not in causality_locked_keys and key not in local_unlocked_keys:
            if overlaps_unavail_or_locked(t):
                local_unlocked_keys.add(key)

    # Re-propagate downstream once more after conflict checks
    for o_no, o_tasks in by_order_base.items():
        unlocked_seen = False
        for t in o_tasks:
            key = (t.order_no, t.op_index)
            if key in local_unlocked_keys:
                unlocked_seen = True
            elif unlocked_seen and key not in causality_locked_keys:
                local_unlocked_keys.add(key)

    # Preserved ops for DYNAMIC_LOCAL = causality_locked + unaffected baseline ops
    local_fixed_tasks: List[ScheduledTaskDTO] = list(causality_locked)
    preserved_unaffected_keys: Set[Tuple[str, int]] = set()
    for t in baseline_tasks:
        key = (t.order_no, t.op_index)
        if key not in causality_locked_keys and key not in local_unlocked_keys:
            ft = t.model_copy(deep=True)
            ft.locked = True  # temporarily frozen during local decoding
            local_fixed_tasks.append(ft)
            preserved_unaffected_keys.add(key)

    # 3. Run DYNAMIC_LOCAL with stability penalty w4 * S'_dev & baseline-seeded IGA
    local_problem = build_problem(
        machines=req.machines,
        orders=orders,
        unavailable_windows=unavail,
        locked_tasks=local_fixed_tasks,
        baseline_tasks=baseline_tasks,
    )
    rng_local = random.Random(req.ga_params.seed if req.ga_params.seed is not None else 42)
    seed_chroms = _build_baseline_chromosomes(local_problem, baseline_tasks, rng_local, count=max(8, req.ga_params.pop_size // 3))

    local_dec, local_metrics, local_conv, local_ms = solve_iga(
        local_problem,
        req.weights,
        req.ga_params,
        include_stability=True,
        min_start_floor=t_d,
        seed_chromosomes=seed_chroms,
    )
    local_dtos = decoded_to_dtos(local_problem, local_dec)

    # Mark locked=True ONLY for true causality-locked ops (completed & in-progress at t_d)
    for dto in local_dtos:
        dto.locked = (dto.order_no, dto.op_index) in causality_locked_keys

    local_validation = validate_schedule(req.machines, local_dtos, unavail, causality_locked)
    local_changes = _extract_changed_tasks(baseline_tasks, local_dtos)

    local_result = ReschedulePlanResult(
        mode="DYNAMIC_LOCAL",
        solve_time_ms=local_ms,
        metrics=local_metrics,
        tasks=local_dtos,
        changed_tasks=local_changes,
        locked_count=len(causality_locked_keys),
        changed_count=len(local_changes),
        convergence=local_conv,
        validation=local_validation,
    )

    # 4. Optionally run DYNAMIC_GLOBAL (reschedule ALL unlocked ops without stability penalty)
    global_result: Optional[ReschedulePlanResult] = None
    if req.compare_global:
        global_problem = build_problem(
            machines=req.machines,
            orders=orders,
            unavailable_windows=unavail,
            locked_tasks=causality_locked,
            baseline_tasks=baseline_tasks,
        )
        # Use a different seed for fresh global re-optimization without baseline anchoring
        global_ga_params = req.ga_params.model_copy(
            update={"seed": (req.ga_params.seed or 42) + 101}
        )
        global_dec, global_metrics, global_conv, global_ms = solve_iga(
            global_problem,
            req.weights,
            global_ga_params,
            include_stability=False,
            min_start_floor=t_d,
            seed_chromosomes=None,
        )
        global_dtos = decoded_to_dtos(global_problem, global_dec)
        for dto in global_dtos:
            dto.locked = (dto.order_no, dto.op_index) in causality_locked_keys

        global_validation = validate_schedule(req.machines, global_dtos, unavail, causality_locked)
        global_changes = _extract_changed_tasks(baseline_tasks, global_dtos)

        global_result = ReschedulePlanResult(
            mode="DYNAMIC_GLOBAL",
            solve_time_ms=global_ms,
            metrics=global_metrics,
            tasks=global_dtos,
            changed_tasks=global_changes,
            locked_count=len(causality_locked_keys),
            changed_count=len(global_changes),
            convergence=global_conv,
            validation=global_validation,
        )

    return RescheduleResponse(
        event_type=dist.event_type,
        trigger_time=t_d,
        baseline_metrics=baseline_metrics,
        updated_unavailable_windows=unavail,
        local_result=local_result,
        global_result=global_result,
    )
