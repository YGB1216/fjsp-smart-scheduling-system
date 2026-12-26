-- ============================================================================
-- 离散制造车间智能排产调度系统 - 初始化仿真数据与测试账号脚本
-- 默认演示账号(密码均以 BCrypt 加密存储):
--   系统管理员 : admin      / admin123  (ADMIN)
--   车间排产员 : scheduler  / sched123  (SCHEDULER)
--   生产主管   : supervisor / super123  (SUPERVISOR)
-- 默认仿真规模: 2 车间 / 8 台柔性设备(含3个计划维护窗) / 10 类工件(42道工序) / 20 笔订单 / 1 份初始IGA基准方案(84道排产明细)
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
(1, 'WS-01', '精密数控机加一车间', '李建国', '08:00', '20:00', '多品种小批量柔性离散加工示范车间(五轴CNC/车铣复合/卧式镗铣/精密磨削)'),
(2, 'WS-02', '特种部件装配与精加工车间', '王海峰', '08:00', '22:00', '特种电加工、精密齿形加工与三坐标检测精整单元');

-- 3. 初始化 8 台默认仿真加工设备 (M1-M8)
INSERT IGNORE INTO `machine` (`id`, `workshop_id`, `code`, `name`, `machine_type`, `production_line`, `work_shift`, `status`, `hourly_cost`, `benchmark_tag`) VALUES
(1, 1, 'M1', '五轴立式加工中心 #1', '五轴加工中心', '柔性加工一线', '08:00-20:00', 'NORMAL', 180.00, 'DEFAULT'),
(2, 1, 'M2', '数控车铣复合中心 #2', '车铣复合', '柔性加工一线', '08:00-20:00', 'NORMAL', 165.00, 'DEFAULT'),
(3, 1, 'M3', '卧式镗铣加工中心 #3', '卧式镗铣', '柔性加工一线', '08:00-20:00', 'NORMAL', 155.00, 'DEFAULT'),
(4, 1, 'M4', '精密平面磨床 #4', '精密磨床', '柔性加工二线', '08:00-20:00', 'NORMAL', 145.00, 'DEFAULT'),
(5, 1, 'M5', '数控外圆磨床 #5', '精密磨床', '柔性加工二线', '08:00-20:00', 'NORMAL', 150.00, 'DEFAULT'),
(6, 2, 'M6', '慢走丝电火花机 #6', '特种电加工', '精密特种线', '08:00-22:00', 'NORMAL', 160.00, 'DEFAULT'),
(7, 2, 'M7', '齿轮滚齿加工单元 #7', '齿形加工', '精密特种线', '08:00-22:00', 'NORMAL', 155.00, 'DEFAULT'),
(8, 2, 'M8', '三坐标检测与精整工位 #8', '精整检测', '精密终加工线', '08:00-22:00', 'NORMAL', 170.00, 'DEFAULT');

-- 4. 初始化预设设备计划维护/检修不可用时间窗
INSERT IGNORE INTO `machine_unavailable_window` (`id`, `machine_id`, `start_time`, `end_time`, `window_type`, `reason`) VALUES
(1, 3, 24.0, 30.0, 'MAINTENANCE', '例行主轴润滑与几何精度校准'),
(2, 5, 40.0, 46.0, 'MAINTENANCE', '砂轮修整与冷却液系统预防性保养'),
(3, 7, 56.0, 62.0, 'MAINTENANCE', '滚齿刀架定期检修与伺服标定');

-- 5. 初始化 10 种典型离散制造工件模板 (CUSTOM)
INSERT IGNORE INTO `job_template` (`id`, `code`, `name`, `benchmark_source`, `description`) VALUES
(1, 'PART-GEARBOX-01', '精密行星齿轮箱壳体', 'CUSTOM', '5道柔性工序：粗铣-精密镗削-慢走丝精割-平面磨削-三坐标精整'),
(2, 'PART-FLANGE-02', '高精度主轴法兰盘', 'CUSTOM', '4道柔性工序：车铣成形-分度钻镗-外圆端面磨削-动平衡精整'),
(3, 'PART-ENDCAP-03', '伺服电机精密端盖', 'CUSTOM', '4道柔性工序：轮廓车削-散热筋铣削-止口精磨-同轴度终检'),
(4, 'PART-VALVE-04', '航空液压伺服阀块', 'CUSTOM', '5道柔性工序：六面精铣-交叉油道镗铣-节流槽线割-阀孔磨削-三坐标复检'),
(5, 'PART-FLEXSPLINE-05', '机器人谐波柔轮', 'CUSTOM', '4道柔性工序：薄壁车削-微模数滚齿-齿面精磨修形-齿形综合检测'),
(6, 'PART-EVSHAFT-06', '新能源汽车减速器轴', 'CUSTOM', '5道柔性工序：轴坯车铣-斜齿滚齿-花键线割-轴颈外圆磨削-三坐标终整'),
(7, 'PART-NUTSEAT-07', '高精度丝杠螺母座', 'CUSTOM', '4道柔性工序：外形粗铣-螺母孔镗削-基准面精磨-垂直度三坐标精检'),
(8, 'PART-IMPELLER-08', '工业泵精密叶轮转子', 'CUSTOM', '4道柔性工序：五轴流道粗铣-叶片曲面精铣-轴孔精磨线割-动平衡检测'),
(9, 'PART-RINGGEAR-09', '重型传动精密内齿圈', 'CUSTOM', '4道柔性工序：环坯车铣-内齿滚插成形-端面双面精磨-齿距误差终检'),
(10, 'PART-COUPLING-10', '高速精密膜片联轴器', 'CUSTOM', '3道柔性工序：轴套车铣定位-弹性膜片线切割-端面精磨终检');

