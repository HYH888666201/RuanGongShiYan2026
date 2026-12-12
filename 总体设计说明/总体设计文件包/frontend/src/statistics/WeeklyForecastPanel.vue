<script setup>
import { onMounted, onUnmounted, ref, watch } from 'vue'
import { api } from '../api'
import { weeklyForecastCsv } from './weeklyForecastCsv'

const props = defineProps({ refreshKey: { type: Number, default: 0 } })
const report = ref(null)
const loading = ref(false)
const error = ref('')
let requestNumber = 0
async function load() {
  const number = ++requestNumber
  loading.value = true
  report.value = null
  error.value = ''
  try {
    const data = await api('/student/weekly-forecast')
    if (number === requestNumber) report.value = data
  } catch (ex) {
    if (number === requestNumber) error.value = ex.message
  } finally {
    if (number === requestNumber) loading.value = false
  }
}
function download() {
  if (!report.value || loading.value) return
  const snapshot = report.value
  const blob = new Blob([weeklyForecastCsv(snapshot)], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `weekly-report-${snapshot.nextWeekFrom}.csv`
  document.body.appendChild(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
onMounted(load)
watch(() => props.refreshKey, load)
onUnmounted(() => { requestNumber++ })
</script>

<template>
  <section class="weekly-forecast" aria-labelledby="weekly-forecast-title">
    <h3 id="weekly-forecast-title">下周预估与本人周报</h3>
    <p>仅使用最近 4 个已结束的完整周（北京时间周一至周日），不计入本周。无记录的周按 0 分钟参与平均，平均值四舍五入取整。</p>
    <div class="actions">
      <button type="button" class="secondary" :disabled="loading" @click="load">刷新预估</button>
      <button type="button" :disabled="loading || !report" @click="download">下载本人周报（CSV）</button>
    </div>
    <p v-if="loading" role="status">正在读取本人周报…</p>
    <p v-if="error" class="alert error" role="alert">{{ error }}</p>
    <template v-if="report">
      <p>统计基准日期：{{ report.asOfDate }}。本区域不随上方日期筛选变化。</p>
      <table>
        <caption>参与预估的 4 个完整周（仅本人）</caption>
        <thead><tr><th scope="col">周</th><th scope="col">日期范围</th><th scope="col">有效分钟</th></tr></thead>
        <tbody><tr v-for="(week, index) in report.completedWeeks" :key="week.from">
          <th scope="row">{{ index === 3 ? '上周' : `完整周${index + 1}` }}</th>
          <td>{{ week.from }} 至 {{ week.to }}</td><td>{{ week.minutes }}</td>
        </tr></tbody>
      </table>
      <p>下周（{{ report.nextWeekFrom }} 至 {{ report.nextWeekTo }}）预估：<strong>{{ report.estimatedMinutes }} 分钟</strong></p>
      <p>较上周（{{ report.lastWeekMinutes }} 分钟）的差值：<strong>{{ report.deltaMinutes > 0 ? '+' : '' }}{{ report.deltaMinutes }} 分钟</strong></p>
      <p>差值 = 下周预估 − 上周分钟。下载内容与当前显示一致，仅含本人数据；班级不足 5 人仍可下载。</p>
    </template>
  </section>
</template>

<style scoped>
.weekly-forecast { margin-top: 24px; border-top: 1px solid #dbe3ea; padding-top: 12px; }
.actions { display: flex; flex-wrap: wrap; gap: 12px; }
table { width: 100%; border-collapse: collapse; margin: 16px 0; }
caption { text-align: left; font-weight: 700; margin-bottom: 8px; }
th, td { padding: 8px; border-bottom: 1px solid #dbe3ea; text-align: left; }
</style>
