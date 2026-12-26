<template>
  <div class="gantt-wrapper" ref="wrapperRef">
    <div class="gantt-toolbar" v-if="showLegend">
      <div class="legend-items mono">
        <span class="legend-badge"><i class="dot dot-cyan"></i> 正常工序</span>
        <span class="legend-badge">
          <svg class="lock-svg legend-lock" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5">
            <rect x="3" y="7" width="10" height="7" rx="1" />
            <path d="M5.5 7V5a2.5 2.5 0 0 1 5 0v2" />
          </svg>
          已锁定(在制/完工)
        </span>
        <span class="legend-badge"><i class="dot dot-amber"></i> 变动/重排工序</span>
        <span class="legend-badge"><i class="dot dot-red"></i> 约束冲突告警</span>
        <span class="legend-badge"><i class="hatch-box"></i> 维护/故障窗</span>
        <span v-if="triggerTime !== null && triggerTime !== undefined" class="legend-badge">
          <i class="line-box"></i> 扰动时刻 td={{ triggerTime }}
        </span>
      </div>

      <div class="legend-right mono">
        <span v-if="draggingTask" class="drag-snap-pill">
          目标位置：{{ dragHoverMachine || draggingTask.machineCode }} · 时刻 {{ dragPreviewStart }}
        </span>
        <span v-else-if="editable" class="legend-tip">
          拖拽提示：左右调时 · 上下换机(高亮候选轨道)
        </span>
      </div>
    </div>

    <div class="gantt-scroll" ref="scrollRef">
      <div class="gantt-canvas" :style="{ width: totalWidth + 'px' }">
        <!-- Time Axis Header -->
        <div class="gantt-header-row">
          <div class="machine-col header-cell mono">机台 \ 时刻</div>
          <div class="timeline-area header-timeline" :style="{ width: timelineWidth + 'px' }">
            <div
              v-for="tick in ticks"
              :key="'tick-' + tick"
              class="tick-mark mono"
              :style="{ left: tick * pxPerUnit + 'px' }"
            >
              <span>{{ tick }}</span>
            </div>
            <div
              v-if="triggerTime !== null && triggerTime !== undefined"
              class="trigger-head-tag mono"
              :style="{ left: triggerTime * pxPerUnit + 'px' }"
            >
              td={{ triggerTime }}
            </div>
          </div>
        </div>

        <!-- Machine Swimlanes -->
        <div
          v-for="mCode in machineList"
          :key="mCode"
          class="gantt-row"
          :class="{
            'lane-candidate': draggingTask && isCandidateMachine(draggingTask, mCode),
            'lane-hover': dragHoverMachine === mCode && draggingTask && isCandidateMachine(draggingTask, mCode),
            'lane-blocked': draggingTask && !isCandidateMachine(draggingTask, mCode),
          }"
          :data-machine="mCode"
        >
          <div class="machine-col">
            <div class="machine-code mono">{{ mCode }}</div>
            <div class="machine-util-wrap" v-if="machineUtilizations && machineUtilizations[mCode] !== undefined">
              <span class="machine-util mono">{{ machineUtilizations[mCode] }}%</span>
              <div class="machine-mini-bar">
                <i :style="{ width: Math.min(100, Number(machineUtilizations[mCode] || 0)) + '%' }"></i>
              </div>
            </div>
          </div>

          <div class="timeline-area lane-body" :style="{ width: timelineWidth + 'px' }">
            <!-- Vertical Grid Lines -->
            <div
              v-for="tick in ticks"
              :key="'grid-' + mCode + '-' + tick"
              class="grid-line"
              :style="{ left: tick * pxPerUnit + 'px' }"
            />

            <!-- Unavailable Windows (Maintenance / Fault) -->
            <div
              v-for="(w, wIdx) in windowsForMachine(mCode)"
              :key="'win-' + mCode + '-' + wIdx"
              class="unavail-block"
              :class="w.windowType === 'FAULT' || w.window_type === 'FAULT' ? 'win-fault' : 'win-maint'"
              :style="{
                left: (w.startTime ?? w.start_time) * pxPerUnit + 'px',
                width: Math.max(4, ((w.endTime ?? w.end_time) - (w.startTime ?? w.start_time)) * pxPerUnit) + 'px',
              }"
              :title="`${(w.windowType || w.window_type) === 'FAULT' ? '故障停机' : '维护保养'} [${w.startTime ?? w.start_time}, ${w.endTime ?? w.end_time}] ${w.reason || ''}`"
            >
              <span class="win-label">{{ (w.windowType || w.window_type) === 'FAULT' ? '故障' : '维护' }}</span>
            </div>

            <!-- Trigger Time Laser Line -->
            <div
              v-if="triggerTime !== null && triggerTime !== undefined"
              class="trigger-line"
              :style="{ left: triggerTime * pxPerUnit + 'px' }"
            />

            <!-- Operation Energy Task Bars -->
            <div
              v-for="task in tasksForMachine(mCode)"
              :key="taskKey(task)"
              class="task-bar"
              :class="{
                'is-locked': task.locked,
                'is-changed': highlightChanged && task.changedFlag && !task.locked,
                'is-conflict': conflictKeys.has(taskKey(task)),
                'is-selected': selectedKey === taskKey(task),
                'is-editable': editable && !task.locked,
                'is-dragging': draggingTask && taskKey(draggingTask) === taskKey(task),
              }"
              :style="taskStyle(task)"
              @mousedown="onMouseDown($event, task)"
              @click.stop="onSelectTask(task)"
              :title="taskTooltip(task)"
            >
              <span class="task-text mono">
                <svg
                  v-if="task.locked"
                  class="lock-svg"
                  viewBox="0 0 16 16"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.6"
                >
                  <rect x="3" y="7" width="10" height="7" rx="1" />
                  <path d="M5.5 7V5a2.5 2.5 0 0 1 5 0v2" />
                </svg>
                {{ shortOrder(task.orderNo) }}-O{{ task.opIndex }}
              </span>
              <span class="task-dur mono" v-if="task.procTime * pxPerUnit >= 56">
                {{ task.startTime }}-{{ task.endTime }}
              </span>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, onBeforeUnmount } from 'vue'

