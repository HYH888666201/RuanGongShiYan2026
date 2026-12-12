// Export precisely the snapshot currently rendered, without another query or class data.
export function weeklyForecastCsv(report) {
  const rows = [
    ['统计基准日期', report.asOfDate, '', ''],
    ['项目', '周开始日期', '周结束日期', '分钟'],
    ...report.completedWeeks.map((week, index) => [`完整周${index + 1}`, week.from, week.to, week.minutes]),
    ['下周预估', report.nextWeekFrom, report.nextWeekTo, report.estimatedMinutes],
    ['上周分钟', report.completedWeeks[3].from, report.completedWeeks[3].to, report.lastWeekMinutes],
    ['较上周差值', '', '', report.deltaMinutes]
  ]
  return '\uFEFF' + rows.map(row => row.map(value => `"${String(value).replaceAll('"', '""')}"`).join(',')).join('\r\n') + '\r\n'
}
