package com.fjsp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("process_operation")
public class ProcessOperation {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long jobTemplateId;
    private Integer opIndex;
    private String opCode;
    private String opName;
    private String candidateMachinesJson;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getJobTemplateId() { return jobTemplateId; }
    public void setJobTemplateId(Long jobTemplateId) { this.jobTemplateId = jobTemplateId; }
    public Integer getOpIndex() { return opIndex; }
    public void setOpIndex(Integer opIndex) { this.opIndex = opIndex; }
    public String getOpCode() { return opCode; }
    public void setOpCode(String opCode) { this.opCode = opCode; }
    public String getOpName() { return opName; }
    public void setOpName(String opName) { this.opName = opName; }
    public String getCandidateMachinesJson() { return candidateMachinesJson; }
    public void setCandidateMachinesJson(String candidateMachinesJson) { this.candidateMachinesJson = candidateMachinesJson; }
}
