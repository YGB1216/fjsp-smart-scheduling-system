<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">
          车间异常仿真与低扰动滚动重调度沙盘
          <span class="page-title-code">动态扰动仿真</span>
        </h2>
        <p class="page-subtitle">注入设备故障停机 / 客户加急插单 / 关键工序超时扰动，严格锁定在制工序并对比「低扰动局部重排」与「全局推倒重排」</p>
      </div>
    </div>

    <!-- Tactical Disturbance Injection Console -->
    <div class="panel-card hud-alert-warning alarm-console">
      <div class="console-strip">
        <div class="cs-left">
          <span class="hud-pulse-dot is-warning"></span>
          <span>事件驱动滚动重调度仿真控制台</span>
        </div>
        <span class="cs-mode">当前事件：{{ form.eventType === 'MACHINE_FAULT' ? '设备突发故障' : form.eventType === 'URGENT_ORDER' ? '客户加急插单' : '工序加工超时' }}</span>
      </div>

      <div class="sandbox-grid">
        <div>
          <label class="fld-lbl">01 · 选择原基准排产方案</label>
          <el-select v-model="form.sourcePlanId" style="width:100%" placeholder="请选择基准方案" @change="onSelectSource">
            <el-option
              v-for="p in plans"
              :key="p.id"
              :label="`#${p.id} ${p.planName} (${p.algorithm}, Cmax=${p.makespan})`"
              :value="p.id"
            />
          </el-select>
        </div>

        <div>
          <label class="fld-lbl">02 · 注入扰动事件类型</label>
          <el-radio-group v-model="form.eventType" style="width:100%">
            <el-radio-button value="MACHINE_FAULT">设备突发故障</el-radio-button>
            <el-radio-button value="URGENT_ORDER">客户加急插单</el-radio-button>
            <el-radio-button value="OP_OVERTIME">工序加工超时</el-radio-button>
          </el-radio-group>
        </div>

        <div>
          <label class="fld-lbl">03 · 触发时刻 td 与稳定性权重 w4</label>
          <div style="display:flex; gap:8px">
            <el-input-number v-model="form.triggerTime" :min="0" :step="2" style="width:130px" />
            <el-input-number v-model="form.w4Stability" :min="0.05" :max="1" :step="0.05" style="width:130px" />
          </div>
        </div>
      </div>

      <!-- Event-specific Tactical Parameter Bay -->
      <div class="event-params-box">
        <template v-if="form.eventType === 'MACHINE_FAULT'">
          <span class="ep-item">
            <span class="ep-lbl">故障机台：</span>
            <el-select v-model="form.faultMachineCode" style="width:115px">
              <el-option v-for="m in sourceDetail?.machines || []" :key="m" :label="m" :value="m" />
            </el-select>
          </span>
          <span class="ep-item">
            <span class="ep-lbl">停机时长(h)：</span>
            <el-input-number v-model="form.faultDuration" :min="2" :max="100" :step="2" style="width:120px" />
          </span>
        </template>

        <template v-else-if="form.eventType === 'URGENT_ORDER'">
          <span class="ep-item">
            <span class="ep-lbl">急单编号：</span>
            <el-input v-model="form.urgentOrderNo" style="width:155px" />
          </span>
          <span class="ep-item">
            <span class="ep-lbl">工艺路线：</span>
            <el-select v-model="form.urgentJobTemplateId" style="width:215px" placeholder="默认快速急单工艺">
              <el-option label="自动生成2道快速急单工序" :value="null" />
              <el-option v-for="j in jobTemplates" :key="j.id" :label="`${j.code} ${j.name}`" :value="j.id" />
            </el-select>
          </span>
          <span class="ep-item">
            <span class="ep-lbl">承诺交期：</span>
            <el-input-number v-model="form.urgentDueDate" :min="10" :step="4" style="width:115px" />
          </span>
        </template>

        <template v-else>
          <span class="ep-item">
            <span class="ep-lbl">超时工序：</span>
            <el-select v-model="form.targetTaskKey" style="width:265px" placeholder="选择工序">
              <el-option
                v-for="t in overtimeCandidates"
                :key="`${t.orderNo}#${t.opIndex}`"
                :label="`${t.orderNo}-O${t.opIndex} (${t.machineCode}, [${t.startTime}-${t.endTime}])`"
                :value="`${t.orderNo}#${t.opIndex}`"
              />
            </el-select>
          </span>
          <span class="ep-item">
            <span class="ep-lbl">延长耗时：</span>
            <el-input-number v-model="form.extraProcTime" :min="2" :max="60" :step="2" style="width:120px" />
          </span>
        </template>

        <el-checkbox v-model="form.compareGlobal" style="margin-left:auto">同时对比「全局推倒重排」</el-checkbox>
        <el-button type="danger" class="inject-btn" :loading="running" :disabled="!form.sourcePlanId" @click="executeReschedule">
          注入扰动并执行低扰动重调度
        </el-button>
      </div>
    </div>

    <!-- Reschedule Result Telemetry Comparison -->
    <template v-if="result">
      <div class="compare-cards">
        <!-- Baseline Card -->
        <div class="panel-card cmp-card base-card" style="--hud-corner-color:#00E5FF">
          <div class="cmp-header">
            <span class="cmp-tag">原基准方案 (扰动前)</span>
            <span class="hud-code-tag">原计划</span>
          </div>
          <div class="cmp-row">
            <span>最大完工时间 Cmax</span>
            <b class="mono val-cyan">{{ result.baselineMetrics.makespan }}</b>
          </div>
          <div class="cmp-row">
            <span>平均设备利用率</span>
            <b class="mono">{{ result.baselineMetrics.machine_utilization }}%</b>
          </div>
          <div class="cmp-row">
            <span>加权总逾期惩罚</span>
            <b class="mono">{{ result.baselineMetrics.total_tardiness }}</b>
          </div>
          <div class="cmp-row">
            <span>在制 / 已完工锁定工序</span>
            <b class="mono">{{ result.localLockedCount }} 道（已锁定）</b>
          </div>
        </div>

        <!-- Local Low-Disruption Card -->
        <div class="panel-card cmp-card local-card" style="--hud-corner-color:#00E676">
          <div class="cmp-header">
            <span class="cmp-tag val-green">低扰动局部滚动重排</span>
            <el-tag size="small" type="success" effect="dark">推荐方案</el-tag>
          </div>
          <div class="cmp-row">
            <span>最大完工时间 Cmax</span>
            <span class="mono">
              <b class="val-cyan">{{ result.localPlan.plan.makespan }}</b>
              <span class="delta-pill" :class="localCmaxDelta > 0 ? 'd-warn' : 'd-good'">
                {{ formatDelta(localCmaxDelta) }}
              </span>
            </span>
          </div>
          <div class="cmp-row">
            <span>平均设备利用率</span>
            <span class="mono">
              <b>{{ result.localPlan.plan.machineUtilization }}%</b>
              <span class="delta-pill" :class="localUtilDelta >= 0 ? 'd-good' : 'd-warn'">
                {{ formatDelta(localUtilDelta, '%') }}
              </span>
            </span>
          </div>
          <div class="cmp-row">
            <span>计划扰动率 (越低越稳)</span>
            <b class="mono val-green big-rate">{{ result.localPlan.plan.disruptionRate }}%</b>
          </div>
          <div class="cmp-row">
            <span>变动工序 / 约束校验</span>
            <span class="mono">
              <b>{{ result.localChangedTasks.length }} 道</b> ·
              <span :class="result.localValidation.valid ? 'val-green' : 'val-red'">
                {{ result.localValidation.valid ? '零冲突合法' : '存在冲突' }}
              </span>
            </span>
          </div>
        </div>

        <!-- Global Re-schedule Comparison Card -->
        <div v-if="result.globalPlan" class="panel-card cmp-card global-card" style="--hud-corner-color:#FFB020">
          <div class="cmp-header">
            <span class="cmp-tag val-amber">全局推倒重排 (对比基准)</span>
            <el-tag size="small" type="warning">全局对比</el-tag>
          </div>
          <div class="cmp-row">
            <span>最大完工时间 Cmax</span>
            <span class="mono">
              <b>{{ result.globalPlan.plan.makespan }}</b>
              <span class="delta-pill" :class="globalCmaxDelta > 0 ? 'd-warn' : 'd-good'">
                {{ formatDelta(globalCmaxDelta) }}
              </span>
            </span>
          </div>
          <div class="cmp-row">
            <span>平均设备利用率</span>
            <span class="mono">
              <b>{{ result.globalPlan.plan.machineUtilization }}%</b>
              <span class="delta-pill" :class="globalUtilDelta >= 0 ? 'd-good' : 'd-warn'">
                {{ formatDelta(globalUtilDelta, '%') }}
              </span>
            </span>
          </div>
          <div class="cmp-row">
            <span>计划扰动率</span>
            <b class="mono val-red big-rate">{{ result.globalPlan.plan.disruptionRate }}%</b>
          </div>
          <div class="cmp-row">
            <span>变动工序 / 局部扰动降幅</span>
            <b class="mono val-amber">
              {{ result.globalChangedTasks.length }} 道 (-{{ (result.globalPlan.plan.disruptionRate - result.localPlan.plan.disruptionRate).toFixed(1) }}pp)
            </b>
          </div>
        </div>
      </div>

      <!-- Synchronized Before vs After Holographic Gantt Charts -->
      <div class="panel-card">
        <h3 class="section-title">
          重排前基准方案甘特图
          <span class="hud-code-tag">扰动前 · td = {{ form.triggerTime }}</span>
        </h3>
        <GanttChart
          :machines="result.sourcePlan.machines"
          :tasks="result.sourcePlan.tasks"
          :unavailable-windows="result.sourcePlan.unavailableWindows"
          :machine-utilizations="result.sourcePlan.machineUtilizations"
          :trigger-time="form.triggerTime"
          :min-horizon="maxCompareHorizon"
          :show-legend="false"
        />

        <div class="after-gantt-bar">
          <h3 class="section-title" style="margin:0">
            重排后方案甘特图（严格锁定在制/完工工序，琥珀光晕高亮变动工序）
          </h3>
          <el-radio-group v-if="result.globalPlan" v-model="afterViewMode" size="small">
            <el-radio-button value="LOCAL">低扰动局部重排 ({{ result.localPlan.plan.disruptionRate }}%)</el-radio-button>
            <el-radio-button value="GLOBAL">全局推倒重排 ({{ result.globalPlan.plan.disruptionRate }}%)</el-radio-button>
          </el-radio-group>
        </div>
        <GanttChart
          :machines="activeAfterPlan.machines"
          :tasks="activeAfterPlan.tasks"
          :unavailable-windows="result.updatedUnavailableWindows"
          :machine-utilizations="activeAfterPlan.machineUtilizations"
          :trigger-time="form.triggerTime"
          :highlight-changed="true"
          :min-horizon="maxCompareHorizon"
        />
      </div>

      <!-- Changed Tasks Detail Table -->
      <div class="panel-card">
        <h3 class="section-title">
          受影响变动工序明细 ({{ afterViewMode === 'LOCAL' ? '低扰动局部重排' : '全局重排' }}，共 {{ activeChangedTasks.length }} 道)
          <span class="section-code">变动清单</span>
        </h3>
        <el-table :data="activeChangedTasks" border stripe size="small" max-height="280">
          <el-table-column prop="order_no" label="订单号" width="160">
            <template #default="{ row }"><span class="mono">{{ row.order_no }}</span></template>
          </el-table-column>
          <el-table-column prop="op_index" label="工序号" width="80">
            <template #default="{ row }"><span class="mono">O{{ row.op_index }}</span></template>
          </el-table-column>
          <el-table-column prop="op_name" label="工序名称" min-width="140" />
          <el-table-column prop="change_type" label="变动类型" width="145">
            <template #default="{ row }">
              <el-tag size="small" :type="row.change_type === 'NEW_ORDER' ? 'danger' : row.change_type === 'TIME_SHIFTED' ? 'warning' : 'primary'">
                {{ row.change_type === 'NEW_ORDER' ? '新增急单' : row.change_type === 'TIME_SHIFTED' ? '时刻偏移' : row.change_type === 'MACHINE_CHANGED' ? '更换机台' : row.change_type === 'MACHINE_AND_TIME' ? '换机且调时' : row.change_type }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="机台变化" width="145">
            <template #default="{ row }">
              <span class="mono">{{ row.prev_machine_code || '新增' }} → <b class="val-cyan">{{ row.new_machine_code }}</b></span>
            </template>
          </el-table-column>
          <el-table-column label="开工时刻变化" width="165">
            <template #default="{ row }">
              <span class="mono">{{ row.prev_start_time ?? '-' }} → <b class="val-amber">{{ row.new_start_time }}</b></span>
            </template>
          </el-table-column>
          <el-table-column prop="time_delta" label="时间偏移量" width="115">
            <template #default="{ row }"><span class="mono">{{ row.time_delta }}</span></template>
          </el-table-column>
        </el-table>
      </div>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import api from '../api/client'
import GanttChart from '../components/GanttChart.vue'

const route = useRoute()
const plans = ref([])
const sourceDetail = ref(null)
const jobTemplates = ref([])
const running = ref(false)
const result = ref(null)
const afterViewMode = ref('LOCAL')

const form = reactive({
  sourcePlanId: null,
  eventType: 'MACHINE_FAULT',
  triggerTime: 10,
  w4Stability: 0.45,
  faultMachineCode: 'M2',
  faultDuration: 10,
  urgentOrderNo: 'RUSH-2026-01',
  urgentJobTemplateId: null,
  urgentDueDate: 34,
  targetTaskKey: '',
  extraProcTime: 8,
  compareGlobal: true,
})

const overtimeCandidates = computed(() => {
  if (!sourceDetail.value) return []
  return (sourceDetail.value.tasks || []).filter((t) => t.endTime > form.triggerTime)
})

const activeAfterPlan = computed(() => {
  if (!result.value) return null
  return afterViewMode.value === 'GLOBAL' && result.value.globalPlan
    ? result.value.globalPlan
    : result.value.localPlan
})

const activeChangedTasks = computed(() => {
  if (!result.value) return []
  return afterViewMode.value === 'GLOBAL' && result.value.globalChangedTasks
    ? result.value.globalChangedTasks
    : result.value.localChangedTasks
})

const maxCompareHorizon = computed(() => {
  if (!result.value) return 0
  return Math.max(
    result.value.sourcePlan?.plan?.makespan || 0,
    result.value.localPlan?.plan?.makespan || 0,
    result.value.globalPlan?.plan?.makespan || 0
  )
})

const localCmaxDelta = computed(() => {
  if (!result.value) return 0
  return Number(((result.value.localPlan.plan.makespan || 0) - (result.value.baselineMetrics.makespan || 0)).toFixed(2))
})

const localUtilDelta = computed(() => {
  if (!result.value) return 0
  return Number(((result.value.localPlan.plan.machineUtilization || 0) - (result.value.baselineMetrics.machine_utilization || 0)).toFixed(2))
})

const globalCmaxDelta = computed(() => {
  if (!result.value?.globalPlan) return 0
  return Number(((result.value.globalPlan.plan.makespan || 0) - (result.value.baselineMetrics.makespan || 0)).toFixed(2))
})

const globalUtilDelta = computed(() => {
  if (!result.value?.globalPlan) return 0
  return Number(((result.value.globalPlan.plan.machineUtilization || 0) - (result.value.baselineMetrics.machine_utilization || 0)).toFixed(2))
})

function formatDelta(val, suffix = '') {
  if (val > 0) return `+${val}${suffix}`
  return `${val}${suffix}`
}

async function loadInit() {
  plans.value = await api.get('/schedules')
  const qId = route.query.planId ? Number(route.query.planId) : null
  if (qId && plans.value.some((p) => p.id === qId)) {
    form.sourcePlanId = qId
  } else if (plans.value.length) {
    form.sourcePlanId = plans.value[0].id
  }
  if (form.sourcePlanId) await onSelectSource()
}

async function onSelectSource() {
  if (!form.sourcePlanId) return
  sourceDetail.value = await api.get(`/schedules/${form.sourcePlanId}`)
  const cmax = sourceDetail.value.plan?.makespan || 30
  form.triggerTime = Math.max(2, Math.round(cmax * 0.28))
  form.faultMachineCode = sourceDetail.value.machines?.[1] || sourceDetail.value.machines?.[0] || 'M1'
  form.faultDuration = Math.max(4, Math.round(cmax * 0.22))
  form.urgentDueDate = Math.round(form.triggerTime + cmax * 0.5)
  const cand = (sourceDetail.value.tasks || []).find((t) => t.startTime >= form.triggerTime)
  if (cand) form.targetTaskKey = `${cand.orderNo}#${cand.opIndex}`

  const tag = sourceDetail.value.plan?.benchmarkTag || 'DEFAULT'
  jobTemplates.value = await api.get('/jobs', { params: { benchmarkSource: tag === 'DEFAULT' ? 'CUSTOM' : tag } })
}

async function executeReschedule() {
  running.value = true
  try {
    const payload = {
      sourcePlanId: form.sourcePlanId,
      eventType: form.eventType,
      triggerTime: form.triggerTime,
      compareGlobal: form.compareGlobal,
      weights: { w1Makespan: 0.45, w2Tardiness: 0.25, w3LoadBalance: 0.15, w4Stability: form.w4Stability },
      gaParams: { popSize: 50, generations: 55, eliteSize: 4, seed: 42 },
    }
    if (form.eventType === 'MACHINE_FAULT') {
      payload.faultMachineCode = form.faultMachineCode
      payload.faultDuration = form.faultDuration
    } else if (form.eventType === 'URGENT_ORDER') {
      payload.urgentOrder = {
        orderNo: form.urgentOrderNo || `RUSH-${Date.now() % 1000}`,
        jobTemplateId: form.urgentJobTemplateId,
        releaseTime: form.triggerTime,
        dueDate: form.urgentDueDate,
        priorityWeight: 3.0,
      }
    } else {
      const [oNo, opIdx] = (form.targetTaskKey || '').split('#')
      payload.targetOrderNo = oNo
      payload.targetOpIndex = Number(opIdx)
      payload.extraProcTime = form.extraProcTime
    }

    result.value = await api.post('/disturbances/reschedule', payload)
    afterViewMode.value = 'LOCAL'
    ElMessage.success(
      `重调度完成！低扰动局部重排扰动率 ${result.value.localPlan.plan.disruptionRate}%` +
      (result.value.globalPlan ? ` (全局重排 ${result.value.globalPlan.plan.disruptionRate}%)` : '')
    )
    plans.value = await api.get('/schedules')
  } finally {
    running.value = false
  }
}

onMounted(loadInit)
</script>

<style scoped>
.console-strip {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding: 7px 12px;
  margin-bottom: 14px;
  background: rgba(255, 176, 32, 0.08);
  border: 1px solid rgba(255, 176, 32, 0.28);
  border-radius: 2px;
  font-size: 11px;
  color: #FFD06B;
  letter-spacing: 0.07em;
}

.cs-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.cs-mode {
  color: #FF8299;
  font-weight: 700;
}

.sandbox-grid {
  display: grid;
  grid-template-columns: 1.25fr 1.15fr 1fr;
  gap: 14px;
  margin-bottom: 14px;
}

.fld-lbl {
  display: block;
  font-size: 11.5px;
  font-weight: 700;
  color: #88AED2;
  margin-bottom: 7px;
  letter-spacing: 0.05em;
}

.event-params-box {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  padding: 13px 15px;
  background: rgba(4, 11, 24, 0.85);
  border: 1px dashed rgba(255, 176, 32, 0.34);
  border-radius: 3px;
}

.ep-item {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
  color: #C7E3FF;
}

.ep-lbl {
  font-size: 11px;
  color: #FFB020;
  letter-spacing: 0.05em;
}

.inject-btn {
  letter-spacing: 0.04em;
}

.compare-cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(280px, 1fr));
  gap: 14px;
  margin-bottom: 16px;
}

