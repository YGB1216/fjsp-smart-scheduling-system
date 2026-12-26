package com.fjsp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("disturbance_event")
public class DisturbanceEvent {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String eventCode;
    private Long sourcePlanId;
    private Long newPlanId;
    private Long globalPlanId;
    private String eventType;
    private Double triggerTime;
    private String targetMachineCode;
    private String targetOrderNo;
    private Integer targetOpIndex;
    private String payloadJson;
    private String description;
    private String localMetricsJson;
    private String globalMetricsJson;
    private String createdBy;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getEventCode() { return eventCode; }
    public void setEventCode(String eventCode) { this.eventCode = eventCode; }
    public Long getSourcePlanId() { return sourcePlanId; }
    public void setSourcePlanId(Long sourcePlanId) { this.sourcePlanId = sourcePlanId; }
    public Long getNewPlanId() { return newPlanId; }
    public void setNewPlanId(Long newPlanId) { this.newPlanId = newPlanId; }
    public Long getGlobalPlanId() { return globalPlanId; }
    public void setGlobalPlanId(Long globalPlanId) { this.globalPlanId = globalPlanId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public Double getTriggerTime() { return triggerTime; }
    public void setTriggerTime(Double triggerTime) { this.triggerTime = triggerTime; }
    public String getTargetMachineCode() { return targetMachineCode; }
    public void setTargetMachineCode(String targetMachineCode) { this.targetMachineCode = targetMachineCode; }
    public String getTargetOrderNo() { return targetOrderNo; }
    public void setTargetOrderNo(String targetOrderNo) { this.targetOrderNo = targetOrderNo; }
    public Integer getTargetOpIndex() { return targetOpIndex; }
    public void setTargetOpIndex(Integer targetOpIndex) { this.targetOpIndex = targetOpIndex; }
    public String getPayloadJson() { return payloadJson; }
    public void setPayloadJson(String payloadJson) { this.payloadJson = payloadJson; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getLocalMetricsJson() { return localMetricsJson; }
    public void setLocalMetricsJson(String localMetricsJson) { this.localMetricsJson = localMetricsJson; }
    public String getGlobalMetricsJson() { return globalMetricsJson; }
    public void setGlobalMetricsJson(String globalMetricsJson) { this.globalMetricsJson = globalMetricsJson; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
