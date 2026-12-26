<template>
  <div class="terminal-page">
    <!-- Live Industrial Digital Twin Canvas (Radar Reticle + Shopfloor Topology) -->
    <canvas ref="canvasRef" class="twin-canvas"></canvas>
    <div class="scanline-overlay"></div>

    <!-- Top Telemetry Strip -->
    <header class="terminal-topbar">
      <div class="tb-group mono">
        <span class="hud-pulse-dot is-online"></span>
        <span class="tb-strong">智能排产核心 · IGA</span>
        <span class="tb-sep">|</span>
        <span>柔性作业车间数字孪生中控平台</span>
      </div>
      <div class="tb-group mono">
        <span>车间节点集群：在线</span>
        <span class="tb-sep">|</span>
        <span class="tb-clock">{{ clockText }}</span>
      </div>
    </header>

    <div class="terminal-container">
      <!-- Top Full-Width Mission Control Banner -->
      <section class="mission-brief">
        <div class="brief-code mono">
          <span class="code-accent">工业互联网智能制造</span>
          <span>// 柔性车间排产指挥系统</span>
        </div>

        <div class="title-banner">
          <span class="banner-wing banner-wing-left"></span>
          <h1 class="brief-title">
            <span>离散制造车间</span>
            <span class="title-highlight">数字孪生排产指挥舱</span>
          </h1>
          <span class="banner-wing banner-wing-right"></span>
        </div>

        <p class="brief-desc">
          面向柔性作业车间（FJSP）的工业级智能调度中控平台 · 集成双层 OS+MS 改进遗传算法（IGA）、事件驱动低扰动滚动重调度与人机协同甘特图校验内核
        </p>

        <div class="spec-grid">
          <div class="spec-item">
            <div class="spec-head mono">
              <svg class="spec-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8">
                <rect x="3" y="3" width="7" height="7" /><rect x="14" y="3" width="7" height="7" />
                <rect x="14" y="14" width="7" height="7" /><rect x="3" y="14" width="7" height="7" />
                <path d="M10 6.5h4M10 17.5h4M6.5 10v4M17.5 10v4" />
              </svg>
              <span>01 · 双层编码混合初始化</span>
            </div>
            <p>60% 启发式负载分配 + 40% 全局随机探索，平衡初始收敛与种群多样性。</p>
          </div>

          <div class="spec-item">
            <div class="spec-head mono">
              <svg class="spec-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8">
                <path d="M3 17l5-5 4 4 8-9" /><path d="M16 7h4v4" />
              </svg>
              <span>02 · 自适应 IGA 寻优内核</span>
            </div>
            <p>动态交叉/变异算子协同精英保留与关键路径瓶颈邻域局部搜索。</p>
          </div>

          <div class="spec-item">
            <div class="spec-head mono">
              <svg class="spec-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8">
                <path d="M12 3l9 16H3L12 3z" /><path d="M12 10v4M12 17h.01" />
              </svg>
              <span>03 · 低扰动滚动重调度</span>
            </div>
            <p>支持设备故障、急单插单、工序超时三类扰动注入，严格锁定在制工序。</p>
          </div>

          <div class="spec-item">
            <div class="spec-head mono">
              <svg class="spec-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8">
                <path d="M4 19h16M7 16V9M12 16V5M17 16v-4" />
              </svg>
              <span>04 · MK01-MK10 基准实验库</span>
            </div>
            <p>内置 Brandimarte 国际标准柔性算例库与四算法横向对比实验台。</p>
          </div>
        </div>
      </section>

      <!-- Bottom Centered Holographic Access Console -->
      <section class="access-console panel-card">
        <div class="console-status-bar mono">
          <div class="status-left">
            <span class="hud-pulse-dot is-online"></span>
            <span>IGA 排产引擎 · 运行就绪</span>
          </div>
          <span class="status-id">终端-01</span>
        </div>

        <div class="console-header">
          <div class="console-kicker mono">身份权限核验</div>
          <h2>调度指挥终端登录</h2>
          <p class="console-sub">加密凭证校验 · 多角色权限隔离</p>
        </div>

        <el-form :model="form" @submit.prevent="handleLogin" label-position="top" class="console-form">
          <el-form-item label="操作员账号">
            <el-input
              v-model="form.username"
              placeholder="输入登录账号"
              size="large"
              prefix-icon="User"
              autocomplete="username"
            />
          </el-form-item>
          <el-form-item label="登录密码">
            <el-input
              v-model="form.password"
              type="password"
              show-password
              placeholder="输入访问密码"
              size="large"
              prefix-icon="Lock"
              autocomplete="current-password"
              @keyup.enter="handleLogin"
            />
          </el-form-item>

          <el-button
            type="primary"
            size="large"
            :loading="loading"
            class="access-submit-btn"
            @click="handleLogin"
          >
            <span>接入排产指挥舱</span>
          </el-button>
        </el-form>

        <!-- Sci-Fi Permission Keycards -->
        <div class="keycard-section">
          <div class="keycard-header mono">
            <span>演示角色快捷登录</span>
            <span class="keycard-hint">点击自动填充</span>
          </div>
          <div class="keycard-grid">
            <button
              v-for="card in keycards"
              :key="card.role"
              type="button"
              class="keycard"
              :class="[card.accent, { 'is-active': form.username === card.username }]"
              @click="fill(card.username, card.password)"
            >
              <div class="kc-top mono">
                <span class="kc-role">{{ card.role }}</span>
                <span class="kc-lvl">{{ card.level }}</span>
              </div>
              <div class="kc-name">{{ card.title }}</div>
              <div class="kc-cred mono">{{ card.username }} / {{ card.password }}</div>
            </button>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import api from '../api/client'

