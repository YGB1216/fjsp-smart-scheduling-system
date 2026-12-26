<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">
          仿真生产订单与工单管理
          <span class="page-title-code">订单调度队列</span>
        </h2>
        <p class="page-subtitle">支持手工录入、按随机种子批量生成测试订单与交期红黄绿灯遥测预警</p>
      </div>
      <div class="order-actions">
        <el-select v-model="selectedTag" style="width:165px" @change="loadOrders">
          <el-option v-for="t in tags" :key="t" :label="t === 'DEFAULT' ? '默认仿真车间' : `算例 ${t}`" :value="t" />
        </el-select>
        <el-button type="warning" @click="genDialog = true">批量生成仿真订单</el-button>
        <el-button type="primary" @click="openOrderDialog()">+ 手工录入订单</el-button>
      </div>
    </div>

    <div class="panel-card">
      <el-table :data="orders" border stripe size="small">
        <el-table-column prop="orderNo" label="订单编号" width="165">
          <template #default="{ row }"><span class="mono val-cyan">{{ row.orderNo }}</span></template>
        </el-table-column>
        <el-table-column prop="customerName" label="客户名称" min-width="155" />
        <el-table-column label="关联工件 / 工序" min-width="200">
          <template #default="{ row }">
            <b class="mono">{{ row.jobCode }}</b> {{ row.jobName }}
            <el-tag size="small" type="info" style="margin-left:6px">{{ row.opCount }}道工序</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="releaseTime" label="下达时刻" width="90">
          <template #default="{ row }"><span class="mono">{{ row.releaseTime }}</span></template>
        </el-table-column>
        <el-table-column prop="dueDate" label="承诺交期" width="90">
          <template #default="{ row }"><b class="mono">{{ row.dueDate }}</b></template>
        </el-table-column>
        <el-table-column prop="priority" label="优先级" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.priority === 'URGENT' ? 'danger' : 'info'">
              {{ row.priority === 'URGENT' ? '加急' : '普通' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="priorityWeight" label="逾期权重" width="90">
          <template #default="{ row }"><span class="mono">{{ row.priorityWeight }}</span></template>
        </el-table-column>
        <el-table-column label="交期预警" width="120">
          <template #default="{ row }">
            <span class="traffic-pill mono" :class="'light-' + row.warningLevel">
              <span class="hud-pulse-dot" :class="row.warningLevel === 'RED' ? 'is-danger' : row.warningLevel === 'YELLOW' ? 'is-warning' : 'is-online'"></span>
              {{ row.warningLevel === 'RED' ? '红灯紧急' : row.warningLevel === 'YELLOW' ? '黄灯关注' : '绿灯正常' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'SCHEDULED' ? 'success' : 'primary'">
              {{ row.status === 'SCHEDULED' ? '已排产' : row.status === 'PENDING' ? '待排产' : row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="125" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openOrderDialog(row)">编辑</el-button>
            <el-button link type="danger" size="small" @click="deleteOrder(row.id)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- Create/Edit Order Dialog -->
    <el-dialog v-model="orderDialog" :title="orderForm.id ? '编辑仿真订单' : '新增仿真订单'" width="480px">
      <el-form :model="orderForm" label-width="95px">
        <el-form-item label="订单编号"><el-input v-model="orderForm.orderNo" /></el-form-item>
        <el-form-item label="客户名称"><el-input v-model="orderForm.customerName" /></el-form-item>
        <el-form-item label="工件模板">
          <el-select v-model="orderForm.jobTemplateId" style="width:100%">
            <el-option v-for="j in jobs" :key="j.id" :label="`${j.code} - ${j.name}`" :value="j.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="释放时刻"><el-input-number v-model="orderForm.releaseTime" :min="0" /></el-form-item>
        <el-form-item label="承诺交期"><el-input-number v-model="orderForm.dueDate" :min="5" /></el-form-item>
        <el-form-item label="优先级">
          <el-radio-group v-model="orderForm.priority" @change="(v) => (orderForm.priorityWeight = v === 'URGENT' ? 2.5 : 1.0)">
            <el-radio value="NORMAL">普通</el-radio>
            <el-radio value="URGENT">加急</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="逾期惩罚权重"><el-input-number v-model="orderForm.priorityWeight" :min="0.5" :step="0.5" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="orderDialog = false">取消</el-button>
        <el-button type="primary" @click="saveOrder">保存</el-button>
      </template>
    </el-dialog>

    <!-- Batch Generate Dialog -->
    <el-dialog v-model="genDialog" title="按随机种子批量生成仿真测试订单" width="440px">
      <el-form :model="genForm" label-width="110px">
        <el-form-item label="生成数量"><el-input-number v-model="genForm.count" :min="1" :max="20" /></el-form-item>
        <el-form-item label="随机种子"><el-input-number v-model="genForm.seed" :min="1" :max="99999" /></el-form-item>
        <el-form-item label="加急订单比例">
          <el-slider v-model="genForm.urgentRatio" :min="0" :max="1" :step="0.05" show-input />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="genDialog = false">取消</el-button>
        <el-button type="primary" :loading="generating" @click="generateOrders">立即生成</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import api from '../api/client'

const tags = ref(['DEFAULT'])
const selectedTag = ref('DEFAULT')
const orders = ref([])
const jobs = ref([])

const orderDialog = ref(false)
const orderForm = reactive({
  id: null, orderNo: '', customerName: '内部仿真客户', jobTemplateId: null,
  releaseTime: 0, dueDate: 42, priority: 'NORMAL', priorityWeight: 1.0, benchmarkTag: 'DEFAULT',
})

const genDialog = ref(false)
const generating = ref(false)
const genForm = reactive({ count: 4, seed: 2026, urgentRatio: 0.35 })

async function loadTags() {
  const list = await api.get('/machines/tags')
  if (list && list.length) tags.value = list
}

async function loadOrders() {
  orders.value = await api.get('/orders', { params: { benchmarkTag: selectedTag.value } })
  const source = selectedTag.value === 'DEFAULT' ? 'CUSTOM' : selectedTag.value
  jobs.value = await api.get('/jobs', { params: { benchmarkSource: source } })
}

function openOrderDialog(row) {
  if (row) {
    Object.assign(orderForm, row)
  } else {
    Object.assign(orderForm, {
      id: null,
      orderNo: `ORD-2026-${Math.floor(100 + Math.random() * 900)}`,
      customerName: '精密装备示范客户',
      jobTemplateId: jobs.value[0]?.id || null,
      releaseTime: 0,
      dueDate: 42,
      priority: 'NORMAL',
      priorityWeight: 1.0,
      benchmarkTag: selectedTag.value,
    })
  }
  orderDialog.value = true
}

async function saveOrder() {
  if (orderForm.id) {
    await api.put(`/orders/${orderForm.id}`, orderForm)
  } else {
    await api.post('/orders', orderForm)
  }
  ElMessage.success('订单已保存')
  orderDialog.value = false
  loadOrders()
}

async function deleteOrder(id) {
  await api.delete(`/orders/${id}`)
  ElMessage.success('已删除订单')
  loadOrders()
}

async function generateOrders() {
  generating.value = true
  try {
    await api.post('/orders/generate', { ...genForm, benchmarkTag: selectedTag.value })
    ElMessage.success('批量仿真订单生成成功')
    genDialog.value = false
    loadOrders()
  } finally {
    generating.value = false
  }
}

onMounted(async () => {
  await loadTags()
  await loadOrders()
})
</script>

<style scoped>
.order-actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

.val-cyan { color: #00E5FF; }

.traffic-pill {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 11.5px;
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 2px;
}

.light-RED {
  color: #FF7891;
  background: rgba(255, 59, 92, 0.14);
  border: 1px solid rgba(255, 59, 92, 0.40);
}

.light-YELLOW {
  color: #FFD06B;
  background: rgba(255, 176, 32, 0.14);
  border: 1px solid rgba(255, 176, 32, 0.40);
}

.light-GREEN {
  color: #4FFFA3;
  background: rgba(0, 230, 118, 0.12);
  border: 1px solid rgba(0, 230, 118, 0.36);
}
</style>
