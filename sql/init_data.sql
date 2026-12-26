-- ============================================================================
-- 离散制造车间智能排产调度系统 - 初始化仿真数据与测试账号脚本
-- 默认演示账号(密码均以 BCrypt 加密存储):
--   系统管理员 : admin      / admin123  (ADMIN)
--   车间排产员 : scheduler  / sched123  (SCHEDULER)
--   生产主管   : supervisor / super123  (SUPERVISOR)
-- ============================================================================

USE `fjsp_scheduling`;

-- 1. 初始化 RBAC 演示用户 (BCrypt cost=10)
INSERT IGNORE INTO `sys_user` (`id`, `username`, `password_hash`, `real_name`, `role`, `department`, `email`, `status`) VALUES
(1, 'admin', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', '系统管理员', 'ADMIN', '信息化与系统管理部', 'admin@fjsp-demo.local', 'ACTIVE'),
(2, 'scheduler', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', '张工(车间排产员)', 'SCHEDULER', '生产计划与调度科', 'scheduler@fjsp-demo.local', 'ACTIVE'),
(3, 'supervisor', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', '李主管(生产主管)', 'SUPERVISOR', '精密机加车间', 'supervisor@fjsp-demo.local', 'ACTIVE');

-- 注: 应用启动时 DataInitializer 会自动确保以上三个账号密码哈希分别为 admin123 / sched123 / super123。

-- 2. 初始化仿真车间
INSERT IGNORE INTO `workshop` (`id`, `code`, `name`, `manager`, `shift_start`, `shift_end`, `description`) VALUES
(1, 'WS-01', '精密数控机加一车间', '李建国', '08:00', '20:00', '多品种小批量柔性离散加工示范车间(CNC/车铣复合/磨削)'),
(2, 'WS-02', '特种部件装配与精加工车间', '王海峰', '08:00', '22:00', '复杂壳体与轴类零件高柔性加工单元');

-- 3. 初始化 6 台默认仿真加工设备
INSERT IGNORE INTO `machine` (`id`, `workshop_id`, `code`, `name`, `machine_type`, `production_line`, `work_shift`, `status`, `hourly_cost`, `benchmark_tag`) VALUES
(1, 1, 'M1', '五轴立式加工中心 #1', '加工中心', '柔性加工一线', '08:00-20:00', 'NORMAL', 180.00, 'DEFAULT'),
(2, 1, 'M2', '数控车铣复合中心 #2', '车铣复合', '柔性加工一线', '08:00-20:00', 'NORMAL', 160.00, 'DEFAULT'),
(3, 1, 'M3', '高速卧式铣床 #3', '数控铣床', '柔性加工一线', '08:00-20:00', 'NORMAL', 140.00, 'DEFAULT'),
(4, 1, 'M4', '精密数控外圆磨床 #4', '精密磨床', '柔性加工二线', '08:00-20:00', 'NORMAL', 150.00, 'DEFAULT'),
(5, 1, 'M5', '数控深孔钻镗床 #5', '钻镗设备', '柔性加工二线', '08:00-20:00', 'NORMAL', 130.00, 'DEFAULT'),
(6, 2, 'M6', '三坐标精检与终加工单元 #6', '精加工中心', '精密终加工线', '08:00-22:00', 'NORMAL', 170.00, 'DEFAULT');

-- 4. 初始化预设设备维护计划窗
INSERT IGNORE INTO `machine_unavailable_window` (`id`, `machine_id`, `start_time`, `end_time`, `window_type`, `reason`) VALUES
(1, 3, 20.0, 26.0, 'MAINTENANCE', '例行主轴润滑与精度校准'),
(2, 5, 32.0, 38.0, 'MAINTENANCE', '冷却液系统预防性保养');

-- 5. 初始化 6 种典型离散制造工件模板
INSERT IGNORE INTO `job_template` (`id`, `code`, `name`, `benchmark_source`, `description`) VALUES
(1, 'PART-GEAR-01', '行星减速器太阳轮', 'CUSTOM', '4道柔性工序：粗车-滚齿-渗碳磨削-精检'),
(2, 'PART-SHAFT-02', '伺服电机高精度主轴', 'CUSTOM', '5道柔性工序：下料车削-键槽铣削-深孔钻-精磨-动平衡'),
(3, 'PART-HOUSING-03', '机器人关节谐波壳体', 'CUSTOM', '5道柔性工序：面铣-粗镗-五轴精铣-钻攻-终检'),
(4, 'PART-VALVE-04', '液压比例阀体模块', 'CUSTOM', '4道柔性工序：基准铣削-油道深孔钻-阀孔珩磨-精加工'),
(5, 'PART-FLANGE-05', '航空级钛合金连接法兰', 'CUSTOM', '4道柔性工序：数控车削-分度钻孔-端面精磨-三坐标检测'),
(6, 'PART-BRACKET-06', '精密视觉模组支架', 'CUSTOM', '4道柔性工序：型腔铣削-精密钻孔-去毛刺精铣-终检');

-- 6. 初始化柔性工艺路线 (每道工序支持多台候选机台及不同耗时)
INSERT IGNORE INTO `process_operation` (`id`, `job_template_id`, `op_index`, `op_code`, `op_name`, `candidate_machines_json`) VALUES
(1, 1, 1, 'G01-O1', '齿坯粗车', '[{"machineCode":"M1","procTime":6},{"machineCode":"M2","procTime":5},{"machineCode":"M3","procTime":7}]'),
(2, 1, 2, 'G01-O2', '精密滚齿铣削', '[{"machineCode":"M1","procTime":8},{"machineCode":"M3","procTime":6}]'),
(3, 1, 3, 'G01-O3', '齿面精磨', '[{"machineCode":"M4","procTime":7},{"machineCode":"M6","procTime":9}]'),
(4, 1, 4, 'G01-O4', '精度终检', '[{"machineCode":"M6","procTime":4},{"machineCode":"M4","procTime":5}]'),

(5, 2, 1, 'S02-O1', '轴坯数控车削', '[{"machineCode":"M2","procTime":7},{"machineCode":"M1","procTime":8}]'),
(6, 2, 2, 'S02-O2', '键槽精密铣削', '[{"machineCode":"M3","procTime":6},{"machineCode":"M1","procTime":5}]'),
(7, 2, 3, 'S02-O3', '中心冷却深孔钻', '[{"machineCode":"M5","procTime":9},{"machineCode":"M2","procTime":11}]'),
(8, 2, 4, 'S02-O4', '外圆精密磨削', '[{"machineCode":"M4","procTime":6},{"machineCode":"M6","procTime":7}]'),
(9, 2, 5, 'S02-O5', '动平衡与终加工', '[{"machineCode":"M6","procTime":5},{"machineCode":"M1","procTime":6}]'),

(10, 3, 1, 'H03-O1', '壳体基准面铣', '[{"machineCode":"M1","procTime":5},{"machineCode":"M3","procTime":6}]'),
(11, 3, 2, 'H03-O2', '轴承座粗镗', '[{"machineCode":"M5","procTime":8},{"machineCode":"M1","procTime":7}]'),
(12, 3, 3, 'H03-O3', '五轴轮廓精铣', '[{"machineCode":"M1","procTime":9},{"machineCode":"M2","procTime":10},{"machineCode":"M3","procTime":11}]'),
(13, 3, 4, 'H03-O4', '端面孔系钻攻', '[{"machineCode":"M5","procTime":5},{"machineCode":"M3","procTime":6}]'),
(14, 3, 5, 'H03-O5', '三坐标复检精修', '[{"machineCode":"M6","procTime":5},{"machineCode":"M4","procTime":6}]'),

(15, 4, 1, 'V04-O1', '阀体六面基准铣', '[{"machineCode":"M3","procTime":6},{"machineCode":"M1","procTime":7}]'),
(16, 4, 2, 'V04-O2', '交叉油道深孔钻', '[{"machineCode":"M5","procTime":10},{"machineCode":"M2","procTime":12}]'),
(17, 4, 3, 'V04-O3', '主阀孔精磨珩磨', '[{"machineCode":"M4","procTime":8},{"machineCode":"M6","procTime":9}]'),
(18, 4, 4, 'V04-O4', '密封面精加工', '[{"machineCode":"M2","procTime":5},{"machineCode":"M6","procTime":4}]'),

(19, 5, 1, 'F05-O1', '法兰盘数控车削', '[{"machineCode":"M2","procTime":6},{"machineCode":"M1","procTime":7}]'),
(20, 5, 2, 'F05-O2', '圆周均布孔钻铣', '[{"machineCode":"M5","procTime":5},{"machineCode":"M3","procTime":6},{"machineCode":"M1","procTime":5}]'),
(21, 5, 3, 'F05-O3', '配合端面精磨', '[{"machineCode":"M4","procTime":6},{"machineCode":"M6","procTime":7}]'),
(22, 5, 4, 'F05-O4', '形位公差检测', '[{"machineCode":"M6","procTime":4},{"machineCode":"M4","procTime":5}]'),

(23, 6, 1, 'B06-O1', '铝合金型腔粗铣', '[{"machineCode":"M3","procTime":5},{"machineCode":"M1","procTime":4}]'),
(24, 6, 2, 'B06-O2', '精密定位销孔钻镗', '[{"machineCode":"M5","procTime":6},{"machineCode":"M2","procTime":7}]'),
(25, 6, 3, 'B06-O3', '安装面精铣去毛刺', '[{"machineCode":"M1","procTime":5},{"machineCode":"M3","procTime":6}]'),
(26, 6, 4, 'B06-O4', '光学基准面终检', '[{"machineCode":"M6","procTime":4},{"machineCode":"M4","procTime":5}]');

-- 7. 初始化 8 笔默认仿真生产订单
INSERT IGNORE INTO `production_order` (`id`, `order_no`, `customer_name`, `job_template_id`, `quantity`, `release_time`, `due_date`, `priority`, `priority_weight`, `status`, `benchmark_tag`) VALUES
(1, 'ORD-2026-001', '华东机器人装备集团', 1, 1, 0, 32, 'URGENT', 2.5, 'PENDING', 'DEFAULT'),
(2, 'ORD-2026-002', '新松自动化装备', 2, 1, 0, 42, 'NORMAL', 1.0, 'PENDING', 'DEFAULT'),
(3, 'ORD-2026-003', '汇川精密驱动科技', 3, 1, 0, 40, 'URGENT', 2.5, 'PENDING', 'DEFAULT'),
(4, 'ORD-2026-004', '三一液压控制系统', 4, 1, 2, 46, 'NORMAL', 1.0, 'PENDING', 'DEFAULT'),
(5, 'ORD-2026-005', '中航精密结构件公司', 5, 1, 0, 36, 'URGENT', 2.0, 'PENDING', 'DEFAULT'),
(6, 'ORD-2026-006', '大族视觉传感科技', 6, 1, 4, 44, 'NORMAL', 1.0, 'PENDING', 'DEFAULT'),
(7, 'ORD-2026-007', '埃斯顿智能制造', 1, 1, 3, 48, 'NORMAL', 1.0, 'PENDING', 'DEFAULT'),
(8, 'ORD-2026-008', '中联重科传动部', 2, 1, 5, 52, 'NORMAL', 1.2, 'PENDING', 'DEFAULT');
