<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">
          系统用户权限与操作审计
          <span class="page-title-code">安全审计</span>
        </h2>
        <p class="page-subtitle">管理系统角色权限凭证（系统管理员 / 车间排产员 / 生产主管）并追溯全链路排产与重调度审计日志</p>
      </div>
    </div>

    <div class="panel-card">
      <el-tabs v-model="tab">
        <el-tab-pane v-if="isAdmin" label="用户与角色管理" name="users">
          <div style="margin-bottom:12px; display:flex; justify-content:flex-end">
            <el-button type="primary" @click="userDialog = true">+ 新增用户</el-button>
          </div>
          <el-table :data="users" border stripe size="small">
            <el-table-column prop="username" label="账号" width="135">
              <template #default="{ row }"><span class="mono val-cyan">{{ row.username }}</span></template>
            </el-table-column>
            <el-table-column prop="realName" label="姓名" width="150" />
            <el-table-column prop="role" label="角色" width="130">
              <template #default="{ row }">
                <el-tag size="small" :type="row.role === 'ADMIN' ? 'danger' : row.role === 'SCHEDULER' ? 'primary' : 'success'">
                  {{ row.role === 'ADMIN' ? '系统管理员' : row.role === 'SCHEDULER' ? '车间排产员' : row.role === 'SUPERVISOR' ? '生产主管' : row.role }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="department" label="部门" min-width="150" />
            <el-table-column prop="status" label="状态" width="105">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'info'">
                  {{ row.status === 'ACTIVE' ? '正常启用' : '已禁用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="120">
              <template #default="{ row }">
                <el-button
                  v-if="row.username !== 'admin'"
                  link
                  size="small"
                  :type="row.status === 'ACTIVE' ? 'danger' : 'success'"
                  @click="toggleStatus(row)"
                >
                  {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="操作审计日志" name="audit">
          <el-table :data="auditLogs" border stripe size="small" max-height="490">
            <el-table-column prop="createdAt" label="操作时间" width="175">
              <template #default="{ row }"><span class="mono">{{ row.createdAt }}</span></template>
            </el-table-column>
            <el-table-column prop="username" label="操作人" width="115">
              <template #default="{ row }"><span class="mono val-cyan">{{ row.username }}</span></template>
            </el-table-column>
            <el-table-column prop="role" label="角色" width="115">
              <template #default="{ row }">
                <span>{{ row.role === 'ADMIN' ? '系统管理员' : row.role === 'SCHEDULER' ? '车间排产员' : row.role === 'SUPERVISOR' ? '生产主管' : row.role }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="action" label="动作" width="180">
              <template #default="{ row }"><el-tag size="small">{{ row.action }}</el-tag></template>
            </el-table-column>
            <el-table-column prop="target" label="目标对象" width="180">
              <template #default="{ row }"><span class="mono">{{ row.target }}</span></template>
            </el-table-column>
            <el-table-column prop="detail" label="详情摘要" min-width="260" />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </div>

    <el-dialog v-model="userDialog" title="新增系统用户" width="430px">
      <el-form :model="userForm" label-width="80px">
        <el-form-item label="登录账号"><el-input v-model="userForm.username" /></el-form-item>
        <el-form-item label="初始密码"><el-input v-model="userForm.password" type="password" show-password /></el-form-item>
        <el-form-item label="真实姓名"><el-input v-model="userForm.realName" /></el-form-item>
        <el-form-item label="角色">
          <el-select v-model="userForm.role" style="width:100%">
            <el-option label="系统管理员" value="ADMIN" />
            <el-option label="车间排产员" value="SCHEDULER" />
            <el-option label="生产主管" value="SUPERVISOR" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属部门"><el-input v-model="userForm.department" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="userDialog = false">取消</el-button>
        <el-button type="primary" @click="createUser">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import api from '../api/client'

const currentUser = JSON.parse(localStorage.getItem('fjsp_user') || '{}')
const isAdmin = computed(() => currentUser.role === 'ADMIN')
const tab = ref(isAdmin.value ? 'users' : 'audit')

const users = ref([])
const auditLogs = ref([])
const userDialog = ref(false)
const userForm = reactive({ username: '', password: '', realName: '', role: 'SCHEDULER', department: '生产计划与调度科' })

async function loadData() {
  if (isAdmin.value) {
    users.value = await api.get('/users')
  }
  auditLogs.value = await api.get('/audit-logs')
}

async function createUser() {
  await api.post('/users', userForm)
  ElMessage.success('用户已创建')
  userDialog.value = false
  loadData()
}

async function toggleStatus(row) {
  const next = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  await api.put(`/users/${row.id}/status`, { status: next })
  ElMessage.success(`账号状态已切换为：${next === 'ACTIVE' ? '正常启用' : '已禁用'}`)
  loadData()
}

onMounted(loadData)
</script>

<style scoped>
.val-cyan { color: #00E5FF; }
</style>
