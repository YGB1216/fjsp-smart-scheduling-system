-- ============================================================================
-- 离散制造车间智能排产调度系统 - MySQL 8.0 数据库建表脚本
-- Database: fjsp_scheduling
-- Charset : utf8mb4 / utf8mb4_unicode_ci
-- ============================================================================

CREATE DATABASE IF NOT EXISTS `fjsp_scheduling`
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_unicode_ci;

USE `fjsp_scheduling`;

SET FOREIGN_KEY_CHECKS = 0;

-- 1. 系统用户表 (RBAC)
DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE `sys_user` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  `username` VARCHAR(64) NOT NULL COMMENT '登录账号',
  `password_hash` VARCHAR(128) NOT NULL COMMENT 'BCrypt加密密码',
  `real_name` VARCHAR(64) NOT NULL COMMENT '姓名',
  `role` VARCHAR(32) NOT NULL COMMENT '角色: ADMIN/SCHEDULER/SUPERVISOR',
  `department` VARCHAR(64) DEFAULT '智能制造中心' COMMENT '所属部门',
  `email` VARCHAR(128) DEFAULT NULL COMMENT '邮箱',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态: ACTIVE/DISABLED',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_user_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统用户与角色表';

-- 2. 车间表
DROP TABLE IF EXISTS `workshop`;
CREATE TABLE `workshop` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '车间ID',
  `code` VARCHAR(32) NOT NULL COMMENT '车间编码',
  `name` VARCHAR(100) NOT NULL COMMENT '车间名称',
  `manager` VARCHAR(64) DEFAULT NULL COMMENT '负责人',
  `shift_start` VARCHAR(16) NOT NULL DEFAULT '08:00' COMMENT '班次开始时间',
  `shift_end` VARCHAR(16) NOT NULL DEFAULT '20:00' COMMENT '班次结束时间',
  `description` VARCHAR(255) DEFAULT NULL COMMENT '说明',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_workshop_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='仿真车间信息表';

-- 3. 仿真设备台账表
DROP TABLE IF EXISTS `machine`;
CREATE TABLE `machine` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '设备ID',
  `workshop_id` BIGINT NOT NULL COMMENT '所属车间ID',
  `code` VARCHAR(32) NOT NULL COMMENT '设备编码(如M1)',
  `name` VARCHAR(100) NOT NULL COMMENT '设备名称',
  `machine_type` VARCHAR(64) NOT NULL COMMENT '设备类型(CNC/车床/铣床/加工中心等)',
  `production_line` VARCHAR(64) DEFAULT '柔性加工一线' COMMENT '所属产线',
  `work_shift` VARCHAR(64) DEFAULT '08:00-20:00' COMMENT '工作时段',
  `status` VARCHAR(24) NOT NULL DEFAULT 'NORMAL' COMMENT '设备状态: NORMAL/MAINTENANCE/FAULT',
  `hourly_cost` DECIMAL(10,2) DEFAULT 120.00 COMMENT '台时仿真成本',
  `benchmark_tag` VARCHAR(32) DEFAULT 'DEFAULT' COMMENT '算例标识(DEFAULT或MK01-MK10)',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_machine_code_tag` (`code`, `benchmark_tag`),
  KEY `idx_machine_workshop` (`workshop_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='仿真设备台账表';

-- 4. 设备不可用时间窗(维护/故障日历)
DROP TABLE IF EXISTS `machine_unavailable_window`;
CREATE TABLE `machine_unavailable_window` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '记录ID',
  `machine_id` BIGINT NOT NULL COMMENT '设备ID',
  `start_time` DOUBLE NOT NULL COMMENT '不可用开始时刻(仿真时间单位)',
  `end_time` DOUBLE NOT NULL COMMENT '不可用结束时刻(仿真时间单位)',
  `window_type` VARCHAR(24) NOT NULL DEFAULT 'MAINTENANCE' COMMENT '类型: MAINTENANCE/FAULT',
  `reason` VARCHAR(255) DEFAULT NULL COMMENT '原因说明',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_unavail_machine` (`machine_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='设备维护与故障不可用时段表';

