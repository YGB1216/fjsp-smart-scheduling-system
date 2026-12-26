package com.fjsp.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fjsp.common.ApiResponse;
import com.fjsp.common.BusinessException;
import com.fjsp.entity.JobTemplate;
import com.fjsp.entity.ProcessOperation;
import com.fjsp.entity.ProductionOrder;
import com.fjsp.mapper.JobTemplateMapper;
import com.fjsp.mapper.ProcessOperationMapper;
import com.fjsp.mapper.ProductionOrderMapper;
import com.fjsp.security.RequireRole;
import com.fjsp.service.AuditService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private static final String[] SAMPLE_CUSTOMERS = {
            "华东精密传动仿真客户", "江南航空零部件示范厂", "宁工智造装备仿真中心",
            "长三角新能源汽车电驱仿真厂", "中航液压伺服模拟客户", "苏南工业机器人关节仿真厂",
            "钱塘精密机床功能部件示范线", "沪宁高端流体机械仿真中心", "江淮智能减速装备模拟客户",
            "太湖精密传动检测示范基地"
    };

    private final ProductionOrderMapper orderMapper;
    private final JobTemplateMapper jobTemplateMapper;
    private final ProcessOperationMapper opMapper;
    private final AuditService auditService;

    public OrderController(
            ProductionOrderMapper orderMapper,
            JobTemplateMapper jobTemplateMapper,
            ProcessOperationMapper opMapper,
            AuditService auditService) {
        this.orderMapper = orderMapper;
        this.jobTemplateMapper = jobTemplateMapper;
        this.opMapper = opMapper;
        this.auditService = auditService;
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> listOrders(@RequestParam(required = false) String benchmarkTag) {
        LambdaQueryWrapper<ProductionOrder> qw = new LambdaQueryWrapper<ProductionOrder>().orderByAsc(ProductionOrder::getId);
        if (benchmarkTag != null && !benchmarkTag.isBlank()) {
            qw.eq(ProductionOrder::getBenchmarkTag, benchmarkTag.toUpperCase());
        }
        List<ProductionOrder> orders = orderMapper.selectList(qw);
        List<Long> jIds = orders.stream().map(ProductionOrder::getJobTemplateId).distinct().toList();
        Map<Long, JobTemplate> jobMap = jIds.isEmpty() ? Map.of() :
                jobTemplateMapper.selectBatchIds(jIds).stream().collect(Collectors.toMap(JobTemplate::getId, j -> j));
        Map<Long, Long> opCountMap = new HashMap<>();
        if (!jIds.isEmpty()) {
            List<ProcessOperation> ops = opMapper.selectList(
                    new LambdaQueryWrapper<ProcessOperation>().in(ProcessOperation::getJobTemplateId, jIds)
            );
            for (ProcessOperation po : ops) {
                opCountMap.merge(po.getJobTemplateId(), 1L, Long::sum);
            }
        }

        List<Map<String, Object>> result = orders.stream().map(o -> {
            JobTemplate jt = jobMap.get(o.getJobTemplateId());
            double slack = (o.getDueDate() != null ? o.getDueDate() : 50.0) - (o.getReleaseTime() != null ? o.getReleaseTime() : 0.0);
            String warningLevel = ("URGENT".equalsIgnoreCase(o.getPriority()) || slack <= 36.0)
                    ? "RED" : (slack <= 45.0 ? "YELLOW" : "GREEN");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", o.getId());
            m.put("orderNo", o.getOrderNo());
            m.put("customerName", o.getCustomerName());
            m.put("jobTemplateId", o.getJobTemplateId());
            m.put("jobCode", jt != null ? jt.getCode() : "");
            m.put("jobName", jt != null ? jt.getName() : "");
            m.put("opCount", opCountMap.getOrDefault(o.getJobTemplateId(), 0L));
            m.put("quantity", o.getQuantity());
            m.put("releaseTime", o.getReleaseTime());
            m.put("dueDate", o.getDueDate());
            m.put("priority", o.getPriority());
            m.put("priorityWeight", o.getPriorityWeight());
            m.put("status", o.getStatus());
            m.put("benchmarkTag", o.getBenchmarkTag());
            m.put("warningLevel", warningLevel);
            m.put("createdAt", o.getCreatedAt());
            return m;
        }).toList();
        return ApiResponse.ok(result);
    }

    @PostMapping
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<ProductionOrder> createOrder(@RequestBody ProductionOrder o) {
        if (o.getOrderNo() == null || o.getOrderNo().isBlank()) {
            o.setOrderNo("ORD-" + System.currentTimeMillis() % 100000);
        }
        if (o.getBenchmarkTag() == null || o.getBenchmarkTag().isBlank()) o.setBenchmarkTag("DEFAULT");
        if (o.getPriority() == null || o.getPriority().isBlank()) o.setPriority("NORMAL");
        if (o.getPriorityWeight() == null) o.setPriorityWeight("URGENT".equalsIgnoreCase(o.getPriority()) ? 2.5 : 1.0);
        if (o.getReleaseTime() == null) o.setReleaseTime(0.0);
        if (o.getQuantity() == null) o.setQuantity(1);
        if (o.getStatus() == null || o.getStatus().isBlank()) o.setStatus("PENDING");
        o.setCreatedAt(LocalDateTime.now());
        orderMapper.insert(o);
        auditService.record("CREATE_ORDER", o.getOrderNo(), "交期=" + o.getDueDate() + ", 优先级=" + o.getPriority());
        return ApiResponse.ok(o);
    }

    @PutMapping("/{id}")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<ProductionOrder> updateOrder(@PathVariable Long id, @RequestBody ProductionOrder o) {
        o.setId(id);
        orderMapper.updateById(o);
        return ApiResponse.ok(orderMapper.selectById(id));
    }

    @DeleteMapping("/{id}")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Void> deleteOrder(@PathVariable Long id) {
        orderMapper.deleteById(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/generate")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<List<ProductionOrder>> generateSyntheticOrders(@RequestBody Map<String, Object> body) {
        int count = ((Number) body.getOrDefault("count", 5)).intValue();
        long seed = ((Number) body.getOrDefault("seed", 2026)).longValue();
        double urgentRatio = ((Number) body.getOrDefault("urgentRatio", 0.35)).doubleValue();
        String tag = String.valueOf(body.getOrDefault("benchmarkTag", "DEFAULT")).toUpperCase();

        String jobSource = "DEFAULT".equals(tag) ? "CUSTOM" : tag;
        List<JobTemplate> templates = jobTemplateMapper.selectList(
                new LambdaQueryWrapper<JobTemplate>().eq(JobTemplate::getBenchmarkSource, jobSource)
        );
        if (templates.isEmpty()) {
            templates = jobTemplateMapper.selectList(null);
        }
        if (templates.isEmpty()) {
            throw new BusinessException("没有可用的工件模板，无法生成仿真订单");
        }

        Random rng = new Random(seed);
        List<ProductionOrder> created = new ArrayList<>();
        long existingCount = orderMapper.selectCount(new LambdaQueryWrapper<ProductionOrder>().eq(ProductionOrder::getBenchmarkTag, tag));

        for (int i = 1; i <= Math.min(count, 30); i++) {
            JobTemplate jt = templates.get(rng.nextInt(templates.size()));
            boolean urgent = rng.nextDouble() < urgentRatio;
            double release = Math.round(rng.nextDouble() * 10.0);
            double due = release + (urgent ? 28.0 + rng.nextInt(12) : 40.0 + rng.nextInt(18));

            ProductionOrder o = new ProductionOrder();
            o.setOrderNo(String.format("SIM-%s-%03d-%d", tag, existingCount + i, rng.nextInt(90) + 10));
            o.setCustomerName(SAMPLE_CUSTOMERS[rng.nextInt(SAMPLE_CUSTOMERS.length)]);
            o.setJobTemplateId(jt.getId());
            o.setQuantity(1);
            o.setReleaseTime(release);
            o.setDueDate(due);
            o.setPriority(urgent ? "URGENT" : "NORMAL");
            o.setPriorityWeight(urgent ? 2.5 : 1.0);
            o.setStatus("PENDING");
            o.setBenchmarkTag(tag);
            o.setCreatedAt(LocalDateTime.now());
            orderMapper.insert(o);
            created.add(o);
        }

        auditService.record("GENERATE_ORDERS", tag, "按随机种子(" + seed + ")批量生成 " + created.size() + " 笔仿真订单");
        return ApiResponse.ok("成功生成 " + created.size() + " 笔仿真订单", created);
    }
}
