package com.fjsp.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fjsp.common.ApiResponse;
import com.fjsp.entity.SchedulePlan;
import com.fjsp.entity.ScheduleTask;
import com.fjsp.mapper.SchedulePlanMapper;
import com.fjsp.mapper.ScheduleTaskMapper;
import com.fjsp.security.RequireRole;
import com.fjsp.service.AuditService;
import com.fjsp.service.SchedulingService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/schedules")
public class ScheduleController {
    private final SchedulePlanMapper planMapper;
    private final ScheduleTaskMapper taskMapper;
    private final SchedulingService schedulingService;
    private final AuditService auditService;

    public ScheduleController(
            SchedulePlanMapper planMapper,
            ScheduleTaskMapper taskMapper,
            SchedulingService schedulingService,
            AuditService auditService) {
        this.planMapper = planMapper;
        this.taskMapper = taskMapper;
        this.schedulingService = schedulingService;
        this.auditService = auditService;
    }

    @GetMapping
    public ApiResponse<List<SchedulePlan>> listPlans(@RequestParam(required = false) String benchmarkTag) {
        LambdaQueryWrapper<SchedulePlan> qw = new LambdaQueryWrapper<SchedulePlan>().orderByDesc(SchedulePlan::getCreatedAt);
        if (benchmarkTag != null && !benchmarkTag.isBlank()) {
            qw.eq(SchedulePlan::getBenchmarkTag, benchmarkTag.toUpperCase());
        }
        return ApiResponse.ok(planMapper.selectList(qw));
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> getPlan(@PathVariable Long id) {
        return ApiResponse.ok(schedulingService.getPlanDetail(id));
    }

    @PostMapping("/static")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Map<String, Object>> runStatic(@RequestBody Map<String, Object> req) {
        return ApiResponse.ok("静态排产求解完成", schedulingService.runStaticSchedule(req));
    }

    @PostMapping("/compare")
    public ApiResponse<List<Map<String, Object>>> comparePlans(@RequestBody Map<String, List<Long>> body) {
        List<Long> ids = body.getOrDefault("planIds", List.of());
        List<Map<String, Object>> results = ids.stream().map(schedulingService::getPlanDetail).toList();
        return ApiResponse.ok(results);
    }

    @PostMapping("/{id}/validate")
    @SuppressWarnings("unchecked")
    public ApiResponse<Map<String, Object>> validateManual(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        List<Map<String, Object>> tasks = (List<Map<String, Object>>) body.get("tasks");
        return ApiResponse.ok(schedulingService.validateManualSchedule(id, tasks));
    }

    @PostMapping("/{id}/repair")
    @SuppressWarnings("unchecked")
    public ApiResponse<Map<String, Object>> repairManual(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        List<Map<String, Object>> tasks = (List<Map<String, Object>>) body.get("tasks");
        return ApiResponse.ok(schedulingService.repairManualSchedule(id, tasks));
    }

    @PostMapping("/{id}/save-manual")
    @RequireRole({"ADMIN", "SCHEDULER"})
    @SuppressWarnings("unchecked")
    public ApiResponse<Map<String, Object>> saveManual(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        String planName = body.get("planName") != null ? String.valueOf(body.get("planName")) : null;
        List<Map<String, Object>> tasks = (List<Map<String, Object>>) body.get("tasks");
        return ApiResponse.ok("人工调整方案已保存为新版本", schedulingService.saveManualSchedule(id, planName, tasks));
    }

    @PutMapping("/{id}/publish")
    @RequireRole({"ADMIN", "SCHEDULER", "SUPERVISOR"})
    public ApiResponse<SchedulePlan> publishPlan(@PathVariable Long id) {
        SchedulePlan plan = schedulingService.requirePlan(id);
        plan.setStatus("PUBLISHED");
        planMapper.updateById(plan);
        auditService.record("PUBLISH_PLAN", plan.getPlanCode(), "发布排产方案 " + plan.getPlanName());
        return ApiResponse.ok(plan);
    }

    @DeleteMapping("/{id}")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Void> deletePlan(@PathVariable Long id) {
        taskMapper.delete(new LambdaQueryWrapper<ScheduleTask>().eq(ScheduleTask::getPlanId, id));
        planMapper.deleteById(id);
        return ApiResponse.ok(null);
    }
}