-- 5. 工件/产品模板表
DROP TABLE IF EXISTS `job_template`;
CREATE TABLE `job_template` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '工件ID',
  `code` VARCHAR(64) NOT NULL COMMENT '工件编码',
  `name` VARCHAR(128) NOT NULL COMMENT '工件名称',
  `benchmark_source` VARCHAR(32) NOT NULL DEFAULT 'CUSTOM' COMMENT '来源: CUSTOM或MK01-MK10',
  `description` VARCHAR(255) DEFAULT NULL COMMENT '工艺描述',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_job_code_source` (`code`, `benchmark_source`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='工件模板表';

-- 6. 柔性工艺路线工序表
DROP TABLE IF EXISTS `process_operation`;
CREATE TABLE `process_operation` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '工序ID',
  `job_template_id` BIGINT NOT NULL COMMENT '所属工件ID',
  `op_index` INT NOT NULL COMMENT '工序序号(从1开始)',
  `op_code` VARCHAR(64) NOT NULL COMMENT '工序编码',
  `op_name` VARCHAR(128) NOT NULL COMMENT '工序名称',
  `candidate_machines_json` TEXT NOT NULL COMMENT '可选机台及耗时JSON: [{"machineCode":"M1","procTime":6}]',
  PRIMARY KEY (`id`),
  KEY `idx_proc_op_job` (`job_template_id`, `op_index`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='柔性工艺路线工序表';

-- 7. 仿真生产订单与工单表
DROP TABLE IF EXISTS `production_order`;
CREATE TABLE `production_order` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '订单ID',
  `order_no` VARCHAR(64) NOT NULL COMMENT '订单编号',
  `customer_name` VARCHAR(128) DEFAULT '内部仿真客户' COMMENT '客户名称',
  `job_template_id` BIGINT NOT NULL COMMENT '关联工件模板ID',
  `quantity` INT NOT NULL DEFAULT 1 COMMENT '批量数量',
  `release_time` DOUBLE NOT NULL DEFAULT 0 COMMENT '下达释放时间',
  `due_date` DOUBLE NOT NULL COMMENT '承诺交期',
  `priority` VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT '优先级: NORMAL/URGENT',
  `priority_weight` DOUBLE NOT NULL DEFAULT 1.0 COMMENT '逾期惩罚权重',
  `status` VARCHAR(24) NOT NULL DEFAULT 'PENDING' COMMENT '状态: PENDING/SCHEDULED/IN_PROGRESS/COMPLETED/DELAYED',
  `benchmark_tag` VARCHAR(32) NOT NULL DEFAULT 'DEFAULT' COMMENT '所属算例批次',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_no` (`order_no`),
  KEY `idx_order_benchmark` (`benchmark_tag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='生产订单与工单表';

-- 8. 排产方案版本表
DROP TABLE IF EXISTS `schedule_plan`;
CREATE TABLE `schedule_plan` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '方案ID',
  `plan_code` VARCHAR(64) NOT NULL COMMENT '方案编码',
  `plan_name` VARCHAR(128) NOT NULL COMMENT '方案名称',
  `plan_type` VARCHAR(24) NOT NULL DEFAULT 'STATIC' COMMENT '类型: STATIC/RESCHEDULE/MANUAL_EDIT',
  `algorithm` VARCHAR(32) NOT NULL COMMENT '求解算法: FCFS/SPT/SGA/IGA/DYNAMIC_LOCAL/DYNAMIC_GLOBAL',
  `benchmark_tag` VARCHAR(32) DEFAULT 'DEFAULT' COMMENT '算例批次标识',
  `parent_plan_id` BIGINT DEFAULT NULL COMMENT '父方案ID(重调度或微调来源)',
  `makespan` DOUBLE NOT NULL DEFAULT 0 COMMENT '最大完工时间Cmax',
  `total_tardiness` DOUBLE NOT NULL DEFAULT 0 COMMENT '总加权逾期惩罚',
  `machine_utilization` DOUBLE NOT NULL DEFAULT 0 COMMENT '平均设备利用率(%)',
  `load_std_dev` DOUBLE NOT NULL DEFAULT 0 COMMENT '机台负载标准差',
  `disruption_rate` DOUBLE NOT NULL DEFAULT 0 COMMENT '计划扰动率(%)',
  `weighted_objective` DOUBLE NOT NULL DEFAULT 0 COMMENT '综合加权目标值',
  `solve_time_ms` DOUBLE NOT NULL DEFAULT 0 COMMENT '求解耗时(ms)',
  `params_json` TEXT COMMENT '算法参数与权重配置JSON',
  `convergence_json` LONGTEXT COMMENT '进化收敛曲线JSON',
  `status` VARCHAR(24) NOT NULL DEFAULT 'ACTIVE' COMMENT '方案状态: ACTIVE/PUBLISHED/ARCHIVED',
  `created_by` VARCHAR(64) DEFAULT 'system' COMMENT '创建人',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_plan_code` (`plan_code`),
  KEY `idx_plan_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='排产方案版本表';

-- 9. 排产工序明细表
DROP TABLE IF EXISTS `schedule_task`;
CREATE TABLE `schedule_task` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '明细ID',
  `plan_id` BIGINT NOT NULL COMMENT '所属排产方案ID',
  `order_id` BIGINT DEFAULT NULL COMMENT '订单ID',
  `order_no` VARCHAR(64) NOT NULL COMMENT '订单号',
  `job_code` VARCHAR(64) NOT NULL COMMENT '工件编码',
  `op_index` INT NOT NULL COMMENT '工序序号',
  `op_name` VARCHAR(128) DEFAULT NULL COMMENT '工序名称',
  `machine_id` BIGINT DEFAULT NULL COMMENT '机台ID',
  `machine_code` VARCHAR(32) NOT NULL COMMENT '机台编码',
  `start_time` DOUBLE NOT NULL COMMENT '计划开工时间',
  `end_time` DOUBLE NOT NULL COMMENT '计划完工时间',
  `proc_time` DOUBLE NOT NULL COMMENT '标准加工耗时',
  `priority_weight` DOUBLE NOT NULL DEFAULT 1.0 COMMENT '订单权重',
  `due_date` DOUBLE NOT NULL DEFAULT 0 COMMENT '订单交期',
  `locked` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否锁定(在制/已完工): 0否 1是',
  `changed_flag` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '重排是否变动: 0否 1是',
  `prev_machine_code` VARCHAR(32) DEFAULT NULL COMMENT '重排前机台编码',
  `prev_start_time` DOUBLE DEFAULT NULL COMMENT '重排前开工时间',
  `candidate_machines_json` TEXT COMMENT '可选机台列表JSON',
  PRIMARY KEY (`id`),
  KEY `idx_task_plan` (`plan_id`),
  KEY `idx_task_machine` (`plan_id`, `machine_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='排产工序明细表';

-- 10. 车间扰动事件日志表
DROP TABLE IF EXISTS `disturbance_event`;
CREATE TABLE `disturbance_event` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '扰动ID',
  `event_code` VARCHAR(64) NOT NULL COMMENT '事件编号',
  `source_plan_id` BIGINT NOT NULL COMMENT '原基准方案ID',
  `new_plan_id` BIGINT DEFAULT NULL COMMENT '低扰动重排方案ID',
  `global_plan_id` BIGINT DEFAULT NULL COMMENT '全局对比方案ID',
  `event_type` VARCHAR(32) NOT NULL COMMENT '类型: MACHINE_FAULT/URGENT_ORDER/OP_OVERTIME',
  `trigger_time` DOUBLE NOT NULL COMMENT '扰动触发时刻td',
  `target_machine_code` VARCHAR(32) DEFAULT NULL COMMENT '目标机台编码',
  `target_order_no` VARCHAR(64) DEFAULT NULL COMMENT '目标订单编号',
  `target_op_index` INT DEFAULT NULL COMMENT '目标工序序号',
  `payload_json` TEXT COMMENT '事件详情参数JSON',
  `description` VARCHAR(255) DEFAULT NULL COMMENT '事件描述',
  `local_metrics_json` TEXT COMMENT '低扰动重排指标JSON',
  `global_metrics_json` TEXT COMMENT '全局重排对比指标JSON',
  `created_by` VARCHAR(64) DEFAULT 'system' COMMENT '操作人',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_dist_source_plan` (`source_plan_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='扰动事件与重调度日志表';

-- 11. 操作审计日志表
DROP TABLE IF EXISTS `audit_log`;
CREATE TABLE `audit_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '日志ID',
  `username` VARCHAR(64) NOT NULL COMMENT '操作人',
  `role` VARCHAR(32) DEFAULT NULL COMMENT '角色',
  `action` VARCHAR(64) NOT NULL COMMENT '操作类型',
  `target` VARCHAR(128) DEFAULT NULL COMMENT '操作对象',
  `detail` VARCHAR(512) DEFAULT NULL COMMENT '详情',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_audit_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统操作审计日志表';

SET FOREIGN_KEY_CHECKS = 1;
