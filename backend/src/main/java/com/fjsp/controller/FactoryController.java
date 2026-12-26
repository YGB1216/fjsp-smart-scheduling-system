package com.fjsp.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fjsp.common.ApiResponse;
import com.fjsp.common.BusinessException;
import com.fjsp.entity.*;
import com.fjsp.mapper.*;
import com.fjsp.security.RequireRole;
import com.fjsp.service.AlgorithmClientService;
import com.fjsp.service.AuditService;
import com.fjsp.service.SchedulingService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
public class FactoryController {
    private final WorkshopMapper workshopMapper;
    private final MachineMapper machineMapper;
    private final MachineUnavailableWindowMapper windowMapper;
    private final JobTemplateMapper jobTemplateMapper;
    private final ProcessOperationMapper opMapper;
    private final AlgorithmClientService algorithmClient;
    private final SchedulingService schedulingService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public FactoryController(
            WorkshopMapper workshopMapper,
            MachineMapper machineMapper,
            MachineUnavailableWindowMapper windowMapper,
            JobTemplateMapper jobTemplateMapper,
            ProcessOperationMapper opMapper,
            AlgorithmClientService algorithmClient,
            SchedulingService schedulingService,
            AuditService auditService,
            ObjectMapper objectMapper) {
        this.workshopMapper = workshopMapper;
        this.machineMapper = machineMapper;
        this.windowMapper = windowMapper;
        this.jobTemplateMapper = jobTemplateMapper;
        this.opMapper = opMapper;
        this.algorithmClient = algorithmClient;
        this.schedulingService = schedulingService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    // ---------- Workshops ----------
    @GetMapping("/workshops")
    public ApiResponse<List<Workshop>> listWorkshops() {
        return ApiResponse.ok(workshopMapper.selectList(new LambdaQueryWrapper<Workshop>().orderByAsc(Workshop::getId)));
    }

    @PostMapping("/workshops")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Workshop> createWorkshop(@RequestBody Workshop w) {
        w.setCreatedAt(LocalDateTime.now());
        workshopMapper.insert(w);
        auditService.record("CREATE_WORKSHOP", w.getCode(), w.getName());
        return ApiResponse.ok(w);
    }

    @PutMapping("/workshops/{id}")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Workshop> updateWorkshop(@PathVariable Long id, @RequestBody Workshop w) {
        w.setId(id);
        workshopMapper.updateById(w);
        return ApiResponse.ok(workshopMapper.selectById(id));
    }

    @DeleteMapping("/workshops/{id}")
    @RequireRole({"ADMIN"})
    public ApiResponse<Void> deleteWorkshop(@PathVariable Long id) {
        workshopMapper.deleteById(id);
        return ApiResponse.ok(null);
    }

    // ---------- Machines & Unavailable Windows ----------
    @GetMapping("/machines")
    public ApiResponse<List<Map<String, Object>>> listMachines(@RequestParam(required = false) String benchmarkTag) {
        LambdaQueryWrapper<Machine> qw = new LambdaQueryWrapper<Machine>().orderByAsc(Machine::getId);
        if (benchmarkTag != null && !benchmarkTag.isBlank()) {
            qw.eq(Machine::getBenchmarkTag, benchmarkTag.toUpperCase());
        }
        List<Machine> machines = machineMapper.selectList(qw);
        List<Long> mIds = machines.stream().map(Machine::getId).toList();
        Map<Long, List<MachineUnavailableWindow>> winMap = new HashMap<>();
        if (!mIds.isEmpty()) {
            List<MachineUnavailableWindow> wins = windowMapper.selectList(
                    new LambdaQueryWrapper<MachineUnavailableWindow>().in(MachineUnavailableWindow::getMachineId, mIds)
                            .orderByAsc(MachineUnavailableWindow::getStartTime)
            );
            for (MachineUnavailableWindow w : wins) {
                winMap.computeIfAbsent(w.getMachineId(), k -> new ArrayList<>()).add(w);
            }
        }
        List<Map<String, Object>> res = machines.stream().map(m -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", m.getId());
            item.put("workshopId", m.getWorkshopId());
            item.put("code", m.getCode());
            item.put("name", m.getName());
            item.put("machineType", m.getMachineType());
            item.put("productionLine", m.getProductionLine());
            item.put("workShift", m.getWorkShift());
            item.put("status", m.getStatus());
            item.put("hourlyCost", m.getHourlyCost());
            item.put("benchmarkTag", m.getBenchmarkTag());
            item.put("unavailableWindows", winMap.getOrDefault(m.getId(), List.of()));
            return item;
        }).toList();
        return ApiResponse.ok(res);
    }

    @GetMapping("/machines/tags")
    public ApiResponse<List<String>> listBenchmarkTags() {
        List<Machine> all = machineMapper.selectList(new LambdaQueryWrapper<Machine>().select(Machine::getBenchmarkTag));
        List<String> tags = all.stream().map(Machine::getBenchmarkTag).filter(Objects::nonNull).distinct().sorted().toList();
        return ApiResponse.ok(tags);
    }