const props = defineProps({
  machines: { type: Array, default: () => [] },
  tasks: { type: Array, default: () => [] },
  unavailableWindows: { type: Array, default: () => [] },
  machineUtilizations: { type: Object, default: () => ({}) },
  conflicts: { type: Array, default: () => [] },
  editable: { type: Boolean, default: false },
  highlightChanged: { type: Boolean, default: false },
  triggerTime: { type: Number, default: null },
  selectedKey: { type: String, default: '' },
  showLegend: { type: Boolean, default: true },
  minHorizon: { type: Number, default: 0 },
})

const emit = defineEmits(['select', 'task-moved'])

// High-contrast industrial sci-fi telemetry palette (zero cheap purple/pink)
const PALETTE = [
  '#00E5FF', '#0EA5E9', '#00E676', '#FFB020', '#14B8A6',
  '#38BDF8', '#FF7A1A', '#22C55E', '#3B82F6', '#F59E0B',
  '#06B6D4', '#84CC16', '#0284C7', '#10B981', '#F97316',
  '#67E8F9', '#34D399', '#FBBF24', '#60A5FA', '#2DD4BF',
]

const wrapperRef = ref(null)
const scrollRef = ref(null)

const machineList = computed(() => {
  if (props.machines && props.machines.length > 0) return props.machines
  return [...new Set(props.tasks.map((t) => t.machineCode))].sort()
})

const orderColorMap = computed(() => {
  const map = {}
  const orders = [...new Set(props.tasks.map((t) => t.orderNo))].sort()
  orders.forEach((o, idx) => {
    map[o] = PALETTE[idx % PALETTE.length]
  })
  return map
})

const conflictKeys = computed(() => {
  const s = new Set()
  for (const c of props.conflicts || []) {
    const oNo = c.order_no || c.orderNo
    const opIdx = c.op_index ?? c.opIndex
    if (oNo && opIdx !== undefined) s.add(`${oNo}#${opIdx}`)
    const rNo = c.related_order_no || c.relatedOrderNo
    const rOp = c.related_op_index ?? c.relatedOpIndex
    if (rNo && rOp !== undefined) s.add(`${rNo}#${rOp}`)
  }
  return s
})