const router = useRouter()
const loading = ref(false)
const canvasRef = ref(null)
const clockText = ref('')

const form = reactive({
  username: 'scheduler',
  password: 'sched123',
})

const keycards = [
  { role: '管理权限', level: '三级', title: '系统管理员', username: 'admin', password: 'admin123', accent: 'kc-crimson' },
  { role: '调度权限', level: '二级', title: '车间排产员', username: 'scheduler', password: 'sched123', accent: 'kc-cyan' },
  { role: '监控权限', level: '一级', title: '生产主管', username: 'supervisor', password: 'super123', accent: 'kc-emerald' },
]

function fill(u, p) {
  form.username = u
  form.password = p
}

async function handleLogin() {
  if (!form.username || !form.password) {
    ElMessage.warning('请输入操作员账号与访问密钥')
    return
  }
  loading.value = true
  try {
    const res = await api.post('/auth/login', form)
    localStorage.setItem('fjsp_token', res.token)
    localStorage.setItem('fjsp_user', JSON.stringify(res.user))
    ElMessage.success(`身份核验通过，欢迎接入指挥舱：${res.user.realName}`)
    router.push('/dashboard')
  } finally {
    loading.value = false
  }
}

// Live digital clock
let clockTimer = null
function updateClock() {
  const now = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  clockText.value = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())} ${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}`
}

// Lightweight Industrial Digital Twin Radar & Topology Canvas
let rafId = null
let resizeHandler = null

function initTwinCanvas() {
  const canvas = canvasRef.value
  if (!canvas) return
  const ctx = canvas.getContext('2d')
  if (!ctx) return

  let w = 0
  let h = 0
  let dpr = 1

  const nodeDefs = [
    { id: 'M01', rx: 0.14, ry: 0.24 },
    { id: 'M02', rx: 0.27, ry: 0.17 },
    { id: 'M03', rx: 0.42, ry: 0.29 },
    { id: 'M04', rx: 0.18, ry: 0.56 },
    { id: 'M05', rx: 0.34, ry: 0.72 },
    { id: 'M06', rx: 0.52, ry: 0.64 },
    { id: 'M07', rx: 0.74, ry: 0.22 },
    { id: 'M08', rx: 0.87, ry: 0.38 },
    { id: 'M09', rx: 0.79, ry: 0.76 },
    { id: 'M10', rx: 0.62, ry: 0.84 },
  ]
  const edges = [
    [0, 1], [1, 2], [0, 3], [2, 3], [3, 4], [4, 5], [2, 5],
    [2, 6], [6, 7], [5, 8], [7, 8], [5, 9], [8, 9],
  ]

  function resize() {
    dpr = Math.min(window.devicePixelRatio || 1, 2)
    w = window.innerWidth
    h = window.innerHeight
    canvas.width = Math.floor(w * dpr)
    canvas.height = Math.floor(h * dpr)
    canvas.style.width = `${w}px`
    canvas.style.height = `${h}px`
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  }

  resize()
  resizeHandler = resize
  window.addEventListener('resize', resize)

  let angle = 0

  function draw() {
    ctx.clearRect(0, 0, w, h)
    angle += 0.0045

    // 1. Subtle Radar Reticle centered on canvas
    const cx = w * 0.5
    const cy = h * 0.52
    const maxR = Math.min(w, h) * 0.46

    ctx.save()
    ctx.translate(cx, cy)

    // Concentric rings
    ;[0.34, 0.62, 0.88, 1.0].forEach((ratio, idx) => {
      ctx.beginPath()
      ctx.arc(0, 0, maxR * ratio, 0, Math.PI * 2)
      ctx.strokeStyle = idx === 3 ? 'rgba(0, 229, 255, 0.14)' : 'rgba(0, 229, 255, 0.08)'
      ctx.lineWidth = 1
      ctx.setLineDash(idx === 1 ? [5, 7] : [])
      ctx.stroke()
    })
    ctx.setLineDash([])

    // Rotating outer degree ticks
    ctx.save()
    ctx.rotate(angle * 0.4)
    for (let i = 0; i < 72; i++) {
      const a = (i / 72) * Math.PI * 2
      const isMajor = i % 6 === 0
      const r1 = maxR * (isMajor ? 0.94 : 0.97)
      const r2 = maxR * 1.0
      ctx.beginPath()
      ctx.moveTo(Math.cos(a) * r1, Math.sin(a) * r1)
      ctx.lineTo(Math.cos(a) * r2, Math.sin(a) * r2)
      ctx.strokeStyle = isMajor ? 'rgba(0, 229, 255, 0.28)' : 'rgba(0, 229, 255, 0.12)'
      ctx.lineWidth = isMajor ? 1.4 : 0.8
      ctx.stroke()
    }
    ctx.restore()

    // Sweeping radar wedge beam
    ctx.save()
    ctx.rotate(angle * 1.15)
    const sweepGrad = ctx.createRadialGradient(0, 0, 8, 0, 0, maxR)
    sweepGrad.addColorStop(0, 'rgba(0, 229, 255, 0.01)')
    sweepGrad.addColorStop(1, 'rgba(0, 229, 255, 0.12)')
    ctx.beginPath()
    ctx.moveTo(0, 0)
    ctx.arc(0, 0, maxR, -0.32, 0)
    ctx.closePath()
    ctx.fillStyle = sweepGrad
    ctx.fill()

    ctx.beginPath()
    ctx.moveTo(0, 0)
    ctx.lineTo(maxR, 0)
    ctx.strokeStyle = 'rgba(0, 229, 255, 0.34)'
    ctx.lineWidth = 1.2
    ctx.stroke()
    ctx.restore()

    // Crosshairs
    ctx.strokeStyle = 'rgba(0, 229, 255, 0.06)'
    ctx.beginPath()
    ctx.moveTo(-maxR * 1.08, 0)
    ctx.lineTo(maxR * 1.08, 0)
    ctx.moveTo(0, -maxR * 1.08)
    ctx.lineTo(0, maxR * 1.08)
    ctx.stroke()
    ctx.restore()

    // 2. Workshop Equipment Topology Network + Data Pulses
    const pts = nodeDefs.map((n, i) => ({
      id: n.id,
      x: n.rx * w + Math.sin(angle * 1.2 + i) * 5,
      y: n.ry * h + Math.cos(angle * 1.0 + i * 1.3) * 5,
    }))

    edges.forEach(([aIdx, bIdx], eIdx) => {
      const a = pts[aIdx]
      const b = pts[bIdx]
      ctx.beginPath()
      ctx.moveTo(a.x, a.y)
      ctx.lineTo(b.x, b.y)
      ctx.strokeStyle = 'rgba(0, 229, 255, 0.10)'
      ctx.lineWidth = 1
      ctx.stroke()

      // Traveling telemetry packet
      const t = (angle * 0.9 + eIdx * 0.27) % 1
      const px = a.x + (b.x - a.x) * t
      const py = a.y + (b.y - a.y) * t
      ctx.beginPath()
      ctx.arc(px, py, 1.8, 0, Math.PI * 2)
      ctx.fillStyle = eIdx % 4 === 0 ? 'rgba(255, 176, 32, 0.72)' : 'rgba(0, 229, 255, 0.72)'
      ctx.fill()
    })

    pts.forEach((p, idx) => {
      ctx.beginPath()
      ctx.arc(p.x, p.y, 3.2, 0, Math.PI * 2)
      ctx.fillStyle = idx % 3 === 0 ? 'rgba(0, 230, 118, 0.65)' : 'rgba(0, 229, 255, 0.65)'
      ctx.fill()

      ctx.beginPath()
      ctx.arc(p.x, p.y, 7.5, 0, Math.PI * 2)
      ctx.strokeStyle = 'rgba(0, 229, 255, 0.20)'
      ctx.lineWidth = 1
      ctx.stroke()

      ctx.font = '10px Consolas, monospace'
      ctx.fillStyle = 'rgba(130, 180, 220, 0.42)'
      ctx.fillText(p.id, p.x + 10, p.y + 3)
    })

    rafId = window.requestAnimationFrame(draw)
  }

  draw()
}

onMounted(() => {
  updateClock()
  clockTimer = window.setInterval(updateClock, 1000)
  initTwinCanvas()
})

onBeforeUnmount(() => {
  if (clockTimer) window.clearInterval(clockTimer)
  if (rafId) window.cancelAnimationFrame(rafId)
  if (resizeHandler) window.removeEventListener('resize', resizeHandler)
})
</script>

<style scoped>
.terminal-page {
  min-height: 100vh;
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 66px 36px 28px;
  overflow-x: hidden;
  background: radial-gradient(ellipse 85% 65% at 50% 35%, rgba(8, 30, 62, 0.74) 0%, #040914 72%);
}

.twin-canvas {
  position: fixed;
  inset: 0;
  pointer-events: none;
  z-index: 0;
}

.scanline-overlay {
  position: fixed;
  inset: 0;
  pointer-events: none;
  z-index: 1;
  background: repeating-linear-gradient(
    0deg,
    rgba(0, 229, 255, 0.015) 0px,
    rgba(0, 229, 255, 0.015) 1px,
    transparent 1px,
    transparent 4px
  );
}

.terminal-topbar {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  height: 46px;
  padding: 0 28px;
  background: rgba(5, 13, 27, 0.84);
  backdrop-filter: blur(10px);
  border-bottom: 1px solid rgba(0, 229, 255, 0.22);
  display: flex;
  align-items: center;
  justify-content: space-between;
  z-index: 10;
  font-size: 11.5px;
  color: #7FA4C8;
}

.tb-group {
  display: flex;
  align-items: center;
  gap: 10px;
}

.tb-strong {
  color: #00E5FF;
  font-weight: 700;
  letter-spacing: 0.08em;
}

.tb-sep {
  color: rgba(0, 229, 255, 0.3);
}

.tb-clock {
  color: #CFE9FF;
  letter-spacing: 0.06em;
}

.terminal-container {
  position: relative;
  z-index: 2;
  width: 100%;
  max-width: 1440px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 24px;
}

.mission-brief {
  width: 100%;
  text-align: center;
  padding: 4px 0 0;
}

.brief-code {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 11.5px;
  letter-spacing: 0.12em;
  color: #7EA2C4;
  padding: 4px 14px;
  background: rgba(7, 20, 42, 0.78);
  border: 1px solid rgba(0, 229, 255, 0.3);
  border-left: 3px solid #00E5FF;
  border-right: 3px solid #00E5FF;
  border-radius: 2px;
  margin-bottom: 14px;
}

.code-accent {
  color: #00E5FF;
  font-weight: 700;
}

.title-banner {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 24px;
  margin-bottom: 10px;
}

.banner-wing {
  flex: 1;
  height: 2px;
  position: relative;
}

.banner-wing-left {
  background: linear-gradient(90deg, transparent 0%, rgba(0, 229, 255, 0.22) 55%, #00E5FF 100%);
}

.banner-wing-right {
  background: linear-gradient(270deg, transparent 0%, rgba(0, 229, 255, 0.22) 55%, #00E5FF 100%);
}

.banner-wing-left::after,
.banner-wing-right::after {
  content: '';
  position: absolute;
  top: -3px;
  width: 8px;
  height: 8px;
  background: #00E5FF;
  transform: rotate(45deg);
  box-shadow: 0 0 10px rgba(0, 229, 255, 0.85);
}

.banner-wing-left::after {
  right: -2px;
}

.banner-wing-right::after {
  left: -2px;
}

.brief-title {
  margin: 0;
  font-size: clamp(28px, 3.1vw, 44px);
  line-height: 1.18;
  font-weight: 800;
  color: #EFF8FF;
  letter-spacing: 0.1em;
  display: inline-flex;
  align-items: baseline;
  justify-content: center;
  flex-wrap: wrap;
  gap: 0.18em;
  white-space: nowrap;
}

.title-highlight {
  display: inline;
  color: #00E5FF;
  text-shadow: 0 0 28px rgba(0, 229, 255, 0.42);
}

.brief-desc {
  margin: 0 auto 20px;
  font-size: 13.5px;
  line-height: 1.65;
  color: #9BB8D6;
  max-width: 960px;
}

.spec-grid {
  width: 100%;
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  text-align: left;
}

.spec-item {
  background: rgba(7, 18, 36, 0.76);
  border: 1px solid rgba(0, 229, 255, 0.18);
  border-left: 2px solid rgba(0, 229, 255, 0.65);
  border-radius: 3px;
  padding: 12px 14px;
  backdrop-filter: blur(8px);
}

.spec-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  font-weight: 700;
  color: #D9F2FF;
  margin-bottom: 6px;
}

.spec-svg {
  width: 15px;
  height: 15px;
  color: #00E5FF;
  flex-shrink: 0;
}

.spec-item p {
  margin: 0;
  font-size: 12px;
  line-height: 1.55;
  color: #7FA0C2;
}

/* Holographic Login Console */
.access-console {
  width: 100%;
  max-width: 560px;
  padding: 24px 28px 22px;
  margin-bottom: 0;
  background: rgba(7, 17, 35, 0.88);
  box-shadow:
    inset 0 1px 0 rgba(0, 229, 255, 0.16),
    0 24px 60px rgba(0, 0, 0, 0.62),
    0 0 36px rgba(0, 229, 255, 0.08);
}

.console-status-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 7px 11px;
  margin-bottom: 20px;
  background: rgba(0, 230, 118, 0.08);
  border: 1px solid rgba(0, 230, 118, 0.30);
  border-radius: 2px;
  font-size: 11px;
  letter-spacing: 0.08em;
  color: #5BFFAC;
}

.status-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.status-id {
  color: rgba(154, 182, 211, 0.75);
}

.console-header {
  margin-bottom: 20px;
}

.console-kicker {
  font-size: 10.5px;
  color: #00E5FF;
  letter-spacing: 0.14em;
  margin-bottom: 4px;
}

.console-header h2 {
  margin: 0 0 4px;
  font-size: 21px;
  color: #EFF8FF;
  font-weight: 700;
}

.console-sub {
  margin: 0;
  font-size: 12px;
  color: #6C8CAE;
}

.access-submit-btn {
  width: 100%;
  height: 44px;
  margin-top: 6px;
  font-size: 13.5px;
  letter-spacing: 0.08em;
}

/* Permission Keycards */
.keycard-section {
  margin-top: 22px;
  padding-top: 16px;
  border-top: 1px dashed rgba(0, 229, 255, 0.22);
}

.keycard-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 10.5px;
  letter-spacing: 0.09em;
  color: #7FA0C2;
  margin-bottom: 10px;
}

.keycard-hint {
  color: rgba(0, 229, 255, 0.72);
}

.keycard-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 9px;
}

.keycard {
  text-align: left;
  padding: 10px 10px 9px;
  background: rgba(5, 13, 27, 0.86);
  border: 1px solid rgba(0, 229, 255, 0.22);
  border-top: 2px solid rgba(0, 229, 255, 0.55);
  border-radius: 3px;
  cursor: pointer;
  color: #D6EBFF;
  transition: all 0.18s ease;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.keycard.kc-crimson { border-top-color: #FF3B5C; }
.keycard.kc-cyan { border-top-color: #00E5FF; }
.keycard.kc-emerald { border-top-color: #00E676; }

.keycard:hover {
  background: rgba(12, 29, 56, 0.94);
  border-color: rgba(0, 229, 255, 0.52);
  transform: translateY(-1px);
}

.keycard.is-active {
  background: rgba(0, 229, 255, 0.14);
  border-color: #00E5FF;
  box-shadow: 0 0 14px rgba(0, 229, 255, 0.20);
}

.keycard.kc-crimson.is-active {
  background: rgba(255, 59, 92, 0.14);
  border-color: #FF3B5C;
  box-shadow: 0 0 14px rgba(255, 59, 92, 0.22);
}

.keycard.kc-emerald.is-active {
  background: rgba(0, 230, 118, 0.13);
  border-color: #00E676;
  box-shadow: 0 0 14px rgba(0, 230, 118, 0.20);
}

.kc-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 10px;
  letter-spacing: 0.06em;
}

.kc-role {
  color: #00E5FF;
  font-weight: 700;
}

.kc-crimson .kc-role { color: #FF6B85; }
.kc-emerald .kc-role { color: #4FFFA3; }

.kc-lvl {
  font-size: 9.5px;
  color: #6C8CAE;
  padding: 1px 4px;
  border: 1px solid rgba(126, 162, 198, 0.28);
  border-radius: 2px;
}

.kc-name {
  font-size: 12.5px;
  font-weight: 700;
  color: #EBF6FF;
}

.kc-cred {
  font-size: 10.5px;
  color: #7FA4C8;
  white-space: nowrap;
}

@media (max-width: 1080px) {
  .spec-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .brief-title {
    white-space: normal;
  }
  .banner-wing {
    display: none;
  }
}

@media (max-width: 600px) {
  .spec-grid,
  .keycard-grid {
    grid-template-columns: 1fr;
  }
  .terminal-page {
    padding: 64px 16px 24px;
  }
  .terminal-topbar {
    padding: 0 14px;
    font-size: 10px;
  }
}
</style>