-- 6. 初始化柔性工艺路线 (共 42 道工序，每道工序配置 2-4 台可选机台与差异化标准耗时)
INSERT IGNORE INTO `process_operation` (`id`, `job_template_id`, `op_index`, `op_code`, `op_name`, `candidate_machines_json`) VALUES
(1, 1, 1, 'GB01-O1', '箱体基准面粗铣', '[{"machineCode":"M1","procTime":5},{"machineCode":"M3","procTime":4},{"machineCode":"M2","procTime":6}]'),
(2, 1, 2, 'GB01-O2', '轴承孔系精密镗削', '[{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":8},{"machineCode":"M2","procTime":9}]'),
(3, 1, 3, 'GB01-O3', '内腔齿圈慢走丝精割', '[{"machineCode":"M6","procTime":8},{"machineCode":"M7","procTime":7},{"machineCode":"M1","procTime":9}]'),
(4, 1, 4, 'GB01-O4', '端面精密平面磨削', '[{"machineCode":"M4","procTime":5},{"machineCode":"M5","procTime":6},{"machineCode":"M8","procTime":7}]'),
(5, 1, 5, 'GB01-O5', '三坐标形位检测精整', '[{"machineCode":"M8","procTime":4},{"machineCode":"M4","procTime":5}]'),
(6, 2, 1, 'FL02-O1', '法兰盘车铣粗成形', '[{"machineCode":"M2","procTime":5},{"machineCode":"M1","procTime":6},{"machineCode":"M3","procTime":7}]'),
(7, 2, 2, 'FL02-O2', '圆周分度孔系钻镗', '[{"machineCode":"M3","procTime":6},{"machineCode":"M1","procTime":5},{"machineCode":"M2","procTime":7}]'),
(8, 2, 3, 'FL02-O3', '配合外圆与端面磨削', '[{"machineCode":"M5","procTime":6},{"machineCode":"M4","procTime":7},{"machineCode":"M8","procTime":8}]'),
(9, 2, 4, 'FL02-O4', '动平衡校验与精整', '[{"machineCode":"M8","procTime":4},{"machineCode":"M5","procTime":5}]'),
(10, 3, 1, 'EC03-O1', '端盖轮廓数控车削', '[{"machineCode":"M2","procTime":4},{"machineCode":"M1","procTime":5},{"machineCode":"M3","procTime":6}]'),
(11, 3, 2, 'EC03-O2', '散热筋与安装孔铣削', '[{"machineCode":"M1","procTime":6},{"machineCode":"M3","procTime":5},{"machineCode":"M6","procTime":7}]'),
(12, 3, 3, 'EC03-O3', '止口配合面精磨', '[{"machineCode":"M4","procTime":5},{"machineCode":"M5","procTime":4},{"machineCode":"M8","procTime":6}]'),
(13, 3, 4, 'EC03-O4', '同轴度检测与去毛刺', '[{"machineCode":"M8","procTime":3},{"machineCode":"M4","procTime":4}]'),
(14, 4, 1, 'VL04-O1', '阀块六面基准精铣', '[{"machineCode":"M3","procTime":6},{"machineCode":"M1","procTime":5},{"machineCode":"M2","procTime":7}]'),
(15, 4, 2, 'VL04-O2', '多向交叉油道镗铣', '[{"machineCode":"M3","procTime":8},{"machineCode":"M1","procTime":9},{"machineCode":"M2","procTime":10}]'),
(16, 4, 3, 'VL04-O3', '精密节流槽线切割', '[{"machineCode":"M6","procTime":9},{"machineCode":"M1","procTime":10}]'),
(17, 4, 4, 'VL04-O4', '主阀孔与密封面磨削', '[{"machineCode":"M4","procTime":7},{"machineCode":"M5","procTime":6},{"machineCode":"M6","procTime":8}]'),
(18, 4, 5, 'VL04-O5', '流道精度三坐标复检', '[{"machineCode":"M8","procTime":4},{"machineCode":"M4","procTime":5}]'),
(19, 5, 1, 'FS05-O1', '薄壁杯坯精密车削', '[{"machineCode":"M2","procTime":6},{"machineCode":"M1","procTime":7}]'),
(20, 5, 2, 'FS05-O2', '微模数外齿滚齿加工', '[{"machineCode":"M7","procTime":8},{"machineCode":"M6","procTime":9},{"machineCode":"M1","procTime":10}]'),
(21, 5, 3, 'FS05-O3', '齿面与内孔精磨修形', '[{"machineCode":"M5","procTime":7},{"machineCode":"M4","procTime":8},{"machineCode":"M7","procTime":9}]'),
(22, 5, 4, 'FS05-O4', '齿形误差综合检测', '[{"machineCode":"M8","procTime":4},{"machineCode":"M7","procTime":5}]'),
(23, 6, 1, 'EV06-O1', '阶梯轴坯车铣粗加工', '[{"machineCode":"M2","procTime":6},{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":8}]'),
(24, 6, 2, 'EV06-O2', '斜齿轮齿形滚齿切削', '[{"machineCode":"M7","procTime":7},{"machineCode":"M1","procTime":9},{"machineCode":"M3","procTime":8}]'),
(25, 6, 3, 'EV06-O3', '花键键槽慢走丝精加工', '[{"machineCode":"M6","procTime":6},{"machineCode":"M7","procTime":7},{"machineCode":"M2","procTime":8}]'),
(26, 6, 4, 'EV06-O4', '轴颈外圆精密磨削', '[{"machineCode":"M5","procTime":5},{"machineCode":"M4","procTime":6},{"machineCode":"M8","procTime":7}]'),
(27, 6, 5, 'EV06-O5', '三坐标精检与终整', '[{"machineCode":"M8","procTime":4},{"machineCode":"M5","procTime":5}]'),
(28, 7, 1, 'NS07-O1', '基体外形卧式粗铣', '[{"machineCode":"M3","procTime":5},{"machineCode":"M1","procTime":6},{"machineCode":"M2","procTime":7}]'),
(29, 7, 2, 'NS07-O2', '精密螺母安装孔镗削', '[{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":6},{"machineCode":"M2","procTime":8}]'),
(30, 7, 3, 'NS07-O3', '基准安装面平面精磨', '[{"machineCode":"M4","procTime":5},{"machineCode":"M5","procTime":6},{"machineCode":"M6","procTime":7}]'),
(31, 7, 4, 'NS07-O4', '垂直度三坐标精检', '[{"machineCode":"M8","procTime":3},{"machineCode":"M4","procTime":4}]'),
(32, 8, 1, 'IM08-O1', '轮毂与流道五轴粗铣', '[{"machineCode":"M1","procTime":8},{"machineCode":"M2","procTime":9},{"machineCode":"M3","procTime":10}]'),
(33, 8, 2, 'IM08-O2', '叶片曲面五轴精铣', '[{"machineCode":"M1","procTime":9},{"machineCode":"M6","procTime":10},{"machineCode":"M2","procTime":10}]'),
(34, 8, 3, 'IM08-O3', '轴孔精磨与键槽线割', '[{"machineCode":"M6","procTime":6},{"machineCode":"M5","procTime":7},{"machineCode":"M4","procTime":8}]'),
(35, 8, 4, 'IM08-O4', '叶型轮廓检测与动平衡', '[{"machineCode":"M8","procTime":5},{"machineCode":"M5","procTime":6}]'),
(36, 9, 1, 'RG09-O1', '环坯数控车铣加工', '[{"machineCode":"M2","procTime":6},{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":8}]'),
(37, 9, 2, 'RG09-O2', '精密内齿滚插成形', '[{"machineCode":"M7","procTime":9},{"machineCode":"M6","procTime":10},{"machineCode":"M1","procTime":10}]'),
(38, 9, 3, 'RG09-O3', '齿圈端面双面精磨', '[{"machineCode":"M4","procTime":6},{"machineCode":"M5","procTime":7},{"machineCode":"M7","procTime":8}]'),
(39, 9, 4, 'RG09-O4', '齿距累积误差终检', '[{"machineCode":"M8","procTime":4},{"machineCode":"M7","procTime":5}]'),
(40, 10, 1, 'CP10-O1', '轴套车铣与定位孔加工', '[{"machineCode":"M2","procTime":5},{"machineCode":"M1","procTime":6},{"machineCode":"M3","procTime":6}]'),
(41, 10, 2, 'CP10-O2', '弹性膜片精密线切割', '[{"machineCode":"M6","procTime":7},{"machineCode":"M7","procTime":8},{"machineCode":"M4","procTime":9}]'),
(42, 10, 3, 'CP10-O3', '端面精磨与总成终检', '[{"machineCode":"M4","procTime":4},{"machineCode":"M5","procTime":5},{"machineCode":"M8","procTime":4}]');