const maxTime = computed(() => {
  let mx = Math.max(props.minHorizon || 0, 20)
  for (const t of props.tasks) {
    if (t.endTime > mx) mx = t.endTime
  }
  for (const w of props.unavailableWindows || []) {
    const e = w.endTime ?? w.end_time ?? 0
    if (e > mx) mx = e
  }
  return Math.ceil(mx * 1.12)
})

const pxPerUnit = computed(() => {
  if (maxTime.value <= 60) return 15
  if (maxTime.value <= 120) return 9
  if (maxTime.value <= 250) return 5
  return 2.6
})

const timelineWidth = computed(() => Math.max(760, Math.ceil(maxTime.value * pxPerUnit.value) + 44))
const totalWidth = computed(() => timelineWidth.value + 104)

const ticks = computed(() => {
  const mx = maxTime.value
  let step = 5
  if (mx > 400) step = 50
  else if (mx > 200) step = 25
  else if (mx > 100) step = 10
  const arr = []
  for (let t = 0; t <= mx; t += step) arr.push(t)
  return arr
})

function taskKey(t) {
  return `${t.orderNo}#${t.opIndex}`
}

function shortOrder(oNo) {
  if (!oNo) return ''
  return oNo.replace(/^ORD-\d+-/, 'O').replace(/^MK\d+-ORD-/, 'J').replace(/^SIM-DEFAULT-/, 'S')
}

function tasksForMachine(mCode) {
  return props.tasks.filter((t) => t.machineCode === mCode)
}

function windowsForMachine(mCode) {
  return (props.unavailableWindows || []).filter((w) => (w.machineCode || w.machine_code) === mCode)
}

function isCandidateMachine(task, mCode) {
  if (!task || !task.candidates || task.candidates.length === 0) return true
  return task.candidates.some((c) => (c.machineCode || c.machine_code) === mCode)
}

function taskStyle(task) {
  const left = (draggingTask.value && taskKey(draggingTask.value) === taskKey(task))
    ? dragPreviewStart.value * pxPerUnit.value
    : task.startTime * pxPerUnit.value
  const width = Math.max(20, task.procTime * pxPerUnit.value - 1)
  if (task.locked) {
    return {
      left: `${left}px`,
      width: `${width}px`,
    }
  }
  const color = orderColorMap.value[task.orderNo] || '#00E5FF'
  return {
    left: `${left}px`,
    width: `${width}px`,
    borderColor: `${color}CC`,
    borderLeftColor: color,
    background: `linear-gradient(180deg, ${color}3B 0%, ${color}1F 100%)`,
    boxShadow: `inset 0 1px 0 ${color}55, 0 0 8px ${color}24`,
  }
}

function taskTooltip(t) {
  const cands = (t.candidates || [])
    .map((c) => `${c.machineCode || c.machine_code}(${c.procTime ?? c.proc_time})`)
    .join(', ')
  return [
    `订单: ${t.orderNo} (${t.jobCode})`,
    `工序: O${t.opIndex} ${t.opName || ''}`,
    `机台: ${t.machineCode} | 时段: [${t.startTime}, ${t.endTime}] (耗时 ${t.procTime})`,
    t.locked ? '状态: 已锁定(在制/完工不可修改)' : (t.changedFlag ? `状态: 已变动 (原 ${t.prevMachineCode || '-'} · 时刻 ${t.prevStartTime ?? '-'})` : '状态: 正常计划'),
    cands ? `可选机台: ${cands}` : '',
  ].filter(Boolean).join('\n')
}

function onSelectTask(task) {
  emit('select', task)
}

// --- Drag & Drop Logic (100% preserved) ---
const draggingTask = ref(null)
const dragStartX = ref(0)
const dragOrigStart = ref(0)
const dragPreviewStart = ref(0)
const dragHoverMachine = ref(null)
let hasMoved = false

