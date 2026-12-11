<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { api, refreshCsrf } from '../api.js'

defineProps({ studentName: { type: String, default: '' } })
const emit = defineEmits(['rating-saved'])

const subjects = ref([])
const tasks = ref([])
const records = ref([])
const reminders = ref([])
const focus = ref(null)
const selected = ref('')
const title = ref('')
const subject = ref('')
const minutes = ref(25)
const rating = ref(null)
const loaded = ref(false)
const busy = ref(false)
const error = ref('')
const info = ref('')
const section = ref('timer')
const restUntil = ref(0)
const mobileNow = ref(Date.now())
const screenClock = ref(performance.now())
const snapshotAt = ref(screenClock.value)
const reminderButton = ref(null)
const startRequest = ref(null)
const ratingRequest = ref(null)
let timer
let nextSync = 0
let requestCounter = 0
let pendingBackground = null
let syncing = false

const today = computed(() => new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit'
}).format(new Date(mobileNow.value)))
const pendingReminder = computed(() => reminders.value.find(item => !item.popupShownAt))
const todayReminder = computed(() => reminders.value.some(item => item.businessDate === today.value))
const isRest = computed(() => restUntil.value > mobileNow.value)
const phase = computed(() => focus.value?.status || (isRest.value ? 'REST' : 'READY'))
const tentativeTask = computed(() => tasks.value.find(task => Number(task.id) === Number(selected.value)))
const remaining = computed(() => {
  if (phase.value === 'REST') return Math.max(0, restUntil.value - mobileNow.value)
  if (phase.value === 'READY') return tentativeTask.value?.plannedDurationMs ?? 25 * 60_000
  const passed = phase.value === 'RUNNING' ? screenClock.value - snapshotAt.value : 0
  return Math.max(0, (focus.value?.remainingMs ?? 0) - passed)
})
const clockText = computed(() => {
  const seconds = Math.ceil(remaining.value / 1000)
  return [Math.floor(seconds / 60), seconds % 60].map(value => String(value).padStart(2, '0')).join(':')
})
const stateNames = { READY: '准备就绪', RUNNING: '正在专注', PAUSED: '已暂停', WAIT_RATING: '等待自评', REST: '休息中' }
const voidNames = { MANUAL: '主动结束', PAUSE_COUNT_LIMIT: '暂停超过 3 次', PAUSE_DURATION_LIMIT: '累计暂停超过计划时长的 10%' }
const timeFormat = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit'
})
const visibleTime = date => date ? timeFormat.format(new Date(date)) : '—'
const secondsText = milliseconds => {
  const total = Math.floor(milliseconds / 1000)
  return Math.floor(total / 60) + ' 分 ' + total % 60 + ' 秒'
}

function post(path, body, options = {}) {
  return api(path, { method: 'POST', body, ...options })
}

function apply(value) {
  const old = focus.value
  if (value?.status === 'VOID') {
    info.value = '专注已作废。' + (voidNames[value.voidReason] || '')
    value = null
    void history()
  } else if (value?.status === 'COMPLETED') {
    value = null
    void history()
  }
  if (old?.id !== value?.id || old?.status !== value?.status) {
    rating.value = null
    ratingRequest.value = null
  }
  focus.value = value
  screenClock.value = snapshotAt.value = performance.now()
  if (value) selected.value = value.taskId
  if (value?.status === 'WAIT_RATING') section.value = 'timer'
}

function applyRest(rest) {
  mobileNow.value = Date.now()
  restUntil.value = rest ? Date.parse(rest.endsAt) : 0
}

async function handle(action) {
  if (busy.value) return
  busy.value = true
  requestCounter++
  error.value = ''
  try {
    await action()
  } catch (failure) {
    error.value = failure.message
    try {
      if (failure.code === 'VERSION_CONFLICT' || failure.code === 'ACTIVE_FOCUS') {
        apply(await api('/student/focus/active'))
      } else if (failure.code === 'REST_ACTIVE') {
        applyRest(await api('/student/rest'))
      }
    } catch { /* Keep the original error visible. */ }
  } finally {
    busy.value = false
  }
}

async function history() {
  try { records.value = await api('/student/focus/records') } catch (failure) { error.value = failure.message }
}

