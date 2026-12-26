<template>
  <div class="dashboard-cockpit">
    <div class="page-header">
      <div>
        <h2 class="page-title">
          车间智能排产指挥总览
          <span class="page-title-code">实时态势监控</span>
        </h2>
        <p class="page-subtitle">汇聚车间机台数字孪生实时状态、订单交期预警矩阵与最新 IGA 排产方案性能遥测</p>
      </div>
      <div class="header-actions">
        <el-select v-model="selectedTag" style="width:165px" @change="loadData">
          <el-option v-for="t in tags" :key="t" :label="t === 'DEFAULT' ? '默认仿真车间' : `算例 ${t}`" :value="t" />
        </el-select>
        <el-button type="primary" @click="router.push('/static-schedule')">发起智能排产</el-button>
        <el-button type="warning" @click="router.push('/reschedule')">扰动重调度沙盘</el-button>
      </div>
    </div>

    <!-- Top 6 HUD Telemetry KPI Cards -->
    <div class="kpi-grid kpi-six">
      <div class="kpi-card">
        <div class="kpi-head">
          <span class="kpi-label">仿真机台规模</span>
          <span class="kpi-tag">设备节点</span>
        </div>
        <div class="kpi-value">
          {{ overview.machineCount || 0 }}
          <span class="kpi-unit">台</span>
        </div>
        <div class="kpi-foot">车间 {{ overview.workshopCount || 0 }} 个 · 工件模板 {{ overview.jobTemplateCount || 0 }} 类</div>
      </div>

      <div class="kpi-card" :style="overview.urgentOrderCount ? '--hud-corner-color:#FF3B5C' : ''">
        <div class="kpi-head">
          <span class="kpi-label">在制 / 待排订单</span>
          <span class="kpi-tag">订单队列</span>
        </div>
        <div class="kpi-value">
          {{ overview.orderCount || 0 }}
          <span class="kpi-urgent" v-if="overview.urgentOrderCount">({{ overview.urgentOrderCount }} 急单)</span>
        </div>
        <div class="kpi-foot">当前批次：{{ selectedTag === 'DEFAULT' ? '默认仿真车间' : selectedTag }}</div>
      </div>

      <div class="kpi-card" style="--hud-corner-color:#00E5FF">
        <div class="kpi-head">
          <span class="kpi-label">最新方案最大完工时间</span>
          <span class="kpi-tag">Cmax</span>
        </div>
        <div class="kpi-value val-cyan">{{ latestMetrics.makespan ?? '--' }}</div>
        <div class="kpi-foot">算法 {{ latestMetrics.algorithm || '暂无' }} · 累计方案 {{ overview.planCount || 0 }} 份</div>
      </div>

      <div class="kpi-card" style="--hud-corner-color:#00E676">
        <div class="kpi-head">
          <span class="kpi-label">平均设备利用率</span>
          <span class="kpi-tag">产能负荷</span>
        </div>
        <div class="kpi-value val-green">
          {{ latestMetrics.machineUtilization != null ? latestMetrics.machineUtilization + '%' : '--' }}
        </div>
        <div class="kpi-micro-bar">
          <span :style="{ width: Math.min(100, Number(latestMetrics.machineUtilization || 0)) + '%' }"></span>
        </div>
      </div>

      <div class="kpi-card">
        <div class="kpi-head">
          <span class="kpi-label">负载均衡标准差</span>
          <span class="kpi-tag">均衡度</span>
        </div>
        <div class="kpi-value val-sky">{{ latestMetrics.loadStdDev ?? '--' }}</div>
        <div class="kpi-foot">优化目标：越小越均衡</div>
      </div>

      <div class="kpi-card" style="--hud-corner-color:#FFB020">
        <div class="kpi-head">
          <span class="kpi-label">扰动记录 / 扰动率</span>
          <span class="kpi-tag">抗扰韧性</span>
        </div>
        <div class="kpi-value val-amber">
          {{ latestMetrics.disruptionRate != null ? latestMetrics.disruptionRate + '%' : '0%' }}
        </div>
        <div class="kpi-foot">累计异常扰动记录：{{ overview.disturbanceCount || 0 }} 条</div>
      </div>
    </div>

    <!-- Shopfloor Equipment Digital Twin Live Situation Matrix -->
    <div class="panel-card twin-panel">
      <div class="twin-header">
        <h3 class="section-title" style="margin:0">
          车间设备数字孪生实时态势矩阵
          <span class="hud-code-tag">批次 · {{ selectedTag === 'DEFAULT' ? '默认车间' : selectedTag }}</span>
        </h3>
        <div class="twin-summary mono">
          <span class="ts-item">
            <span class="hud-pulse-dot is-online"></span>
            运行 {{ statusStats.running }}
          </span>
          <span class="ts-item">
            <span class="hud-pulse-dot is-idle"></span>
            待命 {{ statusStats.idle }}
          </span>
          <span class="ts-item">
            <span class="hud-pulse-dot is-warning"></span>
            维护 {{ statusStats.maintenance }}
          </span>
          <span class="ts-item">
            <span class="hud-pulse-dot is-danger"></span>
            故障 {{ statusStats.fault }}
          </span>
          <el-button link type="primary" size="small" @click="router.push('/factory')">设备台账管理 →</el-button>
        </div>
      </div>

      <!-- Subtle SVG Bus Topology Rail -->
      <div class="twin-bus-rail" v-if="twinNodes.length">
        <svg class="bus-svg" viewBox="0 0 1000 18" preserveAspectRatio="none">
          <line x1="0" y1="9" x2="1000" y2="9" stroke="rgba(0,229,255,0.22)" stroke-width="1" stroke-dasharray="6 6" />
          <circle cx="12" cy="9" r="3" fill="#00E5FF" />
          <circle cx="500" cy="9" r="3" fill="#00E676" />
          <circle cx="988" cy="9" r="3" fill="#00E5FF" />
        </svg>
      </div>

      <div v-if="twinNodes.length" class="twin-matrix-grid">
        <div
          v-for="node in twinNodes"
          :key="node.code"
          class="twin-node"
          :class="[`state-${node.state}`, { 'is-bottleneck': node.utilization >= 85 && node.state === 'running' }]"
          @click="router.push('/factory')"
        >
          <div class="node-top">
            <div class="node-id mono">
              <span class="hud-pulse-dot" :class="node.dotClass"></span>
              <span class="node-code">机台 {{ node.code }}</span>
            </div>
            <span class="node-state-badge">{{ node.stateLabel }}</span>
          </div>

          <div class="node-name" :title="node.name">{{ node.name }}</div>
          <div class="node-meta mono">
            <span>{{ node.productionLine }}</span>
            <span v-if="node.windowCount > 0" class="node-win-flag">维护窗×{{ node.windowCount }}</span>
          </div>

          <div class="node-load-row mono">
            <span class="load-lbl">当前负荷率</span>
            <span class="load-val" :class="{ 'is-hot': node.utilization >= 85 }">
              {{ node.utilization.toFixed(1) }}%
            </span>
          </div>
          <div class="node-bar-track">
            <div
              class="node-bar-fill"
              :class="{ 'is-hot': node.utilization >= 85, 'is-fault': node.state === 'fault', 'is-maint': node.state === 'maintenance' }"
              :style="{ width: Math.min(100, node.utilization) + '%' }"
            ></div>
          </div>
        </div>
      </div>

      <div v-else class="twin-empty">
        当前批次 [{{ selectedTag === 'DEFAULT' ? '默认仿真车间' : selectedTag }}] 暂无已注册仿真设备节点
      </div>
    </div>

    <!-- Dark Sci-Fi ECharts Row -->
    <div class="chart-row">
      <div class="panel-card">
        <h3 class="section-title">
          订单交期紧急度分布
          <span class="section-code">交期预警</span>
        </h3>
        <div ref="dueChartRef" style="height:268px"></div>
      </div>
      <div class="panel-card">
        <h3 class="section-title">
          最新排产方案 · 各机台负荷利用率 (%)
          <span class="section-code">机台负荷谱</span>
        </h3>
        <div ref="utilChartRef" style="height:268px"></div>
      </div>
    </div>

    <!-- Recent Schedule Plan Versions -->
    <div class="panel-card">
      <div class="table-header-row">
        <h3 class="section-title" style="margin:0">
          最近排产方案版本库
          <span class="section-code">版本记录</span>
        </h3>
        <el-button link type="primary" @click="router.push('/gantt')">进入交互式甘特图 →</el-button>
      </div>
      <el-table :data="overview.recentPlans || []" size="small" stripe border>
        <el-table-column prop="planCode" label="方案编码" width="180">
          <template #default="{ row }"><span class="mono">{{ row.planCode }}</span></template>
        </el-table-column>
        <el-table-column prop="planName" label="方案名称" min-width="190" />
        <el-table-column prop="algorithm" label="算法内核" width="135">
          <template #default="{ row }">
            <el-tag size="small" :type="row.algorithm === 'IGA' ? 'success' : row.algorithm.includes('LOCAL') ? 'warning' : 'info'">
              {{ row.algorithm }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="makespan" label="Cmax" width="90">
          <template #default="{ row }"><b class="mono val-cyan">{{ row.makespan }}</b></template>
        </el-table-column>
        <el-table-column prop="machineUtilization" label="利用率(%)" width="105">
          <template #default="{ row }"><span class="mono">{{ row.machineUtilization }}%</span></template>
        </el-table-column>
        <el-table-column prop="disruptionRate" label="扰动率(%)" width="100">
          <template #default="{ row }"><span class="mono">{{ row.disruptionRate }}%</span></template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="105">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'PUBLISHED' ? 'success' : 'primary'">
              {{ row.status === 'PUBLISHED' ? '已发布' : row.status === 'DRAFT' ? '草稿' : row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="router.push({ path: '/gantt', query: { planId: row.id } })">
              甘特图查看
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts'
import api from '../api/client'
import { HUD_COLORS, HUD_LEGEND, HUD_TOOLTIP, hudAxis } from '../utils/hudChartTheme'

const router = useRouter()
const tags = ref(['DEFAULT'])
const selectedTag = ref('DEFAULT')
const overview = ref({})
const machines = ref([])

const dueChartRef = ref(null)
const utilChartRef = ref(null)
let dueChart = null
let utilChart = null

const latestMetrics = computed(() => overview.value.latestPlan?.plan || {})

const twinNodes = computed(() => {
  const utils = overview.value.latestPlan?.machineUtilizations || {}
  const list = machines.value || []
  if (list.length > 0) {
    return list.map((m) => {
      const u = Number(utils[m.code] ?? 0)
      const windows = m.unavailableWindows || []
      let state = 'idle'
      let stateLabel = '待命'
      let dotClass = 'is-idle'
      if (m.status === 'FAULT') {
        state = 'fault'
        stateLabel = '故障'
        dotClass = 'is-danger'
      } else if (m.status === 'MAINTENANCE') {
        state = 'maintenance'
        stateLabel = '维护中'
        dotClass = 'is-warning'
      } else if (u > 0) {
        state = 'running'
        stateLabel = u >= 85 ? '高负荷' : '运行中'
        dotClass = u >= 85 ? 'is-warning' : 'is-online'
      }
      return {
        code: m.code,
        name: m.name || `智能加工单元 ${m.code}`,
        productionLine: m.productionLine || m.machineType || '柔性产线',
        utilization: u,
        windowCount: windows.length,
        state,
        stateLabel,
        dotClass,
      }
    })
  }
  // Fallback from plan utilizations if machines list is empty
  return Object.keys(utils).map((code) => {
    const u = Number(utils[code] ?? 0)
    return {
      code,
      name: `仿真加工节点 ${code}`,
      productionLine: selectedTag.value === 'DEFAULT' ? '默认车间' : selectedTag.value,
      utilization: u,
      windowCount: 0,
      state: u > 0 ? 'running' : 'idle',
      stateLabel: u > 0 ? '运行中' : '待命',
      dotClass: u > 0 ? 'is-online' : 'is-idle',
    }
  })
})

const statusStats = computed(() => {
  const stats = { running: 0, idle: 0, maintenance: 0, fault: 0 }
  for (const n of twinNodes.value) {
    if (stats[n.state] !== undefined) stats[n.state] += 1
  }
  return stats
})

async function loadTags() {
  const list = await api.get('/machines/tags')
  if (list && list.length) tags.value = list
}

async function loadData() {
  const [ov, mc] = await Promise.all([
    api.get('/dashboard/overview', { params: { benchmarkTag: selectedTag.value } }),
    api.get('/machines', { params: { benchmarkTag: selectedTag.value } }).catch(() => []),
  ])
  overview.value = ov || {}
  machines.value = mc || []
  await nextTick()
  renderCharts()
}

function renderCharts() {
  const dist = overview.value.dueDateDistribution || { RED: 0, YELLOW: 0, GREEN: 0 }
  const totalOrders = (dist.RED || 0) + (dist.YELLOW || 0) + (dist.GREEN || 0)

  if (dueChartRef.value) {
    if (!dueChart) dueChart = echarts.init(dueChartRef.value)
    dueChart.setOption({
      backgroundColor: 'transparent',
      tooltip: {
        ...HUD_TOOLTIP,
        trigger: 'item',
        formatter: '{b}: <b>{c}</b> ({d}%)',
      },
      legend: {
        ...HUD_LEGEND,
        bottom: 2,
      },
      title: {
        text: String(totalOrders),
        subtext: '订单总数',
        left: 'center',
        top: '36%',
        textStyle: {
          color: '#EFF8FF',
          fontSize: 26,
          fontWeight: 700,
          fontFamily: "'JetBrains Mono', Consolas, monospace",
        },
        subtextStyle: {
          color: '#6C8CAE',
          fontSize: 10,
          letterSpacing: 2,
          fontFamily: "'JetBrains Mono', Consolas, monospace",
        },
      },
      series: [
        {
          type: 'pie',
          radius: ['52%', '74%'],
          center: ['50%', '46%'],
          padAngle: 3,
          itemStyle: {
            borderColor: '#060E1F',
            borderWidth: 2,
          },
          data: [
            {
              value: dist.RED || 0,
              name: '紧急 / 加急',
              itemStyle: { color: HUD_COLORS.red, shadowBlur: 12, shadowColor: 'rgba(255,59,92,0.4)' },
            },
            {
              value: dist.YELLOW || 0,
              name: '交期紧张',
              itemStyle: { color: HUD_COLORS.amber, shadowBlur: 12, shadowColor: 'rgba(255,176,32,0.35)' },
            },
            {
              value: dist.GREEN || 0,
              name: '交期充裕',
              itemStyle: { color: HUD_COLORS.green, shadowBlur: 12, shadowColor: 'rgba(0,230,118,0.35)' },
            },
          ],
          label: {
            color: '#C5E1FB',
            fontSize: 11.5,
            fontFamily: "'JetBrains Mono', Consolas, monospace",
            formatter: '{b}: {c}',
          },
          labelLine: {
            lineStyle: { color: 'rgba(0, 229, 255, 0.32)' },
          },
        },
      ],
    }, true)
  }

  const utils = overview.value.latestPlan?.machineUtilizations || {}
  const keys = Object.keys(utils)
  const vals = keys.map((k) => utils[k])
  if (utilChartRef.value) {
    if (!utilChart) utilChart = echarts.init(utilChartRef.value)
    utilChart.setOption({
      backgroundColor: 'transparent',
      tooltip: {
        ...HUD_TOOLTIP,
        trigger: 'axis',
        axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(0, 229, 255, 0.08)' } },
        valueFormatter: (v) => `${v}%`,
      },
      grid: { left: 46, right: 18, top: 26, bottom: 34 },
      xAxis: hudAxis({
        type: 'category',
        data: keys.length ? keys : ['暂无方案'],
        splitLine: { show: false },
      }),
      yAxis: hudAxis({
        type: 'value',
        max: 100,
        axisLabel: {
          color: HUD_COLORS.textMuted,
          fontSize: 11,
          fontFamily: "'JetBrains Mono', Consolas, monospace",
          formatter: '{value}%',
        },
      }),
      series: [
        {
          type: 'bar',
          barMaxWidth: 32,
          data: (vals.length ? vals : [0]).map((v) => ({
            value: v,
            itemStyle: {
              borderRadius: [2, 2, 0, 0],
              color:
                v >= 85
                  ? new echarts.graphic.LinearGradient(0, 0, 0, 1, [
                      { offset: 0, color: '#FFB020' },
                      { offset: 1, color: 'rgba(255, 107, 0, 0.28)' },
                    ])
                  : new echarts.graphic.LinearGradient(0, 0, 0, 1, [
                      { offset: 0, color: '#00E5FF' },
                      { offset: 1, color: 'rgba(14, 165, 233, 0.22)' },
                    ]),
              borderColor: v >= 85 ? '#FFB020' : '#00E5FF',
              borderWidth: 1,
              shadowBlur: 10,
              shadowColor: v >= 85 ? 'rgba(255, 176, 32, 0.35)' : 'rgba(0, 229, 255, 0.28)',
            },
          })),
          label: {
            show: vals.length > 0,
            position: 'top',
            formatter: '{c}%',
            color: '#CFEAFF',
            fontSize: 11,
            fontFamily: "'JetBrains Mono', Consolas, monospace",
          },
        },
      ],
    }, true)
  }
}

function handleResize() {
  dueChart?.resize()
  utilChart?.resize()
}

onMounted(async () => {
  await loadTags()
  await loadData()
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  dueChart?.dispose()
  utilChart?.dispose()
})
</script>

<style scoped>
.header-actions {
  display: flex;
  gap: 10px;
  align-items: center;
  flex-wrap: wrap;
}

.kpi-six {
  grid-template-columns: repeat(6, minmax(0, 1fr));
}

.kpi-unit {
  font-size: 13px;
  color: #6C8CAE;
  margin-left: 2px;
}

.kpi-urgent {
  font-size: 12.5px;
  color: #FF5E7A;
  margin-left: 4px;
}

.val-cyan { color: #00E5FF; text-shadow: 0 0 14px rgba(0, 229, 255, 0.30); }
.val-green { color: #00E676; text-shadow: 0 0 14px rgba(0, 230, 118, 0.26); }
.val-sky { color: #38BDF8; }
.val-amber { color: #FFB020; text-shadow: 0 0 14px rgba(255, 176, 32, 0.26); }

.kpi-micro-bar {
  height: 4px;
  background: rgba(0, 229, 255, 0.12);
  border-radius: 1px;
  overflow: hidden;
  margin-top: 4px;
}

.kpi-micro-bar span {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #0EA5E9, #00E676);
  box-shadow: 0 0 8px rgba(0, 230, 118, 0.65);
  transition: width 0.4s ease;
}

/* Digital Twin Live Matrix */
.twin-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 10px;
}

.twin-summary {
  display: flex;
  align-items: center;
  gap: 14px;
  font-size: 11.5px;
  color: #9BB8D6;
  flex-wrap: wrap;
}

.ts-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.twin-bus-rail {
  height: 16px;
  margin-bottom: 10px;
}

.bus-svg {
  width: 100%;
  height: 16px;
  display: block;
}

.twin-matrix-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(205px, 1fr));
  gap: 12px;
}

.twin-node {
  position: relative;
  background: rgba(5, 14, 29, 0.86);
  border: 1px solid rgba(0, 229, 255, 0.22);
  border-left: 3px solid #00E5FF;
  border-radius: 3px;
  padding: 12px 13px;
  cursor: pointer;
  transition: all 0.18s ease;
}

.twin-node:hover {
  background: rgba(10, 26, 52, 0.94);
  border-color: rgba(0, 229, 255, 0.56);
  transform: translateY(-1px);
  box-shadow: 0 6px 20px rgba(0, 0, 0, 0.45), 0 0 14px rgba(0, 229, 255, 0.12);
}

.twin-node.state-running {
  border-left-color: #00E676;
}

.twin-node.is-bottleneck {
  border-left-color: #FFB020;
  border-color: rgba(255, 176, 32, 0.40);
}

.twin-node.state-maintenance {
  border-left-color: #FFB020;
  border-color: rgba(255, 176, 32, 0.36);
  background: rgba(34, 24, 10, 0.56);
}

.twin-node.state-fault {
  border-left-color: #FF3B5C;
  border-color: rgba(255, 59, 92, 0.48);
  background: rgba(38, 10, 20, 0.62);
}

.twin-node.state-idle {
  border-left-color: #527192;
  border-color: rgba(100, 136, 172, 0.24);
}

.node-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}

.node-id {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 12px;
  font-weight: 700;
  color: #EAF6FF;
}

.node-state-badge {
  font-size: 9.5px;
  padding: 1px 6px;
  border-radius: 2px;
  letter-spacing: 0.06em;
  background: rgba(0, 229, 255, 0.10);
  border: 1px solid rgba(0, 229, 255, 0.32);
  color: #7BEFFF;
}

.state-running .node-state-badge {
  background: rgba(0, 230, 118, 0.12);
  border-color: rgba(0, 230, 118, 0.38);
  color: #5BFFAC;
}

.is-bottleneck .node-state-badge,
.state-maintenance .node-state-badge {
  background: rgba(255, 176, 32, 0.14);
  border-color: rgba(255, 176, 32, 0.45);
  color: #FFD06B;
}

.state-fault .node-state-badge {
  background: rgba(255, 59, 92, 0.18);
  border-color: rgba(255, 59, 92, 0.55);
  color: #FF7E95;
}

.state-idle .node-state-badge {
  background: rgba(82, 113, 146, 0.18);
  border-color: rgba(100, 136, 172, 0.32);
  color: #8CA9C7;
}

.node-name {
  font-size: 13px;
  font-weight: 600;
  color: #DCEEFF;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  margin-bottom: 3px;
}

.node-meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 10.5px;
  color: #698BB0;
  margin-bottom: 10px;
}

.node-win-flag {
  color: #FFB020;
  background: rgba(255, 176, 32, 0.14);
  padding: 0 5px;
  border-radius: 2px;
}

.node-load-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 10.5px;
  margin-bottom: 5px;
}

.load-lbl {
  color: #57789B;
  letter-spacing: 0.06em;
}

.load-val {
  color: #00E5FF;
  font-weight: 700;
}

.load-val.is-hot {
  color: #FFB020;
}

.node-bar-track {
  height: 5px;
  background: rgba(0, 229, 255, 0.10);
  border-radius: 1px;
  overflow: hidden;
}

.node-bar-fill {
  height: 100%;
  background: linear-gradient(90deg, #0EA5E9, #00E5FF);
  box-shadow: 0 0 8px rgba(0, 229, 255, 0.55);
  transition: width 0.35s ease;
}

.node-bar-fill.is-hot,
.node-bar-fill.is-maint {
  background: linear-gradient(90deg, #FF6B00, #FFB020);
  box-shadow: 0 0 8px rgba(255, 176, 32, 0.55);
}

.node-bar-fill.is-fault {
  background: linear-gradient(90deg, #E11D48, #FF3B5C);
  box-shadow: 0 0 8px rgba(255, 59, 92, 0.65);
}

.twin-empty {
  text-align: center;
  padding: 28px;
  color: #5D7FA2;
  font-size: 12px;
  letter-spacing: 0.08em;
}

.chart-row {
  display: grid;
  grid-template-columns: 1fr 1.38fr;
  gap: 16px;
}

.table-header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

@media (max-width: 1320px) {
  .kpi-six {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 960px) {
  .chart-row {
    grid-template-columns: 1fr;
  }
  .kpi-six {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