function onMouseDown(e, task) {
  if (!props.editable || task.locked || e.button !== 0) return
  e.preventDefault()
  draggingTask.value = task
  dragStartX.value = e.clientX
  dragOrigStart.value = task.startTime
  dragPreviewStart.value = task.startTime
  dragHoverMachine.value = task.machineCode
  hasMoved = false
  window.addEventListener('mousemove', onMouseMove)
  window.addEventListener('mouseup', onMouseUp)
}

function onMouseMove(e) {
  if (!draggingTask.value) return
  const dx = e.clientX - dragStartX.value
  if (Math.abs(dx) > 3) hasMoved = true
  const deltaUnits = dx / pxPerUnit.value
  const snapped = Math.max(0, Math.round((dragOrigStart.value + deltaUnits) * 2) / 2)
  dragPreviewStart.value = snapped

  // Detect hovered machine lane
  const els = document.elementsFromPoint(e.clientX, e.clientY)
  const rowEl = els.find((el) => el.classList && el.classList.contains('gantt-row'))
  if (rowEl) {
    const mCode = rowEl.getAttribute('data-machine')
    if (mCode) dragHoverMachine.value = mCode
  }
}

function onMouseUp() {
  window.removeEventListener('mousemove', onMouseMove)
  window.removeEventListener('mouseup', onMouseUp)
  if (!draggingTask.value) return
  const task = draggingTask.value
  const targetMachine = dragHoverMachine.value || task.machineCode
  const newStart = dragPreviewStart.value
  const changed = hasMoved && (targetMachine !== task.machineCode || Math.abs(newStart - task.startTime) > 1e-4)

  draggingTask.value = null
  dragHoverMachine.value = null

  if (changed) {
    if (!isCandidateMachine(task, targetMachine)) {
      emit('task-moved', { task, targetMachine: task.machineCode, newStart, rejectedMachine: targetMachine })
    } else {
      emit('task-moved', { task, targetMachine, newStart })
    }
  } else {
    emit('select', task)
  }
}

onBeforeUnmount(() => {
  window.removeEventListener('mousemove', onMouseMove)
  window.removeEventListener('mouseup', onMouseUp)
})
</script>

<style scoped>
.gantt-wrapper {
  border: 1px solid rgba(0, 229, 255, 0.28);
  border-radius: 3px;
  background: #050C1B;
  overflow: hidden;
  box-shadow: inset 0 0 24px rgba(0, 0, 0, 0.55);
}

.gantt-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding: 9px 14px;
  background: rgba(8, 20, 40, 0.94);
  border-bottom: 1px solid rgba(0, 229, 255, 0.20);
  font-size: 11.5px;
  color: #9BB8D6;
}

.legend-items {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  align-items: center;
}

.legend-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.dot {
  width: 10px;
  height: 10px;
  border-radius: 2px;
  display: inline-block;
}

