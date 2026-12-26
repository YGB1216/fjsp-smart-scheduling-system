"""Pydantic v2 request/response schemas for the FJSP Scheduling Algorithm Service."""

from __future__ import annotations

from typing import Dict, List, Literal, Optional
from pydantic import BaseModel, Field


class CandidateMachine(BaseModel):
    machine_code: str = Field(..., description="Candidate machine code, e.g. M1")
    proc_time: float = Field(..., gt=0, description="Processing duration on this machine")


class OperationInput(BaseModel):
    op_index: int = Field(..., ge=1, description="1-based operation index within job")
    op_code: str = Field(default="")
    op_name: str = Field(default="")
    candidates: List[CandidateMachine] = Field(..., min_length=1)


class OrderInput(BaseModel):
    order_id: Optional[int] = None
    order_no: str
    job_code: str
    release_time: float = Field(default=0.0, ge=0.0)
    due_date: float = Field(default=100.0, gt=0.0)
    priority: Literal["NORMAL", "URGENT"] = "NORMAL"
    priority_weight: float = Field(default=1.0, gt=0.0)
    operations: List[OperationInput] = Field(..., min_length=1)


class UnavailableWindow(BaseModel):
    machine_code: str
    start_time: float = Field(..., ge=0.0)
    end_time: float = Field(..., gt=0.0)
    window_type: Literal["MAINTENANCE", "FAULT"] = "MAINTENANCE"
    reason: str = ""


class ObjectiveWeights(BaseModel):
    w1_makespan: float = Field(default=0.5, ge=0.0)
    w2_tardiness: float = Field(default=0.3, ge=0.0)
    w3_load_balance: float = Field(default=0.2, ge=0.0)
    w4_stability: float = Field(default=0.35, ge=0.0)


class GAParams(BaseModel):
    pop_size: int = Field(default=60, ge=10, le=500)
    generations: int = Field(default=80, ge=5, le=1000)
    pc: float = Field(default=0.82, ge=0.1, le=1.0)
    pm: float = Field(default=0.12, ge=0.01, le=0.8)
    pc_min: float = Field(default=0.55, ge=0.1, le=1.0)
    pc_max: float = Field(default=0.95, ge=0.1, le=1.0)
    pm_min: float = Field(default=0.04, ge=0.01, le=0.8)
    pm_max: float = Field(default=0.28, ge=0.01, le=0.9)
    elite_size: int = Field(default=4, ge=1, le=50)
    seed: Optional[int] = Field(default=42)


class StaticScheduleRequest(BaseModel):
    algorithm: Literal["FCFS", "SPT", "SGA", "IGA"] = "IGA"
    machines: List[str] = Field(..., min_length=1)
    orders: List[OrderInput] = Field(..., min_length=1)
    unavailable_windows: List[UnavailableWindow] = Field(default_factory=list)
    weights: ObjectiveWeights = Field(default_factory=ObjectiveWeights)
    ga_params: GAParams = Field(default_factory=GAParams)


class ScheduledTaskDTO(BaseModel):
    order_id: Optional[int] = None
    order_no: str
    job_code: str
    op_index: int
    op_name: str = ""
    machine_code: str
    start_time: float
    end_time: float
    proc_time: float
    priority_weight: float = 1.0
    due_date: float = 0.0
    locked: bool = False
    changed_flag: bool = False
    prev_machine_code: Optional[str] = None
    prev_start_time: Optional[float] = None
    candidates: List[CandidateMachine] = Field(default_factory=list)


class ConvergencePoint(BaseModel):
    generation: int
    best_fitness: float
    avg_fitness: float
    best_makespan: float


class ScheduleMetrics(BaseModel):
    makespan: float
    total_tardiness: float
    machine_utilization: float
    load_std_dev: float
    disruption_rate: float = 0.0
    weighted_objective: float
    machine_loads: Dict[str, float] = Field(default_factory=dict)
    machine_utilizations: Dict[str, float] = Field(default_factory=dict)
    on_time_orders: int = 0
    total_orders: int = 0


class ScheduleResponse(BaseModel):
    algorithm: str
    solve_time_ms: float
    metrics: ScheduleMetrics
    tasks: List[ScheduledTaskDTO]
    convergence: List[ConvergencePoint] = Field(default_factory=list)
    validation: Optional[ValidationResult] = None


