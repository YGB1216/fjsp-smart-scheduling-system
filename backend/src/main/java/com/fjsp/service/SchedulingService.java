package com.fjsp.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fjsp.common.BusinessException;
import com.fjsp.entity.*;
import com.fjsp.mapper.*;
import com.fjsp.security.UserContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class SchedulingService {
    private static final DateTimeFormatter CODE_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final WorkshopMapper workshopMapper;
    private final MachineMapper machineMapper;
    private final MachineUnavailableWindowMapper windowMapper;
    private final JobTemplateMapper jobTemplateMapper;
    private final ProcessOperationMapper opMapper;
    private final ProductionOrderMapper orderMapper;
    private final SchedulePlanMapper planMapper;
    private final ScheduleTaskMapper taskMapper;
    private final DisturbanceEventMapper disturbanceMapper;
    private final AlgorithmClientService algorithmClient;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public SchedulingService(
            WorkshopMapper workshopMapper,
            MachineMapper machineMapper,
            MachineUnavailableWindowMapper windowMapper,
            JobTemplateMapper jobTemplateMapper,
            ProcessOperationMapper opMapper,
            ProductionOrderMapper orderMapper,
            SchedulePlanMapper planMapper,
            ScheduleTaskMapper taskMapper,
            DisturbanceEventMapper disturbanceMapper,
            AlgorithmClientService algorithmClient,
            AuditService auditService,
            ObjectMapper objectMapper) {
        this.workshopMapper = workshopMapper;
        this.machineMapper = machineMapper;
        this.windowMapper = windowMapper;
        this.jobTemplateMapper = jobTemplateMapper;
        this.opMapper = opMapper;
        this.orderMapper = orderMapper;
        this.planMapper = planMapper;
        this.taskMapper = taskMapper;
        this.disturbanceMapper = disturbanceMapper;
        this.algorithmClient = algorithmClient;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    /**
     * One-click import of a Brandimarte MK01-MK10 benchmark instance into database.
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> importBenchmark(String code) {
        String tag = code.trim().toUpperCase();
        Map<String, Object> bm = algorithmClient.getBenchmark(tag);
        if (bm == null || !bm.containsKey("orders")) {
            throw new BusinessException("未能从算法服务加载算例: " + tag);
        }

        // Ensure default workshop exists
        List<Workshop> workshops = workshopMapper.selectList(null);
        Long wsId = workshops.isEmpty() ? 1L : workshops.get(0).getId();

        // Clean previous import of the same benchmark tag for idempotency
        List<Machine> oldMachines = machineMapper.selectList(new LambdaQueryWrapper<Machine>().eq(Machine::getBenchmarkTag, tag));
        if (!oldMachines.isEmpty()) {
            List<Long> oldMIds = oldMachines.stream().map(Machine::getId).toList();
            windowMapper.delete(new LambdaQueryWrapper<MachineUnavailableWindow>().in(MachineUnavailableWindow::getMachineId, oldMIds));
            machineMapper.delete(new LambdaQueryWrapper<Machine>().eq(Machine::getBenchmarkTag, tag));
        }
        orderMapper.delete(new LambdaQueryWrapper<ProductionOrder>().eq(ProductionOrder::getBenchmarkTag, tag));
        List<JobTemplate> oldJobs = jobTemplateMapper.selectList(new LambdaQueryWrapper<JobTemplate>().eq(JobTemplate::getBenchmarkSource, tag));
        if (!oldJobs.isEmpty()) {
            List<Long> oldJIds = oldJobs.stream().map(JobTemplate::getId).toList();
            opMapper.delete(new LambdaQueryWrapper<ProcessOperation>().in(ProcessOperation::getJobTemplateId, oldJIds));
            jobTemplateMapper.delete(new LambdaQueryWrapper<JobTemplate>().eq(JobTemplate::getBenchmarkSource, tag));
        }

        List<String> machineCodes = (List<String>) bm.get("machines");
        for (int i = 0; i < machineCodes.size(); i++) {
            String mc = machineCodes.get(i);
            Machine m = new Machine();
            m.setWorkshopId(wsId);
            m.setCode(mc);
            m.setName(tag + " 仿真加工单元 " + mc);
            m.setMachineType("柔性CNC单元");
            m.setProductionLine(tag + " 基准测试线");
            m.setWorkShift("08:00-20:00");
            m.setStatus("NORMAL");
            m.setHourlyCost(BigDecimal.valueOf(150));
            m.setBenchmarkTag(tag);
            m.setCreatedAt(LocalDateTime.now());
            machineMapper.insert(m);
        }

        List<Map<String, Object>> orders = (List<Map<String, Object>>) bm.get("orders");
        for (Map<String, Object> o : orders) {
            String jobCode = String.valueOf(o.get("job_code"));
            JobTemplate jt = new JobTemplate();
            jt.setCode(jobCode);
            jt.setName("Brandimarte " + jobCode);
            jt.setBenchmarkSource(tag);
            jt.setDescription("源自国际公开柔性作业车间调度基准算例 " + tag);
            jt.setCreatedAt(LocalDateTime.now());
            jobTemplateMapper.insert(jt);

            List<Map<String, Object>> ops = (List<Map<String, Object>>) o.get("operations");
            for (Map<String, Object> op : ops) {
                ProcessOperation po = new ProcessOperation();
                po.setJobTemplateId(jt.getId());
                po.setOpIndex(((Number) op.get("op_index")).intValue());
                po.setOpCode(String.valueOf(op.get("op_code")));
                po.setOpName(String.valueOf(op.get("op_name")));
                List<Map<String, Object>> cands = (List<Map<String, Object>>) op.get("candidates");
                List<Map<String, Object>> camelCands = cands.stream().map(c -> {
                    Map<String, Object> cm = new LinkedHashMap<>();
                    cm.put("machineCode", c.get("machine_code"));
                    cm.put("procTime", ((Number) c.get("proc_time")).doubleValue());
                    return cm;
                }).toList();
                po.setCandidateMachinesJson(writeJson(camelCands));
                opMapper.insert(po);
            }

            ProductionOrder order = new ProductionOrder();
            order.setOrderNo(String.valueOf(o.get("order_no")));
            order.setCustomerName("Brandimarte 基准算例(" + tag + ")");
            order.setJobTemplateId(jt.getId());
            order.setQuantity(1);
            order.setReleaseTime(((Number) o.get("release_time")).doubleValue());
            order.setDueDate(((Number) o.get("due_date")).doubleValue());
            order.setPriority(String.valueOf(o.get("priority")));
            order.setPriorityWeight(((Number) o.get("priority_weight")).doubleValue());
            order.setStatus("PENDING");
            order.setBenchmarkTag(tag);
            order.setCreatedAt(LocalDateTime.now());
            orderMapper.insert(order);
        }

        auditService.record("IMPORT_BENCHMARK", tag, "导入 Brandimarte 算例 " + tag + " (" + machineCodes.size() + "机台, " + orders.size() + "订单)");

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("benchmarkTag", tag);
        res.put("machinesImported", machineCodes.size());
        res.put("ordersImported", orders.size());
        res.put("operationsImported", bm.get("num_operations"));
        res.put("bksMakespan", bm.get("bks_makespan"));
        return res;
    }

    /**
     * Execute static scheduling via Python algorithm microservice and persist versioned plan.
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> runStaticSchedule(Map<String, Object> request) {
        String benchmarkTag = String.valueOf(request.getOrDefault("benchmarkTag", "DEFAULT")).toUpperCase();
        String algorithm = String.valueOf(request.getOrDefault("algorithm", "IGA")).toUpperCase();
        String planName = String.valueOf(request.getOrDefault("planName", benchmarkTag + "-" + algorithm + "排产方案"));

        List<Machine> machines = machineMapper.selectList(
                new LambdaQueryWrapper<Machine>().eq(Machine::getBenchmarkTag, benchmarkTag).orderByAsc(Machine::getId)
        );
        if (machines.isEmpty()) {
            throw new BusinessException("当前批次(" + benchmarkTag + ")没有可用仿真设备，请先建档或导入算例");
        }

        List<ProductionOrder> orders;
        Object rawOrderIds = request.get("orderIds");
        if (rawOrderIds instanceof List<?> idList && !idList.isEmpty()) {
            List<Long> ids = idList.stream().map(x -> ((Number) x).longValue()).toList();
            orders = orderMapper.selectBatchIds(ids);
        } else {
            orders = orderMapper.selectList(
                    new LambdaQueryWrapper<ProductionOrder>().eq(ProductionOrder::getBenchmarkTag, benchmarkTag).orderByAsc(ProductionOrder::getId)
            );
        }
        if (orders.isEmpty()) {
            throw new BusinessException("当前批次(" + benchmarkTag + ")没有待排生产订单");
        }

        Map<String, Object> pyReq = new LinkedHashMap<>();
        pyReq.put("algorithm", algorithm);
        pyReq.put("machines", machines.stream().map(Machine::getCode).toList());
        pyReq.put("orders", buildPythonOrders(orders));
        pyReq.put("unavailable_windows", buildPythonUnavailableWindows(machines));
        if (request.get("weights") != null) {
            pyReq.put("weights", convertWeightsToSnake((Map<String, Object>) request.get("weights")));
        }
        if (request.get("gaParams") != null) {
            pyReq.put("ga_params", convertGaParamsToSnake((Map<String, Object>) request.get("gaParams")));
        }

        Map<String, Object> pyResp = algorithmClient.runStaticSchedule(pyReq);
        SchedulePlan savedPlan = persistPlanFromAlgoResult(
                planName, "STATIC", algorithm, benchmarkTag, null,
                request, pyResp, machines
        );

        // Update order statuses to SCHEDULED
        for (ProductionOrder o : orders) {
            if ("PENDING".equals(o.getStatus())) {
                o.setStatus("SCHEDULED");
                orderMapper.updateById(o);
            }
        }

        auditService.record("RUN_STATIC_SCHEDULE", savedPlan.getPlanCode(),
                "算法=" + algorithm + ", 批次=" + benchmarkTag + ", Cmax=" + savedPlan.getMakespan() + ", 利用率=" + savedPlan.getMachineUtilization() + "%");

        Map<String, Object> detail = getPlanDetail(savedPlan.getId());
        detail.put("validation", pyResp.get("validation"));
        return detail;
    }

    /**
     * Validate manually edited Gantt tasks without saving.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> validateManualSchedule(Long planId, List<Map<String, Object>> editedTasks) {
        SchedulePlan plan = requirePlan(planId);
        List<Machine> machines = machineMapper.selectList(
                new LambdaQueryWrapper<Machine>().eq(Machine::getBenchmarkTag, plan.getBenchmarkTag()).orderByAsc(Machine::getId)
        );
        List<ScheduleTask> baseTasks = taskMapper.selectList(
                new LambdaQueryWrapper<ScheduleTask>().eq(ScheduleTask::getPlanId, planId)
        );

        Map<String, Object> pyReq = new LinkedHashMap<>();
        pyReq.put("machines", machines.stream().map(Machine::getCode).toList());
        pyReq.put("tasks", normalizeTasksForPython(editedTasks));
        pyReq.put("unavailable_windows", buildPythonUnavailableWindows(machines));
        pyReq.put("baseline_tasks", dbTasksToPython(baseTasks));

        return algorithmClient.validateSchedule(pyReq);
    }

    /**
     * Topological local right-shift repair for manually edited Gantt tasks.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> repairManualSchedule(Long planId, List<Map<String, Object>> editedTasks) {
        SchedulePlan plan = requirePlan(planId);
        List<Machine> machines = machineMapper.selectList(
                new LambdaQueryWrapper<Machine>().eq(Machine::getBenchmarkTag, plan.getBenchmarkTag()).orderByAsc(Machine::getId)
        );
        List<ScheduleTask> baseTasks = taskMapper.selectList(
                new LambdaQueryWrapper<ScheduleTask>().eq(ScheduleTask::getPlanId, planId)
        );

        Map<String, Object> pyReq = new LinkedHashMap<>();
        pyReq.put("machines", machines.stream().map(Machine::getCode).toList());
        pyReq.put("tasks", normalizeTasksForPython(editedTasks));
        pyReq.put("unavailable_windows", buildPythonUnavailableWindows(machines));
        pyReq.put("baseline_tasks", dbTasksToPython(baseTasks));

        Map<String, Object> resp = algorithmClient.repairSchedule(pyReq);
        // Convert snake_case tasks back to camelCase for frontend consistency
        List<Map<String, Object>> repairedPy = (List<Map<String, Object>>) resp.get("repaired_tasks");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("repairedTasks", pythonTasksToFrontend(repairedPy));
        out.put("metrics", resp.get("metrics"));
        out.put("validation", resp.get("validation"));
        out.put("shiftedCount", resp.get("shifted_count"));
        return out;
    }

    /**
     * Save manually edited (and validated/repaired) Gantt schedule as a new MANUAL_EDIT version.
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> saveManualSchedule(Long parentPlanId, String planName, List<Map<String, Object>> editedTasks) {
        SchedulePlan parent = requirePlan(parentPlanId);
        Map<String, Object> repaired = repairManualSchedule(parentPlanId, editedTasks);
        Map<String, Object> validation = (Map<String, Object>) repaired.get("validation");
        if (validation != null && !Boolean.TRUE.equals(validation.get("valid"))) {
            throw new BusinessException("手动调整方案仍存在无法修复的约束冲突，请检查锁定工序或机台配置");
        }

        List<Machine> machines = machineMapper.selectList(
                new LambdaQueryWrapper<Machine>().eq(Machine::getBenchmarkTag, parent.getBenchmarkTag()).orderByAsc(Machine::getId)
        );
        Map<String, Long> mCodeToId = machines.stream().collect(Collectors.toMap(Machine::getCode, Machine::getId, (a, b) -> a));

        Map<String, Object> metrics = (Map<String, Object>) repaired.get("metrics");
        SchedulePlan newPlan = new SchedulePlan();
        newPlan.setPlanCode("MAN-" + LocalDateTime.now().format(CODE_FMT) + "-" + (100 + new Random().nextInt(900)));
        newPlan.setPlanName(planName != null && !planName.isBlank() ? planName : parent.getPlanName() + " (人工微调)");
        newPlan.setPlanType("MANUAL_EDIT");
        newPlan.setAlgorithm(parent.getAlgorithm() + "+MANUAL");
        newPlan.setBenchmarkTag(parent.getBenchmarkTag());
        newPlan.setParentPlanId(parent.getId());
        newPlan.setMakespan(toDouble(metrics.get("makespan")));
        newPlan.setTotalTardiness(toDouble(metrics.get("total_tardiness")));
        newPlan.setMachineUtilization(toDouble(metrics.get("machine_utilization")));
        newPlan.setLoadStdDev(toDouble(metrics.get("load_std_dev")));
        newPlan.setDisruptionRate(toDouble(metrics.get("disruption_rate")));
        newPlan.setWeightedObjective(toDouble(metrics.get("weighted_objective")));
        newPlan.setSolveTimeMs(0.0);
        newPlan.setParamsJson(writeJson(Map.of("parentPlanId", parentPlanId, "shiftedCount", repaired.get("shiftedCount"))));
        newPlan.setConvergenceJson("[]");
        newPlan.setStatus("ACTIVE");
        newPlan.setCreatedBy(UserContext.currentUsername());
        newPlan.setCreatedAt(LocalDateTime.now());
        planMapper.insert(newPlan);

        List<Map<String, Object>> tasks = (List<Map<String, Object>>) repaired.get("repairedTasks");
        for (Map<String, Object> t : tasks) {
            ScheduleTask st = new ScheduleTask();
            st.setPlanId(newPlan.getId());
            st.setOrderId(t.get("orderId") != null ? ((Number) t.get("orderId")).longValue() : null);
            st.setOrderNo(String.valueOf(t.get("orderNo")));
            st.setJobCode(String.valueOf(t.get("jobCode")));
            st.setOpIndex(((Number) t.get("opIndex")).intValue());
            st.setOpName(String.valueOf(t.getOrDefault("opName", "")));
            String mc = String.valueOf(t.get("machineCode"));
            st.setMachineCode(mc);
            st.setMachineId(mCodeToId.get(mc));
            st.setStartTime(toDouble(t.get("startTime")));
            st.setEndTime(toDouble(t.get("endTime")));
            st.setProcTime(toDouble(t.get("procTime")));
            st.setPriorityWeight(toDouble(t.getOrDefault("priorityWeight", 1.0)));
            st.setDueDate(toDouble(t.getOrDefault("dueDate", 0.0)));
            st.setLocked(Boolean.TRUE.equals(t.get("locked")));
            st.setChangedFlag(Boolean.TRUE.equals(t.get("changedFlag")));
            st.setPrevMachineCode(t.get("prevMachineCode") != null ? String.valueOf(t.get("prevMachineCode")) : null);
            st.setPrevStartTime(t.get("prevStartTime") != null ? toDouble(t.get("prevStartTime")) : null);
            st.setCandidateMachinesJson(writeJson(t.getOrDefault("candidates", List.of())));
            taskMapper.insert(st);
        }

        auditService.record("MANUAL_EDIT_PLAN", newPlan.getPlanCode(),
                "基于方案#" + parentPlanId + "微调保存，顺延修复工序数=" + repaired.get("shiftedCount"));

        return getPlanDetail(newPlan.getId());
    }

    /**
     * Event-driven Low-Disturbance Rolling Rescheduling (and optional Global comparison).
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> runDisturbanceReschedule(Map<String, Object> req) {
        Long sourcePlanId = ((Number) req.get("sourcePlanId")).longValue();
        SchedulePlan sourcePlan = requirePlan(sourcePlanId);
        String tag = sourcePlan.getBenchmarkTag();
        String eventType = String.valueOf(req.get("eventType")).toUpperCase();
        double triggerTime = toDouble(req.get("triggerTime"));
        boolean compareGlobal = !Boolean.FALSE.equals(req.get("compareGlobal"));

        List<Machine> machines = machineMapper.selectList(
                new LambdaQueryWrapper<Machine>().eq(Machine::getBenchmarkTag, tag).orderByAsc(Machine::getId)
        );
        List<ScheduleTask> baseTasks = taskMapper.selectList(
                new LambdaQueryWrapper<ScheduleTask>().eq(ScheduleTask::getPlanId, sourcePlanId)
        );

        // Reconstruct orders involved in the baseline plan
        Set<String> orderNos = baseTasks.stream().map(ScheduleTask::getOrderNo).collect(Collectors.toCollection(LinkedHashSet::new));
        List<ProductionOrder> orders = orderMapper.selectList(
                new LambdaQueryWrapper<ProductionOrder>().in(ProductionOrder::getOrderNo, orderNos)
        );
        List<Map<String, Object>> pyOrders = buildPythonOrders(orders);
        // If baseline contained any previously inserted rush order not in production_order table, rebuild from tasks
        Set<String> coveredNos = orders.stream().map(ProductionOrder::getOrderNo).collect(Collectors.toSet());
        for (String oNo : orderNos) {
            if (!coveredNos.contains(oNo)) {
                pyOrders.add(rebuildOrderFromTasks(oNo, baseTasks));
            }
        }

        Map<String, Object> disturbance = new LinkedHashMap<>();
        disturbance.put("event_type", eventType);
        disturbance.put("trigger_time", triggerTime);

        String targetMachine = null;
        String targetOrderNo = null;
        Integer targetOpIndex = null;
        String desc;

        if ("MACHINE_FAULT".equals(eventType)) {
            targetMachine = String.valueOf(req.get("faultMachineCode"));
            double faultDur = toDouble(req.get("faultDuration"));
            disturbance.put("fault_machine_code", targetMachine);
            disturbance.put("fault_duration", faultDur);
            desc = String.format("设备 %s 在 t=%.1f 突发故障停机 %.1f 个仿真单位", targetMachine, triggerTime, faultDur);
        } else if ("URGENT_ORDER".equals(eventType)) {
            Map<String, Object> urgentObj = (Map<String, Object>) req.get("urgentOrder");
            if (urgentObj == null) {
                // Build default rush order using first available job template or machines
                urgentObj = buildDefaultUrgentOrder(tag, triggerTime, machines);
            }
            Map<String, Object> pyUrgent = convertUrgentOrderToPython(urgentObj, triggerTime, machines);
            targetOrderNo = String.valueOf(pyUrgent.get("order_no"));
            disturbance.put("urgent_order", pyUrgent);
            desc = String.format("t=%.1f 注入加急插单 %s (交期=%.1f)", triggerTime, targetOrderNo, toDouble(pyUrgent.get("due_date")));
        } else if ("OP_OVERTIME".equals(eventType)) {
            targetOrderNo = String.valueOf(req.get("targetOrderNo"));
            targetOpIndex = ((Number) req.get("targetOpIndex")).intValue();
            double extra = toDouble(req.get("extraProcTime"));
            disturbance.put("target_order_no", targetOrderNo);
            disturbance.put("target_op_index", targetOpIndex);
            disturbance.put("extra_proc_time", extra);
            desc = String.format("t=%.1f 工序 %s-O%d 加工超时 +%.1f", triggerTime, targetOrderNo, targetOpIndex, extra);
        } else {
            throw new BusinessException("不支持的扰动事件类型: " + eventType);
        }

        Map<String, Object> pyReq = new LinkedHashMap<>();
        pyReq.put("machines", machines.stream().map(Machine::getCode).toList());
        pyReq.put("orders", pyOrders);
        pyReq.put("baseline_tasks", dbTasksToPython(baseTasks));
        pyReq.put("unavailable_windows", buildPythonUnavailableWindows(machines));
        pyReq.put("disturbance", disturbance);
        pyReq.put("compare_global", compareGlobal);
        if (req.get("weights") != null) {
            pyReq.put("weights", convertWeightsToSnake((Map<String, Object>) req.get("weights")));
        }
        if (req.get("gaParams") != null) {
            pyReq.put("ga_params", convertGaParamsToSnake((Map<String, Object>) req.get("gaParams")));
        }
        if (req.get("rollingHorizon") != null) {
            pyReq.put("rolling_horizon", toDouble(req.get("rollingHorizon")));
        }

        Map<String, Object> pyResp = algorithmClient.runReschedule(pyReq);
        Map<String, Object> localRes = (Map<String, Object>) pyResp.get("local_result");
        Map<String, Object> globalRes = (Map<String, Object>) pyResp.get("global_result");

        SchedulePlan localPlan = persistPlanFromAlgoResult(
                sourcePlan.getPlanName() + " [低扰动重排-" + eventType + "]",
                "RESCHEDULE",
                "DYNAMIC_LOCAL",
                tag,
                sourcePlanId,
                req,
                localRes,
                machines
        );

        SchedulePlan globalPlan = null;
        if (globalRes != null) {
            globalPlan = persistPlanFromAlgoResult(
                    sourcePlan.getPlanName() + " [全局重排对比-" + eventType + "]",
                    "RESCHEDULE",
                    "DYNAMIC_GLOBAL",
                    tag,
                    sourcePlanId,
                    req,
                    globalRes,
                    machines
            );
        }

        DisturbanceEvent ev = new DisturbanceEvent();
        ev.setEventCode("DIST-" + LocalDateTime.now().format(CODE_FMT) + "-" + (100 + new Random().nextInt(900)));
        ev.setSourcePlanId(sourcePlanId);
        ev.setNewPlanId(localPlan.getId());
        ev.setGlobalPlanId(globalPlan != null ? globalPlan.getId() : null);
        ev.setEventType(eventType);
        ev.setTriggerTime(triggerTime);
        ev.setTargetMachineCode(targetMachine);
        ev.setTargetOrderNo(targetOrderNo);
        ev.setTargetOpIndex(targetOpIndex);
        ev.setPayloadJson(writeJson(req));
        ev.setDescription(desc);
        ev.setLocalMetricsJson(writeJson(localRes.get("metrics")));
        ev.setGlobalMetricsJson(globalRes != null ? writeJson(globalRes.get("metrics")) : null);
        ev.setCreatedBy(UserContext.currentUsername());
        ev.setCreatedAt(LocalDateTime.now());
        disturbanceMapper.insert(ev);

        auditService.record("DYNAMIC_RESCHEDULE", ev.getEventCode(),
                desc + " | 局部扰动率=" + localPlan.getDisruptionRate() + "%"
                        + (globalPlan != null ? ", 全局扰动率=" + globalPlan.getDisruptionRate() + "%" : ""));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("event", ev);
        result.put("sourcePlan", getPlanDetail(sourcePlanId));
        result.put("baselineMetrics", pyResp.get("baseline_metrics"));
        result.put("updatedUnavailableWindows", pyResp.get("updated_unavailable_windows"));
        result.put("localPlan", getPlanDetail(localPlan.getId()));
        result.put("localChangedTasks", localRes.get("changed_tasks"));
        result.put("localLockedCount", localRes.get("locked_count"));
        result.put("localValidation", localRes.get("validation"));
        if (globalPlan != null && globalRes != null) {
            result.put("globalPlan", getPlanDetail(globalPlan.getId()));
            result.put("globalChangedTasks", globalRes.get("changed_tasks"));
            result.put("globalLockedCount", globalRes.get("locked_count"));
            result.put("globalValidation", globalRes.get("validation"));
        }
        return result;
    }

    /**
     * Load full schedule plan detail with tasks, parsed convergence, machine loads, and unavailable windows.
     */
    public Map<String, Object> getPlanDetail(Long planId) {
        SchedulePlan plan = requirePlan(planId);
        List<ScheduleTask> tasks = taskMapper.selectList(
                new LambdaQueryWrapper<ScheduleTask>().eq(ScheduleTask::getPlanId, planId)
                        .orderByAsc(ScheduleTask::getStartTime, ScheduleTask::getMachineCode)
        );
        List<Machine> machines = machineMapper.selectList(
                new LambdaQueryWrapper<Machine>().eq(Machine::getBenchmarkTag, plan.getBenchmarkTag()).orderByAsc(Machine::getId)
        );
        List<Map<String, Object>> windows = buildFrontendUnavailableWindows(machines);

        // Compute per-machine load & utilization
        Map<String, Double> machineLoads = new LinkedHashMap<>();
        for (Machine m : machines) {
            machineLoads.put(m.getCode(), 0.0);
        }
        for (ScheduleTask t : tasks) {
            machineLoads.merge(t.getMachineCode(), t.getProcTime(), Double::sum);
        }
        double cmax = plan.getMakespan() != null && plan.getMakespan() > 0 ? plan.getMakespan() : 1.0;
        Map<String, Double> machineUtils = new LinkedHashMap<>();
        machineLoads.forEach((k, v) -> {
            machineLoads.put(k, Math.round(v * 100.0) / 100.0);
            machineUtils.put(k, Math.round((v / cmax) * 10000.0) / 100.0);
        });

        List<Map<String, Object>> taskDtos = tasks.stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", t.getId());
            m.put("orderId", t.getOrderId());
            m.put("orderNo", t.getOrderNo());
            m.put("jobCode", t.getJobCode());
            m.put("opIndex", t.getOpIndex());
            m.put("opName", t.getOpName());
            m.put("machineId", t.getMachineId());
            m.put("machineCode", t.getMachineCode());
            m.put("startTime", t.getStartTime());
            m.put("endTime", t.getEndTime());
            m.put("procTime", t.getProcTime());
            m.put("priorityWeight", t.getPriorityWeight());
            m.put("dueDate", t.getDueDate());
            m.put("locked", Boolean.TRUE.equals(t.getLocked()));
            m.put("changedFlag", Boolean.TRUE.equals(t.getChangedFlag()));
            m.put("prevMachineCode", t.getPrevMachineCode());
            m.put("prevStartTime", t.getPrevStartTime());
            m.put("candidates", readJsonList(t.getCandidateMachinesJson()));
            return m;
        }).toList();

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("plan", plan);
        detail.put("machines", machines.stream().map(Machine::getCode).toList());
        detail.put("tasks", taskDtos);
        detail.put("convergence", readJsonList(plan.getConvergenceJson()));
        detail.put("params", readJsonMap(plan.getParamsJson()));
        detail.put("machineLoads", machineLoads);
        detail.put("machineUtilizations", machineUtils);
        detail.put("unavailableWindows", windows);
        return detail;
    }

    @SuppressWarnings("unchecked")
    private SchedulePlan persistPlanFromAlgoResult(
            String planName,
            String planType,
            String algorithm,
            String benchmarkTag,
            Long parentPlanId,
            Map<String, Object> paramsObj,
            Map<String, Object> algoResp,
            List<Machine> machines) {
        Map<String, Object> metrics = (Map<String, Object>) algoResp.get("metrics");
        List<Map<String, Object>> tasks = (List<Map<String, Object>>) algoResp.get("tasks");
        Object convergence = algoResp.getOrDefault("convergence", List.of());

        String prefix = "STATIC".equals(planType) ? "PLN" : "RES";
        SchedulePlan plan = new SchedulePlan();
        plan.setPlanCode(prefix + "-" + LocalDateTime.now().format(CODE_FMT) + "-" + (100 + new Random().nextInt(900)));
        plan.setPlanName(planName);
        plan.setPlanType(planType);
        plan.setAlgorithm(algorithm);
        plan.setBenchmarkTag(benchmarkTag);
        plan.setParentPlanId(parentPlanId);
        plan.setMakespan(toDouble(metrics.get("makespan")));
        plan.setTotalTardiness(toDouble(metrics.get("total_tardiness")));
        plan.setMachineUtilization(toDouble(metrics.get("machine_utilization")));
        plan.setLoadStdDev(toDouble(metrics.get("load_std_dev")));
        plan.setDisruptionRate(toDouble(metrics.getOrDefault("disruption_rate", 0.0)));
        plan.setWeightedObjective(toDouble(metrics.get("weighted_objective")));
        plan.setSolveTimeMs(toDouble(algoResp.getOrDefault("solve_time_ms", 0.0)));
        plan.setParamsJson(writeJson(paramsObj));
        plan.setConvergenceJson(writeJson(convergence));
        plan.setStatus("ACTIVE");
        plan.setCreatedBy(UserContext.currentUsername());
        plan.setCreatedAt(LocalDateTime.now());
        planMapper.insert(plan);

        Map<String, Long> mCodeToId = machines.stream().collect(Collectors.toMap(Machine::getCode, Machine::getId, (a, b) -> a));

        for (Map<String, Object> t : tasks) {
            ScheduleTask st = new ScheduleTask();
            st.setPlanId(plan.getId());
            st.setOrderId(t.get("order_id") != null ? ((Number) t.get("order_id")).longValue() : null);
            st.setOrderNo(String.valueOf(t.get("order_no")));
            st.setJobCode(String.valueOf(t.get("job_code")));
            st.setOpIndex(((Number) t.get("op_index")).intValue());
            st.setOpName(String.valueOf(t.getOrDefault("op_name", "")));
            String mc = String.valueOf(t.get("machine_code"));
            st.setMachineCode(mc);
            st.setMachineId(mCodeToId.get(mc));
            st.setStartTime(toDouble(t.get("start_time")));
            st.setEndTime(toDouble(t.get("end_time")));
            st.setProcTime(toDouble(t.get("proc_time")));
            st.setPriorityWeight(toDouble(t.getOrDefault("priority_weight", 1.0)));
            st.setDueDate(toDouble(t.getOrDefault("due_date", 0.0)));
            st.setLocked(Boolean.TRUE.equals(t.get("locked")));
            st.setChangedFlag(Boolean.TRUE.equals(t.get("changed_flag")));
            st.setPrevMachineCode(t.get("prev_machine_code") != null ? String.valueOf(t.get("prev_machine_code")) : null);
            st.setPrevStartTime(t.get("prev_start_time") != null ? toDouble(t.get("prev_start_time")) : null);

            List<Map<String, Object>> pyCands = (List<Map<String, Object>>) t.getOrDefault("candidates", List.of());
            List<Map<String, Object>> camelCands = pyCands.stream().map(c -> {
                Map<String, Object> cm = new LinkedHashMap<>();
                cm.put("machineCode", c.get("machine_code"));
                cm.put("procTime", toDouble(c.get("proc_time")));
                return cm;
            }).toList();
            st.setCandidateMachinesJson(writeJson(camelCands));
            taskMapper.insert(st);
        }

        return plan;
    }

    private List<Map<String, Object>> buildPythonOrders(List<ProductionOrder> orders) {
        List<Long> jobIds = orders.stream().map(ProductionOrder::getJobTemplateId).distinct().toList();
        Map<Long, JobTemplate> jobMap = jobIds.isEmpty() ? Map.of() :
                jobTemplateMapper.selectBatchIds(jobIds).stream().collect(Collectors.toMap(JobTemplate::getId, j -> j));
        Map<Long, List<ProcessOperation>> opsByJob = new HashMap<>();
        if (!jobIds.isEmpty()) {
            List<ProcessOperation> allOps = opMapper.selectList(
                    new LambdaQueryWrapper<ProcessOperation>().in(ProcessOperation::getJobTemplateId, jobIds)
                            .orderByAsc(ProcessOperation::getOpIndex)
            );
            for (ProcessOperation po : allOps) {
                opsByJob.computeIfAbsent(po.getJobTemplateId(), k -> new ArrayList<>()).add(po);
            }
        }

        List<Map<String, Object>> pyOrders = new ArrayList<>();
        for (ProductionOrder o : orders) {
            JobTemplate jt = jobMap.get(o.getJobTemplateId());
            List<ProcessOperation> ops = opsByJob.getOrDefault(o.getJobTemplateId(), List.of());
            if (jt == null || ops.isEmpty()) continue;

            List<Map<String, Object>> pyOps = new ArrayList<>();
            for (ProcessOperation po : ops) {
                List<Map<String, Object>> cands = readJsonList(po.getCandidateMachinesJson());
                List<Map<String, Object>> pyCands = cands.stream().map(c -> {
                    Map<String, Object> cm = new LinkedHashMap<>();
                    cm.put("machine_code", c.getOrDefault("machineCode", c.get("machine_code")));
                    cm.put("proc_time", toDouble(c.getOrDefault("procTime", c.get("proc_time"))));
                    return cm;
                }).toList();
                Map<String, Object> opMap = new LinkedHashMap<>();
                opMap.put("op_index", po.getOpIndex());
                opMap.put("op_code", po.getOpCode());
                opMap.put("op_name", po.getOpName());
                opMap.put("candidates", pyCands);
                pyOps.add(opMap);
            }

            Map<String, Object> om = new LinkedHashMap<>();
            om.put("order_id", o.getId());
            om.put("order_no", o.getOrderNo());
            om.put("job_code", jt.getCode());
            om.put("release_time", o.getReleaseTime() != null ? o.getReleaseTime() : 0.0);
            om.put("due_date", o.getDueDate() != null ? o.getDueDate() : 100.0);
            om.put("priority", o.getPriority() != null ? o.getPriority() : "NORMAL");
            om.put("priority_weight", o.getPriorityWeight() != null ? o.getPriorityWeight() : 1.0);
            om.put("operations", pyOps);
            pyOrders.add(om);
        }
        return pyOrders;
    }

    private Map<String, Object> rebuildOrderFromTasks(String orderNo, List<ScheduleTask> allTasks) {
        List<ScheduleTask> oTasks = allTasks.stream()
                .filter(t -> orderNo.equals(t.getOrderNo()))
                .sorted(Comparator.comparingInt(ScheduleTask::getOpIndex))
                .toList();
        ScheduleTask first = oTasks.get(0);
        List<Map<String, Object>> pyOps = oTasks.stream().map(t -> {
            List<Map<String, Object>> cands = readJsonList(t.getCandidateMachinesJson());
            List<Map<String, Object>> pyCands = cands.isEmpty()
                    ? List.of(Map.of("machine_code", t.getMachineCode(), "proc_time", t.getProcTime()))
                    : cands.stream().map(c -> {
                        Map<String, Object> cm = new LinkedHashMap<>();
                        cm.put("machine_code", c.getOrDefault("machineCode", c.get("machine_code")));
                        cm.put("proc_time", toDouble(c.getOrDefault("procTime", c.get("proc_time"))));
                        return cm;
                    }).toList();
            Map<String, Object> om = new LinkedHashMap<>();
            om.put("op_index", t.getOpIndex());
            om.put("op_code", t.getJobCode() + "-O" + t.getOpIndex());
            om.put("op_name", t.getOpName());
            om.put("candidates", pyCands);
            return om;
        }).toList();
        Map<String, Object> order = new LinkedHashMap<>();
        order.put("order_no", orderNo);
        order.put("job_code", first.getJobCode());
        order.put("release_time", 0.0);
        order.put("due_date", first.getDueDate() != null && first.getDueDate() > 0 ? first.getDueDate() : 100.0);
        order.put("priority", first.getPriorityWeight() != null && first.getPriorityWeight() > 1.5 ? "URGENT" : "NORMAL");
        order.put("priority_weight", first.getPriorityWeight() != null ? first.getPriorityWeight() : 1.0);
        order.put("operations", pyOps);
        return order;
    }

    private List<Map<String, Object>> buildPythonUnavailableWindows(List<Machine> machines) {
        if (machines.isEmpty()) return List.of();
        Map<Long, String> idToCode = machines.stream().collect(Collectors.toMap(Machine::getId, Machine::getCode));
        List<MachineUnavailableWindow> wins = windowMapper.selectList(
                new LambdaQueryWrapper<MachineUnavailableWindow>().in(MachineUnavailableWindow::getMachineId, idToCode.keySet())
        );
        return wins.stream().map(w -> {
            Map<String, Object> wm = new LinkedHashMap<>();
            wm.put("machine_code", idToCode.get(w.getMachineId()));
            wm.put("start_time", w.getStartTime());
            wm.put("end_time", w.getEndTime());
            wm.put("window_type", w.getWindowType());
            wm.put("reason", w.getReason() != null ? w.getReason() : "");
            return wm;
        }).toList();
    }

    private List<Map<String, Object>> buildFrontendUnavailableWindows(List<Machine> machines) {
        if (machines.isEmpty()) return List.of();
        Map<Long, String> idToCode = machines.stream().collect(Collectors.toMap(Machine::getId, Machine::getCode));
        List<MachineUnavailableWindow> wins = windowMapper.selectList(
                new LambdaQueryWrapper<MachineUnavailableWindow>().in(MachineUnavailableWindow::getMachineId, idToCode.keySet())
        );
        return wins.stream().map(w -> {
            Map<String, Object> wm = new LinkedHashMap<>();
            wm.put("id", w.getId());
            wm.put("machineId", w.getMachineId());
            wm.put("machineCode", idToCode.get(w.getMachineId()));
            wm.put("startTime", w.getStartTime());
            wm.put("endTime", w.getEndTime());
            wm.put("windowType", w.getWindowType());
            wm.put("reason", w.getReason());
            return wm;
        }).toList();
    }

    private List<Map<String, Object>> dbTasksToPython(List<ScheduleTask> tasks) {
        return tasks.stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("order_id", t.getOrderId());
            m.put("order_no", t.getOrderNo());
            m.put("job_code", t.getJobCode());
            m.put("op_index", t.getOpIndex());
            m.put("op_name", t.getOpName());
            m.put("machine_code", t.getMachineCode());
            m.put("start_time", t.getStartTime());
            m.put("end_time", t.getEndTime());
            m.put("proc_time", t.getProcTime());
            m.put("priority_weight", t.getPriorityWeight() != null ? t.getPriorityWeight() : 1.0);
            m.put("due_date", t.getDueDate() != null ? t.getDueDate() : 0.0);
            m.put("locked", Boolean.TRUE.equals(t.getLocked()));
            m.put("changed_flag", Boolean.TRUE.equals(t.getChangedFlag()));
            m.put("prev_machine_code", t.getPrevMachineCode());
            m.put("prev_start_time", t.getPrevStartTime());
            List<Map<String, Object>> cands = readJsonList(t.getCandidateMachinesJson());
            m.put("candidates", cands.stream().map(c -> Map.of(
                    "machine_code", c.getOrDefault("machineCode", c.get("machine_code")),
                    "proc_time", toDouble(c.getOrDefault("procTime", c.get("proc_time")))
            )).toList());
            return m;
        }).toList();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> normalizeTasksForPython(List<Map<String, Object>> tasks) {
        return tasks.stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("order_id", t.getOrDefault("orderId", t.get("order_id")));
            m.put("order_no", t.getOrDefault("orderNo", t.get("order_no")));
            m.put("job_code", t.getOrDefault("jobCode", t.get("job_code")));
            m.put("op_index", ((Number) t.getOrDefault("opIndex", t.get("op_index"))).intValue());
            m.put("op_name", t.getOrDefault("opName", t.getOrDefault("op_name", "")));
            m.put("machine_code", t.getOrDefault("machineCode", t.get("machine_code")));
            m.put("start_time", toDouble(t.getOrDefault("startTime", t.get("start_time"))));
            m.put("end_time", toDouble(t.getOrDefault("endTime", t.get("end_time"))));
            m.put("proc_time", toDouble(t.getOrDefault("procTime", t.get("proc_time"))));
            m.put("priority_weight", toDouble(t.getOrDefault("priorityWeight", t.getOrDefault("priority_weight", 1.0))));
            m.put("due_date", toDouble(t.getOrDefault("dueDate", t.getOrDefault("due_date", 0.0))));
            m.put("locked", Boolean.TRUE.equals(t.get("locked")));
            m.put("changed_flag", Boolean.TRUE.equals(t.getOrDefault("changedFlag", t.get("changed_flag"))));
            List<Map<String, Object>> cands = (List<Map<String, Object>>) t.getOrDefault("candidates", List.of());
            m.put("candidates", cands.stream().map(c -> Map.of(
                    "machine_code", c.getOrDefault("machineCode", c.get("machine_code")),
                    "proc_time", toDouble(c.getOrDefault("procTime", c.get("proc_time")))
            )).toList());
            return m;
        }).toList();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> pythonTasksToFrontend(List<Map<String, Object>> tasks) {
        return tasks.stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("orderId", t.get("order_id"));
            m.put("orderNo", t.get("order_no"));
            m.put("jobCode", t.get("job_code"));
            m.put("opIndex", t.get("op_index"));
            m.put("opName", t.get("op_name"));
            m.put("machineCode", t.get("machine_code"));
            m.put("startTime", t.get("start_time"));
            m.put("endTime", t.get("end_time"));
            m.put("procTime", t.get("proc_time"));
            m.put("priorityWeight", t.get("priority_weight"));
            m.put("dueDate", t.get("due_date"));
            m.put("locked", t.get("locked"));
            m.put("changedFlag", t.get("changed_flag"));
            m.put("prevMachineCode", t.get("prev_machine_code"));
            m.put("prevStartTime", t.get("prev_start_time"));
            List<Map<String, Object>> cands = (List<Map<String, Object>>) t.getOrDefault("candidates", List.of());
            m.put("candidates", cands.stream().map(c -> Map.of(
                    "machineCode", c.get("machine_code"),
                    "procTime", c.get("proc_time")
            )).toList());
            return m;
        }).toList();
    }

    private Map<String, Object> convertWeightsToSnake(Map<String, Object> w) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("w1_makespan", toDouble(w.getOrDefault("w1Makespan", w.getOrDefault("w1_makespan", 0.5))));
        out.put("w2_tardiness", toDouble(w.getOrDefault("w2Tardiness", w.getOrDefault("w2_tardiness", 0.3))));
        out.put("w3_load_balance", toDouble(w.getOrDefault("w3LoadBalance", w.getOrDefault("w3_load_balance", 0.2))));
        out.put("w4_stability", toDouble(w.getOrDefault("w4Stability", w.getOrDefault("w4_stability", 0.35))));
        return out;
    }

    private Map<String, Object> convertGaParamsToSnake(Map<String, Object> g) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (g.containsKey("popSize") || g.containsKey("pop_size"))
            out.put("pop_size", ((Number) g.getOrDefault("popSize", g.get("pop_size"))).intValue());
        if (g.containsKey("generations"))
            out.put("generations", ((Number) g.get("generations")).intValue());
        if (g.containsKey("pc")) out.put("pc", toDouble(g.get("pc")));
        if (g.containsKey("pm")) out.put("pm", toDouble(g.get("pm")));
        if (g.containsKey("pcMin") || g.containsKey("pc_min"))
            out.put("pc_min", toDouble(g.getOrDefault("pcMin", g.get("pc_min"))));
        if (g.containsKey("pcMax") || g.containsKey("pc_max"))
            out.put("pc_max", toDouble(g.getOrDefault("pcMax", g.get("pc_max"))));
        if (g.containsKey("pmMin") || g.containsKey("pm_min"))
            out.put("pm_min", toDouble(g.getOrDefault("pmMin", g.get("pm_min"))));
        if (g.containsKey("pmMax") || g.containsKey("pm_max"))
            out.put("pm_max", toDouble(g.getOrDefault("pmMax", g.get("pm_max"))));
        if (g.containsKey("eliteSize") || g.containsKey("elite_size"))
            out.put("elite_size", ((Number) g.getOrDefault("eliteSize", g.get("elite_size"))).intValue());
        if (g.containsKey("seed") && g.get("seed") != null)
            out.put("seed", ((Number) g.get("seed")).intValue());
        return out;
    }

    private Map<String, Object> buildDefaultUrgentOrder(String tag, double triggerTime, List<Machine> machines) {
        String m1 = machines.get(0).getCode();
        String m2 = machines.get(Math.min(1, machines.size() - 1)).getCode();
        String m3 = machines.get(machines.size() - 1).getCode();
        Map<String, Object> u = new LinkedHashMap<>();
        u.put("orderNo", "RUSH-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("HHmmss")));
        u.put("jobCode", "PART-URGENT");
        u.put("releaseTime", triggerTime);
        u.put("dueDate", triggerTime + 24.0);
        u.put("priority", "URGENT");
        u.put("priorityWeight", 3.0);
        u.put("operations", List.of(
                Map.of("opIndex", 1, "opCode", "R-O1", "opName", "加急粗加工",
                        "candidates", List.of(Map.of("machineCode", m1, "procTime", 5.0), Map.of("machineCode", m2, "procTime", 6.0))),
                Map.of("opIndex", 2, "opCode", "R-O2", "opName", "加急精加工",
                        "candidates", List.of(Map.of("machineCode", m3, "procTime", 5.0), Map.of("machineCode", m2, "procTime", 7.0)))
        ));
        return u;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> convertUrgentOrderToPython(Map<String, Object> u, double triggerTime, List<Machine> machines) {
        // Support referencing an existing jobTemplateId for convenient UI rush-order creation
        List<Map<String, Object>> pyOps;
        if (u.get("jobTemplateId") != null) {
            Long jtId = ((Number) u.get("jobTemplateId")).longValue();
            List<ProcessOperation> ops = opMapper.selectList(
                    new LambdaQueryWrapper<ProcessOperation>().eq(ProcessOperation::getJobTemplateId, jtId).orderByAsc(ProcessOperation::getOpIndex)
            );
            if (ops.isEmpty()) throw new BusinessException("所选急单工件模板没有工序");
            pyOps = ops.stream().map(po -> {
                List<Map<String, Object>> cands = readJsonList(po.getCandidateMachinesJson());
                Map<String, Object> om = new LinkedHashMap<>();
                om.put("op_index", po.getOpIndex());
                om.put("op_code", po.getOpCode());
                om.put("op_name", po.getOpName());
                om.put("candidates", cands.stream().map(c -> Map.of(
                        "machine_code", c.getOrDefault("machineCode", c.get("machine_code")),
                        "proc_time", toDouble(c.getOrDefault("procTime", c.get("proc_time")))
                )).toList());
                return om;
            }).toList();
            JobTemplate jt = jobTemplateMapper.selectById(jtId);
            u.putIfAbsent("jobCode", jt != null ? jt.getCode() : "PART-URGENT");
        } else {
            List<Map<String, Object>> rawOps = (List<Map<String, Object>>) u.get("operations");
            if (rawOps == null || rawOps.isEmpty()) {
                return convertUrgentOrderToPython(buildDefaultUrgentOrder("DEFAULT", triggerTime, machines), triggerTime, machines);
            }
            pyOps = rawOps.stream().map(op -> {
                List<Map<String, Object>> cands = (List<Map<String, Object>>) op.get("candidates");
                Map<String, Object> om = new LinkedHashMap<>();
                om.put("op_index", ((Number) op.getOrDefault("opIndex", op.get("op_index"))).intValue());
                om.put("op_code", String.valueOf(op.getOrDefault("opCode", op.getOrDefault("op_code", "R-O"))));
                om.put("op_name", String.valueOf(op.getOrDefault("opName", op.getOrDefault("op_name", "加急工序"))));
                om.put("candidates", cands.stream().map(c -> Map.of(
                        "machine_code", c.getOrDefault("machineCode", c.get("machine_code")),
                        "proc_time", toDouble(c.getOrDefault("procTime", c.get("proc_time")))
                )).toList());
                return om;
            }).toList();
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("order_no", String.valueOf(u.getOrDefault("orderNo", "RUSH-" + System.currentTimeMillis() % 10000)));
        out.put("job_code", String.valueOf(u.getOrDefault("jobCode", "PART-URGENT")));
        out.put("release_time", Math.max(triggerTime, toDouble(u.getOrDefault("releaseTime", triggerTime))));
        out.put("due_date", toDouble(u.getOrDefault("dueDate", triggerTime + 25.0)));
        out.put("priority", "URGENT");
        out.put("priority_weight", toDouble(u.getOrDefault("priorityWeight", 3.0)));
        out.put("operations", pyOps);
        return out;
    }

    public SchedulePlan requirePlan(Long id) {
        SchedulePlan plan = planMapper.selectById(id);
        if (plan == null) throw new BusinessException(404, "排产方案不存在: " + id);
        return plan;
    }

    private double toDouble(Object v) {
        if (v == null) return 0.0;
        if (v instanceof Number n) return n.doubleValue();
        return Double.parseDouble(String.valueOf(v));
    }

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{}";
        }
    }

    private List<Map<String, Object>> readJsonList(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private Map<String, Object> readJsonMap(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }
}
