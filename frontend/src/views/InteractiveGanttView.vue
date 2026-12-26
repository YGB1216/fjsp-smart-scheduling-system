<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">
          人机协同交互式甘特图
          <span class="page-title-code">全息拖拽调度</span>
        </h2>
        <p class="page-subtitle">支持排产员拖拽工序切换候选机台或微调开工时刻，实时触发约束冲突红警并一键执行拓扑局部右移顺延修复</p>
      </div>
      <div class="gantt-actions">
        <el-select v-model="selectedPlanId" style="width:285px" placeholder="选择排产方案" @change="loadPlan">
          <el-option
            v-for="p in plans"
            :key="p.id"
            :label="`#${p.id} ${p.planName} (Cmax=${p.makespan})`"
            :value="p.id"
          />
        </el-select>
        <el-button @click="resetChanges" :disabled="!dirty">撤销全部拖拽</el-button>
        <el-button
          type="warning"
          class="energy-repair-btn"
          :class="{ 'has-conflict-pulse': conflicts.length > 0 }"
          :loading="repairing"
          @click="runRepair"
          :disabled="!planDetail"
        >
          一键局部顺延修复
        </el-button>
        <el-button type="primary" :loading="saving" @click="saveAsNewVersion" :disabled="!planDetail">
          另存为人工微调版本
        </el-button>
      </div>
    </div>

    <div v-if="!planDetail" class="panel-card empty-gantt">
      <div class="empty-code">暂无激活排产方案</div>
      <p>暂无可展示的排产方案，请先前往 <el-button link type="primary" @click="router.push('/static-schedule')">智能静态排产引擎</el-button> 生成方案。</p>
    </div>

    <template v-else>
      <!-- Live Telemetry Metrics Bar -->
      <div class="kpi-grid">
        <div class="kpi-card" style="--hud-corner-color:#00E5FF">
          <div class="kpi-head">
            <span class="kpi-label">当前最大完工时间</span>
            <span class="kpi-tag">实时 Cmax</span>
          </div>
          <span class="kpi-value val-cyan">{{ liveMakespan }}</span>
          <span class="kpi-foot">原基准方案 Cmax = {{ planDetail.plan.makespan }}</span>
        </div>

        <div
          class="kpi-card"
          :style="conflicts.length ? '--hud-corner-color:#FF3B5C' : '--hud-corner-color:#00E676'"
        >
          <div class="kpi-head">
            <span class="kpi-label">实时约束校验状态</span>
            <span class="kpi-tag">冲突检测</span>
          </div>
          <span class="kpi-value conflict-kpi" :class="conflicts.length ? 'val-red' : 'val-green'">
            <span class="hud-pulse-dot" :class="conflicts.length ? 'is-danger' : 'is-online'"></span>
            {{ conflicts.length ? `${conflicts.length} 处冲突` : '0 冲突' }}
          </span>
          <span class="kpi-foot">{{ conflicts.length ? '点击「一键局部顺延修复」自动消解' : '工艺顺序 / 单机排他 / 维护窗全部合法' }}</span>
        </div>

        <div class="kpi-card">
          <div class="kpi-head">
            <span class="kpi-label">工序总数 / 已锁定</span>
            <span class="kpi-tag">工序状态</span>
          </div>
          <span class="kpi-value">
            {{ workingTasks.length }}
            <small class="kpi-sub-val">/ {{ lockedCount }}</small>
          </span>
          <span class="kpi-foot">人工微调变动工序：{{ changedCount }} 道</span>
        </div>

        <div class="kpi-card" style="--hud-corner-color:#0EA5E9">
          <div class="kpi-head">
            <span class="kpi-label">实时平均设备利用率</span>
            <span class="kpi-tag">机台负荷</span>
          </div>
          <span class="kpi-value val-sky">{{ liveUtil }}%</span>
          <span class="kpi-foot">来源算法：{{ planDetail.plan.algorithm }}</span>
        </div>
      </div>

      <!-- Inline Selected Operation Inspector Strip -->
      <div v-if="selectedTask" class="panel-card quick-edit-bar">
        <div class="qe-info">
          <span class="hud-code-tag">当前选中工序</span>
          <el-tag type="primary" effect="dark">{{ selectedTask.orderNo }} - O{{ selectedTask.opIndex }}</el-tag>
          <b class="qe-op-name">{{ selectedTask.opName }}</b>
          <span class="qe-job-code mono">({{ selectedTask.jobCode }})</span>
          <el-tag v-if="selectedTask.locked" type="info" size="small">已锁定</el-tag>
        </div>
        <div class="qe-controls" v-if="!selectedTask.locked">
          <span class="qe-lbl">加工机台：</span>
          <el-select
            :model-value="selectedTask.machineCode"
            size="small"
            style="width:150px"
            @change="(m) => applyManualEdit(selectedTask, m, selectedTask.startTime)"
          >
            <el-option
              v-for="c in selectedTask.candidates"
              :key="c.machineCode"
              :label="`${c.machineCode} (耗时 ${c.procTime})`"
              :value="c.machineCode"
            />
          </el-select>
          <span class="qe-lbl">开工时刻：</span>
          <el-input-number
            :model-value="selectedTask.startTime"
            size="small"
            :min="0"
            :step="1"
            style="width:115px"
            @change="(st) => applyManualEdit(selectedTask, selectedTask.machineCode, st)"
          />
          <span class="qe-end-badge mono">完工时刻：{{ selectedTask.endTime }}</span>
        </div>
      </div>

      <!-- Main Holographic Interactive Gantt -->
      <div class="panel-card gantt-frame">
        <GanttChart
          :machines="planDetail.machines"
          :tasks="workingTasks"
          :unavailable-windows="planDetail.unavailableWindows"
          :machine-utilizations="liveMachineUtils"
          :conflicts="conflicts"
          :editable="true"
          :highlight-changed="true"
          :selected-key="selectedTask ? `${selectedTask.orderNo}#${selectedTask.opIndex}` : ''"
          @select="(t) => (selectedTask = t)"
          @task-moved="onTaskDragged"
        />
      </div>

      <!-- Tactical Conflict Alert Console -->
      <div v-if="conflicts.length > 0" class="panel-card hud-alert-danger">
        <h3 class="section-title conflict-title">
          <span class="hud-pulse-dot is-danger"></span>
          检测到 {{ conflicts.length }} 处排产约束冲突（红警条纹脉冲工序）
          <span class="section-code">约束冲突告警</span>
        </h3>
        <ul class="conflict-list">
          <li v-for="(c, idx) in conflicts" :key="idx">
            <el-tag size="small" type="danger" effect="dark" style="margin-right:8px">{{ c.conflict_type }}</el-tag>
            <span>{{ c.message }}</span>
          </li>
        </ul>
      </div>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import api from '../api/client'