async function updateReminders() {
  try { reminders.value = await api('/student/reminders') } catch (failure) { error.value = failure.message }
}

async function load() {
  await handle(async () => {
    await refreshCsrf()
    const [available, existing, current, rest] = await Promise.all([
      api('/subjects'), api('/student/tasks'), post('/student/focus/recover'), api('/student/rest')
    ])
    subjects.value = available
    tasks.value = existing
    selected.value = existing[0]?.id ?? ''
    subject.value = available[0]?.id ?? ''
    apply(current)
    applyRest(rest)
    loaded.value = true
    await Promise.all([history(), updateReminders()])
  })
}

async function synchronize() {
  if (!loaded.value || busy.value || syncing || document.hidden) return
  syncing = true
  try {
    await pendingBackground
    if (busy.value || document.hidden) return
    const stamp = requestCounter
    const row = focus.value
    let value
    if (row?.status === 'RUNNING') {
      const action = remaining.value === 0 ? 'finish' : 'heartbeat'
      value = await post('/student/focus/' + row.id + '/' + action, { version: row.version })
    } else {
      value = await api('/student/focus/active')
    }
    const rest = value ? null : await api('/student/rest')
    if (stamp === requestCounter && !busy.value) {
      apply(value)
      applyRest(rest)
    }
  } catch (failure) {
    if (failure.code !== 'FOCUS_NOT_FINISHED') error.value = failure.message
  } finally {
    syncing = false
  }
}

function backgroundPause(kind) {
  const row = focus.value
  if (pendingBackground || row?.status !== 'RUNNING') return
  const stamp = requestCounter
  pendingBackground = post('/student/focus/' + row.id + '/pause', {
    eventKey: crypto.randomUUID(), triggerKind: kind, version: row.version
  }, { keepalive: true }).then(value => {
    if (stamp === requestCounter) apply(value)
  }).catch(() => undefined).finally(() => { pendingBackground = null })
}

function visibility() {
  if (document.hidden) backgroundPause('VISIBILITY')
  else void synchronize()
}
function pageHidden() { backgroundPause('PAGE_HIDE') }
function lostFocus() { backgroundPause('BLUR') }
function gainedFocus() { void synchronize() }

onMounted(() => {
  void load()
  document.addEventListener('visibilitychange', visibility)
  window.addEventListener('pagehide', pageHidden)
  window.addEventListener('blur', lostFocus)
  window.addEventListener('focus', gainedFocus)
  timer = window.setInterval(() => {
    screenClock.value = performance.now()
    mobileNow.value = Date.now()
    if (restUntil.value && !isRest.value) {
      restUntil.value = 0
      info.value = '休息结束，可以手动开始下一次专注。'
    }
    const updating = phase.value === 'RUNNING' || phase.value === 'PAUSED'
    if (updating && (screenClock.value >= nextSync || (remaining.value === 0 && nextSync - screenClock.value > 1200))) {
      nextSync = screenClock.value + (remaining.value === 0 ? 1000 : 5000)
      void synchronize()
    }
  }, 200)
})

onBeforeUnmount(() => {
  backgroundPause('NAVIGATION')
  clearInterval(timer)
  document.removeEventListener('visibilitychange', visibility)
  window.removeEventListener('pagehide', pageHidden)
  window.removeEventListener('blur', lostFocus)
  window.removeEventListener('focus', gainedFocus)
})

watch(pendingReminder, value => { if (value) nextTick(() => reminderButton.value?.focus()) })

function switchSection(value) {
  if (phase.value === 'WAIT_RATING') return
  if (value !== section.value) backgroundPause('NAVIGATION')
  section.value = value
  if (value === 'records') void history()
}

function createTask() {
  void handle(async () => {
    const task = await post('/student/tasks', {
      title: title.value, subjectId: Number(subject.value), plannedDurationMs: Number(minutes.value) * 60_000
    })
    tasks.value = [task, ...tasks.value]
    if (phase.value === 'READY') selected.value = task.id
    title.value = ''
    info.value = '学习任务已保存。'
  })
}

function start() {
  void handle(async () => {
    const taskId = Number(selected.value)
    if (startRequest.value?.taskId !== taskId) startRequest.value = { taskId, key: crypto.randomUUID() }
    const value = await post('/student/focus', { taskId }, { idempotencyKey: startRequest.value.key })
    startRequest.value = null
    info.value = ''
    nextSync = performance.now() + 5000
    apply(value)
  })
}

