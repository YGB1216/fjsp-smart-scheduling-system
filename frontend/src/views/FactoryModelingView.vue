<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">
          工厂基础建模与 Brandimarte 基准算例
          <span class="page-title-code">工厂数字建模</span>
        </h2>
        <p class="page-subtitle">管理仿真车间机台节点、维护不可用日历与工件柔性工艺路线，并支持一键导入 MK01–MK10 国际基准算例</p>
      </div>
    </div>

    <div class="panel-card">
      <el-tabs v-model="activeTab">
        <!-- Tab 1: Workshops & Machines -->
        <el-tab-pane label="仿真设备台账与维护窗口" name="machines">
          <div class="tab-toolbar">
            <div class="tab-toolbar-left">
              <el-select v-model="machineTag" style="width:165px" @change="loadMachines">
                <el-option v-for="t in tags" :key="t" :label="t === 'DEFAULT' ? '默认仿真车间' : `算例 ${t}`" :value="t" />
              </el-select>
              <el-tag type="primary">机台数：{{ machines.length }} 台</el-tag>
            </div>
            <el-button type="primary" @click="openMachineDialog()">+ 新增仿真设备</el-button>
          </div>

          <el-table :data="machines" border stripe size="small">
            <el-table-column prop="code" label="机台编码" width="95">
              <template #default="{ row }"><b class="mono val-cyan">{{ row.code }}</b></template>
            </el-table-column>
            <el-table-column prop="name" label="设备名称" min-width="180" />
            <el-table-column prop="machineType" label="设备类型" width="115" />
            <el-table-column prop="productionLine" label="所属产线" width="130" />
            <el-table-column prop="workShift" label="工作时段" width="120">
              <template #default="{ row }"><span class="mono">{{ row.workShift }}</span></template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="105">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 'NORMAL' ? 'success' : row.status === 'MAINTENANCE' ? 'warning' : 'danger'">
                  {{ row.status === 'NORMAL' ? '正常在线' : row.status === 'MAINTENANCE' ? '维护中' : '故障停机' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="不可用时间窗 (维护/故障)" min-width="230">
              <template #default="{ row }">
                <div v-if="!row.unavailableWindows || !row.unavailableWindows.length" class="muted-text">无限制时段</div>
                <div v-else style="display:flex; flex-wrap:wrap; gap:6px">
                  <el-tag
                    v-for="w in row.unavailableWindows"
                    :key="w.id"
                    size="small"
                    :type="w.windowType === 'FAULT' ? 'danger' : 'warning'"
                    closable
                    @close="removeWindow(w.id)"
                  >
                    {{ w.windowType === 'FAULT' ? '故障' : '维护' }} [{{ w.startTime }}, {{ w.endTime }}]
                  </el-tag>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="180" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openWindowDialog(row)">+ 维护窗</el-button>
                <el-button link type="primary" size="small" @click="openMachineDialog(row)">编辑</el-button>
                <el-button link type="danger" size="small" @click="deleteMachine(row.id)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!-- Tab 2: Job Templates & Process Routes -->
        <el-tab-pane label="工件与柔性工艺路线" name="jobs">
          <div class="tab-toolbar">
            <el-select v-model="jobSource" style="width:165px" @change="loadJobs">
              <el-option label="自定义工艺模板" value="CUSTOM" />
              <el-option v-for="t in tags.filter((x) => x !== 'DEFAULT')" :key="t" :label="`算例 ${t}`" :value="t" />
            </el-select>
            <el-button type="primary" @click="openJobDialog()">+ 新建柔性工艺模板</el-button>
          </div>

          <el-table :data="jobs" border stripe size="small" row-key="id">
            <el-table-column type="expand">
              <template #default="{ row }">
                <div class="expanded-route-box">
                  <el-table :data="row.operations" size="small" border>
                    <el-table-column prop="opIndex" label="工序号" width="85">
                      <template #default="{ row: op }"><span class="mono">O{{ op.opIndex }}</span></template>
                    </el-table-column>
                    <el-table-column prop="opCode" label="工序编码" width="140">
                      <template #default="{ row: op }"><span class="mono">{{ op.opCode }}</span></template>
                    </el-table-column>
                    <el-table-column prop="opName" label="工序名称" width="160" />
                    <el-table-column label="可选加工机台及标准耗时 (柔性工艺)">
                      <template #default="{ row: op }">
                        <el-tag
                          v-for="(c, idx) in op.candidates"
                          :key="idx"
                          size="small"
                          style="margin-right:6px"
                        >
                          {{ c.machineCode }} : {{ c.procTime }}h
                        </el-tag>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="code" label="工件编码" width="165">
              <template #default="{ row }"><span class="mono val-cyan">{{ row.code }}</span></template>
            </el-table-column>
            <el-table-column prop="name" label="工件名称" width="210" />
            <el-table-column prop="benchmarkSource" label="来源" width="115">
              <template #default="{ row }"><el-tag size="small">{{ row.benchmarkSource }}</el-tag></template>
            </el-table-column>
            <el-table-column label="工序数" width="85">
              <template #default="{ row }"><span class="mono">{{ row.operations?.length || 0 }}</span></template>
            </el-table-column>
            <el-table-column prop="description" label="工艺描述" min-width="220" />
            <el-table-column label="操作" width="90">
              <template #default="{ row }">
                <el-button link type="danger" size="small" @click="deleteJob(row.id)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!-- Tab 3: Brandimarte MK01-MK10 Benchmarks -->
        <el-tab-pane label="Brandimarte MK01–MK10 算例库" name="benchmarks">
          <el-alert
            type="info"
            show-icon
            :closable="false"
            style="margin-bottom:14px"
            title="一键导入国际公开柔性作业车间调度（FJSP）标准算例至数据库，即可在订单管理、智能静态排产与动态重调度沙盘中直接使用"
          />
          <div class="bm-grid">
            <div v-for="b in benchmarks" :key="b.code" class="bm-card" :class="{ 'is-imported': b.imported }">
              <div class="bm-head">
                <span class="bm-code mono">{{ b.code }}</span>
                <el-tag size="small" :type="b.imported ? 'success' : 'info'">
                  {{ b.imported ? '已导入' : '未导入' }}
                </el-tag>
              </div>
              <div class="bm-desc">{{ b.description }}</div>
              <div class="bm-stats mono">
                <span>工件:{{ b.num_jobs }}</span>
                <span>机台:{{ b.num_machines }}</span>
                <span>工序:{{ b.num_operations }}</span>
                <span class="val-amber">文献最优:<b>{{ b.bks_makespan }}</b></span>
              </div>
              <el-button
                type="primary"
                size="small"
                :loading="importingCode === b.code"
                style="width:100%; margin-top:11px"
                @click="importBenchmark(b.code)"
              >
                {{ b.imported ? '重新覆盖导入' : '一键导入算例' }}
              </el-button>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <!-- Machine Dialog -->
    <el-dialog v-model="machineDialog" :title="machineForm.id ? '编辑设备节点' : '新增仿真设备'" width="460px">
      <el-form :model="machineForm" label-width="90px">
        <el-form-item label="机台编码"><el-input v-model="machineForm.code" placeholder="例如 M7" /></el-form-item>
        <el-form-item label="设备名称"><el-input v-model="machineForm.name" placeholder="例如 五轴加工中心 #7" /></el-form-item>
        <el-form-item label="设备类型"><el-input v-model="machineForm.machineType" /></el-form-item>
        <el-form-item label="所属产线"><el-input v-model="machineForm.productionLine" /></el-form-item>
        <el-form-item label="工作时段"><el-input v-model="machineForm.workShift" /></el-form-item>
        <el-form-item label="设备状态">
          <el-select v-model="machineForm.status" style="width:100%">
            <el-option label="正常在线" value="NORMAL" />
            <el-option label="维护保养中" value="MAINTENANCE" />
            <el-option label="故障停机" value="FAULT" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="machineDialog = false">取消</el-button>
        <el-button type="primary" @click="saveMachine">保存</el-button>
      </template>
    </el-dialog>

    <!-- Maintenance Window Dialog -->
    <el-dialog v-model="windowDialog" :title="`添加不可用时段 - ${windowTarget?.code || ''}`" width="420px">
      <el-form :model="windowForm" label-width="90px">
        <el-form-item label="窗口类型">
          <el-select v-model="windowForm.windowType" style="width:100%">
            <el-option label="计划维护" value="MAINTENANCE" />
            <el-option label="故障停机" value="FAULT" />
          </el-select>
        </el-form-item>
        <el-form-item label="开始时刻"><el-input-number v-model="windowForm.startTime" :min="0" :step="2" /></el-form-item>
        <el-form-item label="结束时刻"><el-input-number v-model="windowForm.endTime" :min="1" :step="2" /></el-form-item>
        <el-form-item label="原因说明"><el-input v-model="windowForm.reason" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="windowDialog = false">取消</el-button>
        <el-button type="primary" @click="saveWindow">添加</el-button>
      </template>
    </el-dialog>

    <!-- New Job Template Dialog -->
    <el-dialog v-model="jobDialog" title="新建工件柔性工艺模板" width="640px">
      <el-form :model="jobForm" label-width="90px">
        <el-form-item label="工件编码"><el-input v-model="jobForm.code" placeholder="如 PART-CUSTOM-01" /></el-form-item>
        <el-form-item label="工件名称"><el-input v-model="jobForm.name" placeholder="如 精密行星架" /></el-form-item>
        <el-form-item label="工艺说明"><el-input v-model="jobForm.description" /></el-form-item>
        <el-form-item label="工序路线">
          <div style="width:100%">
            <div v-for="(op, idx) in jobForm.operations" :key="idx" class="op-edit-row">
              <el-input v-model="op.opName" placeholder="工序名称" style="width:140px" size="small" />
              <el-input v-model="op.candText" placeholder="机台:耗时 如 M1:6, M2:5" style="flex:1" size="small" />
              <el-button type="danger" link size="small" @click="jobForm.operations.splice(idx, 1)">删</el-button>
            </div>
            <el-button size="small" @click="jobForm.operations.push({ opName: '新工序', candText: 'M1:5, M2:6' })">
              + 添加一道工序
            </el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="jobDialog = false">取消</el-button>
        <el-button type="primary" @click="saveJob">创建模板</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import api from '../api/client'

const activeTab = ref('machines')
const tags = ref(['DEFAULT'])
const machineTag = ref('DEFAULT')
const jobSource = ref('CUSTOM')
const machines = ref([])
const jobs = ref([])
const benchmarks = ref([])
const importingCode = ref('')

const machineDialog = ref(false)
const machineForm = reactive({
  id: null, code: '', name: '', machineType: '加工中心',
  productionLine: '柔性加工一线', workShift: '08:00-20:00', status: 'NORMAL', benchmarkTag: 'DEFAULT',
})

const windowDialog = ref(false)
const windowTarget = ref(null)
const windowForm = reactive({ windowType: 'MAINTENANCE', startTime: 16, endTime: 22, reason: '例行点检保养' })

const jobDialog = ref(false)
const jobForm = reactive({
  code: '', name: '', description: '',
  operations: [
    { opName: '粗加工', candText: 'M1:6, M2:5' },
    { opName: '精铣削', candText: 'M1:7, M3:6' },
    { opName: '精磨检测', candText: 'M4:5, M6:6' },
  ],
})

async function loadTags() {
  const res = await api.get('/machines/tags')
  if (res && res.length) tags.value = res
}

async function loadMachines() {
  machines.value = await api.get('/machines', { params: { benchmarkTag: machineTag.value } })
}

async function loadJobs() {
  jobs.value = await api.get('/jobs', { params: { benchmarkSource: jobSource.value } })
}

async function loadBenchmarks() {
  benchmarks.value = await api.get('/benchmarks')
}

function openMachineDialog(row) {
  if (row) {
    Object.assign(machineForm, row)
  } else {
    Object.assign(machineForm, {
      id: null, code: '', name: '', machineType: '加工中心',
      productionLine: '柔性加工一线', workShift: '08:00-20:00', status: 'NORMAL', benchmarkTag: machineTag.value,
    })
  }
  machineDialog.value = true
}

async function saveMachine() {
  if (machineForm.id) {
    await api.put(`/machines/${machineForm.id}`, machineForm)
  } else {
    await api.post('/machines', machineForm)
  }
  ElMessage.success('设备信息已保存')
  machineDialog.value = false
  loadMachines()
}

async function deleteMachine(id) {
  await api.delete(`/machines/${id}`)
  ElMessage.success('已删除设备')
  loadMachines()
}

function openWindowDialog(row) {
  windowTarget.value = row
  windowForm.startTime = 16
  windowForm.endTime = 22
  windowForm.reason = '计划保养维护'
  windowDialog.value = true
}

async function saveWindow() {
  await api.post(`/machines/${windowTarget.value.id}/windows`, windowForm)
  ElMessage.success('不可用时间窗已添加')
  windowDialog.value = false
  loadMachines()
}

async function removeWindow(winId) {
  await api.delete(`/machines/windows/${winId}`)
  ElMessage.success('已移除时间窗')
  loadMachines()
}

function openJobDialog() {
  jobForm.code = `PART-CUST-${Math.floor(10 + Math.random() * 89)}`
  jobForm.name = ''
  jobForm.description = ''
  jobDialog.value = true
}

async function saveJob() {
  const ops = jobForm.operations.map((op, i) => {
    const candidates = op.candText.split(',').map((s) => s.trim()).filter(Boolean).map((pair) => {
      const [mc, pt] = pair.split(':').map((x) => x.trim())
      return { machineCode: mc, procTime: Number(pt) || 5 }
    })
    return { opIndex: i + 1, opCode: `${jobForm.code}-O${i + 1}`, opName: op.opName, candidates }
  })
  await api.post('/jobs', {
    code: jobForm.code,
    name: jobForm.name || jobForm.code,
    description: jobForm.description,
    benchmarkSource: 'CUSTOM',
    operations: ops,
  })
  ElMessage.success('柔性工艺模板已创建')
  jobDialog.value = false
  jobSource.value = 'CUSTOM'
  loadJobs()
}

async function deleteJob(id) {
  await api.delete(`/jobs/${id}`)
  ElMessage.success('已删除模板')
  loadJobs()
}

async function importBenchmark(code) {
  importingCode.value = code
  try {
    const res = await api.post(`/benchmarks/${code}/import`)
    ElMessage.success(`成功导入 ${code}：${res.machinesImported} 台机台、${res.ordersImported} 笔订单、${res.operationsImported} 道工序`)
    await loadTags()
    await loadBenchmarks()
  } finally {
    importingCode.value = ''
  }
}

onMounted(async () => {
  await loadTags()
  await Promise.all([loadMachines(), loadJobs(), loadBenchmarks()])
})
</script>

<style scoped>
.tab-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
  flex-wrap: wrap;
  gap: 10px;
}

.tab-toolbar-left {
  display: flex;
  gap: 10px;
  align-items: center;
}

.muted-text {
  color: #5D7EA0;
  font-size: 11px;
  letter-spacing: 0.05em;
}

.val-cyan { color: #00E5FF; }
.val-amber { color: #FFB020; }

.expanded-route-box {
  padding: 12px 18px;
  background: rgba(4, 11, 24, 0.92);
  border-top: 1px solid rgba(0, 229, 255, 0.14);
}

.bm-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(245px, 1fr));
  gap: 14px;
}

.bm-card {
  border: 1px solid rgba(0, 229, 255, 0.22);
  border-top: 2px solid rgba(0, 229, 255, 0.55);
  border-radius: 3px;
  padding: 14px 15px;
  background: rgba(6, 16, 33, 0.88);
  transition: border-color 0.18s ease, box-shadow 0.18s ease;
}

.bm-card:hover {
  border-color: rgba(0, 229, 255, 0.50);
  box-shadow: 0 8px 22px rgba(0, 0, 0, 0.45), 0 0 14px rgba(0, 229, 255, 0.10);
}

.bm-card.is-imported {
  border-top-color: #00E676;
}

.bm-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 7px;
}

.bm-code {
  font-size: 16px;
  font-weight: 800;
  color: #00E5FF;
  letter-spacing: 0.06em;
}

.bm-desc {
  font-size: 12.5px;
  color: #8CAACD;
  min-height: 36px;
  margin-bottom: 10px;
}

.bm-stats {
  display: flex;
  justify-content: space-between;
  font-size: 11.5px;
  color: #B8D4EE;
  background: rgba(4, 10, 22, 0.90);
  padding: 7px 9px;
  border-radius: 2px;
  border: 1px solid rgba(0, 229, 255, 0.16);
}

.op-edit-row {
  display: flex;
  gap: 8px;
  margin-bottom: 8px;
  align-items: center;
}
</style>