.dot-cyan { background: #00E5FF; box-shadow: 0 0 6px rgba(0, 229, 255, 0.7); }
.dot-amber { background: #FFB020; box-shadow: 0 0 6px rgba(255, 176, 32, 0.7); }
.dot-red { background: #FF3B5C; box-shadow: 0 0 6px rgba(255, 59, 92, 0.8); }

.lock-svg {
  width: 11px;
  height: 11px;
  display: inline-block;
  vertical-align: -1.5px;
  margin-right: 2px;
  flex-shrink: 0;
}

.legend-lock {
  color: #8BA6C4;
  width: 13px;
  height: 13px;
  margin-right: 0;
}

.hatch-box {
  width: 14px;
  height: 10px;
  display: inline-block;
  border: 1px solid #FF3B5C;
  background: repeating-linear-gradient(
    45deg,
    rgba(255, 59, 92, 0.42),
    rgba(255, 59, 92, 0.42) 3px,
    rgba(10, 18, 34, 0.9) 3px,
    rgba(10, 18, 34, 0.9) 6px
  );
}

.line-box {
  width: 2px;
  height: 12px;
  border-left: 2px dashed #FF3B5C;
  display: inline-block;
}

.legend-tip {
  color: #00E5FF;
  font-size: 11px;
  letter-spacing: 0.04em;
}

.drag-snap-pill {
  color: #04101F;
  background: #00E5FF;
  padding: 2px 8px;
  border-radius: 2px;
  font-size: 11px;
  font-weight: 700;
  box-shadow: 0 0 12px rgba(0, 229, 255, 0.65);
}

.gantt-scroll {
  overflow-x: auto;
  user-select: none;
}

.gantt-header-row,
.gantt-row {
  display: flex;
  border-bottom: 1px solid rgba(0, 229, 255, 0.12);
}

.gantt-row:last-child {
  border-bottom: none;
}

.gantt-row {
  height: 50px;
  background: rgba(5, 12, 26, 0.85);
  transition: background-color 0.15s ease, outline-color 0.15s ease;
}

.gantt-row:nth-child(even) {
  background: rgba(8, 19, 38, 0.72);
}

.gantt-row.lane-candidate {
  background: rgba(0, 229, 255, 0.08);
}

.gantt-row.lane-blocked {
  opacity: 0.56;
}

.gantt-row.lane-hover {
  background: rgba(0, 229, 255, 0.18);
  outline: 1.5px dashed #00E5FF;
  outline-offset: -1.5px;
  box-shadow: inset 0 0 18px rgba(0, 229, 255, 0.18);
}

.machine-col {
  width: 104px;
  flex-shrink: 0;
  border-right: 1px solid rgba(0, 229, 255, 0.24);
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  gap: 3px;
  background: #08152B;
  position: sticky;
  left: 0;
  z-index: 6;
  padding: 0 8px;
}

.header-cell {
  height: 34px;
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.08em;
  color: #6EC8FF;
  background: #0A1B36;
}

.machine-code {
  font-weight: 700;
  font-size: 13px;
  color: #EBF7FF;
  letter-spacing: 0.05em;
}

.machine-util-wrap {
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.machine-util {
  font-size: 10px;
  color: #7FA6CC;
}

.machine-mini-bar {
  width: 68%;
  height: 3px;
  background: rgba(0, 229, 255, 0.14);
  border-radius: 1px;
  overflow: hidden;
}

.machine-mini-bar i {
  display: block;
  height: 100%;
  background: #00E5FF;
}

.timeline-area {
  position: relative;
  flex-shrink: 0;
}

.header-timeline {
  height: 34px;
  background: #0A1B36;
}

.tick-mark {
  position: absolute;
  top: 0;
  bottom: 0;
  border-left: 1px solid rgba(0, 229, 255, 0.22);
  padding-left: 5px;
  font-size: 10.5px;
  color: #7AA1C7;
  display: flex;
  align-items: center;
}

.trigger-head-tag {
  position: absolute;
  top: 2px;
  transform: translateX(-50%);
  background: #FF3B5C;
  color: #FFFFFF;
  font-size: 9.5px;
  font-weight: 700;
  padding: 1px 5px;
  border-radius: 2px;
  z-index: 5;
  box-shadow: 0 0 10px rgba(255, 59, 92, 0.75);
  white-space: nowrap;
}

.lane-body {
  height: 50px;
}

.grid-line {
  position: absolute;
  top: 0;
  bottom: 0;
  border-left: 1px dashed rgba(0, 229, 255, 0.10);
  pointer-events: none;
}

.unavail-block {
  position: absolute;
  top: 4px;
  bottom: 4px;
  border-radius: 2px;
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 1;
  overflow: hidden;
}

.win-maint {
  border: 1px dashed #FFB020;
  background: repeating-linear-gradient(
    45deg,
    rgba(255, 176, 32, 0.22),
    rgba(255, 176, 32, 0.22) 5px,
    rgba(24, 18, 6, 0.75) 5px,
    rgba(24, 18, 6, 0.75) 10px
  );
  color: #FFD275;
}

.win-fault {
  border: 1px solid #FF3B5C;
  background: repeating-linear-gradient(
    45deg,
    rgba(255, 59, 92, 0.32),
    rgba(255, 59, 92, 0.32) 5px,
    rgba(32, 8, 16, 0.85) 5px,
    rgba(32, 8, 16, 0.85) 10px
  );
  color: #FF8AA0;
  box-shadow: inset 0 0 12px rgba(255, 59, 92, 0.28);
}

.win-label {
  font-size: 9.5px;
  font-weight: 700;
  letter-spacing: 0.06em;
  background: rgba(5, 11, 24, 0.88);
  padding: 1px 4px;
  border-radius: 2px;
}

.trigger-line {
  position: absolute;
  top: 0;
  bottom: 0;
  border-left: 2px dashed #FF3B5C;
  box-shadow: 0 0 10px rgba(255, 59, 92, 0.75);
  z-index: 3;
  pointer-events: none;
}

/* Neon-Outlined Energy Bar Task Blocks */
.task-bar {
  position: absolute;
  top: 7px;
  height: 36px;
  border-radius: 3px;
  border: 1px solid rgba(0, 229, 255, 0.8);
  border-left-width: 3px;
  color: #F2FAFF;
  font-size: 11px;
  font-weight: 700;
  padding: 0 6px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  z-index: 2;
  backdrop-filter: blur(4px);
  text-shadow: 0 1px 3px rgba(0, 0, 0, 0.85);
  transition: box-shadow 0.14s ease, filter 0.14s ease, border-color 0.14s ease;
}

.task-bar.is-editable {
  cursor: grab;
}

.task-bar.is-editable:hover {
  filter: brightness(1.22);
  z-index: 4;
}

.task-bar.is-dragging {
  cursor: grabbing;
  opacity: 0.92;
  z-index: 10;
  box-shadow: 0 0 0 1.5px #00E5FF, 0 0 22px rgba(0, 229, 255, 0.65) !important;
}

.task-bar.is-locked {
  background: repeating-linear-gradient(
    -45deg,
    rgba(64, 86, 112, 0.45),
    rgba(64, 86, 112, 0.45) 5px,
    rgba(36, 52, 72, 0.62) 5px,
    rgba(36, 52, 72, 0.62) 10px
  ) !important;
  border: 1px solid #607E9E !important;
  border-left: 3px solid #91AFCF !important;
  color: #C2D7EC;
  cursor: not-allowed;
}

.task-bar.is-changed {
  box-shadow: 0 0 0 2px #FFB020, 0 0 16px rgba(255, 176, 32, 0.58) !important;
  animation: hudChangedBreath 2s infinite ease-in-out;
  z-index: 4;
}

.task-bar.is-conflict {
  background-image: repeating-linear-gradient(
    -45deg,
    rgba(255, 59, 92, 0.46),
    rgba(255, 59, 92, 0.46) 6px,
    rgba(50, 8, 18, 0.72) 6px,
    rgba(50, 8, 18, 0.72) 12px
  ) !important;
  border-color: #FF3B5C !important;
  border-left-color: #FF3B5C !important;
  box-shadow: 0 0 0 2px #FF3B5C, 0 0 18px rgba(255, 59, 92, 0.82) !important;
  animation: hudConflictPulse 1s infinite ease-in-out;
  z-index: 5;
}

.task-bar.is-selected {
  outline: 2px solid #FFFFFF;
  outline-offset: 1px;
  z-index: 6;
}

.task-text {
  line-height: 1.2;
  overflow: hidden;
  text-overflow: ellipsis;
  display: inline-flex;
  align-items: center;
}

.task-dur {
  font-size: 9.5px;
  font-weight: 500;
  color: rgba(230, 244, 255, 0.85);
}

@keyframes hudConflictPulse {
  0%, 100% {
    box-shadow: 0 0 0 2px #FF3B5C, 0 0 10px rgba(255, 59, 92, 0.65);
  }
  50% {
    box-shadow: 0 0 0 3.5px #FF3B5C, 0 0 24px rgba(255, 59, 92, 0.95);
  }
}

@keyframes hudChangedBreath {
  0%, 100% {
    box-shadow: 0 0 0 1.5px #FFB020, 0 0 8px rgba(255, 176, 32, 0.42);
  }
  50% {
    box-shadow: 0 0 0 2.5px #FFB020, 0 0 18px rgba(255, 176, 32, 0.75);
  }
}
</style>
