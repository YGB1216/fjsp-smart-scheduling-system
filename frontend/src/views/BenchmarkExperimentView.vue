<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">
          Brandimarte MK01–MK10 公开基准算例对比实验
          <span class="page-title-code">基准实验台</span>
        </h2>
        <p class="page-subtitle">在国际标准柔性作业车间算例上一键执行 FCFS / SPT / SGA / IGA 横向基准评测并导出定量实验 CSV 数据</p>
      </div>
      <el-button type="success" :disabled="!results.length" @click="exportCsv">
        导出实验定量 CSV
      </el-button>
    </div>

    <!-- Instance Selection Deck -->
    <div class="panel-card">
      <div class="bm-controls">
        <div class="bm-selector">
          <span class="lbl">选择算例：</span>
          <el-checkbox-group v-model="selectedInstances" style="display:inline-flex; flex-wrap:wrap; gap:6px; margin-left:8px">
            <el-checkbox-button v-for="i in 10" :key="i" :value="`MK${String(i).padStart(2, '0')}`">
              MK{{ String(i).padStart(2, '0') }}
            </el-checkbox-button>
          </el-checkbox-group>
        </div>
        <div class="bm-params">
          <span class="lbl">种群规模：</span>
          <el-input-number v-model="popSize" :min="20" :max="150" :step="10" size="small" style="width:100px" />
          <span class="lbl">进化代数：</span>
          <el-input-number v-model="generations" :min="20" :max="200" :step="10" size="small" style="width:100px" />
          <el-button type="primary" :loading="running" @click="runExperiment">运行四算法对比实验</el-button>
        </div>
      </div>
    </div>

    <div v-if="!results.length" class="panel-card bm-empty">
      <div class="empty-kicker">基准对比实验就绪</div>
      <p>勾选上方 MK01–MK10 基准算例并点击「运行四算法对比实验」，系统将实时计算四算法最大完工时间、进化收敛曲线与文献最优解偏差。</p>
    </div>

    <template v-else>
      <div class="chart-row">
        <div class="panel-card">
          <h3 class="section-title">
            各算例最大完工时间四算法柱状对比 (越低越优)
            <span class="section-code">多算法对比</span>
          </h3>
          <div ref="barChartRef" style="height:295px"></div>
        </div>
        <div class="panel-card">
          <div class="curve-header">
            <h3 class="section-title" style="margin:0">
              SGA 与 IGA 进化收敛曲线对比
            </h3>
            <el-select v-model="curveInstance" size="small" style="width:115px" @change="renderCurve">
              <el-option v-for="r in results" :key="r.instance" :label="r.instance" :value="r.instance" />
            </el-select>
          </div>
          <div ref="curveChartRef" style="height:295px"></div>
        </div>
      </div>

      <div class="panel-card">
        <h3 class="section-title">
          实验定量汇总表
          <span class="section-code">定量数据</span>
        </h3>
        <el-table :data="tableRows" border stripe size="small">
          <el-table-column prop="instance" label="算例" width="85">
            <template #default="{ row }"><b class="mono val-cyan">{{ row.instance }}</b></template>
          </el-table-column>
          <el-table-column prop="scale" label="规模(工件×机台 / 工序)" width="165">
            <template #default="{ row }"><span class="mono">{{ row.scale }}</span></template>
          </el-table-column>
          <el-table-column prop="bks" label="文献BKS" width="90">
            <template #default="{ row }"><span class="mono val-amber">{{ row.bks }}</span></template>
          </el-table-column>
          <el-table-column prop="fcfs" label="FCFS" width="85">
            <template #default="{ row }"><span class="mono">{{ row.fcfs }}</span></template>
          </el-table-column>
          <el-table-column prop="spt" label="SPT" width="85">
            <template #default="{ row }"><span class="mono">{{ row.spt }}</span></template>
          </el-table-column>
          <el-table-column prop="sga" label="SGA" width="85">
            <template #default="{ row }"><span class="mono">{{ row.sga }}</span></template>
          </el-table-column>
          <el-table-column prop="iga" label="IGA (自研)" width="98">
            <template #default="{ row }"><b class="mono val-green">{{ row.iga }}</b></template>
          </el-table-column>
          <el-table-column prop="impFcfs" label="IGA vs FCFS" width="115">
            <template #default="{ row }"><span class="mono val-cyan">{{ row.impFcfs }}</span></template>
          </el-table-column>
          <el-table-column prop="impSga" label="IGA vs SGA" width="110">
            <template #default="{ row }"><span class="mono val-green">{{ row.impSga }}</span></template>
          </el-table-column>
          <el-table-column prop="igaUtil" label="IGA利用率(%)" width="115">
            <template #default="{ row }"><span class="mono">{{ row.igaUtil }}%</span></template>
          </el-table-column>
          <el-table-column prop="igaTime" label="IGA耗时(ms)" width="110">
            <template #default="{ row }"><span class="mono">{{ row.igaTime }}</span></template>
          </el-table-column>
          <el-table-column prop="valid" label="零冲突校验" width="100">
            <template #default="{ row }">
              <el-tag size="small" :type="row.valid ? 'success' : 'danger'">{{ row.valid ? '100%合法' : '异常' }}</el-tag>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </template>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import * as echarts from 'echarts'
