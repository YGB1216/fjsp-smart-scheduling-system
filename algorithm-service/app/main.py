"""FastAPI entry point for the Discrete Manufacturing FJSP Scheduling Algorithm Microservice."""

from __future__ import annotations

from typing import Any, Dict, List

from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware

from app.benchmarks.brandimarte import list_benchmarks, load_benchmark
from app.core.decoder import build_problem, decoded_to_dtos
from app.core.genetic import solve_iga, solve_sga
from app.core.heuristics import solve_fcfs, solve_spt
from app.core.rescheduler import run_reschedule
from app.core.validator import repair_schedule, validate_schedule
from app.models.schemas import (
    BenchmarkExperimentRequest,
    GAParams,
    ObjectiveWeights,
    OrderInput,
    RepairResponse,
    RescheduleRequest,
    RescheduleResponse,
    ScheduleResponse,
    StaticScheduleRequest,
    ValidateOrRepairRequest,
    ValidationResult,
)

app = FastAPI(
    title="离散制造车间智能排产算法微服务",
    description="基于改进遗传算法(IGA)与事件驱动低扰动滚动重调度的FJSP排产引擎 (100%自主编码)",
    version="1.0.0",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.get("/health")
def health_check() -> Dict[str, Any]:
    return {
        "status": "UP",
        "service": "fjsp-algorithm-service",
        "algorithms": ["FCFS", "SPT", "SGA", "IGA", "DYNAMIC_LOCAL", "DYNAMIC_GLOBAL"],
    }


@app.get("/api/benchmarks")
def api_list_benchmarks() -> Dict[str, Any]:
    return {"items": list_benchmarks()}


@app.get("/api/benchmarks/{code}")
def api_get_benchmark(code: str) -> Dict[str, Any]:
    try:
        return load_benchmark(code)
    except (ValueError, FileNotFoundError) as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc


@app.post("/api/schedule/static", response_model=ScheduleResponse)
def api_static_schedule(req: StaticScheduleRequest) -> ScheduleResponse:
    problem = build_problem(
        machines=req.machines,
        orders=req.orders,
        unavailable_windows=req.unavailable_windows,
    )
    algo = req.algorithm.upper()
    convergence = []

    if algo == "FCFS":
        decoded, metrics, solve_ms = solve_fcfs(problem, req.weights)
    elif algo == "SPT":
        decoded, metrics, solve_ms = solve_spt(problem, req.weights)
    elif algo == "SGA":
        decoded, metrics, convergence, solve_ms = solve_sga(problem, req.weights, req.ga_params)
    elif algo == "IGA":
        decoded, metrics, convergence, solve_ms = solve_iga(problem, req.weights, req.ga_params)
    else:
        raise HTTPException(status_code=400, detail=f"Unsupported algorithm: {req.algorithm}")

    tasks = decoded_to_dtos(problem, decoded)
    validation = validate_schedule(req.machines, tasks, req.unavailable_windows)

    return ScheduleResponse(
        algorithm=algo,
        solve_time_ms=solve_ms,
        metrics=metrics,
        tasks=tasks,
        convergence=convergence,
        validation=validation,
    )


@app.post("/api/schedule/validate", response_model=ValidationResult)
def api_validate_schedule(req: ValidateOrRepairRequest) -> ValidationResult:
    return validate_schedule(
        machines=req.machines,
        tasks=req.tasks,
        unavailable_windows=req.unavailable_windows,
        baseline_tasks=req.baseline_tasks,
    )


@app.post("/api/schedule/repair", response_model=RepairResponse)
def api_repair_schedule(req: ValidateOrRepairRequest) -> RepairResponse:
    return repair_schedule(
        machines=req.machines,
        tasks=req.tasks,
        unavailable_windows=req.unavailable_windows,
        baseline_tasks=req.baseline_tasks,
        weights=req.weights,
    )


@app.post("/api/schedule/reschedule", response_model=RescheduleResponse)
def api_reschedule(req: RescheduleRequest) -> RescheduleResponse:
    try:
        return run_reschedule(req)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc


@app.post("/api/benchmarks/experiment")
def api_benchmark_experiment(req: BenchmarkExperimentRequest) -> Dict[str, Any]:
    """Run FCFS/SPT/SGA/IGA comparison across selected Brandimarte MK01-MK10 instances."""
    results: List[Dict[str, Any]] = []
    # Focus primarily on makespan + balanced utilization for standard Brandimarte comparison
    weights = ObjectiveWeights(w1_makespan=0.75, w2_tardiness=0.10, w3_load_balance=0.15, w4_stability=0.0)
    ga_params = GAParams(
        pop_size=req.pop_size,
        generations=req.generations,
        seed=req.seed,
    )

    for code in req.instances:
        try:
            inst = load_benchmark(code)
        except (ValueError, FileNotFoundError) as exc:
            raise HTTPException(status_code=404, detail=str(exc)) from exc

        orders = [OrderInput(**o) for o in inst["orders"]]
        problem = build_problem(machines=inst["machines"], orders=orders)

        row: Dict[str, Any] = {
            "instance": inst["code"],
            "num_jobs": inst["num_jobs"],
            "num_machines": inst["num_machines"],
            "num_operations": inst["num_operations"],
            "bks_makespan": inst["bks_makespan"],
            "algorithms": {},
        }

        for algo in req.algorithms:
            if algo == "FCFS":
                dec, met, ms = solve_fcfs(problem, weights)
                conv = []
            elif algo == "SPT":
                dec, met, ms = solve_spt(problem, weights)
                conv = []
            elif algo == "SGA":
                dec, met, conv, ms = solve_sga(problem, weights, ga_params)
            else:
                dec, met, conv, ms = solve_iga(problem, weights, ga_params)

            dtos = decoded_to_dtos(problem, dec)
            val = validate_schedule(inst["machines"], dtos)

            row["algorithms"][algo] = {
                "makespan": met.makespan,
                "total_tardiness": met.total_tardiness,
                "machine_utilization": met.machine_utilization,
                "load_std_dev": met.load_std_dev,
                "weighted_objective": met.weighted_objective,
                "solve_time_ms": ms,
                "valid": val.valid,
                "convergence": [c.model_dump() for c in conv] if algo in ("SGA", "IGA") else [],
            }

        results.append(row)

    return {"results": results}