.cmp-card {
  margin-bottom: 0;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 9px;
}

.local-card {
  background: linear-gradient(180deg, rgba(0, 230, 118, 0.09) 0%, rgba(8, 20, 38, 0.88) 46%);
  border-color: rgba(0, 230, 118, 0.36);
}

.global-card {
  background: linear-gradient(180deg, rgba(255, 176, 32, 0.09) 0%, rgba(8, 20, 38, 0.88) 46%);
  border-color: rgba(255, 176, 32, 0.36);
}

.cmp-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-bottom: 8px;
  border-bottom: 1px solid rgba(0, 229, 255, 0.14);
}

.cmp-tag {
  font-size: 13.5px;
  font-weight: 700;
  color: #EBF6FF;
}

.cmp-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12.5px;
  color: #96B7D8;
}

.big-rate {
  font-size: 19px;
}

.val-cyan { color: #00E5FF; }
.val-green { color: #00E676; }
.val-amber { color: #FFB020; }
.val-red { color: #FF3B5C; }

.delta-pill {
  display: inline-block;
  margin-left: 6px;
  font-size: 10.5px;
  padding: 1px 5px;
  border-radius: 2px;
}

.d-good {
  background: rgba(0, 230, 118, 0.14);
  color: #4FFFA3;
  border: 1px solid rgba(0, 230, 118, 0.36);
}

.d-warn {
  background: rgba(255, 176, 32, 0.14);
  color: #FFD06B;
  border: 1px solid rgba(255, 176, 32, 0.38);
}

.after-gantt-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin: 20px 0 12px;
}

@media (max-width: 960px) {
  .sandbox-grid {
    grid-template-columns: 1fr;
  }
}
</style>