    @PostMapping("/machines")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Machine> createMachine(@RequestBody Machine m) {
        if (m.getBenchmarkTag() == null || m.getBenchmarkTag().isBlank()) m.setBenchmarkTag("DEFAULT");
        if (m.getStatus() == null || m.getStatus().isBlank()) m.setStatus("NORMAL");
        if (m.getWorkshopId() == null) m.setWorkshopId(1L);
        m.setCreatedAt(LocalDateTime.now());
        machineMapper.insert(m);
        auditService.record("CREATE_MACHINE", m.getCode(), m.getName());
        return ApiResponse.ok(m);
    }

    @PutMapping("/machines/{id}")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Machine> updateMachine(@PathVariable Long id, @RequestBody Machine m) {
        m.setId(id);
        machineMapper.updateById(m);
        return ApiResponse.ok(machineMapper.selectById(id));
    }

    @DeleteMapping("/machines/{id}")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Void> deleteMachine(@PathVariable Long id) {
        windowMapper.delete(new LambdaQueryWrapper<MachineUnavailableWindow>().eq(MachineUnavailableWindow::getMachineId, id));
        machineMapper.deleteById(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/machines/{id}/windows")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<MachineUnavailableWindow> addWindow(@PathVariable Long id, @RequestBody MachineUnavailableWindow w) {
        if (w.getEndTime() == null || w.getStartTime() == null || w.getEndTime() <= w.getStartTime()) {
            throw new BusinessException("不可用窗口结束时刻必须大于开始时刻");
        }
        w.setMachineId(id);
        if (w.getWindowType() == null || w.getWindowType().isBlank()) w.setWindowType("MAINTENANCE");
        w.setCreatedAt(LocalDateTime.now());
        windowMapper.insert(w);
        auditService.record("ADD_MAINTENANCE_WINDOW", "Machine#" + id, "[" + w.getStartTime() + "," + w.getEndTime() + "] " + w.getReason());
        return ApiResponse.ok(w);
    }

    @DeleteMapping("/machines/windows/{windowId}")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Void> deleteWindow(@PathVariable Long windowId) {
        windowMapper.deleteById(windowId);
        return ApiResponse.ok(null);
    }

    // ---------- Job Templates & Flexible Process Routes ----------
    @GetMapping("/jobs")
    public ApiResponse<List<Map<String, Object>>> listJobs(@RequestParam(required = false) String benchmarkSource) {
        LambdaQueryWrapper<JobTemplate> qw = new LambdaQueryWrapper<JobTemplate>().orderByAsc(JobTemplate::getId);
        if (benchmarkSource != null && !benchmarkSource.isBlank()) {
            qw.eq(JobTemplate::getBenchmarkSource, benchmarkSource.toUpperCase());
        }
        List<JobTemplate> jobs = jobTemplateMapper.selectList(qw);
        List<Long> jobIds = jobs.stream().map(JobTemplate::getId).toList();
        Map<Long, List<ProcessOperation>> opsMap = new HashMap<>();
        if (!jobIds.isEmpty()) {
            List<ProcessOperation> ops = opMapper.selectList(
                    new LambdaQueryWrapper<ProcessOperation>().in(ProcessOperation::getJobTemplateId, jobIds)
                            .orderByAsc(ProcessOperation::getOpIndex)
            );
            for (ProcessOperation op : ops) {
                opsMap.computeIfAbsent(op.getJobTemplateId(), k -> new ArrayList<>()).add(op);
            }
        }
        List<Map<String, Object>> result = jobs.stream().map(j -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", j.getId());
            m.put("code", j.getCode());
            m.put("name", j.getName());
            m.put("benchmarkSource", j.getBenchmarkSource());
            m.put("description", j.getDescription());
            List<Map<String, Object>> opDtos = opsMap.getOrDefault(j.getId(), List.of()).stream().map(po -> {
                Map<String, Object> om = new LinkedHashMap<>();
                om.put("id", po.getId());
                om.put("opIndex", po.getOpIndex());
                om.put("opCode", po.getOpCode());
                om.put("opName", po.getOpName());
                om.put("candidates", readJsonList(po.getCandidateMachinesJson()));
                return om;
            }).toList();
            m.put("operations", opDtos);
            return m;
        }).toList();
        return ApiResponse.ok(result);
    }

