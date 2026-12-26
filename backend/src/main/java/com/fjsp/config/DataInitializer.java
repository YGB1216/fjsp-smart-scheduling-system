package com.fjsp.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fjsp.entity.*;
import com.fjsp.mapper.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * Ensures default RBAC demo accounts and initial discrete manufacturing simulation data exist
 * out-of-the-box on both H2 dev profile and fresh MySQL 8.0 databases.
 */
@Component
public class DataInitializer implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final SysUserMapper userMapper;
    private final WorkshopMapper workshopMapper;
    private final MachineMapper machineMapper;
    private final MachineUnavailableWindowMapper windowMapper;
    private final JobTemplateMapper jobTemplateMapper;
    private final ProcessOperationMapper opMapper;
    private final ProductionOrderMapper orderMapper;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(
            SysUserMapper userMapper,
            WorkshopMapper workshopMapper,
            MachineMapper machineMapper,
            MachineUnavailableWindowMapper windowMapper,
            JobTemplateMapper jobTemplateMapper,
            ProcessOperationMapper opMapper,
            ProductionOrderMapper orderMapper,
            PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.workshopMapper = workshopMapper;
        this.machineMapper = machineMapper;
        this.windowMapper = windowMapper;
        this.jobTemplateMapper = jobTemplateMapper;
        this.opMapper = opMapper;
        this.orderMapper = orderMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        initUsers();
        if (workshopMapper.selectCount(null) == 0) {
            initFactorySimulationData();
            log.info("Initialized default discrete manufacturing simulation workshop, machines, jobs, and orders.");
        }
    }

    private void initUsers() {
        ensureUser("admin", "admin123", "系统管理员", "ADMIN", "信息化与系统管理部", "admin@fjsp-demo.local");
        ensureUser("scheduler", "sched123", "张工(车间排产员)", "SCHEDULER", "生产计划与调度科", "scheduler@fjsp-demo.local");
        ensureUser("supervisor", "super123", "李主管(生产主管)", "SUPERVISOR", "精密机加车间", "supervisor@fjsp-demo.local");
    }

    private void ensureUser(String username, String rawPassword, String realName, String role, String dept, String email) {
        SysUser existing = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (existing == null) {
            SysUser u = new SysUser();
            u.setUsername(username);
            u.setPasswordHash(passwordEncoder.encode(rawPassword));
            u.setRealName(realName);
            u.setRole(role);
            u.setDepartment(dept);
            u.setEmail(email);
            u.setStatus("ACTIVE");
            u.setCreatedAt(LocalDateTime.now());
            userMapper.insert(u);
        } else if (!passwordEncoder.matches(rawPassword, existing.getPasswordHash())) {
            // Ensure demo credentials from README/login page always match BCrypt hash
            existing.setPasswordHash(passwordEncoder.encode(rawPassword));
            userMapper.updateById(existing);
        }
    }

    private void initFactorySimulationData() {
        Workshop ws1 = new Workshop();
        ws1.setCode("WS-01");
        ws1.setName("精密数控机加一车间");
        ws1.setManager("李建国");
        ws1.setShiftStart("08:00");
        ws1.setShiftEnd("20:00");
        ws1.setDescription("多品种小批量柔性离散加工示范车间(CNC/车铣复合/磨削)");
        ws1.setCreatedAt(LocalDateTime.now());
        workshopMapper.insert(ws1);

        Workshop ws2 = new Workshop();
        ws2.setCode("WS-02");
        ws2.setName("特种部件装配与精加工车间");
        ws2.setManager("王海峰");
        ws2.setShiftStart("08:00");
        ws2.setShiftEnd("22:00");
        ws2.setDescription("复杂壳体与轴类零件高柔性加工单元");
        ws2.setCreatedAt(LocalDateTime.now());
        workshopMapper.insert(ws2);

        Map<String, Long> machineIds = new HashMap<>();
        machineIds.put("M1", insertMachine(ws1.getId(), "M1", "五轴立式加工中心 #1", "加工中心", "柔性加工一线", "08:00-20:00", 180));
        machineIds.put("M2", insertMachine(ws1.getId(), "M2", "数控车铣复合中心 #2", "车铣复合", "柔性加工一线", "08:00-20:00", 160));
        machineIds.put("M3", insertMachine(ws1.getId(), "M3", "高速卧式铣床 #3", "数控铣床", "柔性加工一线", "08:00-20:00", 140));
        machineIds.put("M4", insertMachine(ws1.getId(), "M4", "精密数控外圆磨床 #4", "精密磨床", "柔性加工二线", "08:00-20:00", 150));
        machineIds.put("M5", insertMachine(ws1.getId(), "M5", "数控深孔钻镗床 #5", "钻镗设备", "柔性加工二线", "08:00-20:00", 130));
        machineIds.put("M6", insertMachine(ws2.getId(), "M6", "三坐标精检与终加工单元 #6", "精加工中心", "精密终加工线", "08:00-22:00", 170));

        insertWindow(machineIds.get("M3"), 20.0, 26.0, "MAINTENANCE", "例行主轴润滑与精度校准");
        insertWindow(machineIds.get("M5"), 32.0, 38.0, "MAINTENANCE", "冷却液系统预防性保养");

        Long j1 = insertJob("PART-GEAR-01", "行星减速器太阳轮", "4道柔性工序：粗车-滚齿-渗碳磨削-精检");
        insertOp(j1, 1, "G01-O1", "齿坯粗车", "[{\"machineCode\":\"M1\",\"procTime\":6},{\"machineCode\":\"M2\",\"procTime\":5},{\"machineCode\":\"M3\",\"procTime\":7}]");
        insertOp(j1, 2, "G01-O2", "精密滚齿铣削", "[{\"machineCode\":\"M1\",\"procTime\":8},{\"machineCode\":\"M3\",\"procTime\":6}]");
        insertOp(j1, 3, "G01-O3", "齿面精磨", "[{\"machineCode\":\"M4\",\"procTime\":7},{\"machineCode\":\"M6\",\"procTime\":9}]");
        insertOp(j1, 4, "G01-O4", "精度终检", "[{\"machineCode\":\"M6\",\"procTime\":4},{\"machineCode\":\"M4\",\"procTime\":5}]");

        Long j2 = insertJob("PART-SHAFT-02", "伺服电机高精度主轴", "5道柔性工序：下料车削-键槽铣削-深孔钻-精磨-动平衡");
        insertOp(j2, 1, "S02-O1", "轴坯数控车削", "[{\"machineCode\":\"M2\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":8}]");
        insertOp(j2, 2, "S02-O2", "键槽精密铣削", "[{\"machineCode\":\"M3\",\"procTime\":6},{\"machineCode\":\"M1\",\"procTime\":5}]");
        insertOp(j2, 3, "S02-O3", "中心冷却深孔钻", "[{\"machineCode\":\"M5\",\"procTime\":9},{\"machineCode\":\"M2\",\"procTime\":11}]");
        insertOp(j2, 4, "S02-O4", "外圆精密磨削", "[{\"machineCode\":\"M4\",\"procTime\":6},{\"machineCode\":\"M6\",\"procTime\":7}]");
        insertOp(j2, 5, "S02-O5", "动平衡与终加工", "[{\"machineCode\":\"M6\",\"procTime\":5},{\"machineCode\":\"M1\",\"procTime\":6}]");

        Long j3 = insertJob("PART-HOUSING-03", "机器人关节谐波壳体", "5道柔性工序：面铣-粗镗-五轴精铣-钻攻-终检");
        insertOp(j3, 1, "H03-O1", "壳体基准面铣", "[{\"machineCode\":\"M1\",\"procTime\":5},{\"machineCode\":\"M3\",\"procTime\":6}]");
        insertOp(j3, 2, "H03-O2", "轴承座粗镗", "[{\"machineCode\":\"M5\",\"procTime\":8},{\"machineCode\":\"M1\",\"procTime\":7}]");
        insertOp(j3, 3, "H03-O3", "五轴轮廓精铣", "[{\"machineCode\":\"M1\",\"procTime\":9},{\"machineCode\":\"M2\",\"procTime\":10},{\"machineCode\":\"M3\",\"procTime\":11}]");
        insertOp(j3, 4, "H03-O4", "端面孔系钻攻", "[{\"machineCode\":\"M5\",\"procTime\":5},{\"machineCode\":\"M3\",\"procTime\":6}]");
        insertOp(j3, 5, "H03-O5", "三坐标复检精修", "[{\"machineCode\":\"M6\",\"procTime\":5},{\"machineCode\":\"M4\",\"procTime\":6}]");

        Long j4 = insertJob("PART-VALVE-04", "液压比例阀体模块", "4道柔性工序：基准铣削-油道深孔钻-阀孔珩磨-精加工");
        insertOp(j4, 1, "V04-O1", "阀体六面基准铣", "[{\"machineCode\":\"M3\",\"procTime\":6},{\"machineCode\":\"M1\",\"procTime\":7}]");
        insertOp(j4, 2, "V04-O2", "交叉油道深孔钻", "[{\"machineCode\":\"M5\",\"procTime\":10},{\"machineCode\":\"M2\",\"procTime\":12}]");
        insertOp(j4, 3, "V04-O3", "主阀孔精磨珩磨", "[{\"machineCode\":\"M4\",\"procTime\":8},{\"machineCode\":\"M6\",\"procTime\":9}]");
        insertOp(j4, 4, "V04-O4", "密封面精加工", "[{\"machineCode\":\"M2\",\"procTime\":5},{\"machineCode\":\"M6\",\"procTime\":4}]");

        Long j5 = insertJob("PART-FLANGE-05", "航空级钛合金连接法兰", "4道柔性工序：数控车削-分度钻孔-端面精磨-三坐标检测");
        insertOp(j5, 1, "F05-O1", "法兰盘数控车削", "[{\"machineCode\":\"M2\",\"procTime\":6},{\"machineCode\":\"M1\",\"procTime\":7}]");
        insertOp(j5, 2, "F05-O2", "圆周均布孔钻铣", "[{\"machineCode\":\"M5\",\"procTime\":5},{\"machineCode\":\"M3\",\"procTime\":6},{\"machineCode\":\"M1\",\"procTime\":5}]");
        insertOp(j5, 3, "F05-O3", "配合端面精磨", "[{\"machineCode\":\"M4\",\"procTime\":6},{\"machineCode\":\"M6\",\"procTime\":7}]");
        insertOp(j5, 4, "F05-O4", "形位公差检测", "[{\"machineCode\":\"M6\",\"procTime\":4},{\"machineCode\":\"M4\",\"procTime\":5}]");

        Long j6 = insertJob("PART-BRACKET-06", "精密视觉模组支架", "4道柔性工序：型腔铣削-精密钻孔-去毛刺精铣-终检");
        insertOp(j6, 1, "B06-O1", "铝合金型腔粗铣", "[{\"machineCode\":\"M3\",\"procTime\":5},{\"machineCode\":\"M1\",\"procTime\":4}]");
        insertOp(j6, 2, "B06-O2", "精密定位销孔钻镗", "[{\"machineCode\":\"M5\",\"procTime\":6},{\"machineCode\":\"M2\",\"procTime\":7}]");
        insertOp(j6, 3, "B06-O3", "安装面精铣去毛刺", "[{\"machineCode\":\"M1\",\"procTime\":5},{\"machineCode\":\"M3\",\"procTime\":6}]");
        insertOp(j6, 4, "B06-O4", "光学基准面终检", "[{\"machineCode\":\"M6\",\"procTime\":4},{\"machineCode\":\"M4\",\"procTime\":5}]");

        insertOrder("ORD-2026-001", "华东机器人装备集团", j1, 0, 32, "URGENT", 2.5);
        insertOrder("ORD-2026-002", "新松自动化装备", j2, 0, 42, "NORMAL", 1.0);
        insertOrder("ORD-2026-003", "汇川精密驱动科技", j3, 0, 40, "URGENT", 2.5);
        insertOrder("ORD-2026-004", "三一液压控制系统", j4, 2, 46, "NORMAL", 1.0);
        insertOrder("ORD-2026-005", "中航精密结构件公司", j5, 0, 36, "URGENT", 2.0);
        insertOrder("ORD-2026-006", "大族视觉传感科技", j6, 4, 44, "NORMAL", 1.0);
        insertOrder("ORD-2026-007", "埃斯顿智能制造", j1, 3, 48, "NORMAL", 1.0);
        insertOrder("ORD-2026-008", "中联重科传动部", j2, 5, 52, "NORMAL", 1.2);
    }

    private Long insertMachine(Long wsId, String code, String name, String type, String line, String shift, int cost) {
        Machine m = new Machine();
        m.setWorkshopId(wsId);
        m.setCode(code);
        m.setName(name);
        m.setMachineType(type);
        m.setProductionLine(line);
        m.setWorkShift(shift);
        m.setStatus("NORMAL");
        m.setHourlyCost(BigDecimal.valueOf(cost));
        m.setBenchmarkTag("DEFAULT");
        m.setCreatedAt(LocalDateTime.now());
        machineMapper.insert(m);
        return m.getId();
    }

    private void insertWindow(Long machineId, double s, double e, String type, String reason) {
        MachineUnavailableWindow w = new MachineUnavailableWindow();
        w.setMachineId(machineId);
        w.setStartTime(s);
        w.setEndTime(e);
        w.setWindowType(type);
        w.setReason(reason);
        w.setCreatedAt(LocalDateTime.now());
        windowMapper.insert(w);
    }

    private Long insertJob(String code, String name, String desc) {
        JobTemplate j = new JobTemplate();
        j.setCode(code);
        j.setName(name);
        j.setBenchmarkSource("CUSTOM");
        j.setDescription(desc);
        j.setCreatedAt(LocalDateTime.now());
        jobTemplateMapper.insert(j);
        return j.getId();
    }

    private void insertOp(Long jobId, int idx, String code, String name, String candJson) {
        ProcessOperation op = new ProcessOperation();
        op.setJobTemplateId(jobId);
        op.setOpIndex(idx);
        op.setOpCode(code);
        op.setOpName(name);
        op.setCandidateMachinesJson(candJson);
        opMapper.insert(op);
    }

    private void insertOrder(String no, String customer, Long jobId, double rel, double due, String prio, double weight) {
        ProductionOrder o = new ProductionOrder();
        o.setOrderNo(no);
        o.setCustomerName(customer);
        o.setJobTemplateId(jobId);
        o.setQuantity(1);
        o.setReleaseTime(rel);
        o.setDueDate(due);
        o.setPriority(prio);
        o.setPriorityWeight(weight);
        o.setStatus("PENDING");
        o.setBenchmarkTag("DEFAULT");
        o.setCreatedAt(LocalDateTime.now());
        orderMapper.insert(o);
    }
}
