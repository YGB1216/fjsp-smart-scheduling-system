# 离散制造车间智能排产调度系统（FJSP-APS）

本科毕业设计《离散制造车间智能排产调度系统的设计与实现》全栈软件及仿真实现。系统完全基于自主编码算法（零外部大模型/黑盒商业求解器依赖），实现多目标静态优化排产、人机协同交互式甘特图拖拽微调、三类车间扰动仿真与低扰动滚动重调度，以及 Brandimarte MK01–MK10 国际基准算例横向对比实验。

---

## 快速启动（最简上手）

1. **一键启动**：直接双击项目根目录下的 **`一键启动排产系统.bat`**（默认使用 H2 内存/本地兼容模式，开箱即用，无需配置 MySQL）。
   - 脚本将自动依次拉起 Python 算法服务（`8000`）、Java Spring Boot 后端（`8080`）与 Vue 3 前端界面（`5173`）；
   - 待三端全部就绪后，将自动调用默认浏览器打开 **`http://localhost:5173`**。
2. **默认测试账号**（登录页支持一键填充）：
   - **系统管理员**：`admin` / `admin123`
   - **车间排产员**：`scheduler` / `sched123`（推荐演示账号）
   - **生产主管**：`supervisor` / `super123`
3. **一键停止**：使用完毕后，双击项目根目录下的 **`一键停止排产系统.bat`**，即可安全关闭占用 `8000 / 8080 / 5173` 端口的全部排产系统进程与服务窗口。

---

## 一、系统技术架构与工程目录

```text
DE/
├── algorithm-service/          # Python 3.10+ + FastAPI + NumPy 排产算法与仿真微服务 (Port 8000)
│   ├── app/
│   │   ├── main.py             # FastAPI REST 入口
│   │   ├── models/schemas.py   # Pydantic v2 请求/响应模型
│   │   ├── benchmarks/         # Brandimarte MK01–MK10 原生 .fjs 算例数据与解析器
│   │   └── core/
│   │       ├── decoder.py      # OS+MS 双层编码、考虑维护窗的插入式解码与多目标适应度评估
│   │       ├── heuristics.py   # FCFS / SPT 传统启发式调度基准
│   │       ├── genetic.py      # 标准遗传算法 (SGA) 与自研改进遗传算法 (IGA)
│   │       ├── rescheduler.py  # 事件驱动低扰动滚动重调度引擎 (含全局重排对比)
│   │       └── validator.py    # 排产合法性校验与拓扑局部右移顺延修复器
│   └── tests/test_algorithms.py # pytest 全量算法与约束校验单元测试
├── backend/                    # Java 17 + Spring Boot 3.2 + MyBatis-Plus 业务后端 (Port 8080)
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/fjsp/      # JWT+RBAC 鉴权、工厂建模、订单、排产版本、重调度与审计模块
│       └── resources/
│           ├── application.yml         # 默认 H2 (MySQL 兼容模式) 开发配置，开箱即用
│           ├── application-mysql.yml   # 标准 MySQL 8.0 生产/答辩配置 Profile
│           └── db/schema-h2.sql        # H2 自动初始化建表脚本
├── frontend/                   # Vue 3 + Vite + Element Plus + Axios + ECharts 前端 (Port 5173)
│   └── src/
│       ├── components/GanttChart.vue   # 自研可拖拽交互式甘特图组件 (支持候选机台高亮/冲突提示)
│       └── views/                      # 登录、仪表盘、工厂建模、订单、静态排产、甘特图、重调度沙盘、MK对比实验、权限审计
├── sql/                        # MySQL 8.0 数据库脚本
│   ├── schema.sql              # 完整 11 张业务表建表 DDL
│   └── init_data.sql           # 初始化车间/机台/维护窗/工艺路线/订单及演示账号
├── experiments/                # Brandimarte MK01–MK10 离线批量对比实验脚本与 CSV/MD 产出
│   ├── run_mk_experiments.py
│   └── output/                 # 实测 CSV 与 Markdown 汇总报告
├── start-all.ps1               # Windows PowerShell 一键启动三端脚本（含端口就绪检测与自动打开浏览器）
├── 一键启动排产系统.bat          # Windows 双击快捷启动脚本（默认 H2 模式，自动打开浏览器）
└── 一键停止排产系统.bat          # Windows 双击快捷停止脚本（安全清理 8000 / 8080 / 5173 进程）
```

---

## 二、核心自研算法设计

1. **传统基准规则**：`FCFS`（先来先服务）、`SPT`（最短加工时间）。
2. **标准遗传算法（SGA）**：100% 随机初始化 + 固定交叉/变异概率，用于论文基线对比。
3. **自研改进遗传算法（IGA）**：
   - **双层编码与插入式解码**：等长 OS（工序序列）+ MS（机器选择）编码，解码时严格避开设备维护/故障不可用时间窗与已锁定工序，天然保证零工艺逆序、零单机时间重叠。
   - **启发式混合初始化**：30% 全局最小负载均衡（GLB）+ 30% 局部最小耗时/EDD 引导初始化 + 40% 随机初始化。
   - **多目标归一化适应度**：$F_{static} = w_1 C'_{max} + w_2 T'_{tardy} + w_3 L'_{imb}$，动态标定归一化基准并支持界面自定义权重。
   - **自适应进化算子 + Top-K 精英保留 + 瓶颈邻域搜索**：按个体适应度相对种群均值/最优值动态调整 $P_c$、$P_m$，结合 POX 工序交叉、均匀机台交叉与瓶颈机台局部搜索。
