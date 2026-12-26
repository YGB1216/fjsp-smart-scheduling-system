package com.fjsp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("schedule_task")
public class ScheduleTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long planId;
    private Long orderId;
    private String orderNo;
    private String jobCode;
    private Integer opIndex;
    private String opName;
    private Long machineId;
    private String machineCode;
    private Double startTime;
    private Double endTime;
    private Double procTime;
    private Double priorityWeight;
    private Double dueDate;
    private Boolean locked;
    private Boolean changedFlag;
    private String prevMachineCode;
    private Double prevStartTime;
    private String candidateMachinesJson;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPlanId() { return planId; }
    public void setPlanId(Long planId) { this.planId = planId; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public String getOrderNo() { return orderNo; }
    public void setOrderNo(String orderNo) { this.orderNo = orderNo; }
    public String getJobCode() { return jobCode; }
    public void setJobCode(String jobCode) { this.jobCode = jobCode; }
    public Integer getOpIndex() { return opIndex; }
    public void setOpIndex(Integer opIndex) { this.opIndex = opIndex; }
    public String getOpName() { return opName; }
    public void setOpName(String opName) { this.opName = opName; }
    public Long getMachineId() { return machineId; }
    public void setMachineId(Long machineId) { this.machineId = machineId; }
    public String getMachineCode() { return machineCode; }
    public void setMachineCode(String machineCode) { this.machineCode = machineCode; }
    public Double getStartTime() { return startTime; }
    public void setStartTime(Double startTime) { this.startTime = startTime; }
    public Double getEndTime() { return endTime; }
    public void setEndTime(Double endTime) { this.endTime = endTime; }
    public Double getProcTime() { return procTime; }
    public void setProcTime(Double procTime) { this.procTime = procTime; }
    public Double getPriorityWeight() { return priorityWeight; }
    public void setPriorityWeight(Double priorityWeight) { this.priorityWeight = priorityWeight; }
    public Double getDueDate() { return dueDate; }
    public void setDueDate(Double dueDate) { this.dueDate = dueDate; }
    public Boolean getLocked() { return locked; }
    public void setLocked(Boolean locked) { this.locked = locked; }
    public Boolean getChangedFlag() { return changedFlag; }
    public void setChangedFlag(Boolean changedFlag) { this.changedFlag = changedFlag; }
    public String getPrevMachineCode() { return prevMachineCode; }
    public void setPrevMachineCode(String prevMachineCode) { this.prevMachineCode = prevMachineCode; }
    public Double getPrevStartTime() { return prevStartTime; }
    public void setPrevStartTime(Double prevStartTime) { this.prevStartTime = prevStartTime; }
    public String getCandidateMachinesJson() { return candidateMachinesJson; }
    public void setCandidateMachinesJson(String candidateMachinesJson) { this.candidateMachinesJson = candidateMachinesJson; }
}
