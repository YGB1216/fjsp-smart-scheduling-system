package com.fjsp.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fjsp.common.ApiResponse;
import com.fjsp.common.BusinessException;
import com.fjsp.entity.AuditLog;
import com.fjsp.entity.SysUser;
import com.fjsp.mapper.AuditLogMapper;
import com.fjsp.mapper.SysUserMapper;
import com.fjsp.security.JwtService;
import com.fjsp.security.RequireRole;
import com.fjsp.security.UserContext;
import com.fjsp.service.AlgorithmClientService;
import com.fjsp.service.AuditService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final SysUserMapper userMapper;
    private final AuditLogMapper auditLogMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;
    private final AlgorithmClientService algorithmClient;

    public AuthController(
            SysUserMapper userMapper,
            AuditLogMapper auditLogMapper,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditService auditService,
            AlgorithmClientService algorithmClient) {
        this.userMapper = userMapper;
        this.auditLogMapper = auditLogMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.algorithmClient = algorithmClient;
    }

    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("backend", "UP");
        try {
            info.put("algorithmService", algorithmClient.health());
        } catch (Exception e) {
            info.put("algorithmService", Map.of("status", "DOWN", "error", e.getMessage()));
        }
        return ApiResponse.ok(info);
    }

    @PostMapping("/auth/login")
    public ApiResponse<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        String username = body.get("username");
        String password = body.get("password");
        if (username == null || password == null) {
            throw new BusinessException("请输入账号和密码");
        }
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username.trim()));
        if (user == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new BusinessException(401, "用户名或密码错误");
        }
        if (!"ACTIVE".equalsIgnoreCase(user.getStatus())) {
            throw new BusinessException(403, "账号已被禁用，请联系管理员");
        }

        String token = jwtService.generateToken(user.getId(), user.getUsername(), user.getRealName(), user.getRole());
        UserContext.set(new UserContext.AuthUser(user.getId(), user.getUsername(), user.getRealName(), user.getRole()));
        auditService.record("LOGIN", user.getUsername(), "角色=" + user.getRole() + " 登录系统");
        UserContext.clear();

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("token", token);
        res.put("user", user);
        return ApiResponse.ok("登录成功", res);
    }

    @GetMapping("/auth/me")
    public ApiResponse<SysUser> me() {
        UserContext.AuthUser u = UserContext.get();
        SysUser user = userMapper.selectById(u.userId());
        return ApiResponse.ok(user);
    }

    @GetMapping("/users")
    @RequireRole({"ADMIN"})
    public ApiResponse<List<SysUser>> listUsers() {
        return ApiResponse.ok(userMapper.selectList(new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId)));
    }

    @PostMapping("/users")
    @RequireRole({"ADMIN"})
    public ApiResponse<SysUser> createUser(@RequestBody Map<String, String> body) {
        String username = body.get("username");
        String password = body.get("password");
        if (username == null || username.isBlank() || password == null || password.length() < 6) {
            throw new BusinessException("用户名不能为空且密码不少于6位");
        }
        Long count = userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username.trim()));
        if (count > 0) throw new BusinessException("账号已存在: " + username);

        SysUser u = new SysUser();
        u.setUsername(username.trim());
        u.setPasswordHash(passwordEncoder.encode(password));
        u.setRealName(body.getOrDefault("realName", username));
        u.setRole(body.getOrDefault("role", "SCHEDULER").toUpperCase());
        u.setDepartment(body.getOrDefault("department", "生产计划与调度科"));
        u.setEmail(body.get("email"));
        u.setStatus("ACTIVE");
        u.setCreatedAt(LocalDateTime.now());
        userMapper.insert(u);
        auditService.record("CREATE_USER", u.getUsername(), "创建角色=" + u.getRole());
        return ApiResponse.ok(u);
    }

    @PutMapping("/users/{id}/status")
    @RequireRole({"ADMIN"})
    public ApiResponse<SysUser> toggleStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        SysUser u = userMapper.selectById(id);
        if (u == null) throw new BusinessException(404, "用户不存在");
        if ("admin".equalsIgnoreCase(u.getUsername())) throw new BusinessException("不可禁用内置系统管理员账号");
        u.setStatus(body.getOrDefault("status", "ACTIVE").toUpperCase());
        userMapper.updateById(u);
        auditService.record("UPDATE_USER_STATUS", u.getUsername(), "状态变更=" + u.getStatus());
        return ApiResponse.ok(u);
    }

    @GetMapping("/audit-logs")
    @RequireRole({"ADMIN", "SUPERVISOR"})
    public ApiResponse<List<AuditLog>> listAuditLogs() {
        List<AuditLog> logs = auditLogMapper.selectList(
                new LambdaQueryWrapper<AuditLog>().orderByDesc(AuditLog::getCreatedAt).last("LIMIT 100")
        );
        return ApiResponse.ok(logs);
    }
}
