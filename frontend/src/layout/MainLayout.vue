<template>
  <div class="layout-shell" :class="{ 'sidebar-collapsed': compactNav }">
    <!-- Rigid Tactical Sidebar -->
    <aside class="sidebar">
      <div class="nav-section-label mono" v-if="!compactNav">功能指挥模块</div>

      <nav class="nav-menu">
        <router-link
          v-for="item in navItems"
          :key="item.path"
          :to="item.path"
          class="nav-item"
          active-class="active"
          :title="item.label"
        >
          <span class="nav-energy-bar"></span>
          <el-icon class="nav-icon"><component :is="item.icon" /></el-icon>
          <span class="nav-label" v-if="!compactNav">{{ item.label }}</span>
          <span class="nav-idx mono" v-if="!compactNav">{{ item.idx }}</span>
        </router-link>
      </nav>

      <div class="sidebar-footer">
        <div class="engine-pod" :class="algoUp ? 'is-up' : 'is-down'" @click="checkHealth" title="点击刷新算法内核遥测状态">
          <span class="hud-pulse-dot" :class="algoUp ? 'is-online' : 'is-danger'"></span>
          <div class="pod-info" v-if="!compactNav">
            <div class="pod-title mono">IGA 算法引擎 · 8000</div>
            <div class="pod-state mono">{{ algoUp ? '实时在线运行' : '连接已断开' }}</div>
          </div>
        </div>
      </div>
    </aside>

    <!-- Main Command Viewport -->
    <div class="main-column">
      <header class="topbar">
        <div class="topbar-left">
          <button
            type="button"
            class="hud-icon-btn"
            @click="compactNav = !compactNav"
            :title="compactNav ? '展开侧边战术导航' : '折叠侧边战术导航'"
          >
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.7">
              <path d="M3 5h14M3 10h10M3 15h14" />
            </svg>
          </button>
          <div class="crumb-block">
            <span class="crumb-code mono">{{ currentModuleCode }}</span>
            <span class="crumb-sep">/</span>
            <span class="crumb">{{ route.meta.title || '调度总览' }}</span>
          </div>
        </div>

        <div class="topbar-right">
          <!-- Real-Time Telemetry Clock -->
          <div class="telemetry-chip mono">
            <span class="chip-k">系统时钟</span>
            <span class="chip-v">{{ clockText }}</span>
          </div>

          <!-- Engine Online Pulse -->
          <div class="telemetry-chip mono engine-chip" :class="algoUp ? 'chip-online' : 'chip-offline'" @click="checkHealth">
            <span class="hud-pulse-dot" :class="algoUp ? 'is-online' : 'is-danger'"></span>
            <span>{{ algoUp ? '算法内核：在线' : '算法内核：离线' }}</span>
          </div>

          <!-- User Clearance Badge -->
          <div class="operator-badge">
            <el-tag :type="roleTagType" effect="dark" size="small">{{ roleLabel }}</el-tag>
            <div class="op-meta">
              <span class="user-name">{{ user.realName || user.username }}</span>
              <span class="user-role">{{ user.username }}</span>
            </div>
          </div>

          <!-- Fullscreen Toggle -->
          <button
            type="button"
            class="hud-icon-btn"
            @click="toggleFullscreen"
            :title="isFullscreen ? '退出全屏指挥模式' : '切换全屏指挥大屏'"
          >
            <svg v-if="!isFullscreen" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.7">
              <path d="M3 7V3h4M13 3h4v4M17 13v4h-4M7 17H3v-4" />
            </svg>
            <svg v-else viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.7">
              <path d="M7 3v4H3M17 7h-4V3M13 17v-4h4M3 13h4v4" />
            </svg>
          </button>

          <!-- Logout -->
          <button type="button" class="hud-logout-btn" @click="logout">
            退出登录
          </button>
        </div>
      </header>

      <main class="main-content">
        <router-view />
      </main>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import api from '../api/client'

const route = useRoute()
const router = useRouter()
const algoUp = ref(false)
const compactNav = ref(false)
const isFullscreen = ref(false)
const clockText = ref('')

const user = computed(() => {
  try {
    return JSON.parse(localStorage.getItem('fjsp_user') || '{}')
  } catch {
    return {}
  }
})

const roleLabel = computed(() => {
  const map = { ADMIN: '系统管理员', SCHEDULER: '车间排产员', SUPERVISOR: '生产主管' }
  return map[user.value.role] || user.value.role || '访客'
})

const roleTagType = computed(() => {
  if (user.value.role === 'ADMIN') return 'danger'
  if (user.value.role === 'SCHEDULER') return 'primary'
  return 'success'
})

