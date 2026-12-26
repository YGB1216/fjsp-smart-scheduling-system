package com.fjsp.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fjsp.common.ApiResponse;
import com.fjsp.entity.DisturbanceEvent;
import com.fjsp.mapper.DisturbanceEventMapper;
import com.fjsp.security.RequireRole;
import com.fjsp.service.SchedulingService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/disturbances")
public class DisturbanceController {
    private final DisturbanceEventMapper disturbanceMapper;
    private final SchedulingService schedulingService;

    public DisturbanceController(
            DisturbanceEventMapper disturbanceMapper,
            SchedulingService schedulingService) {
        this.disturbanceMapper = disturbanceMapper;
        this.schedulingService = schedulingService;
    }

    @GetMapping
    public ApiResponse<List<DisturbanceEvent>> listEvents() {
        return ApiResponse.ok(
                disturbanceMapper.selectList(new LambdaQueryWrapper<DisturbanceEvent>().orderByDesc(DisturbanceEvent::getCreatedAt))
        );
    }

    @PostMapping("/reschedule")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Map<String, Object>> reschedule(@RequestBody Map<String, Object> req) {
        return ApiResponse.ok("低扰动滚动重调度执行完成", schedulingService.runDisturbanceReschedule(req));
    }
}