-- 7. 初始化 20 笔默认仿真生产订单 (6 急单 RED / 6 关注 YELLOW / 8 正常 GREEN)
INSERT IGNORE INTO `production_order` (`id`, `order_no`, `customer_name`, `job_template_id`, `quantity`, `release_time`, `due_date`, `priority`, `priority_weight`, `status`, `benchmark_tag`) VALUES
(1, 'ORD-2026-001', '华东精密传动仿真客户', 1, 1, 0, 38, 'URGENT', 2.5, 'SCHEDULED', 'DEFAULT'),
(2, 'ORD-2026-002', '江南航空零部件示范厂', 2, 1, 0, 34, 'URGENT', 2.5, 'SCHEDULED', 'DEFAULT'),
(3, 'ORD-2026-003', '宁工智造装备仿真中心', 3, 1, 0, 42, 'NORMAL', 1.2, 'SCHEDULED', 'DEFAULT'),
(4, 'ORD-2026-004', '中航液压伺服模拟客户', 4, 1, 2, 44, 'URGENT', 2.5, 'SCHEDULED', 'DEFAULT'),
(5, 'ORD-2026-005', '苏南工业机器人关节仿真厂', 5, 1, 2, 46, 'NORMAL', 1.2, 'SCHEDULED', 'DEFAULT'),
(6, 'ORD-2026-006', '长三角新能源汽车电驱仿真厂', 6, 1, 4, 72, 'NORMAL', 1.0, 'SCHEDULED', 'DEFAULT'),
(7, 'ORD-2026-007', '钱塘精密机床功能部件示范线', 7, 1, 4, 48, 'NORMAL', 1.2, 'SCHEDULED', 'DEFAULT'),
(8, 'ORD-2026-008', '沪宁高端流体机械仿真中心', 8, 1, 5, 48, 'URGENT', 2.0, 'SCHEDULED', 'DEFAULT'),
(9, 'ORD-2026-009', '江淮智能减速装备模拟客户', 9, 1, 6, 76, 'NORMAL', 1.0, 'SCHEDULED', 'DEFAULT'),
(10, 'ORD-2026-010', '太湖精密传动检测示范基地', 10, 1, 6, 50, 'NORMAL', 1.0, 'SCHEDULED', 'DEFAULT'),
(11, 'ORD-2026-011', '华东精密传动仿真客户', 6, 1, 8, 54, 'URGENT', 2.5, 'SCHEDULED', 'DEFAULT'),
(12, 'ORD-2026-012', '宁工智造装备仿真中心', 1, 1, 8, 80, 'NORMAL', 1.0, 'SCHEDULED', 'DEFAULT'),
(13, 'ORD-2026-013', '江南航空零部件示范厂', 4, 1, 10, 55, 'NORMAL', 1.5, 'SCHEDULED', 'DEFAULT'),
(14, 'ORD-2026-014', '苏南工业机器人关节仿真厂', 5, 1, 10, 56, 'URGENT', 2.0, 'SCHEDULED', 'DEFAULT'),
(15, 'ORD-2026-015', '长三角新能源汽车电驱仿真厂', 2, 1, 12, 82, 'NORMAL', 1.0, 'SCHEDULED', 'DEFAULT'),
(16, 'ORD-2026-016', '钱塘精密机床功能部件示范线', 7, 1, 12, 57, 'NORMAL', 1.2, 'SCHEDULED', 'DEFAULT'),
(17, 'ORD-2026-017', '沪宁高端流体机械仿真中心', 8, 1, 14, 86, 'NORMAL', 1.0, 'SCHEDULED', 'DEFAULT'),
(18, 'ORD-2026-018', '中航液压伺服模拟客户', 3, 1, 15, 84, 'NORMAL', 1.0, 'SCHEDULED', 'DEFAULT'),
(19, 'ORD-2026-019', '江淮智能减速装备模拟客户', 9, 1, 16, 90, 'NORMAL', 1.0, 'SCHEDULED', 'DEFAULT'),
(20, 'ORD-2026-020', '太湖精密传动检测示范基地', 10, 1, 18, 92, 'NORMAL', 1.0, 'SCHEDULED', 'DEFAULT');

