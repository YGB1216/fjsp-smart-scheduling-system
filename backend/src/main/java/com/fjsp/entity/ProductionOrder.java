package com.fjsp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("production_order")
public class ProductionOrder {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String orderNo;
    private String customerName;
    private Long jobTemplateId;
    private Integer quantity;
    private Double releaseTime;
    private Double dueDate;
    private String priority;
    private Double priorityWeight;
    private String status;
    private String benchmarkTag;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getOrderNo() { return orderNo; }
    public void setOrderNo(String orderNo) { this.orderNo = orderNo; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public Long getJobTemplateId() { return jobTemplateId; }
    public void setJobTemplateId(Long jobTemplateId) { this.jobTemplateId = jobTemplateId; }
    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }
    public Double getReleaseTime() { return releaseTime; }
    public void setReleaseTime(Double releaseTime) { this.releaseTime = releaseTime; }
    public Double getDueDate() { return dueDate; }
    public void setDueDate(Double dueDate) { this.dueDate = dueDate; }
    public String getPriority() { return priority; }
    public void setPriority(String priority) { this.priority = priority; }
    public Double getPriorityWeight() { return priorityWeight; }
    public void setPriorityWeight(Double priorityWeight) { this.priorityWeight = priorityWeight; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getBenchmarkTag() { return benchmarkTag; }
    public void setBenchmarkTag(String benchmarkTag) { this.benchmarkTag = benchmarkTag; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
