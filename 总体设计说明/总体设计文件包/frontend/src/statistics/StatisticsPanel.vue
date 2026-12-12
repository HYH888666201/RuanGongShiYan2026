<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { api } from '../api'
import WeeklyForecastPanel from './WeeklyForecastPanel.vue'

const props = defineProps({
  classroom: { type: Object, default: null },
  refreshKey: { type: Number, default: 0 }
})
const preset = ref('week')
const from = ref('')
const to = ref('')
const loading = ref(false)
const error = ref('')
const result = ref(null)
const shownPreset = ref('week')
let requestNumber = 0

const endpoint = computed(() => props.classroom
  ? `/teacher/classes/${props.classroom.id}/statistics`
  : '/student/statistics')
const emptyText = computed(() => ({
  today: '今日无专注记录。',
  week: '本周无专注记录。',
  custom: '所选日期无专注记录。'
})[shownPreset.value])

function todayInBeijing() {
  const formatter = new Intl.DateTimeFormat('en', {
    timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit'
  })
  const parts = Object.fromEntries(formatter.formatToParts(new Date()).map(p => [p.type, p.value]))
  return `${parts.year}-${parts.month}-${parts.day}`
}

async function load() {
  const kind = preset.value
  if (kind === 'custom' && (!from.value || !to.value || from.value > to.value)) {
    error.value = '请输入有效的起止日期，且开始日期不能晚于结束日期。'
    return
  }
  const request = ++requestNumber
  const today = kind === 'today' ? todayInBeijing() : ''
  const params = kind === 'week' ? '' : '?' + new URLSearchParams({
    from: today || from.value,
    to: today || to.value
  })
  loading.value = true
  error.value = ''
  result.value = null
  try {
    const response = await api(endpoint.value + params)
    if (request === requestNumber) {
      shownPreset.value = kind
      result.value = response
    }
  } catch (ex) {
    if (request === requestNumber) error.value = ex.message
  } finally {
    if (request === requestNumber) loading.value = false
  }
}

function updatePreset() {
  if (preset.value !== 'custom') {
    load()
    return
  }
  requestNumber++
  loading.value = false
  error.value = ''
  from.value = result.value?.from || todayInBeijing()
  to.value = result.value?.to || from.value
}

onMounted(load)
watch(() => props.refreshKey, load)
</script>

<template>
  <section class="card statistics">
    <h2>{{ classroom ? classroom.name + '学习统计' : '我的学习统计' }}</h2>
    <form class="inline statistics-controls" @submit.prevent="load">
      <label>日期范围
        <select v-model="preset" @change="updatePreset">
          <option value="today">今日</option>
          <option value="week">本周</option>
          <option value="custom">自选日期</option>
        </select>
      </label>
      <template v-if="preset === 'custom'">
        <label>开始日期<input v-model="from" type="date" :max="to || undefined" required></label>
        <label>结束日期<input v-model="to" type="date" :min="from || undefined" required></label>
      </template>
      <button type="submit" :disabled="loading">{{ preset === 'custom' ? '查询' : '刷新' }}</button>
    </form>
    <p v-if="loading" role="status">正在读取统计…</p>
    <p v-if="error" class="alert error" role="alert">{{ error }}</p>
    <template v-if="result">
      <p class="statistics-summary">{{ result.from }} 至 {{ result.to }} · 有效专注 <strong>{{ result.totalMinutes }} 分钟</strong></p>
      <p v-if="!result.hasRecords">{{ emptyText }}</p>
      <p v-else-if="result.ratioStatus === 'ZERO_TOTAL'">有有效记录，各科按日取整后合计 0 分钟。</p>
      <p v-else-if="result.ratioStatus === 'UNAVAILABLE'" class="alert" role="status">
        {{ result.ratioError?.message || '云端占比暂不可用' }}
        <button v-if="result.ratioError?.code !== 'RATIO_NOT_CONFIGURED'" type="button" class="secondary" @click="load">重试</button>
      </p>
      <table v-if="result.subjects.length">
        <caption>科目时长与占比</caption>
        <thead><tr><th scope="col">科目</th><th scope="col">有效分钟</th><th scope="col">云端占比</th></tr></thead>
        <tbody>
          <tr v-for="subject in result.subjects" :key="subject.subjectId">
            <th scope="row">{{ subject.subjectName }}<small v-if="!subject.enabled">（已停用）</small></th>
            <td>{{ subject.minutes }}</td>
            <td>{{ subject.ratioPercent == null ? '—' : subject.ratioPercent + '%' }}</td>
          </tr>
        </tbody>
      </table>

      <template v-if="result.weekComparison">
        <h3>周时长对比</h3>
        <p>本周（{{ result.weekComparison.currentWeek.from }} 至 {{ result.weekComparison.currentWeek.to }}）{{ result.weekComparison.currentWeek.minutes }} 分钟</p>
        <p>上周（{{ result.weekComparison.previousWeek.from }} 至 {{ result.weekComparison.previousWeek.to }}）{{ result.weekComparison.previousWeek.minutes }} 分钟</p>
        <p>周差值 <strong>{{ result.weekComparison.deltaMinutes > 0 ? '+' : '' }}{{ result.weekComparison.deltaMinutes }} 分钟</strong></p>
      </template>
      <template v-if="result.ranking">
        <h3>本周匿名榜</h3>
        <p>{{ result.rankingWeek.from }} 至 {{ result.rankingWeek.to }}</p>
        <table>
          <thead><tr><th scope="col">化名</th><th scope="col">有效分钟</th></tr></thead>
          <tbody><tr v-for="(entry, index) in result.ranking" :key="index"><th scope="row">{{ entry.alias }}</th><td>{{ entry.minutes }}</td></tr></tbody>
        </table>
      </template>
    </template>
    <WeeklyForecastPanel v-if="!classroom" :refresh-key="refreshKey" />
  </section>
</template>

<style scoped>
.statistics-controls { align-items: end; gap: 12px; flex-wrap: wrap; }
.statistics-summary { margin-top: 18px; }
table { width: 100%; border-collapse: collapse; margin: 12px 0 20px; }
caption { text-align: left; font-weight: 700; margin-bottom: 8px; }
th, td { padding: 8px; border-bottom: 1px solid #dbe3ea; text-align: left; }
td { font-variant-numeric: tabular-nums; }
small { font-weight: normal; }
</style>
