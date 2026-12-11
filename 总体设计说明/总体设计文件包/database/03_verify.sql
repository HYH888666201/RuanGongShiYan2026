-- 在MySQL首次启动后人工执行。以下是核对查询，不代表已经在MySQL完成测试。
USE studytime;
SELECT c.id,c.name,COUNT(sc.student_id) AS student_count FROM class_group c
LEFT JOIN student_class sc ON sc.class_id=c.id GROUP BY c.id,c.name ORDER BY c.id;
-- 预期：1班6人、2班4人、3班0人。
SELECT user_id, FLOOR(DATEDIFF(business_date,'2026-11-02')/7)+1 AS sample_week,
 SUM(effective_ms)/60000 AS minutes
FROM focus_day_total WHERE user_id=1001 AND business_date BETWEEN '2026-11-02' AND '2026-11-29'
GROUP BY user_id,sample_week ORDER BY sample_week;
-- 预期：100、120、80、100。样例日期固定，不随运行当天滚动。
SELECT COUNT(*) AS active_count FROM focus_session WHERE status IN ('RUNNING','PAUSED','WAIT_RATING');
-- 初始预期0；日后有效统计必须连接focus_session并筛选COMPLETED。