import api from '../api/client'
import { HUD_COLORS, HUD_LEGEND, HUD_TOOLTIP, hudAxis } from '../utils/hudChartTheme'

const selectedInstances = ref(['MK01', 'MK02', 'MK04', 'MK05', 'MK06'])
const popSize = ref(45)
const generations = ref(55)
const running = ref(false)
const results = ref([])
const curveInstance = ref('MK01')

const barChartRef = ref(null)
const curveChartRef = ref(null)
let barChart = null
let curveChart = null

const tableRows = computed(() =>
  results.value.map((r) => {
    const fcfs = r.algorithms.FCFS?.makespan ?? 0
    const spt = r.algorithms.SPT?.makespan ?? 0
    const sga = r.algorithms.SGA?.makespan ?? 0
    const iga = r.algorithms.IGA?.makespan ?? 0
    const impFcfs = fcfs ? (((fcfs - iga) / fcfs) * 100).toFixed(2) + '%' : '-'
    const impSga = sga ? (((sga - iga) / sga) * 100).toFixed(2) + '%' : '-'
    return {
      instance: r.instance,
      scale: `${r.num_jobs}×${r.num_machines} / ${r.num_operations}`,
      bks: r.bks_makespan,
      fcfs,
      spt,
      sga,
      iga,
      impFcfs,
      impSga,
      igaUtil: r.algorithms.IGA?.machine_utilization ?? 0,
      igaTime: r.algorithms.IGA?.solve_time_ms ?? 0,
      valid: Object.values(r.algorithms).every((a) => a.valid),
    }
  })
)

async function runExperiment() {
  if (!selectedInstances.value.length) {
    ElMessage.warning('请至少选择一个 MK 算例')
    return
  }
  running.value = true
  try {
    const res = await api.post('/benchmarks/experiment', {
      instances: selectedInstances.value,
      algorithms: ['FCFS', 'SPT', 'SGA', 'IGA'],
      popSize: popSize.value,
      generations: generations.value,
      seed: 42,
    })
    results.value = res.results || []
    if (results.value.length) curveInstance.value = results.value[0].instance
    ElMessage.success(`已完成 ${results.value.length} 个 Brandimarte 算例的四算法对比实验`)
    await nextTick()
    renderBar()
    renderCurve()
  } finally {
    running.value = false
  }
}

function renderBar() {
  if (!barChartRef.value) return
  if (!barChart) barChart = echarts.init(barChartRef.value)
  const xs = results.value.map((r) => r.instance)
  barChart.setOption({
    backgroundColor: 'transparent',
    tooltip: { ...HUD_TOOLTIP, trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: { ...HUD_LEGEND, top: 2 },
    grid: { left: 48, right: 18, top: 40, bottom: 30 },
    xAxis: hudAxis({ type: 'category', data: xs, splitLine: { show: false } }),
    yAxis: hudAxis({ type: 'value', name: 'Cmax' }),
    series: [
      {
        name: 'FCFS',
        type: 'bar',
        data: results.value.map((r) => r.algorithms.FCFS?.makespan),
        itemStyle: { color: '#5D7B9B', borderRadius: [2, 2, 0, 0] },
      },
      {
        name: 'SPT',
        type: 'bar',
        data: results.value.map((r) => r.algorithms.SPT?.makespan),
        itemStyle: { color: HUD_COLORS.amber, borderRadius: [2, 2, 0, 0] },
      },
      {
        name: 'SGA',
        type: 'bar',
        data: results.value.map((r) => r.algorithms.SGA?.makespan),
        itemStyle: { color: HUD_COLORS.sky, borderRadius: [2, 2, 0, 0] },
      },
      {
        name: 'IGA',
        type: 'bar',
        data: results.value.map((r) => r.algorithms.IGA?.makespan),
        itemStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: '#00E676' },
            { offset: 1, color: 'rgba(0, 230, 118, 0.32)' },
          ]),
          borderColor: '#00E676',
          borderWidth: 1,
          borderRadius: [2, 2, 0, 0],
          shadowBlur: 10,
          shadowColor: 'rgba(0, 230, 118, 0.35)',
        },
      },
    ],
  }, true)
}

