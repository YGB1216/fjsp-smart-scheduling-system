"""Comprehensive pytest verification suite for FJSP algorithms, validator, repair, rescheduling, and API."""

from __future__ import annotations

import pytest
from fastapi.testclient import TestClient

from app.benchmarks.brandimarte import list_benchmarks, load_benchmark
from app.core.decoder import build_problem, decoded_to_dtos
from app.core.genetic import solve_iga, solve_sga
from app.core.heuristics import solve_fcfs, solve_spt
from app.core.rescheduler import run_reschedule
from app.core.validator import repair_schedule, validate_schedule
from app.main import app
from app.models.schemas import (
    CandidateMachine,
    DisturbancePayload,
    GAParams,
    ObjectiveWeights,
    OperationInput,
    OrderInput,
    RescheduleRequest,
    UnavailableWindow,
)

client = TestClient(app)


def _load_mk(code: str):
    data = load_benchmark(code)
    orders = [OrderInput(**o) for o in data["orders"]]
    return data["machines"], orders


def test_brandimarte_mk01_to_mk10_loaded():
    items = list_benchmarks()
    assert len(items) == 10
    for item in items:
        assert item["available"] is True
        inst = load_benchmark(item["code"])
        assert inst["num_jobs"] == item["num_jobs"]
        assert inst["num_machines"] == item["num_machines"]
        assert inst["num_operations"] == item["num_operations"]


@pytest.mark.parametrize("algo", ["FCFS", "SPT", "SGA", "IGA"])
def test_static_algorithms_zero_conflicts_with_maintenance(algo: str):
    machines, orders = _load_mk("MK01")
    unavail = [
        UnavailableWindow(machine_code="M1", start_time=10.0, end_time=15.0, window_type="MAINTENANCE"),
        UnavailableWindow(machine_code="M3", start_time=18.0, end_time=24.0, window_type="MAINTENANCE"),
    ]
    problem = build_problem(machines, orders, unavailable_windows=unavail)
    weights = ObjectiveWeights(w1_makespan=0.6, w2_tardiness=0.2, w3_load_balance=0.2)
    ga = GAParams(pop_size=40, generations=40, seed=42)

    if algo == "FCFS":
        dec, met, _ = solve_fcfs(problem, weights)
    elif algo == "SPT":
        dec, met, _ = solve_spt(problem, weights)
    elif algo == "SGA":
        dec, met, conv, _ = solve_sga(problem, weights, ga)
        assert len(conv) == ga.generations + 1
    else:
        dec, met, conv, _ = solve_iga(problem, weights, ga)
        assert len(conv) == ga.generations + 1
        assert conv[-1].best_fitness <= conv[0].best_fitness + 1e-6

    dtos = decoded_to_dtos(problem, dec)
    assert len(dtos) == 55  # MK01 total ops
    val = validate_schedule(machines, dtos, unavail)
    assert val.valid is True, f"{algo} conflicts: {val.conflicts}"
    assert met.makespan > 0


def test_iga_outperforms_baselines_on_mk01():
    machines, orders = _load_mk("MK01")
    problem = build_problem(machines, orders)
    weights = ObjectiveWeights(w1_makespan=0.8, w2_tardiness=0.1, w3_load_balance=0.1)
    ga = GAParams(pop_size=60, generations=70, seed=42)

    _, m_fcfs, _ = solve_fcfs(problem, weights)
    _, m_spt, _ = solve_spt(problem, weights)
    _, m_sga, _, _ = solve_sga(problem, weights, ga)
    _, m_iga, _, _ = solve_iga(problem, weights, ga)

    assert m_iga.makespan < m_fcfs.makespan
    assert m_iga.makespan <= m_spt.makespan
    assert m_iga.makespan <= m_sga.makespan


def test_validator_and_topological_repair():
    machines, orders = _load_mk("MK01")
    unavail = [UnavailableWindow(machine_code="M2", start_time=12.0, end_time=18.0, window_type="MAINTENANCE")]
    problem = build_problem(machines, orders, unavailable_windows=unavail)
    weights = ObjectiveWeights()
    dec, _, _, _ = solve_iga(problem, weights, GAParams(pop_size=30, generations=30, seed=7))
    tasks = decoded_to_dtos(problem, dec)

    # Mark first 5 tasks as locked
    for t in tasks[:5]:
        t.locked = True
    baseline = [t.model_copy(deep=True) for t in tasks]

    # Intentionally inject conflicts into unlocked tasks:
    # 1. Precedence violation + machine overlap
    unlocked = [t for t in tasks if not t.locked]
    unlocked[0].start_time = 0.0
    unlocked[0].end_time = unlocked[0].proc_time
    # 2. Unavailable window overlap on M2
    m2_task = next((t for t in unlocked if any(c.machine_code == "M2" for c in t.candidates)), None)
    assert m2_task is not None
    m2_task.machine_code = "M2"
    m2_task.start_time = 13.0
    m2_task.end_time = 13.0 + m2_task.proc_time

    val_before = validate_schedule(machines, tasks, unavail, baseline)
    assert val_before.valid is False
    assert val_before.conflict_count >= 1

    repaired = repair_schedule(machines, tasks, unavail, baseline, weights)
    assert repaired.validation.valid is True, f"Repair failed: {repaired.validation.conflicts}"
    assert repaired.shifted_count >= 1
    # Verify locked tasks remained completely unchanged
    rep_map = {(t.order_no, t.op_index): t for t in repaired.repaired_tasks}
    for bt in baseline[:5]:
        rt = rep_map[(bt.order_no, bt.op_index)]
        assert rt.machine_code == bt.machine_code
        assert abs(rt.start_time - bt.start_time) < 1e-4
        assert abs(rt.end_time - bt.end_time) < 1e-4


