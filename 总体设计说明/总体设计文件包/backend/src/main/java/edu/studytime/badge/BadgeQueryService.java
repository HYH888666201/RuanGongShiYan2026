package edu.studytime.badge;

import edu.studytime.badge.domain.AwardRow;
import edu.studytime.badge.domain.RuleVersion;
import edu.studytime.badge.domain.StreakRow;
import edu.studytime.badge.dto.AwardView;
import edu.studytime.badge.dto.RuleVersionView;
import edu.studytime.badge.dto.RuleView;
import edu.studytime.badge.dto.StreakView;
import edu.studytime.badge.dto.StudentBadgesResponse;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

/** 勋章查询：本人勋章与规则快照、管理员规则版本列表（只读）。 */
@Service
public class BadgeQueryService {

    private final BadgeMapper mapper;
    private final Clock clock;

    public BadgeQueryService(BadgeMapper mapper, org.springframework.beans.factory.ObjectProvider<Clock> clocks) {
        this.mapper = mapper;
        this.clock = clocks.getIfAvailable(() -> Clock.system(BadgeConfig.BUSINESS_ZONE)).withZone(BadgeConfig.BUSINESS_ZONE);
    }

    /** GET /api/v1/student/badges：本人勋章与规则快照。 */
    public StudentBadgesResponse getStudentBadges(long userId) {
        RuleVersion latest = mapper.selectLatestRule();
        RuleView latestRule = toRuleView(latest);

        List<StreakRow> roots = mapper.selectRootStreaks(userId);
        LocalDate today = LocalDate.now(clock);
        StreakRow current = roots.stream()
                .filter(streak -> streak.lastDate() != null && !streak.lastDate().isBefore(today.minusDays(1)))
                .max(Comparator.comparing(StreakRow::lastDate).thenComparingLong(StreakRow::id))
                .orElse(null);
        StreakView currentStreak = null;
        if (current != null) {
            RuleVersion boundRule = mapper.selectRuleById(current.ruleVersionId());
            if (boundRule == null) {
                boundRule = latest;
            }
            int days = (int) ChronoUnit.DAYS.between(current.firstDate(), current.lastDate()) + 1;
            currentStreak = new StreakView(current.id(), current.firstDate(), current.lastDate(), days,
                    toRuleView(boundRule));
        }

        List<AwardView> awards = new ArrayList<>();
        for (AwardRow award : mapper.selectAwardsByUser(userId)) {
            awards.add(new AwardView(award.id(), award.streakId(), award.ruleVersionId(),
                    award.nameSnapshot(), award.descriptionSnapshot(), award.daysSnapshot(),
                    award.awardedAt()));
        }
        return new StudentBadgesResponse(latestRule, currentStreak, awards);
    }

    /** GET /api/v1/admin/badge-rules：全部规则版本（最新在前）。 */
    public List<RuleVersionView> listRules() {
        List<RuleVersionView> views = new ArrayList<>();
        for (RuleVersion rule : mapper.selectRuleVersions()) {
            views.add(new RuleVersionView(rule.id(), rule.consecutiveDays(), rule.name(),
                    rule.description(), rule.createdBy(), rule.createdAt()));
        }
        return views;
    }

    private static RuleView toRuleView(RuleVersion rule) {
        if (rule == null) {
            return null;
        }
        return new RuleView(rule.id(), rule.consecutiveDays(), rule.name(), rule.description());
    }
}
