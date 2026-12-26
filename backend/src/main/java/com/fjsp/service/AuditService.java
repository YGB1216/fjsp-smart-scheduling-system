package com.fjsp.service;

import com.fjsp.entity.AuditLog;
import com.fjsp.mapper.AuditLogMapper;
import com.fjsp.security.UserContext;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class AuditService {
    private final AuditLogMapper auditLogMapper;

    public AuditService(AuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    public void record(String action, String target, String detail) {
        AuditLog log = new AuditLog();
        log.setUsername(UserContext.currentUsername());
        log.setRole(UserContext.currentRole());
        log.setAction(action);
        log.setTarget(target);
        log.setDetail(detail != null && detail.length() > 500 ? detail.substring(0, 500) : detail);
        log.setCreatedAt(LocalDateTime.now());
        auditLogMapper.insert(log);
    }
}