-- 8. 初始化预置 IGA 基准排产方案 (启动后仪表盘与交互甘特图即可展示)
INSERT IGNORE INTO `schedule_plan` (`id`, `plan_code`, `plan_name`, `plan_type`, `algorithm`, `benchmark_tag`, `parent_plan_id`, `makespan`, `total_tardiness`, `machine_utilization`, `load_std_dev`, `disruption_rate`, `weighted_objective`, `solve_time_ms`, `params_json`, `convergence_json`, `status`, `created_by`) VALUES
(1, 'PLN-2026-INIT-IGA', '默认仿真车间初始IGA基准方案', 'STATIC', 'IGA', 'DEFAULT', NULL, 97.0, 141.6, 62.24, 4.95, 0.0, 0.5443, 1255.81, '{"benchmarkTag":"DEFAULT","algorithm":"IGA","planName":"默认仿真车间初始IGA基准方案","weights":{"w1Makespan":0.5,"w2Tardiness":0.3,"w3LoadBalance":0.2,"w4Stability":0.35},"gaParams":{"popSize":50,"generations":60,"eliteSize":4,"seed":42}}', '[{"generation":0,"best_fitness":0.7428,"avg_fitness":1.0631,"best_makespan":112.0},{"generation":1,"best_fitness":0.7326,"avg_fitness":0.8807,"best_makespan":111.0},{"generation":2,"best_fitness":0.7326,"avg_fitness":0.8121,"best_makespan":111.0},{"generation":3,"best_fitness":0.7148,"avg_fitness":0.7902,"best_makespan":111.0},{"generation":4,"best_fitness":0.7129,"avg_fitness":0.7571,"best_makespan":109.0},{"generation":5,"best_fitness":0.6473,"avg_fitness":0.735,"best_makespan":104.0},{"generation":6,"best_fitness":0.6449,"avg_fitness":0.7413,"best_makespan":104.0},{"generation":7,"best_fitness":0.624,"avg_fitness":0.6982,"best_makespan":105.0},{"generation":8,"best_fitness":0.624,"avg_fitness":0.6735,"best_makespan":105.0},{"generation":9,"best_fitness":0.624,"avg_fitness":0.6612,"best_makespan":105.0},{"generation":10,"best_fitness":0.6184,"avg_fitness":0.6414,"best_makespan":104.0},{"generation":11,"best_fitness":0.6175,"avg_fitness":0.6287,"best_makespan":104.0},{"generation":12,"best_fitness":0.6125,"avg_fitness":0.6332,"best_makespan":104.0},{"generation":13,"best_fitness":0.6125,"avg_fitness":0.6271,"best_makespan":104.0},{"generation":14,"best_fitness":0.6125,"avg_fitness":0.6214,"best_makespan":104.0},{"generation":15,"best_fitness":0.6121,"avg_fitness":0.6197,"best_makespan":104.0},{"generation":16,"best_fitness":0.6121,"avg_fitness":0.6137,"best_makespan":104.0},{"generation":17,"best_fitness":0.5891,"avg_fitness":0.6171,"best_makespan":102.0},{"generation":18,"best_fitness":0.5891,"avg_fitness":0.6246,"best_makespan":102.0},{"generation":19,"best_fitness":0.5666,"avg_fitness":0.6324,"best_makespan":98.0},{"generation":20,"best_fitness":0.5642,"avg_fitness":0.6159,"best_makespan":98.0},{"generation":21,"best_fitness":0.5642,"avg_fitness":0.6031,"best_makespan":98.0},{"generation":22,"best_fitness":0.5642,"avg_fitness":0.5874,"best_makespan":98.0},{"generation":23,"best_fitness":0.5642,"avg_fitness":0.5722,"best_makespan":98.0},{"generation":24,"best_fitness":0.5642,"avg_fitness":0.5673,"best_makespan":98.0},{"generation":25,"best_fitness":0.5534,"avg_fitness":0.5747,"best_makespan":98.0},{"generation":26,"best_fitness":0.5503,"avg_fitness":0.5827,"best_makespan":98.0},{"generation":27,"best_fitness":0.549,"avg_fitness":0.5763,"best_makespan":98.0},{"generation":28,"best_fitness":0.549,"avg_fitness":0.5647,"best_makespan":98.0},{"generation":29,"best_fitness":0.549,"avg_fitness":0.5624,"best_makespan":98.0},{"generation":30,"best_fitness":0.5481,"avg_fitness":0.5626,"best_makespan":97.0},{"generation":31,"best_fitness":0.5481,"avg_fitness":0.5636,"best_makespan":97.0},{"generation":32,"best_fitness":0.5481,"avg_fitness":0.5579,"best_makespan":97.0},{"generation":33,"best_fitness":0.5481,"avg_fitness":0.5582,"best_makespan":97.0},{"generation":34,"best_fitness":0.5481,"avg_fitness":0.5618,"best_makespan":97.0},{"generation":35,"best_fitness":0.5481,"avg_fitness":0.559,"best_makespan":97.0},{"generation":36,"best_fitness":0.547,"avg_fitness":0.5649,"best_makespan":97.0},{"generation":37,"best_fitness":0.5462,"avg_fitness":0.5575,"best_makespan":97.0},{"generation":38,"best_fitness":0.5462,"avg_fitness":0.5594,"best_makespan":97.0},{"generation":39,"best_fitness":0.5462,"avg_fitness":0.555,"best_makespan":97.0},{"generation":40,"best_fitness":0.5443,"avg_fitness":0.5502,"best_makespan":97.0},{"generation":41,"best_fitness":0.5443,"avg_fitness":0.5541,"best_makespan":97.0},{"generation":42,"best_fitness":0.5443,"avg_fitness":0.5617,"best_makespan":97.0},{"generation":43,"best_fitness":0.5443,"avg_fitness":0.5566,"best_makespan":97.0},{"generation":44,"best_fitness":0.5443,"avg_fitness":0.5558,"best_makespan":97.0},{"generation":45,"best_fitness":0.5443,"avg_fitness":0.5559,"best_makespan":97.0},{"generation":46,"best_fitness":0.5443,"avg_fitness":0.5516,"best_makespan":97.0},{"generation":47,"best_fitness":0.5443,"avg_fitness":0.5684,"best_makespan":97.0},{"generation":48,"best_fitness":0.5443,"avg_fitness":0.5565,"best_makespan":97.0},{"generation":49,"best_fitness":0.5443,"avg_fitness":0.5585,"best_makespan":97.0},{"generation":50,"best_fitness":0.5443,"avg_fitness":0.5634,"best_makespan":97.0},{"generation":51,"best_fitness":0.5443,"avg_fitness":0.5572,"best_makespan":97.0},{"generation":52,"best_fitness":0.5443,"avg_fitness":0.5644,"best_makespan":97.0},{"generation":53,"best_fitness":0.5443,"avg_fitness":0.5639,"best_makespan":97.0},{"generation":54,"best_fitness":0.5443,"avg_fitness":0.5574,"best_makespan":97.0},{"generation":55,"best_fitness":0.5443,"avg_fitness":0.5588,"best_makespan":97.0},{"generation":56,"best_fitness":0.5443,"avg_fitness":0.5605,"best_makespan":97.0},{"generation":57,"best_fitness":0.5443,"avg_fitness":0.5722,"best_makespan":97.0},{"generation":58,"best_fitness":0.5443,"avg_fitness":0.5578,"best_makespan":97.0},{"generation":59,"best_fitness":0.5443,"avg_fitness":0.5554,"best_makespan":97.0},{"generation":60,"best_fitness":0.5443,"avg_fitness":0.5715,"best_makespan":97.0}]', 'PUBLISHED', 'scheduler');