4. **事件驱动低扰动滚动重调度**：
   - 支持软件仿真注入 **设备突发故障停机**、**客户加急插单**、**关键工序加工超时** 三类扰动事件。
   - 触发时刻 $t_d$ 到来时严格锁定已完成及正在加工的在制工序，保留未受影响区域工序并在目标函数中叠加 **计划偏离稳定性惩罚项** $w_4 S'_{dev}$，同屏输出「低扰动局部重排」与「全局推倒重排」定量对比。
5. **人工拖拽校验与拓扑顺延修复**：支持前端拖拽更换可选机台/微调开工时间，实时检测工艺顺序/单机重叠/维护窗冲突并支持一键局部右移顺延修复。

---

## 三、环境要求与启动方式

### 环境依赖
- **JDK 17+**（本机已验证 `Java 17.0.12`）
- **Python 3.10+**（依赖见 `algorithm-service/requirements.txt`）
- **Node.js 18+ / npm**（本机已验证 `Node v24.11.0`）
- **MySQL 8.0**（可选：默认 `h2` Profile 开箱即用；切换 `mysql` Profile 可直连 MySQL 8.0）

### 一键启动（推荐）
- **最简方式（双击运行）**：直接双击项目根目录的 **`一键启动排产系统.bat`** 即可拉起三端并自动打开浏览器；双击 **`一键停止排产系统.bat`** 即可安全关闭全部服务。
- **命令行方式**：在项目根目录 `C:\Users\13499\Desktop\DE` 打开 PowerShell 运行：
```powershell
# 默认使用 H2 (MySQL 兼容模式) 开箱即用，三端就绪后自动打开 http://localhost:5173
.\start-all.ps1

# 或切换为直连本地 MySQL 8.0（需先导入 sql/schema.sql 和 sql/init_data.sql 并配置密码）
.\start-all.ps1 -Profile mysql
```

### 手动分端启动
1. **Python 算法微服务（端口 8000）**
   ```powershell
   cd algorithm-service
   python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
   ```
2. **Java Spring Boot 后端（端口 8080）**
   ```powershell
   cd backend
   java -jar target/fjsp-scheduling-backend-1.0.0.jar --spring.profiles.active=h2
   ```
   > 若切换至 MySQL 8.0：先在 MySQL 中执行 `sql/schema.sql` 与 `sql/init_data.sql`，再通过环境变量 `MYSQL_USER` / `MYSQL_PASSWORD` 或编辑 `backend/src/main/resources/application-mysql.yml`，并以 `--spring.profiles.active=mysql` 启动。
3. **Vue 3 前端（端口 5173）**
   ```powershell
   cd frontend
   npm install
   npm run dev
   ```

---

## 四、默认演示账号（RBAC 权限分级）

后端采用 BCrypt 加密存储密码并实施 JWT + 角色注解拦截，登录页支持一键填充：

| 角色 | 账号 | 密码 | 权限说明 |
|------|------|------|----------|
| 系统管理员 (`ADMIN`) | `admin` | `admin123` | 全模块操作 + 用户管理 + 审计日志 |
| 车间排产员 (`SCHEDULER`) | `scheduler` | `sched123` | 建模建模/算例导入/排产求解/甘特图微调/动态重调度 |
| 生产主管 (`SUPERVISOR`) | `supervisor` | `super123` | 全局监控查看、方案发布审批与审计追溯 |

---

## 五、答辩演示推荐流程

1. 使用 `scheduler / sched123` 登录，浏览 **调度总览仪表盘**。
2. 进入 **工厂建模与算例**，查看默认 8 台柔性加工设备、3 个计划维护窗口、10 种典型零件柔性工艺与 20 笔默认仿真订单，并体验一键导入 `MK01` 国际基准算例。
3. 进入 **智能静态排产**，点击「四算法同批一键对比求解」，查看 `FCFS / SPT / SGA / IGA` 指标对比与 ECharts 进化收敛曲线、机台负荷柱状图。
4. 进入 **交互式甘特图**，拖拽任意工序调整开工时刻或切换候选机台，触发红色冲突告警后点击「一键局部顺延修复」并另存为人工微调版本。
5. 进入 **异常低扰动重排**，注入设备突发故障/急单插单/工序超时，同屏对比「重排前 vs 低扰动局部重排 vs 全局推倒重排」的甘特图与计划扰动率降幅。
6. 进入 **MK01–MK10 实验**，运行公开算例横向对比并一键导出 CSV 论文制图数据。