function change(action) {
  void handle(async () => {
    const row = focus.value
    const body = { version: row.version }
    if (action === 'pause') Object.assign(body, { eventKey: crypto.randomUUID(), triggerKind: 'MANUAL' })
    apply(await post('/student/focus/' + row.id + '/' + action, body))
  })
}

function saveRating() {
  if (!rating.value || phase.value !== 'WAIT_RATING') return
  void handle(async () => {
    const row = focus.value
    const fingerprint = [row.id, row.version, rating.value].join('/')
    if (ratingRequest.value?.fingerprint !== fingerprint) {
      ratingRequest.value = { fingerprint, key: crypto.randomUUID() }
    }
    const result = await post('/student/focus/' + row.id + '/rating', { version: row.version, rating: rating.value },
      { idempotencyKey: ratingRequest.value.key })
    records.value = [result, ...records.value.filter(record => record.id !== result.id)]
    apply(null)
    info.value = '自评和专注记录已保存。'
    await updateReminders()
    emit('rating-saved')
  })
}

function startRest() {
  void handle(async () => {
    applyRest(await post('/student/rest'))
    info.value = ''
  })
}

function ackReminder() {
  void handle(async () => {
    const date = pendingReminder.value.businessDate
    const confirmed = await post('/student/reminders/' + date + '/ack')
    reminders.value = reminders.value.map(item => item.businessDate === date ? confirmed : item)
  })
}
</script>

<template>
  <main class="t05">
    <header>
      <div><h1>学习专注台</h1><p v-if="studentName">{{ studentName }}</p></div>
      <nav aria-label="专注模块导航">
        <button type="button" :aria-pressed="section === 'timer'" @click="switchSection('timer')">专注计时</button>
        <button type="button" :aria-pressed="section === 'records'" :disabled="phase === 'WAIT_RATING'" @click="switchSection('records')">我的记录</button>
      </nav>
    </header>
    <p v-if="error" role="alert" class="error">{{ error }}
      <button v-if="!loaded" type="button" @click="load">重试</button>
    </p>
    <p v-else-if="info" role="status">{{ info }}</p>
    <p v-if="todayReminder" class="hint">当天累计专注已达 180 分钟，建议安排休息。</p>

    <div v-if="section === 'timer'" class="columns">
      <section class="timer">
        <h2>{{ stateNames[phase] }}</h2>
        <p>{{ tentativeTask?.title || '请选择或新建学习任务' }}</p>
        <div class="clock" role="timer" aria-label="剩余时间">{{ clockText }}</div>
        <div v-if="phase === 'READY'" class="actions">
          <button type="button" :disabled="!loaded || busy || !selected" @click="start">开始专注</button>
          <button type="button" :disabled="!loaded || busy" @click="startRest">开始休息 5 分钟</button>
        </div>
        <div v-else-if="phase === 'RUNNING' || phase === 'PAUSED'" class="actions">
          <button v-if="phase === 'RUNNING'" type="button" :disabled="busy" @click="change('pause')">暂停</button>
          <button v-else type="button" :disabled="busy" @click="change('resume')">继续专注</button>
          <button type="button" :disabled="busy" @click="change('void')">结束并作废</button>
        </div>
        <form v-else-if="phase === 'WAIT_RATING'" class="rating" @submit.prevent="saveRating">
          <fieldset><legend>为本次专注自评</legend>
            <label v-for="score in 5" :key="score"><input v-model="rating" type="radio" name="rating" :value="score"> {{ score }}</label>
          </fieldset>
          <button type="submit" :disabled="!rating || busy">保存自评</button>
        </form>
        <p v-if="phase === 'RUNNING' || phase === 'PAUSED'">暂停 {{ focus.pauseCount }} 次 · 累计 {{ secondsText(focus.pauseTotalMs) }}</p>
      </section>
      <section class="tasks">
        <h2>学习任务</h2>
        <label>选择任务
          <select v-model="selected" :disabled="phase !== 'READY'">
            <option value="">请选择</option>
            <option v-for="task in tasks" :key="task.id" :value="task.id">{{ task.title }}（{{ task.plannedDurationMs / 60_000 }} 分钟）</option>
          </select>
        </label>
        <form @submit.prevent="createTask">
          <label>任务名称<input v-model.trim="title" maxlength="100" required></label>
          <label>所属科目<select v-model="subject" required>
            <option v-for="item in subjects" :key="item.id" :value="item.id">{{ item.name }}</option>
          </select></label>
          <label>计划专注分钟<input v-model.number="minutes" type="number" min="15" max="45" required></label>
          <button type="submit" :disabled="!loaded || busy">新建任务</button>
        </form>
      </section>
    </div>
    <section v-else class="record-card">
      <h2>学习记录</h2>
      <p v-if="!records.length">还没有已完成或作废的专注。</p>
      <article v-for="record in records" :key="record.id">
        <strong>{{ tasks.find(task => task.id === record.taskId)?.title || '专注任务' }}</strong>
        <span>{{ subjects.find(item => item.id === record.subjectId)?.name || '科目 ' + record.subjectId }}</span>
        <span>{{ visibleTime(record.startedAt) }} 至 {{ visibleTime(record.timerEndedAt || record.completedAt) }}</span>
        <span v-if="record.status === 'COMPLETED'">{{ secondsText(record.effectiveTotalMs) }} · 自评 {{ record.rating }} 分</span>
        <span v-else>已作废 · {{ voidNames[record.voidReason] || record.voidReason }}</span>
      </article>
    </section>

    <div v-if="pendingReminder" class="overlay" role="alertdialog" aria-modal="true" aria-labelledby="focus-reminder-title">
      <section>
        <h2 id="focus-reminder-title">该休息一下了</h2>
        <p>{{ pendingReminder.businessDate }} 已累计专注 180 分钟。</p>
        <p v-if="error" role="alert">{{ error }}</p>
        <button ref="reminderButton" type="button" :disabled="busy" @click="ackReminder">我知道了</button>
      </section>
    </div>
  </main>