const navItems = computed(() => {
  const items = [
    { path: '/dashboard', label: '调度总览仪表盘', icon: 'Odometer', idx: '01', code: '模块 01' },
    { path: '/factory', label: '工厂建模与算例', icon: 'OfficeBuilding', idx: '02', code: '模块 02' },
    { path: '/orders', label: '生产订单与工单', icon: 'Tickets', idx: '03', code: '模块 03' },
    { path: '/static-schedule', label: '智能静态排产', icon: 'Cpu', idx: '04', code: '模块 04' },
    { path: '/gantt', label: '交互式甘特图', icon: 'Calendar', idx: '05', code: '模块 05' },
    { path: '/reschedule', label: '异常低扰动重排', icon: 'WarningFilled', idx: '06', code: '模块 06' },
    { path: '/benchmarks', label: 'MK01-MK10 实验', icon: 'DataAnalysis', idx: '07', code: '模块 07' },
  ]
  if (user.value.role === 'ADMIN' || user.value.role === 'SUPERVISOR') {
    items.push({ path: '/admin', label: '权限与操作审计', icon: 'Setting', idx: '08', code: '模块 08' })
  }
  return items
})

const currentModuleCode = computed(() => {
  const found = navItems.value.find((i) => i.path === route.path)
  return found ? found.code : '调度中心'
})

async function checkHealth() {
  try {
    const res = await api.get('/health')
    algoUp.value = res?.algorithmService?.status === 'UP'
  } catch {
    algoUp.value = false
  }
}

