"""Traditional heuristic dispatching baselines: FCFS and SPT for FJSP."""

from __future__ import annotations

import time
from typing import List, Tuple

from app.core.decoder import (
    ProblemInstance,
    evaluate_decoded,
    find_earliest_slot,
    insert_interval,
)
from app.models.schemas import ObjectiveWeights, ScheduleMetrics


def solve_fcfs(
    problem: ProblemInstance,
    weights: ObjectiveWeights,
    min_start_floor: float = 0.0,
) -> Tuple[List[Tuple[int, int, float, float, float]], ScheduleMetrics, float]:
    """
    First-Come First-Served (FCFS) dispatching rule:
    Orders are processed in arrival order (release_time, job_idx); each operation is placed
    on the candidate machine offering the earliest feasible completion time.
    """
    t0 = time.perf_counter()
    num_m = len(problem.machines)
    occupied: List[List[Tuple[float, float]]] = [
        list(problem.unavail_by_machine.get(m, [])) for m in range(num_m)
    ]

    result: List[Tuple[int, int, float, float, float]] = []
    job_ready: List[float] = [float(o.release_time) for o in problem.orders]

    # Pre-place locked ops
    for g_idx, (m_idx, st, et) in problem.locked_ops.items():
        insert_interval(occupied[m_idx], st, et)
        result.append((g_idx, m_idx, st, et, round(et - st, 6)))
        j_idx = problem.ops[g_idx].job_idx
        if et > job_ready[j_idx]:
            job_ready[j_idx] = et

    # Process jobs strictly in FCFS order (release_time, then job index)
    job_order = sorted(range(len(problem.orders)), key=lambda j: (problem.orders[j].release_time, j))

    for j_idx in job_order:
        for g_idx in problem.job_ops[j_idx]:
            if g_idx in problem.locked_ops:
                _, _, et = problem.locked_ops[g_idx]
                if et > job_ready[j_idx]:
                    job_ready[j_idx] = et
                continue

            op = problem.ops[g_idx]
            earliest = max(job_ready[j_idx], op.release_time, min_start_floor)

            best_choice = None
            for m_idx, pt in op.candidates:
                st = find_earliest_slot(occupied[m_idx], earliest, pt)
                et = st + pt
                if best_choice is None or (et, st, pt) < (best_choice[2], best_choice[1], best_choice[3]):
                    best_choice = (m_idx, st, et, pt)

            assert best_choice is not None
            m_idx, st, et, pt = best_choice
            st, et = round(st, 6), round(et, 6)
            insert_interval(occupied[m_idx], st, et)
            job_ready[j_idx] = et
            result.append((g_idx, m_idx, st, et, pt))

    _, metrics = evaluate_decoded(problem, result, weights, include_stability=False)
    elapsed_ms = round((time.perf_counter() - t0) * 1000.0, 2)
    return result, metrics, elapsed_ms


def solve_spt(
    problem: ProblemInstance,
    weights: ObjectiveWeights,
    min_start_floor: float = 0.0,
) -> Tuple[List[Tuple[int, int, float, float, float]], ScheduleMetrics, float]:
    """
    Shortest Processing Time (SPT) dynamic dispatching rule:
    At each step among all currently ready next-operations across all jobs, choose the
    (operation, candidate_machine) pair minimizing processing time (ties broken by earliest
    completion time and due date).
    """
    t0 = time.perf_counter()
    num_m = len(problem.machines)
    num_jobs = len(problem.orders)
    occupied: List[List[Tuple[float, float]]] = [
        list(problem.unavail_by_machine.get(m, [])) for m in range(num_m)
    ]

    result: List[Tuple[int, int, float, float, float]] = []
    job_ready: List[float] = [float(o.release_time) for o in problem.orders]
    cursor: List[int] = [0] * num_jobs

    # Pre-place locked ops
    for g_idx, (m_idx, st, et) in problem.locked_ops.items():
        insert_interval(occupied[m_idx], st, et)
        result.append((g_idx, m_idx, st, et, round(et - st, 6)))

    def advance_locked(j_idx: int) -> None:
        g_list = problem.job_ops[j_idx]
        while cursor[j_idx] < len(g_list) and g_list[cursor[j_idx]] in problem.locked_ops:
            _, _, et = problem.locked_ops[g_list[cursor[j_idx]]]
            if et > job_ready[j_idx]:
                job_ready[j_idx] = et
            cursor[j_idx] += 1

    for j in range(num_jobs):
        advance_locked(j)

    while True:
        best_pick = None
        for j_idx in range(num_jobs):
            g_list = problem.job_ops[j_idx]
            if cursor[j_idx] >= len(g_list):
                continue
            g_idx = g_list[cursor[j_idx]]
            op = problem.ops[g_idx]
            earliest = max(job_ready[j_idx], op.release_time, min_start_floor)
            for m_idx, pt in op.candidates:
                st = find_earliest_slot(occupied[m_idx], earliest, pt)
                et = st + pt
                score = (pt, et, op.due_date, j_idx)
                if best_pick is None or score < best_pick[0]:
                    best_pick = (score, j_idx, g_idx, m_idx, st, et, pt)

        if best_pick is None:
            break

        _, j_idx, g_idx, m_idx, st, et, pt = best_pick
        st, et = round(st, 6), round(et, 6)
        insert_interval(occupied[m_idx], st, et)
        job_ready[j_idx] = et
        result.append((g_idx, m_idx, st, et, pt))
        cursor[j_idx] += 1
        advance_locked(j_idx)

    _, metrics = evaluate_decoded(problem, result, weights, include_stability=False)
    elapsed_ms = round((time.perf_counter() - t0) * 1000.0, 2)
    return result, metrics, elapsed_ms
