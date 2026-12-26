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
    private final SchedulePlanMapper planMapper;
    private final ScheduleTaskMapper taskMapper;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(
            SysUserMapper userMapper,
            WorkshopMapper workshopMapper,
            MachineMapper machineMapper,
            MachineUnavailableWindowMapper windowMapper,
            JobTemplateMapper jobTemplateMapper,
            ProcessOperationMapper opMapper,
            ProductionOrderMapper orderMapper,
            SchedulePlanMapper planMapper,
            ScheduleTaskMapper taskMapper,
            PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.workshopMapper = workshopMapper;
        this.machineMapper = machineMapper;
        this.windowMapper = windowMapper;
        this.jobTemplateMapper = jobTemplateMapper;
        this.opMapper = opMapper;
        this.orderMapper = orderMapper;
        this.planMapper = planMapper;
        this.taskMapper = taskMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        initUsers();
        if (workshopMapper.selectCount(null) == 0) {
            initFactorySimulationData();
            log.info("Initialized default discrete manufacturing simulation workshop (8 machines, 10 job templates, 20 orders, initial IGA baseline plan).");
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
        ws1.setDescription("多品种小批量柔性离散加工示范车间(五轴CNC/车铣复合/卧式镗铣/精密磨削)");
        ws1.setCreatedAt(LocalDateTime.now());
        workshopMapper.insert(ws1);

        Workshop ws2 = new Workshop();
        ws2.setCode("WS-02");
        ws2.setName("特种部件装配与精加工车间");
        ws2.setManager("王海峰");
        ws2.setShiftStart("08:00");
        ws2.setShiftEnd("22:00");
        ws2.setDescription("特种电加工、精密齿形加工与三坐标检测精整单元");
        ws2.setCreatedAt(LocalDateTime.now());
        workshopMapper.insert(ws2);

        Map<String, Long> machineIds = new HashMap<>();
        machineIds.put("M1", insertMachine(ws1.getId(), "M1", "五轴立式加工中心 #1", "五轴加工中心", "柔性加工一线", "08:00-20:00", 180));
        machineIds.put("M2", insertMachine(ws1.getId(), "M2", "数控车铣复合中心 #2", "车铣复合", "柔性加工一线", "08:00-20:00", 165));
        machineIds.put("M3", insertMachine(ws1.getId(), "M3", "卧式镗铣加工中心 #3", "卧式镗铣", "柔性加工一线", "08:00-20:00", 155));
        machineIds.put("M4", insertMachine(ws1.getId(), "M4", "精密平面磨床 #4", "精密磨床", "柔性加工二线", "08:00-20:00", 145));
        machineIds.put("M5", insertMachine(ws1.getId(), "M5", "数控外圆磨床 #5", "精密磨床", "柔性加工二线", "08:00-20:00", 150));
        machineIds.put("M6", insertMachine(ws2.getId(), "M6", "慢走丝电火花机 #6", "特种电加工", "精密特种线", "08:00-22:00", 160));
        machineIds.put("M7", insertMachine(ws2.getId(), "M7", "齿轮滚齿加工单元 #7", "齿形加工", "精密特种线", "08:00-22:00", 155));
        machineIds.put("M8", insertMachine(ws2.getId(), "M8", "三坐标检测与精整工位 #8", "精整检测", "精密终加工线", "08:00-22:00", 170));

        insertWindow(machineIds.get("M3"), 24.0, 30.0, "MAINTENANCE", "例行主轴润滑与几何精度校准");
        insertWindow(machineIds.get("M5"), 40.0, 46.0, "MAINTENANCE", "砂轮修整与冷却液系统预防性保养");
        insertWindow(machineIds.get("M7"), 56.0, 62.0, "MAINTENANCE", "滚齿刀架定期检修与伺服标定");

        Map<String, String> opCandMap = new HashMap<>();
        Long j1 = insertJob("PART-GEARBOX-01", "精密行星齿轮箱壳体", "5道柔性工序：粗铣-精密镗削-慢走丝精割-平面磨削-三坐标精整");
        insertOp(j1, 1, "GB01-O1", "箱体基准面粗铣", "[{\"machineCode\":\"M1\",\"procTime\":5},{\"machineCode\":\"M3\",\"procTime\":4},{\"machineCode\":\"M2\",\"procTime\":6}]");
        opCandMap.put("PART-GEARBOX-01#1", "[{\"machineCode\":\"M1\",\"procTime\":5},{\"machineCode\":\"M3\",\"procTime\":4},{\"machineCode\":\"M2\",\"procTime\":6}]");
        insertOp(j1, 2, "GB01-O2", "轴承孔系精密镗削", "[{\"machineCode\":\"M3\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":8},{\"machineCode\":\"M2\",\"procTime\":9}]");
        opCandMap.put("PART-GEARBOX-01#2", "[{\"machineCode\":\"M3\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":8},{\"machineCode\":\"M2\",\"procTime\":9}]");
        insertOp(j1, 3, "GB01-O3", "内腔齿圈慢走丝精割", "[{\"machineCode\":\"M6\",\"procTime\":8},{\"machineCode\":\"M7\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":9}]");
        opCandMap.put("PART-GEARBOX-01#3", "[{\"machineCode\":\"M6\",\"procTime\":8},{\"machineCode\":\"M7\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":9}]");
        insertOp(j1, 4, "GB01-O4", "端面精密平面磨削", "[{\"machineCode\":\"M4\",\"procTime\":5},{\"machineCode\":\"M5\",\"procTime\":6},{\"machineCode\":\"M8\",\"procTime\":7}]");
        opCandMap.put("PART-GEARBOX-01#4", "[{\"machineCode\":\"M4\",\"procTime\":5},{\"machineCode\":\"M5\",\"procTime\":6},{\"machineCode\":\"M8\",\"procTime\":7}]");
        insertOp(j1, 5, "GB01-O5", "三坐标形位检测精整", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M4\",\"procTime\":5}]");
        opCandMap.put("PART-GEARBOX-01#5", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M4\",\"procTime\":5}]");

        Long j2 = insertJob("PART-FLANGE-02", "高精度主轴法兰盘", "4道柔性工序：车铣成形-分度钻镗-外圆端面磨削-动平衡精整");
        insertOp(j2, 1, "FL02-O1", "法兰盘车铣粗成形", "[{\"machineCode\":\"M2\",\"procTime\":5},{\"machineCode\":\"M1\",\"procTime\":6},{\"machineCode\":\"M3\",\"procTime\":7}]");
        opCandMap.put("PART-FLANGE-02#1", "[{\"machineCode\":\"M2\",\"procTime\":5},{\"machineCode\":\"M1\",\"procTime\":6},{\"machineCode\":\"M3\",\"procTime\":7}]");
        insertOp(j2, 2, "FL02-O2", "圆周分度孔系钻镗", "[{\"machineCode\":\"M3\",\"procTime\":6},{\"machineCode\":\"M1\",\"procTime\":5},{\"machineCode\":\"M2\",\"procTime\":7}]");
        opCandMap.put("PART-FLANGE-02#2", "[{\"machineCode\":\"M3\",\"procTime\":6},{\"machineCode\":\"M1\",\"procTime\":5},{\"machineCode\":\"M2\",\"procTime\":7}]");
        insertOp(j2, 3, "FL02-O3", "配合外圆与端面磨削", "[{\"machineCode\":\"M5\",\"procTime\":6},{\"machineCode\":\"M4\",\"procTime\":7},{\"machineCode\":\"M8\",\"procTime\":8}]");
        opCandMap.put("PART-FLANGE-02#3", "[{\"machineCode\":\"M5\",\"procTime\":6},{\"machineCode\":\"M4\",\"procTime\":7},{\"machineCode\":\"M8\",\"procTime\":8}]");
        insertOp(j2, 4, "FL02-O4", "动平衡校验与精整", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M5\",\"procTime\":5}]");
        opCandMap.put("PART-FLANGE-02#4", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M5\",\"procTime\":5}]");

        Long j3 = insertJob("PART-ENDCAP-03", "伺服电机精密端盖", "4道柔性工序：轮廓车削-散热筋铣削-止口精磨-同轴度终检");
        insertOp(j3, 1, "EC03-O1", "端盖轮廓数控车削", "[{\"machineCode\":\"M2\",\"procTime\":4},{\"machineCode\":\"M1\",\"procTime\":5},{\"machineCode\":\"M3\",\"procTime\":6}]");
        opCandMap.put("PART-ENDCAP-03#1", "[{\"machineCode\":\"M2\",\"procTime\":4},{\"machineCode\":\"M1\",\"procTime\":5},{\"machineCode\":\"M3\",\"procTime\":6}]");
        insertOp(j3, 2, "EC03-O2", "散热筋与安装孔铣削", "[{\"machineCode\":\"M1\",\"procTime\":6},{\"machineCode\":\"M3\",\"procTime\":5},{\"machineCode\":\"M6\",\"procTime\":7}]");
        opCandMap.put("PART-ENDCAP-03#2", "[{\"machineCode\":\"M1\",\"procTime\":6},{\"machineCode\":\"M3\",\"procTime\":5},{\"machineCode\":\"M6\",\"procTime\":7}]");
        insertOp(j3, 3, "EC03-O3", "止口配合面精磨", "[{\"machineCode\":\"M4\",\"procTime\":5},{\"machineCode\":\"M5\",\"procTime\":4},{\"machineCode\":\"M8\",\"procTime\":6}]");
        opCandMap.put("PART-ENDCAP-03#3", "[{\"machineCode\":\"M4\",\"procTime\":5},{\"machineCode\":\"M5\",\"procTime\":4},{\"machineCode\":\"M8\",\"procTime\":6}]");
        insertOp(j3, 4, "EC03-O4", "同轴度检测与去毛刺", "[{\"machineCode\":\"M8\",\"procTime\":3},{\"machineCode\":\"M4\",\"procTime\":4}]");
        opCandMap.put("PART-ENDCAP-03#4", "[{\"machineCode\":\"M8\",\"procTime\":3},{\"machineCode\":\"M4\",\"procTime\":4}]");

        Long j4 = insertJob("PART-VALVE-04", "航空液压伺服阀块", "5道柔性工序：六面精铣-交叉油道镗铣-节流槽线割-阀孔磨削-三坐标复检");
        insertOp(j4, 1, "VL04-O1", "阀块六面基准精铣", "[{\"machineCode\":\"M3\",\"procTime\":6},{\"machineCode\":\"M1\",\"procTime\":5},{\"machineCode\":\"M2\",\"procTime\":7}]");
        opCandMap.put("PART-VALVE-04#1", "[{\"machineCode\":\"M3\",\"procTime\":6},{\"machineCode\":\"M1\",\"procTime\":5},{\"machineCode\":\"M2\",\"procTime\":7}]");
        insertOp(j4, 2, "VL04-O2", "多向交叉油道镗铣", "[{\"machineCode\":\"M3\",\"procTime\":8},{\"machineCode\":\"M1\",\"procTime\":9},{\"machineCode\":\"M2\",\"procTime\":10}]");
        opCandMap.put("PART-VALVE-04#2", "[{\"machineCode\":\"M3\",\"procTime\":8},{\"machineCode\":\"M1\",\"procTime\":9},{\"machineCode\":\"M2\",\"procTime\":10}]");
        insertOp(j4, 3, "VL04-O3", "精密节流槽线切割", "[{\"machineCode\":\"M6\",\"procTime\":9},{\"machineCode\":\"M1\",\"procTime\":10}]");
        opCandMap.put("PART-VALVE-04#3", "[{\"machineCode\":\"M6\",\"procTime\":9},{\"machineCode\":\"M1\",\"procTime\":10}]");
        insertOp(j4, 4, "VL04-O4", "主阀孔与密封面磨削", "[{\"machineCode\":\"M4\",\"procTime\":7},{\"machineCode\":\"M5\",\"procTime\":6},{\"machineCode\":\"M6\",\"procTime\":8}]");
        opCandMap.put("PART-VALVE-04#4", "[{\"machineCode\":\"M4\",\"procTime\":7},{\"machineCode\":\"M5\",\"procTime\":6},{\"machineCode\":\"M6\",\"procTime\":8}]");
        insertOp(j4, 5, "VL04-O5", "流道精度三坐标复检", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M4\",\"procTime\":5}]");
        opCandMap.put("PART-VALVE-04#5", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M4\",\"procTime\":5}]");

        Long j5 = insertJob("PART-FLEXSPLINE-05", "机器人谐波柔轮", "4道柔性工序：薄壁车削-微模数滚齿-齿面精磨修形-齿形综合检测");
        insertOp(j5, 1, "FS05-O1", "薄壁杯坯精密车削", "[{\"machineCode\":\"M2\",\"procTime\":6},{\"machineCode\":\"M1\",\"procTime\":7}]");
        opCandMap.put("PART-FLEXSPLINE-05#1", "[{\"machineCode\":\"M2\",\"procTime\":6},{\"machineCode\":\"M1\",\"procTime\":7}]");
        insertOp(j5, 2, "FS05-O2", "微模数外齿滚齿加工", "[{\"machineCode\":\"M7\",\"procTime\":8},{\"machineCode\":\"M6\",\"procTime\":9},{\"machineCode\":\"M1\",\"procTime\":10}]");
        opCandMap.put("PART-FLEXSPLINE-05#2", "[{\"machineCode\":\"M7\",\"procTime\":8},{\"machineCode\":\"M6\",\"procTime\":9},{\"machineCode\":\"M1\",\"procTime\":10}]");
        insertOp(j5, 3, "FS05-O3", "齿面与内孔精磨修形", "[{\"machineCode\":\"M5\",\"procTime\":7},{\"machineCode\":\"M4\",\"procTime\":8},{\"machineCode\":\"M7\",\"procTime\":9}]");
        opCandMap.put("PART-FLEXSPLINE-05#3", "[{\"machineCode\":\"M5\",\"procTime\":7},{\"machineCode\":\"M4\",\"procTime\":8},{\"machineCode\":\"M7\",\"procTime\":9}]");
        insertOp(j5, 4, "FS05-O4", "齿形误差综合检测", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M7\",\"procTime\":5}]");
        opCandMap.put("PART-FLEXSPLINE-05#4", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M7\",\"procTime\":5}]");

        Long j6 = insertJob("PART-EVSHAFT-06", "新能源汽车减速器轴", "5道柔性工序：轴坯车铣-斜齿滚齿-花键线割-轴颈外圆磨削-三坐标终整");
        insertOp(j6, 1, "EV06-O1", "阶梯轴坯车铣粗加工", "[{\"machineCode\":\"M2\",\"procTime\":6},{\"machineCode\":\"M3\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":8}]");
        opCandMap.put("PART-EVSHAFT-06#1", "[{\"machineCode\":\"M2\",\"procTime\":6},{\"machineCode\":\"M3\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":8}]");
        insertOp(j6, 2, "EV06-O2", "斜齿轮齿形滚齿切削", "[{\"machineCode\":\"M7\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":9},{\"machineCode\":\"M3\",\"procTime\":8}]");
        opCandMap.put("PART-EVSHAFT-06#2", "[{\"machineCode\":\"M7\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":9},{\"machineCode\":\"M3\",\"procTime\":8}]");
        insertOp(j6, 3, "EV06-O3", "花键键槽慢走丝精加工", "[{\"machineCode\":\"M6\",\"procTime\":6},{\"machineCode\":\"M7\",\"procTime\":7},{\"machineCode\":\"M2\",\"procTime\":8}]");
        opCandMap.put("PART-EVSHAFT-06#3", "[{\"machineCode\":\"M6\",\"procTime\":6},{\"machineCode\":\"M7\",\"procTime\":7},{\"machineCode\":\"M2\",\"procTime\":8}]");
        insertOp(j6, 4, "EV06-O4", "轴颈外圆精密磨削", "[{\"machineCode\":\"M5\",\"procTime\":5},{\"machineCode\":\"M4\",\"procTime\":6},{\"machineCode\":\"M8\",\"procTime\":7}]");
        opCandMap.put("PART-EVSHAFT-06#4", "[{\"machineCode\":\"M5\",\"procTime\":5},{\"machineCode\":\"M4\",\"procTime\":6},{\"machineCode\":\"M8\",\"procTime\":7}]");
        insertOp(j6, 5, "EV06-O5", "三坐标精检与终整", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M5\",\"procTime\":5}]");
        opCandMap.put("PART-EVSHAFT-06#5", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M5\",\"procTime\":5}]");

        Long j7 = insertJob("PART-NUTSEAT-07", "高精度丝杠螺母座", "4道柔性工序：外形粗铣-螺母孔镗削-基准面精磨-垂直度三坐标精检");
        insertOp(j7, 1, "NS07-O1", "基体外形卧式粗铣", "[{\"machineCode\":\"M3\",\"procTime\":5},{\"machineCode\":\"M1\",\"procTime\":6},{\"machineCode\":\"M2\",\"procTime\":7}]");
        opCandMap.put("PART-NUTSEAT-07#1", "[{\"machineCode\":\"M3\",\"procTime\":5},{\"machineCode\":\"M1\",\"procTime\":6},{\"machineCode\":\"M2\",\"procTime\":7}]");
        insertOp(j7, 2, "NS07-O2", "精密螺母安装孔镗削", "[{\"machineCode\":\"M3\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":6},{\"machineCode\":\"M2\",\"procTime\":8}]");
        opCandMap.put("PART-NUTSEAT-07#2", "[{\"machineCode\":\"M3\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":6},{\"machineCode\":\"M2\",\"procTime\":8}]");
        insertOp(j7, 3, "NS07-O3", "基准安装面平面精磨", "[{\"machineCode\":\"M4\",\"procTime\":5},{\"machineCode\":\"M5\",\"procTime\":6},{\"machineCode\":\"M6\",\"procTime\":7}]");
        opCandMap.put("PART-NUTSEAT-07#3", "[{\"machineCode\":\"M4\",\"procTime\":5},{\"machineCode\":\"M5\",\"procTime\":6},{\"machineCode\":\"M6\",\"procTime\":7}]");
        insertOp(j7, 4, "NS07-O4", "垂直度三坐标精检", "[{\"machineCode\":\"M8\",\"procTime\":3},{\"machineCode\":\"M4\",\"procTime\":4}]");
        opCandMap.put("PART-NUTSEAT-07#4", "[{\"machineCode\":\"M8\",\"procTime\":3},{\"machineCode\":\"M4\",\"procTime\":4}]");

        Long j8 = insertJob("PART-IMPELLER-08", "工业泵精密叶轮转子", "4道柔性工序：五轴流道粗铣-叶片曲面精铣-轴孔精磨线割-动平衡检测");
        insertOp(j8, 1, "IM08-O1", "轮毂与流道五轴粗铣", "[{\"machineCode\":\"M1\",\"procTime\":8},{\"machineCode\":\"M2\",\"procTime\":9},{\"machineCode\":\"M3\",\"procTime\":10}]");
        opCandMap.put("PART-IMPELLER-08#1", "[{\"machineCode\":\"M1\",\"procTime\":8},{\"machineCode\":\"M2\",\"procTime\":9},{\"machineCode\":\"M3\",\"procTime\":10}]");
        insertOp(j8, 2, "IM08-O2", "叶片曲面五轴精铣", "[{\"machineCode\":\"M1\",\"procTime\":9},{\"machineCode\":\"M6\",\"procTime\":10},{\"machineCode\":\"M2\",\"procTime\":10}]");
        opCandMap.put("PART-IMPELLER-08#2", "[{\"machineCode\":\"M1\",\"procTime\":9},{\"machineCode\":\"M6\",\"procTime\":10},{\"machineCode\":\"M2\",\"procTime\":10}]");
        insertOp(j8, 3, "IM08-O3", "轴孔精磨与键槽线割", "[{\"machineCode\":\"M6\",\"procTime\":6},{\"machineCode\":\"M5\",\"procTime\":7},{\"machineCode\":\"M4\",\"procTime\":8}]");
        opCandMap.put("PART-IMPELLER-08#3", "[{\"machineCode\":\"M6\",\"procTime\":6},{\"machineCode\":\"M5\",\"procTime\":7},{\"machineCode\":\"M4\",\"procTime\":8}]");
        insertOp(j8, 4, "IM08-O4", "叶型轮廓检测与动平衡", "[{\"machineCode\":\"M8\",\"procTime\":5},{\"machineCode\":\"M5\",\"procTime\":6}]");
        opCandMap.put("PART-IMPELLER-08#4", "[{\"machineCode\":\"M8\",\"procTime\":5},{\"machineCode\":\"M5\",\"procTime\":6}]");

        Long j9 = insertJob("PART-RINGGEAR-09", "重型传动精密内齿圈", "4道柔性工序：环坯车铣-内齿滚插成形-端面双面精磨-齿距误差终检");
        insertOp(j9, 1, "RG09-O1", "环坯数控车铣加工", "[{\"machineCode\":\"M2\",\"procTime\":6},{\"machineCode\":\"M3\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":8}]");
        opCandMap.put("PART-RINGGEAR-09#1", "[{\"machineCode\":\"M2\",\"procTime\":6},{\"machineCode\":\"M3\",\"procTime\":7},{\"machineCode\":\"M1\",\"procTime\":8}]");
        insertOp(j9, 2, "RG09-O2", "精密内齿滚插成形", "[{\"machineCode\":\"M7\",\"procTime\":9},{\"machineCode\":\"M6\",\"procTime\":10},{\"machineCode\":\"M1\",\"procTime\":10}]");
        opCandMap.put("PART-RINGGEAR-09#2", "[{\"machineCode\":\"M7\",\"procTime\":9},{\"machineCode\":\"M6\",\"procTime\":10},{\"machineCode\":\"M1\",\"procTime\":10}]");
        insertOp(j9, 3, "RG09-O3", "齿圈端面双面精磨", "[{\"machineCode\":\"M4\",\"procTime\":6},{\"machineCode\":\"M5\",\"procTime\":7},{\"machineCode\":\"M7\",\"procTime\":8}]");
        opCandMap.put("PART-RINGGEAR-09#3", "[{\"machineCode\":\"M4\",\"procTime\":6},{\"machineCode\":\"M5\",\"procTime\":7},{\"machineCode\":\"M7\",\"procTime\":8}]");
        insertOp(j9, 4, "RG09-O4", "齿距累积误差终检", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M7\",\"procTime\":5}]");
        opCandMap.put("PART-RINGGEAR-09#4", "[{\"machineCode\":\"M8\",\"procTime\":4},{\"machineCode\":\"M7\",\"procTime\":5}]");

        Long j10 = insertJob("PART-COUPLING-10", "高速精密膜片联轴器", "3道柔性工序：轴套车铣定位-弹性膜片线切割-端面精磨终检");
        insertOp(j10, 1, "CP10-O1", "轴套车铣与定位孔加工", "[{\"machineCode\":\"M2\",\"procTime\":5},{\"machineCode\":\"M1\",\"procTime\":6},{\"machineCode\":\"M3\",\"procTime\":6}]");
        opCandMap.put("PART-COUPLING-10#1", "[{\"machineCode\":\"M2\",\"procTime\":5},{\"machineCode\":\"M1\",\"procTime\":6},{\"machineCode\":\"M3\",\"procTime\":6}]");
        insertOp(j10, 2, "CP10-O2", "弹性膜片精密线切割", "[{\"machineCode\":\"M6\",\"procTime\":7},{\"machineCode\":\"M7\",\"procTime\":8},{\"machineCode\":\"M4\",\"procTime\":9}]");
        opCandMap.put("PART-COUPLING-10#2", "[{\"machineCode\":\"M6\",\"procTime\":7},{\"machineCode\":\"M7\",\"procTime\":8},{\"machineCode\":\"M4\",\"procTime\":9}]");
        insertOp(j10, 3, "CP10-O3", "端面精磨与总成终检", "[{\"machineCode\":\"M4\",\"procTime\":4},{\"machineCode\":\"M5\",\"procTime\":5},{\"machineCode\":\"M8\",\"procTime\":4}]");
        opCandMap.put("PART-COUPLING-10#3", "[{\"machineCode\":\"M4\",\"procTime\":4},{\"machineCode\":\"M5\",\"procTime\":5},{\"machineCode\":\"M8\",\"procTime\":4}]");

        Map<String, Long> orderIds = new HashMap<>();
        orderIds.put("ORD-2026-001", insertOrder("ORD-2026-001", "华东精密传动仿真客户", j1, 0, 38, "URGENT", 2.5, "SCHEDULED"));
        orderIds.put("ORD-2026-002", insertOrder("ORD-2026-002", "江南航空零部件示范厂", j2, 0, 34, "URGENT", 2.5, "SCHEDULED"));
        orderIds.put("ORD-2026-003", insertOrder("ORD-2026-003", "宁工智造装备仿真中心", j3, 0, 42, "NORMAL", 1.2, "SCHEDULED"));
        orderIds.put("ORD-2026-004", insertOrder("ORD-2026-004", "中航液压伺服模拟客户", j4, 2, 44, "URGENT", 2.5, "SCHEDULED"));
        orderIds.put("ORD-2026-005", insertOrder("ORD-2026-005", "苏南工业机器人关节仿真厂", j5, 2, 46, "NORMAL", 1.2, "SCHEDULED"));
        orderIds.put("ORD-2026-006", insertOrder("ORD-2026-006", "长三角新能源汽车电驱仿真厂", j6, 4, 72, "NORMAL", 1.0, "SCHEDULED"));
        orderIds.put("ORD-2026-007", insertOrder("ORD-2026-007", "钱塘精密机床功能部件示范线", j7, 4, 48, "NORMAL", 1.2, "SCHEDULED"));
        orderIds.put("ORD-2026-008", insertOrder("ORD-2026-008", "沪宁高端流体机械仿真中心", j8, 5, 48, "URGENT", 2.0, "SCHEDULED"));
        orderIds.put("ORD-2026-009", insertOrder("ORD-2026-009", "江淮智能减速装备模拟客户", j9, 6, 76, "NORMAL", 1.0, "SCHEDULED"));
        orderIds.put("ORD-2026-010", insertOrder("ORD-2026-010", "太湖精密传动检测示范基地", j10, 6, 50, "NORMAL", 1.0, "SCHEDULED"));
        orderIds.put("ORD-2026-011", insertOrder("ORD-2026-011", "华东精密传动仿真客户", j6, 8, 54, "URGENT", 2.5, "SCHEDULED"));
        orderIds.put("ORD-2026-012", insertOrder("ORD-2026-012", "宁工智造装备仿真中心", j1, 8, 80, "NORMAL", 1.0, "SCHEDULED"));
        orderIds.put("ORD-2026-013", insertOrder("ORD-2026-013", "江南航空零部件示范厂", j4, 10, 55, "NORMAL", 1.5, "SCHEDULED"));
        orderIds.put("ORD-2026-014", insertOrder("ORD-2026-014", "苏南工业机器人关节仿真厂", j5, 10, 56, "URGENT", 2.0, "SCHEDULED"));
        orderIds.put("ORD-2026-015", insertOrder("ORD-2026-015", "长三角新能源汽车电驱仿真厂", j2, 12, 82, "NORMAL", 1.0, "SCHEDULED"));
        orderIds.put("ORD-2026-016", insertOrder("ORD-2026-016", "钱塘精密机床功能部件示范线", j7, 12, 57, "NORMAL", 1.2, "SCHEDULED"));
        orderIds.put("ORD-2026-017", insertOrder("ORD-2026-017", "沪宁高端流体机械仿真中心", j8, 14, 86, "NORMAL", 1.0, "SCHEDULED"));
        orderIds.put("ORD-2026-018", insertOrder("ORD-2026-018", "中航液压伺服模拟客户", j3, 15, 84, "NORMAL", 1.0, "SCHEDULED"));
        orderIds.put("ORD-2026-019", insertOrder("ORD-2026-019", "江淮智能减速装备模拟客户", j9, 16, 90, "NORMAL", 1.0, "SCHEDULED"));
        orderIds.put("ORD-2026-020", insertOrder("ORD-2026-020", "太湖精密传动检测示范基地", j10, 18, 92, "NORMAL", 1.0, "SCHEDULED"));

        initBaselineSchedulePlan(machineIds, orderIds, opCandMap);
    }

    private void initBaselineSchedulePlan(
            Map<String, Long> machineIds,
            Map<String, Long> orderIds,
            Map<String, String> opCandMap) {
        SchedulePlan plan = new SchedulePlan();
        plan.setPlanCode("PLN-2026-INIT-IGA");
        plan.setPlanName("默认仿真车间初始IGA基准方案");
        plan.setPlanType("STATIC");
        plan.setAlgorithm("IGA");
        plan.setBenchmarkTag("DEFAULT");
        plan.setParentPlanId(null);
        plan.setMakespan(97.0);
        plan.setTotalTardiness(141.6);
        plan.setMachineUtilization(62.24);
        plan.setLoadStdDev(4.95);
        plan.setDisruptionRate(0.0);
        plan.setWeightedObjective(0.5443);
        plan.setSolveTimeMs(1255.81);
        plan.setParamsJson("{\"benchmarkTag\":\"DEFAULT\",\"algorithm\":\"IGA\",\"planName\":\"默认仿真车间初始IGA基准方案\",\"weights\":{\"w1Makespan\":0.5,\"w2Tardiness\":0.3,\"w3LoadBalance\":0.2,\"w4Stability\":0.35},\"gaParams\":{\"popSize\":50,\"generations\":60,\"eliteSize\":4,\"seed\":42}}");
        plan.setConvergenceJson("[{\"generation\":0,\"best_fitness\":0.7428,\"avg_fitness\":1.0631,\"best_makespan\":112.0},{\"generation\":1,\"best_fitness\":0.7326,\"avg_fitness\":0.8807,\"best_makespan\":111.0},{\"generation\":2,\"best_fitness\":0.7326,\"avg_fitness\":0.8121,\"best_makespan\":111.0},{\"generation\":3,\"best_fitness\":0.7148,\"avg_fitness\":0.7902,\"best_makespan\":111.0},{\"generation\":4,\"best_fitness\":0.7129,\"avg_fitness\":0.7571,\"best_makespan\":109.0},{\"generation\":5,\"best_fitness\":0.6473,\"avg_fitness\":0.735,\"best_makespan\":104.0},{\"generation\":6,\"best_fitness\":0.6449,\"avg_fitness\":0.7413,\"best_makespan\":104.0},{\"generation\":7,\"best_fitness\":0.624,\"avg_fitness\":0.6982,\"best_makespan\":105.0},{\"generation\":8,\"best_fitness\":0.624,\"avg_fitness\":0.6735,\"best_makespan\":105.0},{\"generation\":9,\"best_fitness\":0.624,\"avg_fitness\":0.6612,\"best_makespan\":105.0},{\"generation\":10,\"best_fitness\":0.6184,\"avg_fitness\":0.6414,\"best_makespan\":104.0},{\"generation\":11,\"best_fitness\":0.6175,\"avg_fitness\":0.6287,\"best_makespan\":104.0},{\"generation\":12,\"best_fitness\":0.6125,\"avg_fitness\":0.6332,\"best_makespan\":104.0},{\"generation\":13,\"best_fitness\":0.6125,\"avg_fitness\":0.6271,\"best_makespan\":104.0},{\"generation\":14,\"best_fitness\":0.6125,\"avg_fitness\":0.6214,\"best_makespan\":104.0},{\"generation\":15,\"best_fitness\":0.6121,\"avg_fitness\":0.6197,\"best_makespan\":104.0},{\"generation\":16,\"best_fitness\":0.6121,\"avg_fitness\":0.6137,\"best_makespan\":104.0},{\"generation\":17,\"best_fitness\":0.5891,\"avg_fitness\":0.6171,\"best_makespan\":102.0},{\"generation\":18,\"best_fitness\":0.5891,\"avg_fitness\":0.6246,\"best_makespan\":102.0},{\"generation\":19,\"best_fitness\":0.5666,\"avg_fitness\":0.6324,\"best_makespan\":98.0},{\"generation\":20,\"best_fitness\":0.5642,\"avg_fitness\":0.6159,\"best_makespan\":98.0},{\"generation\":21,\"best_fitness\":0.5642,\"avg_fitness\":0.6031,\"best_makespan\":98.0},{\"generation\":22,\"best_fitness\":0.5642,\"avg_fitness\":0.5874,\"best_makespan\":98.0},{\"generation\":23,\"best_fitness\":0.5642,\"avg_fitness\":0.5722,\"best_makespan\":98.0},{\"generation\":24,\"best_fitness\":0.5642,\"avg_fitness\":0.5673,\"best_makespan\":98.0},{\"generation\":25,\"best_fitness\":0.5534,\"avg_fitness\":0.5747,\"best_makespan\":98.0},{\"generation\":26,\"best_fitness\":0.5503,\"avg_fitness\":0.5827,\"best_makespan\":98.0},{\"generation\":27,\"best_fitness\":0.549,\"avg_fitness\":0.5763,\"best_makespan\":98.0},{\"generation\":28,\"best_fitness\":0.549,\"avg_fitness\":0.5647,\"best_makespan\":98.0},{\"generation\":29,\"best_fitness\":0.549,\"avg_fitness\":0.5624,\"best_makespan\":98.0},{\"generation\":30,\"best_fitness\":0.5481,\"avg_fitness\":0.5626,\"best_makespan\":97.0},{\"generation\":31,\"best_fitness\":0.5481,\"avg_fitness\":0.5636,\"best_makespan\":97.0},{\"generation\":32,\"best_fitness\":0.5481,\"avg_fitness\":0.5579,\"best_makespan\":97.0},{\"generation\":33,\"best_fitness\":0.5481,\"avg_fitness\":0.5582,\"best_makespan\":97.0},{\"generation\":34,\"best_fitness\":0.5481,\"avg_fitness\":0.5618,\"best_makespan\":97.0},{\"generation\":35,\"best_fitness\":0.5481,\"avg_fitness\":0.559,\"best_makespan\":97.0},{\"generation\":36,\"best_fitness\":0.547,\"avg_fitness\":0.5649,\"best_makespan\":97.0},{\"generation\":37,\"best_fitness\":0.5462,\"avg_fitness\":0.5575,\"best_makespan\":97.0},{\"generation\":38,\"best_fitness\":0.5462,\"avg_fitness\":0.5594,\"best_makespan\":97.0},{\"generation\":39,\"best_fitness\":0.5462,\"avg_fitness\":0.555,\"best_makespan\":97.0},{\"generation\":40,\"best_fitness\":0.5443,\"avg_fitness\":0.5502,\"best_makespan\":97.0},{\"generation\":41,\"best_fitness\":0.5443,\"avg_fitness\":0.5541,\"best_makespan\":97.0},{\"generation\":42,\"best_fitness\":0.5443,\"avg_fitness\":0.5617,\"best_makespan\":97.0},{\"generation\":43,\"best_fitness\":0.5443,\"avg_fitness\":0.5566,\"best_makespan\":97.0},{\"generation\":44,\"best_fitness\":0.5443,\"avg_fitness\":0.5558,\"best_makespan\":97.0},{\"generation\":45,\"best_fitness\":0.5443,\"avg_fitness\":0.5559,\"best_makespan\":97.0},{\"generation\":46,\"best_fitness\":0.5443,\"avg_fitness\":0.5516,\"best_makespan\":97.0},{\"generation\":47,\"best_fitness\":0.5443,\"avg_fitness\":0.5684,\"best_makespan\":97.0},{\"generation\":48,\"best_fitness\":0.5443,\"avg_fitness\":0.5565,\"best_makespan\":97.0},{\"generation\":49,\"best_fitness\":0.5443,\"avg_fitness\":0.5585,\"best_makespan\":97.0},{\"generation\":50,\"best_fitness\":0.5443,\"avg_fitness\":0.5634,\"best_makespan\":97.0},{\"generation\":51,\"best_fitness\":0.5443,\"avg_fitness\":0.5572,\"best_makespan\":97.0},{\"generation\":52,\"best_fitness\":0.5443,\"avg_fitness\":0.5644,\"best_makespan\":97.0},{\"generation\":53,\"best_fitness\":0.5443,\"avg_fitness\":0.5639,\"best_makespan\":97.0},{\"generation\":54,\"best_fitness\":0.5443,\"avg_fitness\":0.5574,\"best_makespan\":97.0},{\"generation\":55,\"best_fitness\":0.5443,\"avg_fitness\":0.5588,\"best_makespan\":97.0},{\"generation\":56,\"best_fitness\":0.5443,\"avg_fitness\":0.5605,\"best_makespan\":97.0},{\"generation\":57,\"best_fitness\":0.5443,\"avg_fitness\":0.5722,\"best_makespan\":97.0},{\"generation\":58,\"best_fitness\":0.5443,\"avg_fitness\":0.5578,\"best_makespan\":97.0},{\"generation\":59,\"best_fitness\":0.5443,\"avg_fitness\":0.5554,\"best_makespan\":97.0},{\"generation\":60,\"best_fitness\":0.5443,\"avg_fitness\":0.5715,\"best_makespan\":97.0}]");
        plan.setStatus("PUBLISHED");
        plan.setCreatedBy("scheduler");
        plan.setCreatedAt(LocalDateTime.now());
        planMapper.insert(plan);

        Long pid = plan.getId();
        insertTask(pid, orderIds.get("ORD-2026-002"), "ORD-2026-002", "PART-FLANGE-02", 1, "法兰盘车铣粗成形", machineIds.get("M2"), "M2", 0.0, 5.0, 5.0, 2.5, 34.0, opCandMap.get("PART-FLANGE-02#1"));
        insertTask(pid, orderIds.get("ORD-2026-001"), "ORD-2026-001", "PART-GEARBOX-01", 1, "箱体基准面粗铣", machineIds.get("M3"), "M3", 0.0, 4.0, 4.0, 2.5, 38.0, opCandMap.get("PART-GEARBOX-01#1"));
        insertTask(pid, orderIds.get("ORD-2026-004"), "ORD-2026-004", "PART-VALVE-04", 1, "阀块六面基准精铣", machineIds.get("M1"), "M1", 2.0, 7.0, 5.0, 2.5, 44.0, opCandMap.get("PART-VALVE-04#1"));
        insertTask(pid, orderIds.get("ORD-2026-010"), "ORD-2026-010", "PART-COUPLING-10", 1, "轴套车铣与定位孔加工", machineIds.get("M2"), "M2", 6.0, 11.0, 5.0, 1.0, 50.0, opCandMap.get("PART-COUPLING-10#1"));
        insertTask(pid, orderIds.get("ORD-2026-001"), "ORD-2026-001", "PART-GEARBOX-01", 2, "轴承孔系精密镗削", machineIds.get("M1"), "M1", 7.0, 15.0, 8.0, 2.5, 38.0, opCandMap.get("PART-GEARBOX-01#2"));
        insertTask(pid, orderIds.get("ORD-2026-004"), "ORD-2026-004", "PART-VALVE-04", 2, "多向交叉油道镗铣", machineIds.get("M3"), "M3", 7.0, 15.0, 8.0, 2.5, 44.0, opCandMap.get("PART-VALVE-04#2"));
        insertTask(pid, orderIds.get("ORD-2026-003"), "ORD-2026-003", "PART-ENDCAP-03", 1, "端盖轮廓数控车削", machineIds.get("M2"), "M2", 11.0, 15.0, 4.0, 1.2, 42.0, opCandMap.get("PART-ENDCAP-03#1"));
        insertTask(pid, orderIds.get("ORD-2026-002"), "ORD-2026-002", "PART-FLANGE-02", 2, "圆周分度孔系钻镗", machineIds.get("M1"), "M1", 15.0, 20.0, 5.0, 2.5, 34.0, opCandMap.get("PART-FLANGE-02#2"));
        insertTask(pid, orderIds.get("ORD-2026-018"), "ORD-2026-018", "PART-ENDCAP-03", 1, "端盖轮廓数控车削", machineIds.get("M2"), "M2", 15.0, 19.0, 4.0, 1.0, 84.0, opCandMap.get("PART-ENDCAP-03#1"));
        insertTask(pid, orderIds.get("ORD-2026-003"), "ORD-2026-003", "PART-ENDCAP-03", 2, "散热筋与安装孔铣削", machineIds.get("M3"), "M3", 15.0, 20.0, 5.0, 1.2, 42.0, opCandMap.get("PART-ENDCAP-03#2"));
        insertTask(pid, orderIds.get("ORD-2026-004"), "ORD-2026-004", "PART-VALVE-04", 3, "精密节流槽线切割", machineIds.get("M6"), "M6", 15.0, 24.0, 9.0, 2.5, 44.0, opCandMap.get("PART-VALVE-04#3"));
        insertTask(pid, orderIds.get("ORD-2026-001"), "ORD-2026-001", "PART-GEARBOX-01", 3, "内腔齿圈慢走丝精割", machineIds.get("M7"), "M7", 15.0, 22.0, 7.0, 2.5, 38.0, opCandMap.get("PART-GEARBOX-01#3"));
        insertTask(pid, orderIds.get("ORD-2026-011"), "ORD-2026-011", "PART-EVSHAFT-06", 1, "阶梯轴坯车铣粗加工", machineIds.get("M2"), "M2", 19.0, 25.0, 6.0, 2.5, 54.0, opCandMap.get("PART-EVSHAFT-06#1"));
        insertTask(pid, orderIds.get("ORD-2026-008"), "ORD-2026-008", "PART-IMPELLER-08", 1, "轮毂与流道五轴粗铣", machineIds.get("M1"), "M1", 20.0, 28.0, 8.0, 2.0, 48.0, opCandMap.get("PART-IMPELLER-08#1"));
        insertTask(pid, orderIds.get("ORD-2026-012"), "ORD-2026-012", "PART-GEARBOX-01", 1, "箱体基准面粗铣", machineIds.get("M3"), "M3", 20.0, 24.0, 4.0, 1.0, 80.0, opCandMap.get("PART-GEARBOX-01#1"));
        insertTask(pid, orderIds.get("ORD-2026-002"), "ORD-2026-002", "PART-FLANGE-02", 3, "配合外圆与端面磨削", machineIds.get("M5"), "M5", 20.0, 26.0, 6.0, 2.5, 34.0, opCandMap.get("PART-FLANGE-02#3"));
        insertTask(pid, orderIds.get("ORD-2026-001"), "ORD-2026-001", "PART-GEARBOX-01", 4, "端面精密平面磨削", machineIds.get("M4"), "M4", 22.0, 27.0, 5.0, 2.5, 38.0, opCandMap.get("PART-GEARBOX-01#4"));
        insertTask(pid, orderIds.get("ORD-2026-010"), "ORD-2026-010", "PART-COUPLING-10", 2, "弹性膜片精密线切割", machineIds.get("M6"), "M6", 24.0, 31.0, 7.0, 1.0, 50.0, opCandMap.get("PART-COUPLING-10#2"));
        insertTask(pid, orderIds.get("ORD-2026-011"), "ORD-2026-011", "PART-EVSHAFT-06", 2, "斜齿轮齿形滚齿切削", machineIds.get("M7"), "M7", 25.0, 32.0, 7.0, 2.5, 54.0, opCandMap.get("PART-EVSHAFT-06#2"));
        insertTask(pid, orderIds.get("ORD-2026-004"), "ORD-2026-004", "PART-VALVE-04", 4, "主阀孔与密封面磨削", machineIds.get("M5"), "M5", 26.0, 32.0, 6.0, 2.5, 44.0, opCandMap.get("PART-VALVE-04#4"));
        insertTask(pid, orderIds.get("ORD-2026-002"), "ORD-2026-002", "PART-FLANGE-02", 4, "动平衡校验与精整", machineIds.get("M8"), "M8", 26.0, 30.0, 4.0, 2.5, 34.0, opCandMap.get("PART-FLANGE-02#4"));
        insertTask(pid, orderIds.get("ORD-2026-014"), "ORD-2026-014", "PART-FLEXSPLINE-05", 1, "薄壁杯坯精密车削", machineIds.get("M1"), "M1", 28.0, 35.0, 7.0, 2.0, 56.0, opCandMap.get("PART-FLEXSPLINE-05#1"));
        insertTask(pid, orderIds.get("ORD-2026-008"), "ORD-2026-008", "PART-IMPELLER-08", 2, "叶片曲面五轴精铣", machineIds.get("M2"), "M2", 28.0, 38.0, 10.0, 2.0, 48.0, opCandMap.get("PART-IMPELLER-08#2"));
        insertTask(pid, orderIds.get("ORD-2026-018"), "ORD-2026-018", "PART-ENDCAP-03", 2, "散热筋与安装孔铣削", machineIds.get("M3"), "M3", 30.0, 35.0, 5.0, 1.0, 84.0, opCandMap.get("PART-ENDCAP-03#2"));
        insertTask(pid, orderIds.get("ORD-2026-001"), "ORD-2026-001", "PART-GEARBOX-01", 5, "三坐标形位检测精整", machineIds.get("M8"), "M8", 30.0, 34.0, 4.0, 2.5, 38.0, opCandMap.get("PART-GEARBOX-01#5"));
        insertTask(pid, orderIds.get("ORD-2026-010"), "ORD-2026-010", "PART-COUPLING-10", 3, "端面精磨与总成终检", machineIds.get("M4"), "M4", 31.0, 35.0, 4.0, 1.0, 50.0, opCandMap.get("PART-COUPLING-10#3"));
        insertTask(pid, orderIds.get("ORD-2026-003"), "ORD-2026-003", "PART-ENDCAP-03", 3, "止口配合面精磨", machineIds.get("M5"), "M5", 32.0, 36.0, 4.0, 1.2, 42.0, opCandMap.get("PART-ENDCAP-03#3"));
        insertTask(pid, orderIds.get("ORD-2026-011"), "ORD-2026-011", "PART-EVSHAFT-06", 3, "花键键槽慢走丝精加工", machineIds.get("M6"), "M6", 32.0, 38.0, 6.0, 2.5, 54.0, opCandMap.get("PART-EVSHAFT-06#3"));
        insertTask(pid, orderIds.get("ORD-2026-004"), "ORD-2026-004", "PART-VALVE-04", 5, "流道精度三坐标复检", machineIds.get("M8"), "M8", 34.0, 38.0, 4.0, 2.5, 44.0, opCandMap.get("PART-VALVE-04#5"));
        insertTask(pid, orderIds.get("ORD-2026-013"), "ORD-2026-013", "PART-VALVE-04", 1, "阀块六面基准精铣", machineIds.get("M1"), "M1", 35.0, 40.0, 5.0, 1.5, 55.0, opCandMap.get("PART-VALVE-04#1"));
        insertTask(pid, orderIds.get("ORD-2026-007"), "ORD-2026-007", "PART-NUTSEAT-07", 1, "基体外形卧式粗铣", machineIds.get("M3"), "M3", 35.0, 40.0, 5.0, 1.2, 48.0, opCandMap.get("PART-NUTSEAT-07#1"));
        insertTask(pid, orderIds.get("ORD-2026-014"), "ORD-2026-014", "PART-FLEXSPLINE-05", 2, "微模数外齿滚齿加工", machineIds.get("M7"), "M7", 35.0, 43.0, 8.0, 2.0, 56.0, opCandMap.get("PART-FLEXSPLINE-05#2"));
        insertTask(pid, orderIds.get("ORD-2026-003"), "ORD-2026-003", "PART-ENDCAP-03", 4, "同轴度检测与去毛刺", machineIds.get("M4"), "M4", 36.0, 40.0, 4.0, 1.2, 42.0, opCandMap.get("PART-ENDCAP-03#4"));
        insertTask(pid, orderIds.get("ORD-2026-005"), "ORD-2026-005", "PART-FLEXSPLINE-05", 1, "薄壁杯坯精密车削", machineIds.get("M2"), "M2", 38.0, 44.0, 6.0, 1.2, 46.0, opCandMap.get("PART-FLEXSPLINE-05#1"));
        insertTask(pid, orderIds.get("ORD-2026-008"), "ORD-2026-008", "PART-IMPELLER-08", 3, "轴孔精磨与键槽线割", machineIds.get("M6"), "M6", 38.0, 44.0, 6.0, 2.0, 48.0, opCandMap.get("PART-IMPELLER-08#3"));
        insertTask(pid, orderIds.get("ORD-2026-007"), "ORD-2026-007", "PART-NUTSEAT-07", 2, "精密螺母安装孔镗削", machineIds.get("M1"), "M1", 40.0, 46.0, 6.0, 1.2, 48.0, opCandMap.get("PART-NUTSEAT-07#2"));
        insertTask(pid, orderIds.get("ORD-2026-013"), "ORD-2026-013", "PART-VALVE-04", 2, "多向交叉油道镗铣", machineIds.get("M3"), "M3", 40.0, 48.0, 8.0, 1.5, 55.0, opCandMap.get("PART-VALVE-04#2"));
        insertTask(pid, orderIds.get("ORD-2026-018"), "ORD-2026-018", "PART-ENDCAP-03", 3, "止口配合面精磨", machineIds.get("M4"), "M4", 40.0, 45.0, 5.0, 1.0, 84.0, opCandMap.get("PART-ENDCAP-03#3"));
        insertTask(pid, orderIds.get("ORD-2026-020"), "ORD-2026-020", "PART-COUPLING-10", 1, "轴套车铣与定位孔加工", machineIds.get("M2"), "M2", 44.0, 49.0, 5.0, 1.0, 92.0, opCandMap.get("PART-COUPLING-10#1"));
        insertTask(pid, orderIds.get("ORD-2026-005"), "ORD-2026-005", "PART-FLEXSPLINE-05", 2, "微模数外齿滚齿加工", machineIds.get("M7"), "M7", 44.0, 52.0, 8.0, 1.2, 46.0, opCandMap.get("PART-FLEXSPLINE-05#2"));
        insertTask(pid, orderIds.get("ORD-2026-008"), "ORD-2026-008", "PART-IMPELLER-08", 4, "叶型轮廓检测与动平衡", machineIds.get("M8"), "M8", 44.0, 49.0, 5.0, 2.0, 48.0, opCandMap.get("PART-IMPELLER-08#4"));
        insertTask(pid, orderIds.get("ORD-2026-017"), "ORD-2026-017", "PART-IMPELLER-08", 1, "轮毂与流道五轴粗铣", machineIds.get("M1"), "M1", 46.0, 54.0, 8.0, 1.0, 86.0, opCandMap.get("PART-IMPELLER-08#1"));
        insertTask(pid, orderIds.get("ORD-2026-007"), "ORD-2026-007", "PART-NUTSEAT-07", 3, "基准安装面平面精磨", machineIds.get("M4"), "M4", 46.0, 51.0, 5.0, 1.2, 48.0, opCandMap.get("PART-NUTSEAT-07#3"));
        insertTask(pid, orderIds.get("ORD-2026-011"), "ORD-2026-011", "PART-EVSHAFT-06", 4, "轴颈外圆精密磨削", machineIds.get("M5"), "M5", 46.0, 51.0, 5.0, 2.5, 54.0, opCandMap.get("PART-EVSHAFT-06#4"));
        insertTask(pid, orderIds.get("ORD-2026-016"), "ORD-2026-016", "PART-NUTSEAT-07", 1, "基体外形卧式粗铣", machineIds.get("M3"), "M3", 48.0, 53.0, 5.0, 1.2, 57.0, opCandMap.get("PART-NUTSEAT-07#1"));
        insertTask(pid, orderIds.get("ORD-2026-013"), "ORD-2026-013", "PART-VALVE-04", 3, "精密节流槽线切割", machineIds.get("M6"), "M6", 48.0, 57.0, 9.0, 1.5, 55.0, opCandMap.get("PART-VALVE-04#3"));
        insertTask(pid, orderIds.get("ORD-2026-006"), "ORD-2026-006", "PART-EVSHAFT-06", 1, "阶梯轴坯车铣粗加工", machineIds.get("M2"), "M2", 49.0, 55.0, 6.0, 1.0, 72.0, opCandMap.get("PART-EVSHAFT-06#1"));
        insertTask(pid, orderIds.get("ORD-2026-007"), "ORD-2026-007", "PART-NUTSEAT-07", 4, "垂直度三坐标精检", machineIds.get("M4"), "M4", 51.0, 55.0, 4.0, 1.2, 48.0, opCandMap.get("PART-NUTSEAT-07#4"));
        insertTask(pid, orderIds.get("ORD-2026-014"), "ORD-2026-014", "PART-FLEXSPLINE-05", 3, "齿面与内孔精磨修形", machineIds.get("M5"), "M5", 51.0, 58.0, 7.0, 2.0, 56.0, opCandMap.get("PART-FLEXSPLINE-05#3"));
        insertTask(pid, orderIds.get("ORD-2026-011"), "ORD-2026-011", "PART-EVSHAFT-06", 5, "三坐标精检与终整", machineIds.get("M8"), "M8", 51.0, 55.0, 4.0, 2.5, 54.0, opCandMap.get("PART-EVSHAFT-06#5"));
        insertTask(pid, orderIds.get("ORD-2026-016"), "ORD-2026-016", "PART-NUTSEAT-07", 2, "精密螺母安装孔镗削", machineIds.get("M1"), "M1", 54.0, 60.0, 6.0, 1.2, 57.0, opCandMap.get("PART-NUTSEAT-07#2"));
        insertTask(pid, orderIds.get("ORD-2026-009"), "ORD-2026-009", "PART-RINGGEAR-09", 1, "环坯数控车铣加工", machineIds.get("M2"), "M2", 55.0, 61.0, 6.0, 1.0, 76.0, opCandMap.get("PART-RINGGEAR-09#1"));
        insertTask(pid, orderIds.get("ORD-2026-006"), "ORD-2026-006", "PART-EVSHAFT-06", 2, "斜齿轮齿形滚齿切削", machineIds.get("M3"), "M3", 55.0, 63.0, 8.0, 1.0, 72.0, opCandMap.get("PART-EVSHAFT-06#2"));
        insertTask(pid, orderIds.get("ORD-2026-018"), "ORD-2026-018", "PART-ENDCAP-03", 4, "同轴度检测与去毛刺", machineIds.get("M8"), "M8", 55.0, 58.0, 3.0, 1.0, 84.0, opCandMap.get("PART-ENDCAP-03#4"));
        insertTask(pid, orderIds.get("ORD-2026-017"), "ORD-2026-017", "PART-IMPELLER-08", 2, "叶片曲面五轴精铣", machineIds.get("M6"), "M6", 57.0, 67.0, 10.0, 1.0, 86.0, opCandMap.get("PART-IMPELLER-08#2"));
        insertTask(pid, orderIds.get("ORD-2026-013"), "ORD-2026-013", "PART-VALVE-04", 4, "主阀孔与密封面磨削", machineIds.get("M5"), "M5", 58.0, 64.0, 6.0, 1.5, 55.0, opCandMap.get("PART-VALVE-04#4"));
        insertTask(pid, orderIds.get("ORD-2026-014"), "ORD-2026-014", "PART-FLEXSPLINE-05", 4, "齿形误差综合检测", machineIds.get("M8"), "M8", 58.0, 62.0, 4.0, 2.0, 56.0, opCandMap.get("PART-FLEXSPLINE-05#4"));
        insertTask(pid, orderIds.get("ORD-2026-016"), "ORD-2026-016", "PART-NUTSEAT-07", 3, "基准安装面平面精磨", machineIds.get("M4"), "M4", 60.0, 65.0, 5.0, 1.2, 57.0, opCandMap.get("PART-NUTSEAT-07#3"));
        insertTask(pid, orderIds.get("ORD-2026-019"), "ORD-2026-019", "PART-RINGGEAR-09", 1, "环坯数控车铣加工", machineIds.get("M2"), "M2", 61.0, 67.0, 6.0, 1.0, 90.0, opCandMap.get("PART-RINGGEAR-09#1"));
        insertTask(pid, orderIds.get("ORD-2026-009"), "ORD-2026-009", "PART-RINGGEAR-09", 2, "精密内齿滚插成形", machineIds.get("M7"), "M7", 62.0, 71.0, 9.0, 1.0, 76.0, opCandMap.get("PART-RINGGEAR-09#2"));
        insertTask(pid, orderIds.get("ORD-2026-012"), "ORD-2026-012", "PART-GEARBOX-01", 2, "轴承孔系精密镗削", machineIds.get("M3"), "M3", 63.0, 70.0, 7.0, 1.0, 80.0, opCandMap.get("PART-GEARBOX-01#2"));
        insertTask(pid, orderIds.get("ORD-2026-005"), "ORD-2026-005", "PART-FLEXSPLINE-05", 3, "齿面与内孔精磨修形", machineIds.get("M5"), "M5", 64.0, 71.0, 7.0, 1.2, 46.0, opCandMap.get("PART-FLEXSPLINE-05#3"));
        insertTask(pid, orderIds.get("ORD-2026-013"), "ORD-2026-013", "PART-VALVE-04", 5, "流道精度三坐标复检", machineIds.get("M8"), "M8", 64.0, 68.0, 4.0, 1.5, 55.0, opCandMap.get("PART-VALVE-04#5"));
        insertTask(pid, orderIds.get("ORD-2026-016"), "ORD-2026-016", "PART-NUTSEAT-07", 4, "垂直度三坐标精检", machineIds.get("M4"), "M4", 65.0, 69.0, 4.0, 1.2, 57.0, opCandMap.get("PART-NUTSEAT-07#4"));
        insertTask(pid, orderIds.get("ORD-2026-015"), "ORD-2026-015", "PART-FLANGE-02", 1, "法兰盘车铣粗成形", machineIds.get("M2"), "M2", 67.0, 72.0, 5.0, 1.0, 82.0, opCandMap.get("PART-FLANGE-02#1"));
        insertTask(pid, orderIds.get("ORD-2026-006"), "ORD-2026-006", "PART-EVSHAFT-06", 3, "花键键槽慢走丝精加工", machineIds.get("M6"), "M6", 67.0, 73.0, 6.0, 1.0, 72.0, opCandMap.get("PART-EVSHAFT-06#3"));
        insertTask(pid, orderIds.get("ORD-2026-009"), "ORD-2026-009", "PART-RINGGEAR-09", 3, "齿圈端面双面精磨", machineIds.get("M4"), "M4", 71.0, 77.0, 6.0, 1.0, 76.0, opCandMap.get("PART-RINGGEAR-09#3"));
        insertTask(pid, orderIds.get("ORD-2026-012"), "ORD-2026-012", "PART-GEARBOX-01", 3, "内腔齿圈慢走丝精割", machineIds.get("M7"), "M7", 71.0, 78.0, 7.0, 1.0, 80.0, opCandMap.get("PART-GEARBOX-01#3"));
        insertTask(pid, orderIds.get("ORD-2026-005"), "ORD-2026-005", "PART-FLEXSPLINE-05", 4, "齿形误差综合检测", machineIds.get("M8"), "M8", 71.0, 75.0, 4.0, 1.2, 46.0, opCandMap.get("PART-FLEXSPLINE-05#4"));
        insertTask(pid, orderIds.get("ORD-2026-015"), "ORD-2026-015", "PART-FLANGE-02", 2, "圆周分度孔系钻镗", machineIds.get("M1"), "M1", 72.0, 77.0, 5.0, 1.0, 82.0, opCandMap.get("PART-FLANGE-02#2"));
        insertTask(pid, orderIds.get("ORD-2026-006"), "ORD-2026-006", "PART-EVSHAFT-06", 4, "轴颈外圆精密磨削", machineIds.get("M5"), "M5", 73.0, 78.0, 5.0, 1.0, 72.0, opCandMap.get("PART-EVSHAFT-06#4"));
        insertTask(pid, orderIds.get("ORD-2026-020"), "ORD-2026-020", "PART-COUPLING-10", 2, "弹性膜片精密线切割", machineIds.get("M6"), "M6", 73.0, 80.0, 7.0, 1.0, 92.0, opCandMap.get("PART-COUPLING-10#2"));
        insertTask(pid, orderIds.get("ORD-2026-009"), "ORD-2026-009", "PART-RINGGEAR-09", 4, "齿距累积误差终检", machineIds.get("M8"), "M8", 77.0, 81.0, 4.0, 1.0, 76.0, opCandMap.get("PART-RINGGEAR-09#4"));
        insertTask(pid, orderIds.get("ORD-2026-012"), "ORD-2026-012", "PART-GEARBOX-01", 4, "端面精密平面磨削", machineIds.get("M4"), "M4", 78.0, 83.0, 5.0, 1.0, 80.0, opCandMap.get("PART-GEARBOX-01#4"));
        insertTask(pid, orderIds.get("ORD-2026-006"), "ORD-2026-006", "PART-EVSHAFT-06", 5, "三坐标精检与终整", machineIds.get("M5"), "M5", 78.0, 83.0, 5.0, 1.0, 72.0, opCandMap.get("PART-EVSHAFT-06#5"));
        insertTask(pid, orderIds.get("ORD-2026-019"), "ORD-2026-019", "PART-RINGGEAR-09", 2, "精密内齿滚插成形", machineIds.get("M7"), "M7", 78.0, 87.0, 9.0, 1.0, 90.0, opCandMap.get("PART-RINGGEAR-09#2"));
        insertTask(pid, orderIds.get("ORD-2026-017"), "ORD-2026-017", "PART-IMPELLER-08", 3, "轴孔精磨与键槽线割", machineIds.get("M6"), "M6", 80.0, 86.0, 6.0, 1.0, 86.0, opCandMap.get("PART-IMPELLER-08#3"));
        insertTask(pid, orderIds.get("ORD-2026-020"), "ORD-2026-020", "PART-COUPLING-10", 3, "端面精磨与总成终检", machineIds.get("M4"), "M4", 83.0, 87.0, 4.0, 1.0, 92.0, opCandMap.get("PART-COUPLING-10#3"));
        insertTask(pid, orderIds.get("ORD-2026-015"), "ORD-2026-015", "PART-FLANGE-02", 3, "配合外圆与端面磨削", machineIds.get("M5"), "M5", 83.0, 89.0, 6.0, 1.0, 82.0, opCandMap.get("PART-FLANGE-02#3"));
        insertTask(pid, orderIds.get("ORD-2026-012"), "ORD-2026-012", "PART-GEARBOX-01", 5, "三坐标形位检测精整", machineIds.get("M8"), "M8", 83.0, 87.0, 4.0, 1.0, 80.0, opCandMap.get("PART-GEARBOX-01#5"));
        insertTask(pid, orderIds.get("ORD-2026-019"), "ORD-2026-019", "PART-RINGGEAR-09", 3, "齿圈端面双面精磨", machineIds.get("M4"), "M4", 87.0, 93.0, 6.0, 1.0, 90.0, opCandMap.get("PART-RINGGEAR-09#3"));
        insertTask(pid, orderIds.get("ORD-2026-017"), "ORD-2026-017", "PART-IMPELLER-08", 4, "叶型轮廓检测与动平衡", machineIds.get("M8"), "M8", 87.0, 92.0, 5.0, 1.0, 86.0, opCandMap.get("PART-IMPELLER-08#4"));
        insertTask(pid, orderIds.get("ORD-2026-015"), "ORD-2026-015", "PART-FLANGE-02", 4, "动平衡校验与精整", machineIds.get("M5"), "M5", 89.0, 94.0, 5.0, 1.0, 82.0, opCandMap.get("PART-FLANGE-02#4"));
        insertTask(pid, orderIds.get("ORD-2026-019"), "ORD-2026-019", "PART-RINGGEAR-09", 4, "齿距累积误差终检", machineIds.get("M8"), "M8", 93.0, 97.0, 4.0, 1.0, 90.0, opCandMap.get("PART-RINGGEAR-09#4"));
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

    private Long insertOrder(String no, String customer, Long jobId, double rel, double due, String prio, double weight, String status) {
        ProductionOrder o = new ProductionOrder();
        o.setOrderNo(no);
        o.setCustomerName(customer);
        o.setJobTemplateId(jobId);
        o.setQuantity(1);
        o.setReleaseTime(rel);
        o.setDueDate(due);
        o.setPriority(prio);
        o.setPriorityWeight(weight);
        o.setStatus(status);
        o.setBenchmarkTag("DEFAULT");
        o.setCreatedAt(LocalDateTime.now());
        orderMapper.insert(o);
        return o.getId();
    }

    private void insertTask(
            Long planId, Long orderId, String orderNo, String jobCode, int opIndex, String opName,
            Long machineId, String machineCode, double startTime, double endTime, double procTime,
            double priorityWeight, double dueDate, String candJson) {
        ScheduleTask st = new ScheduleTask();
        st.setPlanId(planId);
        st.setOrderId(orderId);
        st.setOrderNo(orderNo);
        st.setJobCode(jobCode);
        st.setOpIndex(opIndex);
        st.setOpName(opName);
        st.setMachineId(machineId);
        st.setMachineCode(machineCode);
        st.setStartTime(startTime);
        st.setEndTime(endTime);
        st.setProcTime(procTime);
        st.setPriorityWeight(priorityWeight);
        st.setDueDate(dueDate);
        st.setLocked(false);
        st.setChangedFlag(false);
        st.setCandidateMachinesJson(candJson);
        taskMapper.insert(st);
    }
}