class ConflictItem(BaseModel):
    conflict_type: Literal[
        "PRECEDENCE",
        "MACHINE_OVERLAP",
        "UNAVAILABLE_WINDOW",
        "INVALID_MACHINE",
        "LOCKED_VIOLATION",
    ]
    severity: Literal["ERROR", "WARNING"] = "ERROR"
    message: str
    order_no: str
    op_index: int
    machine_code: str
    related_order_no: Optional[str] = None
    related_op_index: Optional[int] = None


class ValidationResult(BaseModel):
    valid: bool
    conflict_count: int
    conflicts: List[ConflictItem] = Field(default_factory=list)


class ValidateOrRepairRequest(BaseModel):
    machines: List[str] = Field(..., min_length=1)
    tasks: List[ScheduledTaskDTO] = Field(..., min_length=1)
    unavailable_windows: List[UnavailableWindow] = Field(default_factory=list)
    baseline_tasks: Optional[List[ScheduledTaskDTO]] = None
    weights: ObjectiveWeights = Field(default_factory=ObjectiveWeights)


class RepairResponse(BaseModel):
    repaired_tasks: List[ScheduledTaskDTO]
    metrics: ScheduleMetrics
    validation: ValidationResult
    shifted_count: int


class DisturbancePayload(BaseModel):
    event_type: Literal["MACHINE_FAULT", "URGENT_ORDER", "OP_OVERTIME"]
    trigger_time: float = Field(..., ge=0.0)
    # MACHINE_FAULT
    fault_machine_code: Optional[str] = None
    fault_duration: Optional[float] = Field(default=None, gt=0.0)
    # URGENT_ORDER
    urgent_order: Optional[OrderInput] = None
    # OP_OVERTIME
    target_order_no: Optional[str] = None
    target_op_index: Optional[int] = None
    extra_proc_time: Optional[float] = Field(default=None, gt=0.0)


class RescheduleRequest(BaseModel):
    machines: List[str] = Field(..., min_length=1)
    orders: List[OrderInput] = Field(..., min_length=1)
    baseline_tasks: List[ScheduledTaskDTO] = Field(..., min_length=1)
    unavailable_windows: List[UnavailableWindow] = Field(default_factory=list)
    disturbance: DisturbancePayload
    weights: ObjectiveWeights = Field(default_factory=ObjectiveWeights)
    ga_params: GAParams = Field(default_factory=GAParams)
    compare_global: bool = True
    rolling_horizon: Optional[float] = Field(default=None, gt=0.0)


class ChangedTaskSummary(BaseModel):
    order_no: str
    op_index: int
    op_name: str
    change_type: Literal["NEW_ORDER", "MACHINE_CHANGED", "TIME_SHIFTED", "BOTH_CHANGED"]
    prev_machine_code: Optional[str] = None
    new_machine_code: str
    prev_start_time: Optional[float] = None
    new_start_time: float
    time_delta: float


class ReschedulePlanResult(BaseModel):
    mode: Literal["DYNAMIC_LOCAL", "DYNAMIC_GLOBAL"]
    solve_time_ms: float
    metrics: ScheduleMetrics
    tasks: List[ScheduledTaskDTO]
    changed_tasks: List[ChangedTaskSummary]
    locked_count: int
    changed_count: int
    convergence: List[ConvergencePoint] = Field(default_factory=list)
    validation: ValidationResult


class RescheduleResponse(BaseModel):
    event_type: str
    trigger_time: float
    baseline_metrics: ScheduleMetrics
    updated_unavailable_windows: List[UnavailableWindow]
    local_result: ReschedulePlanResult
    global_result: Optional[ReschedulePlanResult] = None


class BenchmarkExperimentRequest(BaseModel):
    instances: List[str] = Field(default_factory=lambda: ["MK01", "MK02", "MK03", "MK04", "MK05"])
    algorithms: List[Literal["FCFS", "SPT", "SGA", "IGA"]] = Field(
        default_factory=lambda: ["FCFS", "SPT", "SGA", "IGA"]
    )
    pop_size: int = Field(default=50, ge=10, le=300)
    generations: int = Field(default=60, ge=10, le=500)
    seed: int = Field(default=42)


ScheduleResponse.model_rebuild()