def test_dynamic_rescheduling_all_three_disturbances():
    machines, orders = _load_mk("MK01")
    problem = build_problem(machines, orders)
    weights = ObjectiveWeights(w1_makespan=0.5, w2_tardiness=0.3, w3_load_balance=0.2, w4_stability=0.4)
    ga = GAParams(pop_size=40, generations=40, seed=42)
    dec, _, _, _ = solve_iga(problem, weights, ga)
    baseline = decoded_to_dtos(problem, dec)

    t_d = 12.0

    # 1. MACHINE_FAULT
    req_fault = RescheduleRequest(
        machines=machines,
        orders=orders,
        baseline_tasks=baseline,
        disturbance=DisturbancePayload(
            event_type="MACHINE_FAULT",
            trigger_time=t_d,
            fault_machine_code="M2",
            fault_duration=10.0,
        ),
        weights=weights,
        ga_params=ga,
        compare_global=True,
    )
    res_fault = run_reschedule(req_fault)
    assert res_fault.local_result.validation.valid is True
    assert res_fault.global_result is not None
    assert res_fault.global_result.validation.valid is True
    assert res_fault.local_result.metrics.disruption_rate < res_fault.global_result.metrics.disruption_rate
    # Check completed ops strictly locked
    loc_map = {(t.order_no, t.op_index): t for t in res_fault.local_result.tasks}
    for bt in baseline:
        if bt.end_time <= t_d + 1e-4 or (bt.start_time < t_d - 1e-4 and bt.machine_code != "M2"):
            lt = loc_map[(bt.order_no, bt.op_index)]
            assert lt.locked is True
            assert lt.machine_code == bt.machine_code
            assert abs(lt.start_time - bt.start_time) < 1e-4

    # 2. URGENT_ORDER
    urgent = OrderInput(
        order_no="ORD-URGENT-999",
        job_code="RUSH-PART",
        release_time=t_d,
        due_date=t_d + 22.0,
        priority="URGENT",
        priority_weight=3.0,
        operations=[
            OperationInput(
                op_index=1,
                op_code="R-O1",
                op_name="急单粗加工",
                candidates=[
                    CandidateMachine(machine_code="M1", proc_time=4.0),
                    CandidateMachine(machine_code="M3", proc_time=5.0),
                ],
            ),
            OperationInput(
                op_index=2,
                op_code="R-O2",
                op_name="急单精加工",
                candidates=[
                    CandidateMachine(machine_code="M4", proc_time=5.0),
                    CandidateMachine(machine_code="M6", proc_time=4.0),
                ],
            ),
        ],
    )
    req_urgent = RescheduleRequest(
        machines=machines,
        orders=orders,
        baseline_tasks=baseline,
        disturbance=DisturbancePayload(
            event_type="URGENT_ORDER",
            trigger_time=t_d,
            urgent_order=urgent,
        ),
        weights=weights,
        ga_params=ga,
        compare_global=True,
    )
    res_urgent = run_reschedule(req_urgent)
    assert res_urgent.local_result.validation.valid is True
    assert res_urgent.global_result is not None
    assert res_urgent.global_result.validation.valid is True
    assert res_urgent.local_result.metrics.disruption_rate <= res_urgent.global_result.metrics.disruption_rate
    # Urgent order tasks must start >= t_d
    urgent_tasks = [t for t in res_urgent.local_result.tasks if t.order_no == "ORD-URGENT-999"]
    assert len(urgent_tasks) == 2
    assert all(t.start_time >= t_d - 1e-4 for t in urgent_tasks)

    # 3. OP_OVERTIME
    target = next(t for t in baseline if t.start_time >= t_d)
    req_ot = RescheduleRequest(
        machines=machines,
        orders=orders,
        baseline_tasks=baseline,
        disturbance=DisturbancePayload(
            event_type="OP_OVERTIME",
            trigger_time=t_d,
            target_order_no=target.order_no,
            target_op_index=target.op_index,
            extra_proc_time=8.0,
        ),
        weights=weights,
        ga_params=ga,
        compare_global=True,
    )
    res_ot = run_reschedule(req_ot)
    assert res_ot.local_result.validation.valid is True
    assert res_ot.global_result is not None
    assert res_ot.global_result.validation.valid is True
    assert res_ot.local_result.metrics.disruption_rate < res_ot.global_result.metrics.disruption_rate


def test_fastapi_endpoints():
    r = client.get("/health")
    assert r.status_code == 200
    assert r.json()["status"] == "UP"

    r_list = client.get("/api/benchmarks")
    assert r_list.status_code == 200
    assert len(r_list.json()["items"]) == 10

    r_mk1 = client.get("/api/benchmarks/MK01")
    assert r_mk1.status_code == 200
    mk1 = r_mk1.json()

    r_sched = client.post(
        "/api/schedule/static",
        json={
            "algorithm": "IGA",
            "machines": mk1["machines"],
            "orders": mk1["orders"],
            "ga_params": {"pop_size": 30, "generations": 25, "seed": 42},
        },
    )
    assert r_sched.status_code == 200
    body = r_sched.json()
    assert body["validation"]["valid"] is True
    assert len(body["tasks"]) == 55
    assert len(body["convergence"]) == 26
