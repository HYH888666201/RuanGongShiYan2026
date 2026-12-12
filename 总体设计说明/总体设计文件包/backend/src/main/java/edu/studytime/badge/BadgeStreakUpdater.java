package edu.studytime.badge;

import edu.studytime.badge.domain.AwardRow;
import edu.studytime.badge.domain.BadgeRows.AwardInsert;
import edu.studytime.badge.domain.BadgeRows.StreakInsert;
import edu.studytime.badge.domain.RuleVersion;
import edu.studytime.badge.domain.StreakRow;
import edu.studytime.common.ApiException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 单个学生的轮次重算与发奖（短事务；按学生逐个提交）。
 *
 * <p>同一轮只颁发一次：奖章以 streak_id 唯一；合并后若组内已有奖章则不再新增，
 * 历史奖章只做关联修正、不删除。</p>
 */
@Service
public class BadgeStreakUpdater {

    private static final Logger log = LoggerFactory.getLogger(BadgeStreakUpdater.class);

    private final BadgeMapper mapper;

    public BadgeStreakUpdater(BadgeMapper mapper) {
        this.mapper = mapper;
    }

    public record UpdateResult(int created, int skipped) {
    }

    /**
     * 按该学生的全部有效学习日重算轮次。
     *
     * @param groups 已按自然日分组的学习日区间
     */
    @Transactional
    public UpdateResult processUser(long userId, List<BadgeStreakPlanner.DateRange> groups, Instant now) {
        if (groups == null || groups.isEmpty()) {
            return new UpdateResult(0, 0);
        }
        mapper.lockStudent(userId);
        List<StreakRow> roots = mapper.selectRootStreaks(userId);
        List<BadgeStreakPlanner.ExistingStreak> existing = roots.stream()
                .map(streak -> new BadgeStreakPlanner.ExistingStreak(streak.id(), streak.firstDate(),
                        streak.lastDate(), streak.ruleVersionId()))
                .toList();
        List<BadgeStreakPlanner.Target> targets = BadgeStreakPlanner.plan(existing, groups);

        List<AwardRow> awards = mapper.selectAwardsByUser(userId);
        Map<Long, AwardRow> awardByStreak = new HashMap<>();
        for (AwardRow award : awards) {
            awardByStreak.put(award.streakId(), award);
        }
        List<RuleVersion> rules = mapper.selectRuleVersions();
        Map<Long, RuleVersion> ruleById = new HashMap<>();
        for (RuleVersion rule : rules) {
            ruleById.put(rule.id(), rule);
        }
        RuleVersion latest = rules.isEmpty() ? null : rules.get(0);

        int created = 0;
        int skipped = 0;
        for (BadgeStreakPlanner.Target target : targets) {
            long rootId;
            long ruleVersionId;
            if (target.rootStreakId() == null) {
                if (latest == null) {
                    throw new ApiException(500, "INTERNAL_ERROR", "缺少可用的勋章规则版本");
                }
                Instant began=mapper.firstLearningMoment(userId,target.range().first());
                if(began==null) began=target.range().first().plusDays(1).atStartOfDay(BadgeConfig.BUSINESS_ZONE).toInstant().minusNanos(1);
                final Instant cutoff=began;
                RuleVersion binding=rules.stream().filter(r -> !r.createdAt().isAfter(cutoff))
                    .findFirst().orElse(rules.get(rules.size()-1));
                StreakInsert insert = new StreakInsert();
                insert.setUserId(userId);
                insert.setFirstDate(target.range().first());
                insert.setLastDate(target.range().last());
                insert.setRuleVersionId(binding.id());
                mapper.insertStreak(insert);
                rootId = insert.getId();
                ruleVersionId = binding.id();
            } else {
                rootId = target.rootStreakId();
                ruleVersionId = target.rootRuleVersionId();
                mergeAbsorbed(userId, rootId, target.absorbedStreakIds(), awardByStreak);
                mapper.updateStreakRange(rootId, target.range().first(), target.range().last());
            }

            RuleVersion rule = ruleById.getOrDefault(ruleVersionId, latest);
            int days = target.range().days();
            if (rule != null && days >= rule.consecutiveDays()) {
                boolean alreadyAwarded = awardByStreak.containsKey(rootId)
                        || target.absorbedStreakIds().stream().anyMatch(awardByStreak::containsKey);
                if (alreadyAwarded) {
                    skipped++;
                } else {
                    AwardInsert award = new AwardInsert();
                    award.setStreakId(rootId);
                    award.setUserId(userId);
                    award.setRuleVersionId(rule.id());
                    award.setNameSnapshot(rule.name());
                    award.setDescriptionSnapshot(rule.description());
                    award.setDaysSnapshot(rule.consecutiveDays());
                    award.setAwardedAt(now);
                    mapper.insertAward(award);
                    awardByStreak.put(rootId, null);
                    created++;
                }
            }
        }
        if (created > 0) {
            log.info("学生 {} 新增勋章 {} 枚，跳过 {} 枚", userId, created, skipped);
        }
        return new UpdateResult(created, skipped);
    }

    private void mergeAbsorbed(long userId, long rootId, List<Long> absorbed, Map<Long, AwardRow> awardByStreak) {
        for (Long oldStreakId : absorbed) {
            mapper.mergeStreak(oldStreakId, rootId);
            AwardRow oldAward = awardByStreak.remove(oldStreakId);
            if (oldAward == null) {
                continue;
            }
            if (!awardByStreak.containsKey(rootId)) {
                // 组内仅一枚历史奖章：关联到规范根，便于后续检查直接识别“本轮已发”。
                mapper.repointAward(oldAward.id(), rootId);
                awardByStreak.put(rootId, oldAward);
                log.info("学生 {} 的奖章 {} 随轮次合并关联到根 {}", userId, oldAward.id(), rootId);
            } else {
                // 两侧都已有历史奖章：保留原有奖章与关联，不再新增，也不删除历史。
                log.info("学生 {} 合并的两个轮次均已有奖章，保留历史，不新增", userId);
            }
        }
    }
}
