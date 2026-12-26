package com.fjsp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("schedule_plan")
public class SchedulePlan {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String planCode;
    private String planName;
    private String planType;
    private String algorithm;
    private String benchmarkTag;
    private Long parentPlanId;
    private Double makespan;
    private Double totalTardiness;
    private Double machineUtilization;
    private Double loadStdDev;
    private Double disruptionRate;
    private Double weightedObjective;
    private Double solveTimeMs;
    private String paramsJson;
    private String convergenceJson;
    private String status;
    private String createdBy;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getPlanCode() { return planCode; }
    public void setPlanCode(String planCode) { this.planCode = planCode; }
    public String getPlanName() { return planName; }
    public void setPlanName(String planName) { this.planName = planName; }
    public String getPlanType() { return planType; }
    public void setPlanType(String planType) { this.planType = planType; }
    public String getAlgorithm() { return algorithm; }
    public void setAlgorithm(String algorithm) { this.algorithm = algorithm; }
    public String getBenchmarkTag() { return benchmarkTag; }
    public void setBenchmarkTag(String benchmarkTag) { this.benchmarkTag = benchmarkTag; }
    public Long getParentPlanId() { return parentPlanId; }
    public void setParentPlanId(Long parentPlanId) { this.parentPlanId = parentPlanId; }
    public Double getMakespan() { return makespan; }
    public void setMakespan(Double makespan) { this.makespan = makespan; }
    public Double getTotalTardiness() { return totalTardiness; }
    public void setTotalTardiness(Double totalTardiness) { this.totalTardiness = totalTardiness; }
    public Double getMachineUtilization() { return machineUtilization; }
    public void setMachineUtilization(Double machineUtilization) { this.machineUtilization = machineUtilization; }
    public Double getLoadStdDev() { return loadStdDev; }
    public void setLoadStdDev(Double loadStdDev) { this.loadStdDev = loadStdDev; }
    public Double getDisruptionRate() { return disruptionRate; }
    public void setDisruptionRate(Double disruptionRate) { this.disruptionRate = disruptionRate; }
    public Double getWeightedObjective() { return weightedObjective; }
    public void setWeightedObjective(Double weightedObjective) { this.weightedObjective = weightedObjective; }
    public Double getSolveTimeMs() { return solveTimeMs; }
    public void setSolveTimeMs(Double solveTimeMs) { this.solveTimeMs = solveTimeMs; }
    public String getParamsJson() { return paramsJson; }
    public void setParamsJson(String paramsJson) { this.paramsJson = paramsJson; }
    public String getConvergenceJson() { return convergenceJson; }
    public void setConvergenceJson(String convergenceJson) { this.convergenceJson = convergenceJson; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