-- 9. 初始化预置 IGA 基准排产工序明细 (84 道工序，100% 零冲突合法)
INSERT IGNORE INTO `schedule_task` (`id`, `plan_id`, `order_id`, `order_no`, `job_code`, `op_index`, `op_name`, `machine_id`, `machine_code`, `start_time`, `end_time`, `proc_time`, `priority_weight`, `due_date`, `locked`, `changed_flag`, `prev_machine_code`, `prev_start_time`, `candidate_machines_json`) VALUES
(1, 1, 2, 'ORD-2026-002', 'PART-FLANGE-02', 1, '法兰盘车铣粗成形', 2, 'M2', 0.0, 5.0, 5.0, 2.5, 34.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":5},{"machineCode":"M1","procTime":6},{"machineCode":"M3","procTime":7}]'),
(2, 1, 1, 'ORD-2026-001', 'PART-GEARBOX-01', 1, '箱体基准面粗铣', 3, 'M3', 0.0, 4.0, 4.0, 2.5, 38.0, 0, 0, NULL, NULL, '[{"machineCode":"M1","procTime":5},{"machineCode":"M3","procTime":4},{"machineCode":"M2","procTime":6}]'),
(3, 1, 4, 'ORD-2026-004', 'PART-VALVE-04', 1, '阀块六面基准精铣', 1, 'M1', 2.0, 7.0, 5.0, 2.5, 44.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":6},{"machineCode":"M1","procTime":5},{"machineCode":"M2","procTime":7}]'),
(4, 1, 10, 'ORD-2026-010', 'PART-COUPLING-10', 1, '轴套车铣与定位孔加工', 2, 'M2', 6.0, 11.0, 5.0, 1.0, 50.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":5},{"machineCode":"M1","procTime":6},{"machineCode":"M3","procTime":6}]'),
(5, 1, 1, 'ORD-2026-001', 'PART-GEARBOX-01', 2, '轴承孔系精密镗削', 1, 'M1', 7.0, 15.0, 8.0, 2.5, 38.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":8},{"machineCode":"M2","procTime":9}]'),
(6, 1, 4, 'ORD-2026-004', 'PART-VALVE-04', 2, '多向交叉油道镗铣', 3, 'M3', 7.0, 15.0, 8.0, 2.5, 44.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":8},{"machineCode":"M1","procTime":9},{"machineCode":"M2","procTime":10}]'),
(7, 1, 3, 'ORD-2026-003', 'PART-ENDCAP-03', 1, '端盖轮廓数控车削', 2, 'M2', 11.0, 15.0, 4.0, 1.2, 42.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":4},{"machineCode":"M1","procTime":5},{"machineCode":"M3","procTime":6}]'),
(8, 1, 2, 'ORD-2026-002', 'PART-FLANGE-02', 2, '圆周分度孔系钻镗', 1, 'M1', 15.0, 20.0, 5.0, 2.5, 34.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":6},{"machineCode":"M1","procTime":5},{"machineCode":"M2","procTime":7}]'),
(9, 1, 18, 'ORD-2026-018', 'PART-ENDCAP-03', 1, '端盖轮廓数控车削', 2, 'M2', 15.0, 19.0, 4.0, 1.0, 84.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":4},{"machineCode":"M1","procTime":5},{"machineCode":"M3","procTime":6}]'),
(10, 1, 3, 'ORD-2026-003', 'PART-ENDCAP-03', 2, '散热筋与安装孔铣削', 3, 'M3', 15.0, 20.0, 5.0, 1.2, 42.0, 0, 0, NULL, NULL, '[{"machineCode":"M1","procTime":6},{"machineCode":"M3","procTime":5},{"machineCode":"M6","procTime":7}]'),
(11, 1, 4, 'ORD-2026-004', 'PART-VALVE-04', 3, '精密节流槽线切割', 6, 'M6', 15.0, 24.0, 9.0, 2.5, 44.0, 0, 0, NULL, NULL, '[{"machineCode":"M6","procTime":9},{"machineCode":"M1","procTime":10}]'),
(12, 1, 1, 'ORD-2026-001', 'PART-GEARBOX-01', 3, '内腔齿圈慢走丝精割', 7, 'M7', 15.0, 22.0, 7.0, 2.5, 38.0, 0, 0, NULL, NULL, '[{"machineCode":"M6","procTime":8},{"machineCode":"M7","procTime":7},{"machineCode":"M1","procTime":9}]'),
(13, 1, 11, 'ORD-2026-011', 'PART-EVSHAFT-06', 1, '阶梯轴坯车铣粗加工', 2, 'M2', 19.0, 25.0, 6.0, 2.5, 54.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":6},{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":8}]'),
(14, 1, 8, 'ORD-2026-008', 'PART-IMPELLER-08', 1, '轮毂与流道五轴粗铣', 1, 'M1', 20.0, 28.0, 8.0, 2.0, 48.0, 0, 0, NULL, NULL, '[{"machineCode":"M1","procTime":8},{"machineCode":"M2","procTime":9},{"machineCode":"M3","procTime":10}]'),
(15, 1, 12, 'ORD-2026-012', 'PART-GEARBOX-01', 1, '箱体基准面粗铣', 3, 'M3', 20.0, 24.0, 4.0, 1.0, 80.0, 0, 0, NULL, NULL, '[{"machineCode":"M1","procTime":5},{"machineCode":"M3","procTime":4},{"machineCode":"M2","procTime":6}]'),
(16, 1, 2, 'ORD-2026-002', 'PART-FLANGE-02', 3, '配合外圆与端面磨削', 5, 'M5', 20.0, 26.0, 6.0, 2.5, 34.0, 0, 0, NULL, NULL, '[{"machineCode":"M5","procTime":6},{"machineCode":"M4","procTime":7},{"machineCode":"M8","procTime":8}]'),
(17, 1, 1, 'ORD-2026-001', 'PART-GEARBOX-01', 4, '端面精密平面磨削', 4, 'M4', 22.0, 27.0, 5.0, 2.5, 38.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":5},{"machineCode":"M5","procTime":6},{"machineCode":"M8","procTime":7}]'),
(18, 1, 10, 'ORD-2026-010', 'PART-COUPLING-10', 2, '弹性膜片精密线切割', 6, 'M6', 24.0, 31.0, 7.0, 1.0, 50.0, 0, 0, NULL, NULL, '[{"machineCode":"M6","procTime":7},{"machineCode":"M7","procTime":8},{"machineCode":"M4","procTime":9}]'),
(19, 1, 11, 'ORD-2026-011', 'PART-EVSHAFT-06', 2, '斜齿轮齿形滚齿切削', 7, 'M7', 25.0, 32.0, 7.0, 2.5, 54.0, 0, 0, NULL, NULL, '[{"machineCode":"M7","procTime":7},{"machineCode":"M1","procTime":9},{"machineCode":"M3","procTime":8}]'),
(20, 1, 4, 'ORD-2026-004', 'PART-VALVE-04', 4, '主阀孔与密封面磨削', 5, 'M5', 26.0, 32.0, 6.0, 2.5, 44.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":7},{"machineCode":"M5","procTime":6},{"machineCode":"M6","procTime":8}]'),
(21, 1, 2, 'ORD-2026-002', 'PART-FLANGE-02', 4, '动平衡校验与精整', 8, 'M8', 26.0, 30.0, 4.0, 2.5, 34.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M5","procTime":5}]'),
(22, 1, 14, 'ORD-2026-014', 'PART-FLEXSPLINE-05', 1, '薄壁杯坯精密车削', 1, 'M1', 28.0, 35.0, 7.0, 2.0, 56.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":6},{"machineCode":"M1","procTime":7}]'),
(23, 1, 8, 'ORD-2026-008', 'PART-IMPELLER-08', 2, '叶片曲面五轴精铣', 2, 'M2', 28.0, 38.0, 10.0, 2.0, 48.0, 0, 0, NULL, NULL, '[{"machineCode":"M1","procTime":9},{"machineCode":"M6","procTime":10},{"machineCode":"M2","procTime":10}]'),
(24, 1, 18, 'ORD-2026-018', 'PART-ENDCAP-03', 2, '散热筋与安装孔铣削', 3, 'M3', 30.0, 35.0, 5.0, 1.0, 84.0, 0, 0, NULL, NULL, '[{"machineCode":"M1","procTime":6},{"machineCode":"M3","procTime":5},{"machineCode":"M6","procTime":7}]'),
(25, 1, 1, 'ORD-2026-001', 'PART-GEARBOX-01', 5, '三坐标形位检测精整', 8, 'M8', 30.0, 34.0, 4.0, 2.5, 38.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M4","procTime":5}]'),
(26, 1, 10, 'ORD-2026-010', 'PART-COUPLING-10', 3, '端面精磨与总成终检', 4, 'M4', 31.0, 35.0, 4.0, 1.0, 50.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":4},{"machineCode":"M5","procTime":5},{"machineCode":"M8","procTime":4}]'),
(27, 1, 3, 'ORD-2026-003', 'PART-ENDCAP-03', 3, '止口配合面精磨', 5, 'M5', 32.0, 36.0, 4.0, 1.2, 42.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":5},{"machineCode":"M5","procTime":4},{"machineCode":"M8","procTime":6}]'),
(28, 1, 11, 'ORD-2026-011', 'PART-EVSHAFT-06', 3, '花键键槽慢走丝精加工', 6, 'M6', 32.0, 38.0, 6.0, 2.5, 54.0, 0, 0, NULL, NULL, '[{"machineCode":"M6","procTime":6},{"machineCode":"M7","procTime":7},{"machineCode":"M2","procTime":8}]'),
(29, 1, 4, 'ORD-2026-004', 'PART-VALVE-04', 5, '流道精度三坐标复检', 8, 'M8', 34.0, 38.0, 4.0, 2.5, 44.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M4","procTime":5}]'),
(30, 1, 13, 'ORD-2026-013', 'PART-VALVE-04', 1, '阀块六面基准精铣', 1, 'M1', 35.0, 40.0, 5.0, 1.5, 55.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":6},{"machineCode":"M1","procTime":5},{"machineCode":"M2","procTime":7}]'),
(31, 1, 7, 'ORD-2026-007', 'PART-NUTSEAT-07', 1, '基体外形卧式粗铣', 3, 'M3', 35.0, 40.0, 5.0, 1.2, 48.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":5},{"machineCode":"M1","procTime":6},{"machineCode":"M2","procTime":7}]'),
(32, 1, 14, 'ORD-2026-014', 'PART-FLEXSPLINE-05', 2, '微模数外齿滚齿加工', 7, 'M7', 35.0, 43.0, 8.0, 2.0, 56.0, 0, 0, NULL, NULL, '[{"machineCode":"M7","procTime":8},{"machineCode":"M6","procTime":9},{"machineCode":"M1","procTime":10}]'),
(33, 1, 3, 'ORD-2026-003', 'PART-ENDCAP-03', 4, '同轴度检测与去毛刺', 4, 'M4', 36.0, 40.0, 4.0, 1.2, 42.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":3},{"machineCode":"M4","procTime":4}]'),
(34, 1, 5, 'ORD-2026-005', 'PART-FLEXSPLINE-05', 1, '薄壁杯坯精密车削', 2, 'M2', 38.0, 44.0, 6.0, 1.2, 46.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":6},{"machineCode":"M1","procTime":7}]'),
(35, 1, 8, 'ORD-2026-008', 'PART-IMPELLER-08', 3, '轴孔精磨与键槽线割', 6, 'M6', 38.0, 44.0, 6.0, 2.0, 48.0, 0, 0, NULL, NULL, '[{"machineCode":"M6","procTime":6},{"machineCode":"M5","procTime":7},{"machineCode":"M4","procTime":8}]'),
(36, 1, 7, 'ORD-2026-007', 'PART-NUTSEAT-07', 2, '精密螺母安装孔镗削', 1, 'M1', 40.0, 46.0, 6.0, 1.2, 48.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":6},{"machineCode":"M2","procTime":8}]'),
(37, 1, 13, 'ORD-2026-013', 'PART-VALVE-04', 2, '多向交叉油道镗铣', 3, 'M3', 40.0, 48.0, 8.0, 1.5, 55.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":8},{"machineCode":"M1","procTime":9},{"machineCode":"M2","procTime":10}]'),
(38, 1, 18, 'ORD-2026-018', 'PART-ENDCAP-03', 3, '止口配合面精磨', 4, 'M4', 40.0, 45.0, 5.0, 1.0, 84.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":5},{"machineCode":"M5","procTime":4},{"machineCode":"M8","procTime":6}]'),
(39, 1, 20, 'ORD-2026-020', 'PART-COUPLING-10', 1, '轴套车铣与定位孔加工', 2, 'M2', 44.0, 49.0, 5.0, 1.0, 92.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":5},{"machineCode":"M1","procTime":6},{"machineCode":"M3","procTime":6}]'),
(40, 1, 5, 'ORD-2026-005', 'PART-FLEXSPLINE-05', 2, '微模数外齿滚齿加工', 7, 'M7', 44.0, 52.0, 8.0, 1.2, 46.0, 0, 0, NULL, NULL, '[{"machineCode":"M7","procTime":8},{"machineCode":"M6","procTime":9},{"machineCode":"M1","procTime":10}]'),
(41, 1, 8, 'ORD-2026-008', 'PART-IMPELLER-08', 4, '叶型轮廓检测与动平衡', 8, 'M8', 44.0, 49.0, 5.0, 2.0, 48.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":5},{"machineCode":"M5","procTime":6}]'),
(42, 1, 17, 'ORD-2026-017', 'PART-IMPELLER-08', 1, '轮毂与流道五轴粗铣', 1, 'M1', 46.0, 54.0, 8.0, 1.0, 86.0, 0, 0, NULL, NULL, '[{"machineCode":"M1","procTime":8},{"machineCode":"M2","procTime":9},{"machineCode":"M3","procTime":10}]'),
(43, 1, 7, 'ORD-2026-007', 'PART-NUTSEAT-07', 3, '基准安装面平面精磨', 4, 'M4', 46.0, 51.0, 5.0, 1.2, 48.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":5},{"machineCode":"M5","procTime":6},{"machineCode":"M6","procTime":7}]'),
(44, 1, 11, 'ORD-2026-011', 'PART-EVSHAFT-06', 4, '轴颈外圆精密磨削', 5, 'M5', 46.0, 51.0, 5.0, 2.5, 54.0, 0, 0, NULL, NULL, '[{"machineCode":"M5","procTime":5},{"machineCode":"M4","procTime":6},{"machineCode":"M8","procTime":7}]'),
(45, 1, 16, 'ORD-2026-016', 'PART-NUTSEAT-07', 1, '基体外形卧式粗铣', 3, 'M3', 48.0, 53.0, 5.0, 1.2, 57.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":5},{"machineCode":"M1","procTime":6},{"machineCode":"M2","procTime":7}]'),
(46, 1, 13, 'ORD-2026-013', 'PART-VALVE-04', 3, '精密节流槽线切割', 6, 'M6', 48.0, 57.0, 9.0, 1.5, 55.0, 0, 0, NULL, NULL, '[{"machineCode":"M6","procTime":9},{"machineCode":"M1","procTime":10}]'),
(47, 1, 6, 'ORD-2026-006', 'PART-EVSHAFT-06', 1, '阶梯轴坯车铣粗加工', 2, 'M2', 49.0, 55.0, 6.0, 1.0, 72.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":6},{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":8}]'),
(48, 1, 7, 'ORD-2026-007', 'PART-NUTSEAT-07', 4, '垂直度三坐标精检', 4, 'M4', 51.0, 55.0, 4.0, 1.2, 48.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":3},{"machineCode":"M4","procTime":4}]'),
(49, 1, 14, 'ORD-2026-014', 'PART-FLEXSPLINE-05', 3, '齿面与内孔精磨修形', 5, 'M5', 51.0, 58.0, 7.0, 2.0, 56.0, 0, 0, NULL, NULL, '[{"machineCode":"M5","procTime":7},{"machineCode":"M4","procTime":8},{"machineCode":"M7","procTime":9}]'),
(50, 1, 11, 'ORD-2026-011', 'PART-EVSHAFT-06', 5, '三坐标精检与终整', 8, 'M8', 51.0, 55.0, 4.0, 2.5, 54.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M5","procTime":5}]'),
(51, 1, 16, 'ORD-2026-016', 'PART-NUTSEAT-07', 2, '精密螺母安装孔镗削', 1, 'M1', 54.0, 60.0, 6.0, 1.2, 57.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":6},{"machineCode":"M2","procTime":8}]'),
(52, 1, 9, 'ORD-2026-009', 'PART-RINGGEAR-09', 1, '环坯数控车铣加工', 2, 'M2', 55.0, 61.0, 6.0, 1.0, 76.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":6},{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":8}]'),
(53, 1, 6, 'ORD-2026-006', 'PART-EVSHAFT-06', 2, '斜齿轮齿形滚齿切削', 3, 'M3', 55.0, 63.0, 8.0, 1.0, 72.0, 0, 0, NULL, NULL, '[{"machineCode":"M7","procTime":7},{"machineCode":"M1","procTime":9},{"machineCode":"M3","procTime":8}]'),
(54, 1, 18, 'ORD-2026-018', 'PART-ENDCAP-03', 4, '同轴度检测与去毛刺', 8, 'M8', 55.0, 58.0, 3.0, 1.0, 84.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":3},{"machineCode":"M4","procTime":4}]'),
(55, 1, 17, 'ORD-2026-017', 'PART-IMPELLER-08', 2, '叶片曲面五轴精铣', 6, 'M6', 57.0, 67.0, 10.0, 1.0, 86.0, 0, 0, NULL, NULL, '[{"machineCode":"M1","procTime":9},{"machineCode":"M6","procTime":10},{"machineCode":"M2","procTime":10}]'),
(56, 1, 13, 'ORD-2026-013', 'PART-VALVE-04', 4, '主阀孔与密封面磨削', 5, 'M5', 58.0, 64.0, 6.0, 1.5, 55.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":7},{"machineCode":"M5","procTime":6},{"machineCode":"M6","procTime":8}]'),
(57, 1, 14, 'ORD-2026-014', 'PART-FLEXSPLINE-05', 4, '齿形误差综合检测', 8, 'M8', 58.0, 62.0, 4.0, 2.0, 56.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M7","procTime":5}]'),
(58, 1, 16, 'ORD-2026-016', 'PART-NUTSEAT-07', 3, '基准安装面平面精磨', 4, 'M4', 60.0, 65.0, 5.0, 1.2, 57.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":5},{"machineCode":"M5","procTime":6},{"machineCode":"M6","procTime":7}]'),
(59, 1, 19, 'ORD-2026-019', 'PART-RINGGEAR-09', 1, '环坯数控车铣加工', 2, 'M2', 61.0, 67.0, 6.0, 1.0, 90.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":6},{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":8}]'),
(60, 1, 9, 'ORD-2026-009', 'PART-RINGGEAR-09', 2, '精密内齿滚插成形', 7, 'M7', 62.0, 71.0, 9.0, 1.0, 76.0, 0, 0, NULL, NULL, '[{"machineCode":"M7","procTime":9},{"machineCode":"M6","procTime":10},{"machineCode":"M1","procTime":10}]'),
(61, 1, 12, 'ORD-2026-012', 'PART-GEARBOX-01', 2, '轴承孔系精密镗削', 3, 'M3', 63.0, 70.0, 7.0, 1.0, 80.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":7},{"machineCode":"M1","procTime":8},{"machineCode":"M2","procTime":9}]'),
(62, 1, 5, 'ORD-2026-005', 'PART-FLEXSPLINE-05', 3, '齿面与内孔精磨修形', 5, 'M5', 64.0, 71.0, 7.0, 1.2, 46.0, 0, 0, NULL, NULL, '[{"machineCode":"M5","procTime":7},{"machineCode":"M4","procTime":8},{"machineCode":"M7","procTime":9}]'),
(63, 1, 13, 'ORD-2026-013', 'PART-VALVE-04', 5, '流道精度三坐标复检', 8, 'M8', 64.0, 68.0, 4.0, 1.5, 55.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M4","procTime":5}]'),
(64, 1, 16, 'ORD-2026-016', 'PART-NUTSEAT-07', 4, '垂直度三坐标精检', 4, 'M4', 65.0, 69.0, 4.0, 1.2, 57.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":3},{"machineCode":"M4","procTime":4}]'),
(65, 1, 15, 'ORD-2026-015', 'PART-FLANGE-02', 1, '法兰盘车铣粗成形', 2, 'M2', 67.0, 72.0, 5.0, 1.0, 82.0, 0, 0, NULL, NULL, '[{"machineCode":"M2","procTime":5},{"machineCode":"M1","procTime":6},{"machineCode":"M3","procTime":7}]'),
(66, 1, 6, 'ORD-2026-006', 'PART-EVSHAFT-06', 3, '花键键槽慢走丝精加工', 6, 'M6', 67.0, 73.0, 6.0, 1.0, 72.0, 0, 0, NULL, NULL, '[{"machineCode":"M6","procTime":6},{"machineCode":"M7","procTime":7},{"machineCode":"M2","procTime":8}]'),
(67, 1, 9, 'ORD-2026-009', 'PART-RINGGEAR-09', 3, '齿圈端面双面精磨', 4, 'M4', 71.0, 77.0, 6.0, 1.0, 76.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":6},{"machineCode":"M5","procTime":7},{"machineCode":"M7","procTime":8}]'),
(68, 1, 12, 'ORD-2026-012', 'PART-GEARBOX-01', 3, '内腔齿圈慢走丝精割', 7, 'M7', 71.0, 78.0, 7.0, 1.0, 80.0, 0, 0, NULL, NULL, '[{"machineCode":"M6","procTime":8},{"machineCode":"M7","procTime":7},{"machineCode":"M1","procTime":9}]'),
(69, 1, 5, 'ORD-2026-005', 'PART-FLEXSPLINE-05', 4, '齿形误差综合检测', 8, 'M8', 71.0, 75.0, 4.0, 1.2, 46.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M7","procTime":5}]'),
(70, 1, 15, 'ORD-2026-015', 'PART-FLANGE-02', 2, '圆周分度孔系钻镗', 1, 'M1', 72.0, 77.0, 5.0, 1.0, 82.0, 0, 0, NULL, NULL, '[{"machineCode":"M3","procTime":6},{"machineCode":"M1","procTime":5},{"machineCode":"M2","procTime":7}]'),
(71, 1, 6, 'ORD-2026-006', 'PART-EVSHAFT-06', 4, '轴颈外圆精密磨削', 5, 'M5', 73.0, 78.0, 5.0, 1.0, 72.0, 0, 0, NULL, NULL, '[{"machineCode":"M5","procTime":5},{"machineCode":"M4","procTime":6},{"machineCode":"M8","procTime":7}]'),
(72, 1, 20, 'ORD-2026-020', 'PART-COUPLING-10', 2, '弹性膜片精密线切割', 6, 'M6', 73.0, 80.0, 7.0, 1.0, 92.0, 0, 0, NULL, NULL, '[{"machineCode":"M6","procTime":7},{"machineCode":"M7","procTime":8},{"machineCode":"M4","procTime":9}]'),
(73, 1, 9, 'ORD-2026-009', 'PART-RINGGEAR-09', 4, '齿距累积误差终检', 8, 'M8', 77.0, 81.0, 4.0, 1.0, 76.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M7","procTime":5}]'),
(74, 1, 12, 'ORD-2026-012', 'PART-GEARBOX-01', 4, '端面精密平面磨削', 4, 'M4', 78.0, 83.0, 5.0, 1.0, 80.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":5},{"machineCode":"M5","procTime":6},{"machineCode":"M8","procTime":7}]'),
(75, 1, 6, 'ORD-2026-006', 'PART-EVSHAFT-06', 5, '三坐标精检与终整', 5, 'M5', 78.0, 83.0, 5.0, 1.0, 72.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M5","procTime":5}]'),
(76, 1, 19, 'ORD-2026-019', 'PART-RINGGEAR-09', 2, '精密内齿滚插成形', 7, 'M7', 78.0, 87.0, 9.0, 1.0, 90.0, 0, 0, NULL, NULL, '[{"machineCode":"M7","procTime":9},{"machineCode":"M6","procTime":10},{"machineCode":"M1","procTime":10}]'),
(77, 1, 17, 'ORD-2026-017', 'PART-IMPELLER-08', 3, '轴孔精磨与键槽线割', 6, 'M6', 80.0, 86.0, 6.0, 1.0, 86.0, 0, 0, NULL, NULL, '[{"machineCode":"M6","procTime":6},{"machineCode":"M5","procTime":7},{"machineCode":"M4","procTime":8}]'),
(78, 1, 20, 'ORD-2026-020', 'PART-COUPLING-10', 3, '端面精磨与总成终检', 4, 'M4', 83.0, 87.0, 4.0, 1.0, 92.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":4},{"machineCode":"M5","procTime":5},{"machineCode":"M8","procTime":4}]'),
(79, 1, 15, 'ORD-2026-015', 'PART-FLANGE-02', 3, '配合外圆与端面磨削', 5, 'M5', 83.0, 89.0, 6.0, 1.0, 82.0, 0, 0, NULL, NULL, '[{"machineCode":"M5","procTime":6},{"machineCode":"M4","procTime":7},{"machineCode":"M8","procTime":8}]'),
(80, 1, 12, 'ORD-2026-012', 'PART-GEARBOX-01', 5, '三坐标形位检测精整', 8, 'M8', 83.0, 87.0, 4.0, 1.0, 80.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M4","procTime":5}]'),
(81, 1, 19, 'ORD-2026-019', 'PART-RINGGEAR-09', 3, '齿圈端面双面精磨', 4, 'M4', 87.0, 93.0, 6.0, 1.0, 90.0, 0, 0, NULL, NULL, '[{"machineCode":"M4","procTime":6},{"machineCode":"M5","procTime":7},{"machineCode":"M7","procTime":8}]'),
(82, 1, 17, 'ORD-2026-017', 'PART-IMPELLER-08', 4, '叶型轮廓检测与动平衡', 8, 'M8', 87.0, 92.0, 5.0, 1.0, 86.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":5},{"machineCode":"M5","procTime":6}]'),
(83, 1, 15, 'ORD-2026-015', 'PART-FLANGE-02', 4, '动平衡校验与精整', 5, 'M5', 89.0, 94.0, 5.0, 1.0, 82.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M5","procTime":5}]'),
(84, 1, 19, 'ORD-2026-019', 'PART-RINGGEAR-09', 4, '齿距累积误差终检', 8, 'M8', 93.0, 97.0, 4.0, 1.0, 90.0, 0, 0, NULL, NULL, '[{"machineCode":"M8","procTime":4},{"machineCode":"M7","procTime":5}]');
