import test from 'node:test'
import assert from 'node:assert/strict'
import { weeklyForecastCsv } from '../src/statistics/weeklyForecastCsv.js'
const report = {
  asOfDate: '2026-11-23',
  completedWeeks: [
    { from: '2026-10-26', to: '2026-11-01', minutes: 100 },
    { from: '2026-11-02', to: '2026-11-08', minutes: 120 },
    { from: '2026-11-09', to: '2026-11-15', minutes: 80 },
    { from: '2026-11-16', to: '2026-11-22', minutes: 100 }
  ],
  nextWeekFrom: '2026-11-30', nextWeekTo: '2026-12-06',
  estimatedMinutes: 100, lastWeekMinutes: 100, deltaMinutes: 0
}
test('specification example exports exact displayed four weeks, 100 and delta 0', () => {
  const csv = weeklyForecastCsv(report)
  assert.equal(csv, '\uFEFF' + [
    '"统计基准日期","2026-11-23","",""',
    '"项目","周开始日期","周结束日期","分钟"',
    '"完整周1","2026-10-26","2026-11-01","100"',
    '"完整周2","2026-11-02","2026-11-08","120"',
    '"完整周3","2026-11-09","2026-11-15","80"',
    '"完整周4","2026-11-16","2026-11-22","100"',
    '"下周预估","2026-11-30","2026-12-06","100"',
    '"上周分钟","2026-11-16","2026-11-22","100"',
    '"较上周差值","","","0"', ''
  ].join('\r\n'))
})
test('export does not include unrelated class members or their minutes', () => {
  const csv = weeklyForecastCsv({ ...report, members: [{ alias: 'other-student', minutes: 987654 }] })
  assert.ok(!csv.includes('other-student') && !csv.includes('987654'))
})
test('uses the rendered snapshot without recalculating values during export', () => {
  const csv = weeklyForecastCsv({ ...report, estimatedMinutes: 101, deltaMinutes: 1 })
  assert.ok(csv.includes('"下周预估","2026-11-30","2026-12-06","101"'))
  assert.ok(csv.includes('"较上周差值","","","1"'))
})
test('preserves negative differences and zero-history reports', () => {
  assert.ok(weeklyForecastCsv({ ...report, deltaMinutes: -15 }).includes('"较上周差值","","","-15"'))
  const csv = weeklyForecastCsv({ ...report, completedWeeks: report.completedWeeks.map(w => ({ ...w, minutes: 0 })), estimatedMinutes: 0, lastWeekMinutes: 0, deltaMinutes: 0 })
  assert.ok(csv.includes('"下周预估","2026-11-30","2026-12-06","0"'))
})