function updateClock() {
  const now = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  clockText.value = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())} ${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}`
}

async function toggleFullscreen() {
  try {
    if (!document.fullscreenElement) {
      await document.documentElement.requestFullscreen()
    } else {
      await document.exitFullscreen()
    }
  } catch {
    // ignore if browser blocks fullscreen in headless context
  }
}

function onFullscreenChange() {
  isFullscreen.value = Boolean(document.fullscreenElement)
}

function logout() {
  localStorage.removeItem('fjsp_token')
  localStorage.removeItem('fjsp_user')
  router.push('/login')
}

let clockTimer = null
let healthTimer = null

onMounted(() => {
  updateClock()
  checkHealth()
  clockTimer = window.setInterval(updateClock, 1000)
  healthTimer = window.setInterval(checkHealth, 30000)
  document.addEventListener('fullscreenchange', onFullscreenChange)
})

onBeforeUnmount(() => {
  if (clockTimer) window.clearInterval(clockTimer)
  if (healthTimer) window.clearInterval(healthTimer)
  document.removeEventListener('fullscreenchange', onFullscreenChange)
})
</script>

<style scoped>
.layout-shell {
  display: flex;
  min-height: 100vh;
}

.sidebar {
  width: 246px;
  flex-shrink: 0;
  background: linear-gradient(180deg, rgba(6, 15, 31, 0.96) 0%, rgba(4, 10, 22, 0.98) 100%);
  border-right: 1px solid rgba(0, 229, 255, 0.20);
  color: #D4E8FF;
  display: flex;
  flex-direction: column;
  position: sticky;
  top: 0;
  height: 100vh;
  z-index: 25;
  transition: width 0.2s ease;
  box-shadow: 4px 0 24px rgba(0, 0, 0, 0.45);
}

.layout-shell.sidebar-collapsed .sidebar {
  width: 68px;
}

.nav-section-label {
  padding: 18px 16px 10px;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.16em;
  color: #6B90B6;
  border-bottom: 1px solid rgba(0, 229, 255, 0.14);
}

.nav-menu {
  flex: 1;
  padding: 14px 10px 16px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 8px;
  overflow-y: auto;
}

.nav-item {
  position: relative;
  display: flex;
  align-items: center;
  flex: 1;
  max-height: 64px;
  gap: 11px;
  padding: 12px 13px;
  border-radius: 3px;
  border: 1px solid transparent;
  color: #9BB7D4;
  text-decoration: none;
  font-size: 13.5px;
  font-weight: 600;
  transition: all 0.16s ease;
  overflow: hidden;
}

.nav-energy-bar {
  position: absolute;
  left: 0;
  top: 5px;
  bottom: 5px;
  width: 3px;
  background: transparent;
  border-radius: 0 2px 2px 0;
  transition: all 0.18s ease;
}

.nav-icon {
  font-size: 16px;
  flex-shrink: 0;
  color: #698DB3;
  transition: color 0.16s ease;
}

.nav-label {
  flex: 1;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.nav-idx {
  font-size: 10px;
  color: #456282;
}

.nav-item:hover {
  background: rgba(0, 229, 255, 0.07);
  border-color: rgba(0, 229, 255, 0.16);
  color: #E6F4FF;
}

.nav-item:hover .nav-icon {
  color: #5BEBFF;
}

.nav-item.active {
  background: linear-gradient(90deg, rgba(0, 229, 255, 0.18) 0%, rgba(14, 165, 233, 0.05) 100%);
  border-color: rgba(0, 229, 255, 0.34);
  color: #F4FBFF;
  box-shadow: inset 0 0 18px rgba(0, 229, 255, 0.08);
}

.nav-item.active .nav-energy-bar {
  background: #00E5FF;
  box-shadow: 0 0 12px #00E5FF, 0 0 4px #FFFFFF;
}

.nav-item.active .nav-icon {
  color: #00E5FF;
  filter: drop-shadow(0 0 6px rgba(0, 229, 255, 0.55));
}

.nav-item.active .nav-idx {
  color: #00E5FF;
}

.sidebar-footer {
  padding: 12px 10px;
  border-top: 1px solid rgba(0, 229, 255, 0.15);
}

.engine-pod {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 11px;
  border-radius: 3px;
  background: rgba(8, 22, 44, 0.85);
  border: 1px solid rgba(0, 229, 255, 0.22);
  cursor: pointer;
  transition: all 0.16s ease;
}

.engine-pod:hover {
  border-color: rgba(0, 229, 255, 0.48);
  background: rgba(12, 30, 58, 0.92);
}

.engine-pod.is-up {
  border-color: rgba(0, 230, 118, 0.30);
}

.engine-pod.is-down {
  border-color: rgba(255, 59, 92, 0.42);
}

.pod-title {
  font-size: 11px;
  font-weight: 700;
  color: #CFE9FF;
  letter-spacing: 0.06em;
}

.pod-state {
  font-size: 9.5px;
  letter-spacing: 0.08em;
  color: #4FFFA3;
  margin-top: 2px;
}

.engine-pod.is-down .pod-state {
  color: #FF6E88;
}

/* Main Column & Tactical Topbar */
.main-column {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.topbar {
  height: 58px;
  background: rgba(6, 15, 31, 0.88);
  backdrop-filter: blur(12px);
  -webkit-backdrop-filter: blur(12px);
  border-bottom: 1px solid rgba(0, 229, 255, 0.20);
  padding: 0 22px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  position: sticky;
  top: 0;
  z-index: 20;
}

.topbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.crumb-block {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.crumb-code {
  font-size: 11px;
  color: #00E5FF;
  letter-spacing: 0.08em;
  background: rgba(0, 229, 255, 0.09);
  border: 1px solid rgba(0, 229, 255, 0.28);
  padding: 2px 7px;
  border-radius: 2px;
  white-space: nowrap;
}

.crumb-sep {
  color: #415F80;
}

.crumb {
  font-weight: 700;
  font-size: 14.5px;
  color: #EAF6FF;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.topbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.telemetry-chip {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 5px 10px;
  font-size: 11.5px;
  background: rgba(5, 13, 27, 0.86);
  border: 1px solid rgba(0, 229, 255, 0.22);
  border-radius: 2px;
  color: #CBE7FF;
  white-space: nowrap;
}

.chip-k {
  color: #5E83AA;
  font-size: 10px;
  letter-spacing: 0.08em;
}

.chip-v {
  color: #00E5FF;
  font-weight: 600;
}

.engine-chip {
  cursor: pointer;
}

.engine-chip.chip-online {
  border-color: rgba(0, 230, 118, 0.34);
  color: #5BFFAC;
}

.engine-chip.chip-offline {
  border-color: rgba(255, 59, 92, 0.44);
  color: #FF768F;
}

.operator-badge {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 10px;
  background: rgba(9, 22, 43, 0.84);
  border: 1px solid rgba(0, 229, 255, 0.20);
  border-radius: 2px;
}

.op-meta {
  display: flex;
  flex-direction: column;
  line-height: 1.15;
}

.user-name {
  font-size: 12.5px;
  font-weight: 700;
  color: #EAF6FF;
}

.user-role {
  font-size: 10px;
  color: #6F91B5;
}

.hud-icon-btn {
  width: 32px;
  height: 32px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: rgba(9, 22, 43, 0.85);
  border: 1px solid rgba(0, 229, 255, 0.24);
  border-radius: 2px;
  color: #96C2E8;
  cursor: pointer;
  transition: all 0.16s ease;
}

.hud-icon-btn svg {
  width: 16px;
  height: 16px;
}

.hud-icon-btn:hover {
  border-color: #00E5FF;
  color: #00E5FF;
  background: rgba(0, 229, 255, 0.12);
  box-shadow: 0 0 10px rgba(0, 229, 255, 0.22);
}

.hud-logout-btn {
  height: 32px;
  padding: 0 11px;
  background: rgba(255, 59, 92, 0.12);
  border: 1px solid rgba(255, 59, 92, 0.42);
  border-radius: 2px;
  color: #FF7A92;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.08em;
  cursor: pointer;
  transition: all 0.16s ease;
}

.hud-logout-btn:hover {
  background: rgba(255, 59, 92, 0.28);
  border-color: #FF3B5C;
  color: #FFFFFF;
  box-shadow: 0 0 12px rgba(255, 59, 92, 0.32);
}

.main-content {
  padding: 20px 24px 28px;
  flex: 1;
}

@media (max-width: 1120px) {
  .telemetry-chip:first-child {
    display: none;
  }
}

@media (max-width: 820px) {
  .engine-chip,
  .crumb-code,
  .crumb-sep {
    display: none;
  }
}
</style>
