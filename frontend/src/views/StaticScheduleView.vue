<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">
          智能静态排产引擎
          <span class="page-title-code">多目标优化求解</span>
        </h2>
        <p class="page-subtitle">配置多目标权重与遗传进化超参数，运行 FCFS / SPT / SGA / 自研 IGA 并实时监测进化收敛曲线与机台负荷</p>
      </div>
    </div>

    <!-- Solver Parameter Deck -->
    <div class="panel-card">
      <div class="deck-strip">
        <span>排产求解参数台 · 多目标权重与遗传进化配置</span>
        <span class="deck-algo mono">当前算法：{{ cfg.algorithm }}</span>
      </div>

      <el-form :inline="true" label-position="top" class="config-grid">
        <el-form-item label="排产数据批次">
          <el-select v-model="cfg.benchmarkTag" style="width:160px" @change="loadPlans">
            <el-option v-for="t in tags" :key="t" :label="t === 'DEFAULT' ? '默认仿真车间' : `算例 ${t}`" :value="t" />
          </el-select>
        </el-form-item>
        <el-form-item label="求解算法内核">
          <el-select v-model="cfg.algorithm" style="width:195px">
            <el-option label="IGA (自研改进遗传算法)" value="IGA" />
            <el-option label="SGA (标准遗传算法)" value="SGA" />
            <el-option label="SPT (最短加工时间规则)" value="SPT" />
            <el-option label="FCFS (先来先服务规则)" value="FCFS" />
          </el-select>
        </el-form-item>
        <el-form-item label="w1 Makespan 权重">
          <el-input-number v-model="cfg.weights.w1Makespan" :min="0" :max="1" :step="0.1" style="width:120px" />
        </el-form-item>
        <el-form-item label="w2 逾期惩罚权重">
          <el-input-number v-model="cfg.weights.w2Tardiness" :min="0" :max="1" :step="0.1" style="width:120px" />
        </el-form-item>
        <el-form-item label="w3 负载均衡权重">
          <el-input-number v-model="cfg.weights.w3LoadBalance" :min="0" :max="1" :step="0.1" style="width:120px" />
        </el-form-item>
        <el-form-item label="种群规模 / 进化代数">
          <div style="display:flex; gap:6px">
            <el-input-number v-model="cfg.gaParams.popSize" :min="20" :max="200" :step="10" style="width:105px" />
            <el-input-number v-model="cfg.gaParams.generations" :min="20" :max="250" :step="10" style="width:105px" />
          </div>
        </el-form-item>
        <el-form-item label="随机种子">
          <el-input-number v-model="cfg.gaParams.seed" :min="1" :max="9999" style="width:105px" />
        </el-form-item>
      </el-form>

      <div class="solver-actions">
        <el-button type="primary" :loading="solving" @click="runSingle">
          一键执行 {{ cfg.algorithm }} 静态排产
        </el-button>
        <el-button type="success" :loading="solvingAll" @click="runAllFour">
          四算法 (FCFS / SPT / SGA / IGA) 同批一键对比求解
        </el-button>
      </div>
    </div>

    <!-- Active Result Summary & Dark Glowing ECharts -->
    <div v-if="activeDetail" class="chart-row">
      <div class="panel-card">
        <h3 class="section-title">
          进化收敛曲线 (适应度 / 最大完工时间)
          <el-tag size="small" type="success">{{ activeDetail.plan.algorithm }}</el-tag>
          <span class="section-code">收敛轨迹</span>
        </h3>
        <div ref="convChartRef" style="height:280px"></div>
      </div>
      <div class="panel-card">
        <h3 class="section-title">
          各机台加工负荷 (h) 与利用率 (%)
          <span class="section-code">负荷分布</span>
        </h3>
        <div ref="loadChartRef" style="height:280px"></div>
      </div>
    </div>

    <!-- Multi-Plan Version Table -->
    <div class="panel-card">
      <h3 class="section-title">
        排产方案版本库与横向指标对比 (点击任意行切换上方图表)
        <span class="section-code">共 {{ plans.length }} 个版本</span>
      </h3>
      <el-table :data="plans" border stripe size="small" highlight-current-row @current-change="onPickPlan">
        <el-table-column prop="planCode" label="方案编码" width="170">
          <template #default="{ row }"><span class="mono">{{ row.planCode }}</span></template>
        </el-table-column>
        <el-table-column prop="planName" label="方案名称" min-width="180" />
        <el-table-column prop="algorithm" label="算法" width="120">
          <template #default="{ row }">
            <el-tag size="small" :type="row.algorithm === 'IGA' ? 'success' : row.algorithm === 'SGA' ? 'primary' : 'info'">
              {{ row.algorithm }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="makespan" label="Cmax" width="85" sortable>
          <template #default="{ row }"><b class="mono val-cyan">{{ row.makespan }}</b></template>
        </el-table-column>
        <el-table-column prop="totalTardiness" label="加权逾期" width="95" sortable>
          <template #default="{ row }"><span class="mono">{{ row.totalTardiness }}</span></template>
        </el-table-column>
        <el-table-column prop="machineUtilization" label="利用率(%)" width="100" sortable>
          <template #default="{ row }"><span class="mono val-green">{{ row.machineUtilization }}%</span></template>
        </el-table-column>
        <el-table-column prop="loadStdDev" label="负载标准差" width="100" sortable>
          <template #default="{ row }"><span class="mono">{{ row.loadStdDev }}</span></template>
        </el-table-column>
        <el-table-column prop="solveTimeMs" label="耗时(ms)" width="95">
          <template #default="{ row }"><span class="mono">{{ row.solveTimeMs }}</span></template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'PUBLISHED' ? 'success' : 'primary'">
              {{ row.status === 'PUBLISHED' ? '已发布' : row.status === 'DRAFT' ? '草稿' : row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="215" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click.stop="router.push({ path: '/gantt', query: { planId: row.id } })">
              甘特图
            </el-button>
            <el-button link type="warning" size="small" @click.stop="router.push({ path: '/reschedule', query: { planId: row.id } })">
              扰动重排
            </el-button>
            <el-button link type="success" size="small" @click.stop="publishPlan(row.id)">发布</el-button>
            <el-button link type="danger" size="small" @click.stop="removePlan(row.id)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import * as echarts from 'echarts'
import api from '../api/client'
import { HUD_COLORS, HUD_LEGEND, HUD_TOOLTIP, hudAxis } from '../utils/hudChartTheme'

const router = useRouter()
const tags = ref(['DEFAULT'])
const plans = ref([])
const activeDetail = ref(null)
const solving = ref(false)
const solvingAll = ref(false)

const convChartRef = ref(null)
const loadChartRef = ref(null)
let convChart = null
let loadChart = null

const cfg = reactive({
  benchmarkTag: 'DEFAULT',
  algorithm: 'IGA',
  weights: { w1Makespan: 0.5, w2Tardiness: 0.3, w3LoadBalance: 0.2, w4Stability: 0.35 },
  gaParams: { popSize: 50, generations: 60, eliteSize: 4, seed: 42 },
})

async function loadTags() {
  const list = await api.get('/machines/tags')
  if (list && list.length) tags.value = list
}

async function loadPlans() {
  plans.value = await api.get('/schedules', { params: { benchmarkTag: cfg.benchmarkTag } })
  if (plans.value.length > 0 && !activeDetail.value) {
    await inspectPlan(plans.value[0].id)
  }
}

async function inspectPlan(id) {
  activeDetail.value = await api.get(`/schedules/${id}`)
  await nextTick()
  renderCharts()
}

function onPickPlan(row) {
  if (row?.id) inspectPlan(row.id)
}

async function runSingle() {
  solving.value = true
  try {
    const detail = await api.post('/schedules/static', {
      benchmarkTag: cfg.benchmarkTag,
      algorithm: cfg.algorithm,
      planName: `${cfg.benchmarkTag}-${cfg.algorithm}静态排产`,
      weights: cfg.weights,
      gaParams: cfg.gaParams,
    })
    ElMessage.success(`${cfg.algorithm} 求解完成！Cmax=${detail.plan.makespan}, 零冲突校验=${detail.validation?.valid ? '通过' : '异常'}`)
    activeDetail.value = detail
    await loadPlans()
    await nextTick()
    renderCharts()
  } finally {
    solving.value = false
  }
}

async function runAllFour() {
  solvingAll.value = true
  try {
    let lastDetail = null
    for (const algo of ['FCFS', 'SPT', 'SGA', 'IGA']) {
      lastDetail = await api.post('/schedules/static', {
        benchmarkTag: cfg.benchmarkTag,
        algorithm: algo,
        planName: `${cfg.benchmarkTag}-${algo}对比方案`,
        weights: cfg.weights,
        gaParams: cfg.gaParams,
      })
    }
    ElMessage.success('FCFS / SPT / SGA / IGA 四算法对比求解全部完成！')
    activeDetail.value = lastDetail
    await loadPlans()
    await nextTick()
    renderCharts()
  } finally {
    solvingAll.value = false
  }
}

async function publishPlan(id) {
  await api.put(`/schedules/${id}/publish`)
  ElMessage.success('方案已正式发布')
  loadPlans()
}

async function removePlan(id) {
  await api.delete(`/schedules/${id}`)
  ElMessage.success('方案已删除')
  if (activeDetail.value?.plan?.id === id) activeDetail.value = null
  loadPlans()
}

function renderCharts() {
  if (!activeDetail.value) return
  const conv = activeDetail.value.convergence || []
  if (convChartRef.value) {
    if (!convChart) convChart = echarts.init(convChartRef.value)
    if (conv.length > 0) {
      const cmaxSeries = conv.map((c) => c.best_makespan)
      const minCmax = Math.min(...cmaxSeries)
      const minIdx = cmaxSeries.indexOf(minCmax)

      convChart.setOption({
        backgroundColor: 'transparent',
        tooltip: { ...HUD_TOOLTIP, trigger: 'axis' },
        legend: { ...HUD_LEGEND, top: 2 },
        grid: { left: 52, right: 54, top: 42, bottom: 30 },
        xAxis: hudAxis({
          type: 'category',
          name: '代数',
          data: conv.map((c) => c.generation),
          splitLine: { show: false },
        }),
        yAxis: [
          hudAxis({ type: 'value', name: '适应度', scale: true }),
          hudAxis({ type: 'value', name: 'Cmax', scale: true, splitLine: { show: false } }),
        ],
        series: [
          {
            name: '最优适应度',
            type: 'line',
            smooth: true,
            showSymbol: false,
            data: conv.map((c) => c.best_fitness),
            lineStyle: { color: HUD_COLORS.cyan, width: 2, shadowBlur: 10, shadowColor: 'rgba(0, 229, 255, 0.5)' },
            itemStyle: { color: HUD_COLORS.cyan },
            areaStyle: {
              color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
                { offset: 0, color: 'rgba(0, 229, 255, 0.24)' },
                { offset: 1, color: 'rgba(0, 229, 255, 0.01)' },
              ]),
            },
          },
          {
            name: '种群均值',
            type: 'line',
            smooth: true,
            showSymbol: false,
            lineStyle: { type: 'dashed', color: '#6E8CAE', width: 1.4 },
            itemStyle: { color: '#6E8CAE' },
            data: conv.map((c) => c.avg_fitness),
          },
          {
            name: '最优 Cmax',
            type: 'line',
            yAxisIndex: 1,
            showSymbol: false,
            data: cmaxSeries,
            lineStyle: { color: HUD_COLORS.green, width: 2.2, shadowBlur: 10, shadowColor: 'rgba(0, 230, 118, 0.55)' },
            itemStyle: { color: HUD_COLORS.green },
            markPoint: {
              symbol: 'pin',
              symbolSize: 42,
              itemStyle: { color: HUD_COLORS.green },
              label: {
                color: '#04101F',
                fontWeight: 700,
                fontSize: 10,
                fontFamily: "'JetBrains Mono', Consolas, monospace",
              },
              data: [{ name: '最优', coord: [minIdx, minCmax], value: minCmax }],
            },
          },
        ],
      }, true)
    } else {
      convChart.setOption({
        backgroundColor: 'transparent',
        title: {
          text: '启发式调度规则无迭代进化收敛曲线',
          left: 'center',
          top: 'middle',
          textStyle: {
            color: '#6C8CAE',
            fontSize: 12.5,
            fontFamily: "'JetBrains Mono', Consolas, monospace",
          },
        },
      }, true)
    }
  }

  const loads = activeDetail.value.machineLoads || {}
  const utils = activeDetail.value.machineUtilizations || {}
  const mKeys = Object.keys(loads)
  if (loadChartRef.value) {
    if (!loadChart) loadChart = echarts.init(loadChartRef.value)
    loadChart.setOption({
      backgroundColor: 'transparent',
      tooltip: { ...HUD_TOOLTIP, trigger: 'axis' },
      legend: { ...HUD_LEGEND, top: 2 },
      grid: { left: 48, right: 50, top: 42, bottom: 30 },
      xAxis: hudAxis({ type: 'category', data: mKeys, splitLine: { show: false } }),
      yAxis: [
        hudAxis({ type: 'value', name: '负荷(h)' }),
        hudAxis({ type: 'value', name: '利用率(%)', max: 100, splitLine: { show: false } }),
      ],
      series: [
        {
          name: '总加工负荷',
          type: 'bar',
          barMaxWidth: 28,
          data: mKeys.map((k) => loads[k]),
          itemStyle: {
            borderRadius: [2, 2, 0, 0],
            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
              { offset: 0, color: '#00E5FF' },
              { offset: 1, color: 'rgba(14, 165, 233, 0.22)' },
            ]),
            borderColor: '#00E5FF',
            borderWidth: 1,
          },
        },
        {
          name: '设备利用率%',
          type: 'line',
          yAxisIndex: 1,
          smooth: true,
          symbol: 'circle',
          symbolSize: 6,
          data: mKeys.map((k) => utils[k]),
          lineStyle: { color: HUD_COLORS.amber, width: 2, shadowBlur: 10, shadowColor: 'rgba(255, 176, 32, 0.55)' },
          itemStyle: { color: HUD_COLORS.amber, borderColor: '#040914', borderWidth: 1.5 },
        },
      ],
    }, true)
  }
}

function handleResize() {
  convChart?.resize()
  loadChart?.resize()
}

onMounted(async () => {
  await loadTags()
  await loadPlans()
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  convChart?.dispose()
  loadChart?.dispose()
})
</script>

<style scoped>
.deck-strip {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding: 6px 11px;
  margin-bottom: 14px;
  background: rgba(0, 229, 255, 0.07);
  border: 1px solid rgba(0, 229, 255, 0.22);
  border-radius: 2px;
  font-size: 11px;
  color: #7FC8F8;
  letter-spacing: 0.07em;
}

.deck-algo {
  color: #00E5FF;
  font-weight: 700;
}

.config-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 14px;
}

.solver-actions {
  display: flex;
  gap: 10px;
  margin-top: 8px;
  flex-wrap: wrap;
}

.chart-row {
  display: grid;
  grid-template-columns: 1.15fr 1fr;
  gap: 16px;
}

.val-cyan { color: #00E5FF; }
.val-green { color: #00E676; }

@media (max-width: 980px) {
  .chart-row {
    grid-template-columns: 1fr;
  }
}
</style>