</template>

<style scoped>
.t05 { max-width: 1080px; margin: auto; padding: 30px 22px; color: #142537; }
.t05 header, .t05 nav, .actions { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.t05 h1, .t05 h2 { margin: 0 0 8px; }
.t05 button { cursor: pointer; padding: 9px 14px; color: #fff; background: #1b62b3; border: 0; border-radius: 7px; }
.t05 button:disabled { opacity: .5; cursor: default; }
.t05 nav button[aria-pressed="false"] { color: #194a7c; background: #e6f0fc; }
.columns { display: grid; grid-template-columns: 1.25fr 1fr; gap: 18px; margin-top: 18px; }
.timer, .tasks, .record-card { padding: 22px; border: 1px solid #d9e5f0; border-radius: 13px; }
.timer { color: #ecf6ff; background: #142d48; text-align: center; display: grid; place-content: center; min-height: 340px; }
.timer button { color: #112a43; background: #b7dafe; }
.clock { font-size: clamp(3.2rem, 8vw, 6rem); line-height: 1.2; margin: 12px 0 20px; font-variant-numeric: tabular-nums; }
.actions { justify-content: center; }
.tasks { background: #fff; }
.tasks form, .tasks label { display: grid; gap: 7px; margin: 10px 0; }
.tasks input, .tasks select { width: 100%; padding: 8px; border-radius: 6px; border: 1px solid #b7c9db; }
.rating fieldset { border: 1px solid #6485a5; border-radius: 7px; margin: 0 0 12px; }
.rating label { display: inline-block; margin: 4px 8px; }
.error, .hint { padding: 9px 13px; border-radius: 8px; background: #ffeeef; color: #8c2434; }
.hint { background: #e9f9ed; color: #1e633e; }
.record-card { margin-top: 18px; }
.record-card article { display: grid; gap: 4px; padding: 12px 0; border-top: 1px solid #d9e5f0; }
.overlay { position: fixed; inset: 0; background: #11263885; display: grid; place-items: center; z-index: 20; padding: 18px; }
.overlay section { background: #fff; padding: 28px; border-radius: 12px; box-shadow: 0 18px 45px #14253735; }
@media (max-width: 700px) { .columns { grid-template-columns: 1fr; } }
</style>
