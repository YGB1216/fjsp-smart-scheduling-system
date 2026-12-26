package com.fjsp.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fjsp.common.ApiResponse;
import com.fjsp.entity.*;
import com.fjsp.mapper.*;
import com.fjsp.service.SchedulingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {
    private final WorkshopMapper workshopMapper;
    private final MachineMapper machineMapper;
    private final JobTemplateMapper jobTemplateMapper;
    private final ProductionOrderMapper orderMapper;
    private final SchedulePlanMapper planMapper;
    private final DisturbanceEventMapper disturbanceMapper;
    private final SchedulingService schedulingService;

    public DashboardController(
            WorkshopMapper workshopMapper,
            MachineMapper machineMapper,
            JobTemplateMapper jobTemplateMapper,
            ProductionOrderMapper orderMapper,
            SchedulePlanMapper planMapper,
            DisturbanceEventMapper disturbanceMapper,
            SchedulingService schedulingService) {
        this.workshopMapper = workshopMapper;
        this.machineMapper = machineMapper;
        this.jobTemplateMapper = jobTemplateMapper;
        this.orderMapper = orderMapper;
        this.planMapper = planMapper;
        this.disturbanceMapper = disturbanceMapper;
        this.schedulingService = schedulingService;
    }

    @GetMapping("/overview")
    public ApiResponse<Map<String, Object>> overview(@RequestParam(defaultValue = "DEFAULT") String benchmarkTag) {
        String tag = benchmarkTag.toUpperCase();
        List<Machine> machines = machineMapper.selectList(
                new LambdaQueryWrapper<Machine>().eq(Machine::getBenchmarkTag, tag)
        );
        List<ProductionOrder> orders = orderMapper.selectList(
                new LambdaQueryWrapper<ProductionOrder>().eq(ProductionOrder::getBenchmarkTag, tag)
        );
        List<SchedulePlan> plans = planMapper.selectList(
                new LambdaQueryWrapper<SchedulePlan>().orderByDesc(SchedulePlan::getCreatedAt)
        );
        List<DisturbanceEvent> events = disturbanceMapper.selectList(
                new LambdaQueryWrapper<DisturbanceEvent>().orderByDesc(DisturbanceEvent::getCreatedAt).last("LIMIT 8")
        );

        long urgentCount = orders.stream().filter(o -> "URGENT".equalsIgnoreCase(o.getPriority())).count();
        long normalMachines = machines.stream().filter(m -> "NORMAL".equalsIgnoreCase(m.getStatus())).count();
        long maintMachines = machines.stream().filter(m -> "MAINTENANCE".equalsIgnoreCase(m.getStatus())).count();
        long faultMachines = machines.stream().filter(m -> "FAULT".equalsIgnoreCase(m.getStatus())).count();

        // Due-date distribution buckets
        int redOrders = 0, yellowOrders = 0, greenOrders = 0;
        for (ProductionOrder o : orders) {
            double slack = (o.getDueDate() != null ? o.getDueDate() : 50.0) - (o.getReleaseTime() != null ? o.getReleaseTime() : 0.0);
            if ("URGENT".equalsIgnoreCase(o.getPriority()) || slack <= 36) redOrders++;
            else if (slack <= 45) yellowOrders++;
            else greenOrders++;
        }

        Map<String, Object> latestPlanDetail = null;
        SchedulePlan latestPlan = plans.stream()
                .filter(p -> tag.equalsIgnoreCase(p.getBenchmarkTag()))
                .findFirst()
                .orElse(plans.isEmpty() ? null : plans.get(0));
        if (latestPlan != null) {
            latestPlanDetail = schedulingService.getPlanDetail(latestPlan.getId());
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("benchmarkTag", tag);
        data.put("workshopCount", workshopMapper.selectCount(null));
        data.put("machineCount", machines.size());
        data.put("jobTemplateCount", jobTemplateMapper.selectCount(null));
        data.put("orderCount", orders.size());
        data.put("urgentOrderCount", urgentCount);
        data.put("planCount", plans.size());
        data.put("disturbanceCount", disturbanceMapper.selectCount(null));
        data.put("machineStatusStats", Map.of("NORMAL", normalMachines, "MAINTENANCE", maintMachines, "FAULT", faultMachines));
        data.put("dueDateDistribution", Map.of("RED", redOrders, "YELLOW", yellowOrders, "GREEN", greenOrders));
        data.put("recentPlans", plans.stream().limit(8).toList());
        data.put("recentDisturbances", events);
        data.put("latestPlan", latestPlanDetail);
        return ApiResponse.ok(data);
    }
}