function renderCurve() {
  if (!curveChartRef.value) return
  if (!curveChart) curveChart = echarts.init(curveChartRef.value)
  const row = results.value.find((r) => r.instance === curveInstance.value)
  if (!row) return
  const sgaC = row.algorithms.SGA?.convergence || []
  const igaC = row.algorithms.IGA?.convergence || []
  const igaVals = igaC.map((p) => p.best_makespan)
  const minVal = igaVals.length ? Math.min(...igaVals) : 0
  const minIdx = igaVals.indexOf(minVal)

  curveChart.setOption({
    backgroundColor: 'transparent',
    tooltip: { ...HUD_TOOLTIP, trigger: 'axis' },
    legend: { ...HUD_LEGEND, top: 2 },
    grid: { left: 50, right: 24, top: 42, bottom: 30 },
    xAxis: hudAxis({
      type: 'category',
      name: '代数',
      data: igaC.map((p) => p.generation),
      splitLine: { show: false },
    }),
    yAxis: hudAxis({ type: 'value', name: 'Cmax', scale: true }),
    series: [
      {
        name: 'SGA 最优 Cmax',
        type: 'line',
        showSymbol: false,
        lineStyle: { type: 'dashed', color: HUD_COLORS.sky, width: 1.8 },
        itemStyle: { color: HUD_COLORS.sky },
        data: sgaC.map((p) => p.best_makespan),
      },
      {
        name: 'IGA 最优 Cmax',
        type: 'line',
        showSymbol: false,
        lineStyle: { color: HUD_COLORS.green, width: 2.4, shadowBlur: 10, shadowColor: 'rgba(0, 230, 118, 0.5)' },
        itemStyle: { color: HUD_COLORS.green },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(0, 230, 118, 0.24)' },
            { offset: 1, color: 'rgba(0, 230, 118, 0.01)' },
          ]),
        },
        data: igaVals,
        markPoint: igaVals.length
          ? {
              symbol: 'pin',
              symbolSize: 42,
              itemStyle: { color: HUD_COLORS.green },
              label: {
                color: '#04101F',
                fontWeight: 700,
                fontSize: 10,
                fontFamily: "'JetBrains Mono', Consolas, monospace",
              },
              data: [{ name: '最优', coord: [minIdx, minVal], value: minVal }],
            }
          : undefined,
      },
    ],
  }, true)
}

function exportCsv() {
  const header = ['Instance', 'Scale', 'BKS', 'FCFS', 'SPT', 'SGA', 'IGA', 'IGA_vs_FCFS', 'IGA_vs_SGA', 'IGA_Util_Pct', 'IGA_Time_ms']
  const lines = [header.join(',')]
  for (const r of tableRows.value) {
    lines.push([r.instance, r.scale, r.bks, r.fcfs, r.spt, r.sga, r.iga, r.impFcfs, r.impSga, r.igaUtil, r.igaTime].join(','))
  }
  const blob = new Blob(['\uFEFF' + lines.join('\n')], { type: 'text/csv;charset=utf-8;' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = 'mk_benchmark_comparison.csv'
  a.click()
  URL.revokeObjectURL(url)
}

function handleResize() {
  barChart?.resize()
  curveChart?.resize()
}

onMounted(() => {
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  barChart?.dispose()
  curveChart?.dispose()
})
</script>

<style scoped>
.bm-controls {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  align-items: center;
}

.bm-selector {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.bm-params {
  display: flex;
  gap: 10px;
  align-items: center;
  margin-left: auto;
  flex-wrap: wrap;
}

.lbl {
  font-size: 11.5px;
  font-weight: 700;
  color: #82A6CA;
  letter-spacing: 0.06em;
}

.bm-empty {
  text-align: center;
  padding: 46px 20px;
  color: #7FA2C6;
}

.empty-kicker {
  color: #00E5FF;
  font-size: 12px;
  letter-spacing: 0.14em;
  margin-bottom: 8px;
}

.curve-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}

.chart-row {
  display: grid;
  grid-template-columns: 1.15fr 1fr;
  gap: 16px;
}

.val-cyan { color: #00E5FF; }
.val-green { color: #00E676; }
.val-amber { color: #FFB020; }

@media (max-width: 960px) {
  .chart-row {
    grid-template-columns: 1fr;
  }
}
</style>