import GanttChart from '../components/GanttChart.vue'

const route = useRoute()
const router = useRouter()

const plans = ref([])
const selectedPlanId = ref(null)
const planDetail = ref(null)
const workingTasks = ref([])
const originalTasks = ref([])
const conflicts = ref([])
const selectedTask = ref(null)
const dirty = ref(false)
const repairing = ref(false)
const saving = ref(false)

const lockedCount = computed(() => workingTasks.value.filter((t) => t.locked).length)
const changedCount = computed(() => workingTasks.value.filter((t) => t.changedFlag).length)

const liveMakespan = computed(() => {
  if (!workingTasks.value.length) return 0
  return Number(Math.max(...workingTasks.value.map((t) => t.endTime)).toFixed(2))
})

const liveMachineUtils = computed(() => {
  const map = {}
  const ms = planDetail.value?.machines || []
  ms.forEach((m) => (map[m] = 0))
  workingTasks.value.forEach((t) => {
    map[t.machineCode] = (map[t.machineCode] || 0) + t.procTime
  })
  const cmax = liveMakespan.value || 1
  const out = {}
  Object.keys(map).forEach((m) => {
    out[m] = Number(((map[m] / cmax) * 100).toFixed(1))
  })
  return out
})

const liveUtil = computed(() => {
  const vals = Object.values(liveMachineUtils.value)
  if (!vals.length) return 0
  return Number((vals.reduce((a, b) => a + b, 0) / vals.length).toFixed(2))
})

async function loadPlans() {
  plans.value = await api.get('/schedules')
  const qId = route.query.planId ? Number(route.query.planId) : null
  if (qId && plans.value.some((p) => p.id === qId)) {
    selectedPlanId.value = qId
  } else if (plans.value.length) {
    selectedPlanId.value = plans.value[0].id
  }
  if (selectedPlanId.value) await loadPlan()
}

async function loadPlan() {
  if (!selectedPlanId.value) return
  planDetail.value = await api.get(`/schedules/${selectedPlanId.value}`)
  workingTasks.value = JSON.parse(JSON.stringify(planDetail.value.tasks || []))
  originalTasks.value = JSON.parse(JSON.stringify(planDetail.value.tasks || []))
  conflicts.value = []
  selectedTask.value = null
  dirty.value = false
}

function resetChanges() {
  workingTasks.value = JSON.parse(JSON.stringify(originalTasks.value))
  conflicts.value = []
  dirty.value = false
  selectedTask.value = null
}

function onTaskDragged({ task, targetMachine, newStart, rejectedMachine }) {
  if (rejectedMachine) {
    ElMessage.warning(`工序 ${task.orderNo}-O${task.opIndex} 不支持在机台 ${rejectedMachine} 上加工，已保留原机台`)
  }
  applyManualEdit(task, targetMachine, newStart)
}