    @PostMapping("/jobs")
    @RequireRole({"ADMIN", "SCHEDULER"})
    @SuppressWarnings("unchecked")
    public ApiResponse<Map<String, Object>> createJob(@RequestBody Map<String, Object> body) {
        JobTemplate jt = new JobTemplate();
        jt.setCode(String.valueOf(body.get("code")));
        jt.setName(String.valueOf(body.get("name")));
        jt.setBenchmarkSource(String.valueOf(body.getOrDefault("benchmarkSource", "CUSTOM")).toUpperCase());
        jt.setDescription(String.valueOf(body.getOrDefault("description", "")));
        jt.setCreatedAt(LocalDateTime.now());
        jobTemplateMapper.insert(jt);

        List<Map<String, Object>> ops = (List<Map<String, Object>>) body.getOrDefault("operations", List.of());
        saveJobOperations(jt.getId(), jt.getCode(), ops);
        auditService.record("CREATE_JOB_TEMPLATE", jt.getCode(), jt.getName() + " (" + ops.size() + "道工序)");
        return ApiResponse.ok(Map.of("id", jt.getId(), "code", jt.getCode(), "name", jt.getName()));
    }

    @PutMapping("/jobs/{id}")
    @RequireRole({"ADMIN", "SCHEDULER"})
    @SuppressWarnings("unchecked")
    public ApiResponse<Map<String, Object>> updateJob(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        JobTemplate jt = jobTemplateMapper.selectById(id);
        if (jt == null) throw new BusinessException(404, "工件模板不存在");
        if (body.get("name") != null) jt.setName(String.valueOf(body.get("name")));
        if (body.get("description") != null) jt.setDescription(String.valueOf(body.get("description")));
        jobTemplateMapper.updateById(jt);

        if (body.containsKey("operations")) {
            opMapper.delete(new LambdaQueryWrapper<ProcessOperation>().eq(ProcessOperation::getJobTemplateId, id));
            List<Map<String, Object>> ops = (List<Map<String, Object>>) body.get("operations");
            saveJobOperations(id, jt.getCode(), ops);
        }
        return ApiResponse.ok(Map.of("id", jt.getId(), "code", jt.getCode(), "name", jt.getName()));
    }

    @DeleteMapping("/jobs/{id}")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Void> deleteJob(@PathVariable Long id) {
        opMapper.delete(new LambdaQueryWrapper<ProcessOperation>().eq(ProcessOperation::getJobTemplateId, id));
        jobTemplateMapper.deleteById(id);
        return ApiResponse.ok(null);
    }

    // ---------- Brandimarte MK01-MK10 Benchmarks ----------
    @GetMapping("/benchmarks")
    @SuppressWarnings("unchecked")
    public ApiResponse<List<Map<String, Object>>> listBenchmarks() {
        Map<String, Object> resp = algorithmClient.listBenchmarks();
        List<Map<String, Object>> items = (List<Map<String, Object>>) resp.getOrDefault("items", List.of());
        Set<String> importedTags = machineMapper.selectList(new LambdaQueryWrapper<Machine>().select(Machine::getBenchmarkTag))
                .stream().map(Machine::getBenchmarkTag).collect(Collectors.toSet());
        for (Map<String, Object> item : items) {
            item.put("imported", importedTags.contains(String.valueOf(item.get("code"))));
        }
        return ApiResponse.ok(items);
    }

    @PostMapping("/benchmarks/{code}/import")
    @RequireRole({"ADMIN", "SCHEDULER"})
    public ApiResponse<Map<String, Object>> importBenchmark(@PathVariable String code) {
        return ApiResponse.ok("算例导入成功", schedulingService.importBenchmark(code));
    }

    @PostMapping("/benchmarks/experiment")
    public ApiResponse<Map<String, Object>> runBenchmarkExperiment(@RequestBody Map<String, Object> body) {
        Map<String, Object> pyReq = new LinkedHashMap<>();
        pyReq.put("instances", body.getOrDefault("instances", List.of("MK01", "MK02", "MK03", "MK04", "MK05")));
        pyReq.put("algorithms", body.getOrDefault("algorithms", List.of("FCFS", "SPT", "SGA", "IGA")));
        pyReq.put("pop_size", body.getOrDefault("popSize", 50));
        pyReq.put("generations", body.getOrDefault("generations", 60));
        pyReq.put("seed", body.getOrDefault("seed", 42));
        Map<String, Object> resp = algorithmClient.runBenchmarkExperiment(pyReq);
        auditService.record("BENCHMARK_EXPERIMENT", String.valueOf(pyReq.get("instances")), "算法对比实验完成");
        return ApiResponse.ok(resp);
    }

    private void saveJobOperations(Long jobId, String jobCode, List<Map<String, Object>> ops) {
        int idx = 1;
        for (Map<String, Object> op : ops) {
            ProcessOperation po = new ProcessOperation();
            po.setJobTemplateId(jobId);
            po.setOpIndex(op.get("opIndex") != null ? ((Number) op.get("opIndex")).intValue() : idx);
            po.setOpCode(String.valueOf(op.getOrDefault("opCode", jobCode + "-O" + idx)));
            po.setOpName(String.valueOf(op.getOrDefault("opName", "工序" + idx)));
            try {
                po.setCandidateMachinesJson(objectMapper.writeValueAsString(op.getOrDefault("candidates", List.of())));
            } catch (Exception e) {
                po.setCandidateMachinesJson("[]");
            }
            opMapper.insert(po);
            idx++;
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
}