async function applyManualEdit(task, newMachine, newStart) {
  const target = workingTasks.value.find((t) => t.orderNo === task.orderNo && t.opIndex === task.opIndex)
  if (!target || target.locked) return
  const cand = (target.candidates || []).find((c) => c.machineCode === newMachine)
  const procTime = cand ? Number(cand.procTime) : target.procTime
  const st = Math.max(0, Number(Number(newStart).toFixed(2)))
  target.machineCode = newMachine
  target.procTime = procTime
  target.startTime = st
  target.endTime = Number((st + procTime).toFixed(2))
  target.changedFlag = true
  selectedTask.value = target
  dirty.value = true

  // Real-time conflict detection via backend -> Python validator
  const val = await api.post(`/schedules/${selectedPlanId.value}/validate`, {
    tasks: workingTasks.value,
  })
  conflicts.value = val.conflicts || []
}

async function runRepair() {
  repairing.value = true
  try {
    const res = await api.post(`/schedules/${selectedPlanId.value}/repair`, {
      tasks: workingTasks.value,
    })
    workingTasks.value = res.repairedTasks || []
    conflicts.value = res.validation?.conflicts || []
    dirty.value = true
    ElMessage.success(`局部顺延修复完成！共顺延调整 ${res.shiftedCount} 道工序，当前冲突数=${conflicts.value.length}`)
  } finally {
    repairing.value = false
  }
}

async function saveAsNewVersion() {
  try {
    const { value: planName } = await ElMessageBox.prompt('请输入新版本排产方案名称', '另存为人工微调版本', {
      inputValue: `${planDetail.value.plan.planName} (人工微调)`,
      confirmButtonText: '确认保存',
      cancelButtonText: '取消',
    })
    saving.value = true
    const saved = await api.post(`/schedules/${selectedPlanId.value}/save-manual`, {
      planName,
      tasks: workingTasks.value,
    })
    ElMessage.success(`已保存新版本：${saved.plan.planCode} (Cmax=${saved.plan.makespan})`)
    await loadPlans()
    selectedPlanId.value = saved.plan.id
    await loadPlan()
  } catch {
    // cancelled
  } finally {
    saving.value = false
  }
}

onMounted(loadPlans)
</script>

<style scoped>
.gantt-actions {
  display: flex;
  gap: 10px;
  align-items: center;
  flex-wrap: wrap;
}

.energy-repair-btn {
  letter-spacing: 0.04em;
  border-width: 1.5px !important;
  box-shadow: 0 0 16px rgba(255, 176, 32, 0.28) !important;
}

.energy-repair-btn.has-conflict-pulse {
  animation: repairEnergyPulse 1.3s infinite ease-in-out;
}

@keyframes repairEnergyPulse {
  0%, 100% {
    box-shadow: 0 0 10px rgba(255, 176, 32, 0.45), 0 0 0 0 rgba(255, 107, 0, 0.55);
  }
  50% {
    box-shadow: 0 0 24px rgba(255, 176, 32, 0.85), 0 0 0 5px rgba(255, 107, 0, 0);
  }
}

.empty-gantt {
  text-align: center;
  padding: 56px 20px;
  color: #7FA2C6;
}

.empty-code {
  color: #00E5FF;
  font-size: 12px;
  letter-spacing: 0.14em;
  margin-bottom: 8px;
}

.val-cyan { color: #00E5FF; text-shadow: 0 0 14px rgba(0, 229, 255, 0.28); }
.val-green { color: #00E676; text-shadow: 0 0 14px rgba(0, 230, 118, 0.28); }
.val-red { color: #FF3B5C; text-shadow: 0 0 14px rgba(255, 59, 92, 0.35); }
.val-sky { color: #38BDF8; }

.conflict-kpi {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.kpi-sub-val {
  font-size: 14px;
  color: #6C8CAE;
}

.quick-edit-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  padding: 12px 18px;
  background: rgba(8, 22, 44, 0.90);
}

.qe-info,
.qe-controls {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.qe-op-name {
  color: #EAF6FF;
  font-size: 13.5px;
}

.qe-job-code {
  color: #6E91B5;
  font-size: 12px;
}

.qe-lbl {
  font-size: 11.5px;
  color: #82A6CA;
  letter-spacing: 0.05em;
}

.qe-end-badge {
  font-size: 12px;
  color: #00E5FF;
  background: rgba(0, 229, 255, 0.10);
  border: 1px solid rgba(0, 229, 255, 0.28);
  padding: 2px 8px;
  border-radius: 2px;
}

.gantt-frame {
  padding: 14px;
}

.conflict-title {
  color: #FF8097 !important;
}

.conflict-title::before {
  background: #FF3B5C !important;
  box-shadow: 0 0 10px rgba(255, 59, 92, 0.85) !important;
}

.conflict-list {
  margin: 0;
  padding-left: 16px;
  font-size: 13px;
  color: #FFD5DD;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
</style>
