package edu.studytime.badge.domain;

import java.time.Instant;
import java.time.LocalDate;

/** 写入用可变对象：MyBatis 插入后通过 keyProperty 回填主键。 */
public final class BadgeRows {

    private BadgeRows() {
    }

    public static final class RuleVersionInsert {
        private Long id;
        private int consecutiveDays;
        private String name;
        private String description;
        private long createdBy;
        private Instant createdAt;

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public int getConsecutiveDays() {
            return consecutiveDays;
        }

        public void setConsecutiveDays(int consecutiveDays) {
            this.consecutiveDays = consecutiveDays;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public long getCreatedBy() {
            return createdBy;
        }

        public void setCreatedBy(long createdBy) {
            this.createdBy = createdBy;
        }

        public Instant getCreatedAt() {
            return createdAt;
        }

        public void setCreatedAt(Instant createdAt) {
            this.createdAt = createdAt;
        }
    }

    public static final class StreakInsert {
        private Long id;
        private long userId;
        private LocalDate firstDate;
        private LocalDate lastDate;
        private long ruleVersionId;
        private Long mergedIntoId;

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public long getUserId() {
            return userId;
        }

        public void setUserId(long userId) {
            this.userId = userId;
        }

        public LocalDate getFirstDate() {
            return firstDate;
        }

        public void setFirstDate(LocalDate firstDate) {
            this.firstDate = firstDate;
        }

        public LocalDate getLastDate() {
            return lastDate;
        }

        public void setLastDate(LocalDate lastDate) {
            this.lastDate = lastDate;
        }

        public long getRuleVersionId() {
            return ruleVersionId;
        }

        public void setRuleVersionId(long ruleVersionId) {
            this.ruleVersionId = ruleVersionId;
        }

        public Long getMergedIntoId() {
            return mergedIntoId;
        }

        public void setMergedIntoId(Long mergedIntoId) {
            this.mergedIntoId = mergedIntoId;
        }
    }

    public static final class AwardInsert {
        private Long id;
        private long streakId;
        private long userId;
        private long ruleVersionId;
        private String nameSnapshot;
        private String descriptionSnapshot;
        private int daysSnapshot;
        private Instant awardedAt;

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public long getStreakId() {
            return streakId;
        }

        public void setStreakId(long streakId) {
            this.streakId = streakId;
        }

        public long getUserId() {
            return userId;
        }

        public void setUserId(long userId) {
            this.userId = userId;
        }

        public long getRuleVersionId() {
            return ruleVersionId;
        }

        public void setRuleVersionId(long ruleVersionId) {
            this.ruleVersionId = ruleVersionId;
        }

        public String getNameSnapshot() {
            return nameSnapshot;
        }

        public void setNameSnapshot(String nameSnapshot) {
            this.nameSnapshot = nameSnapshot;
        }

        public String getDescriptionSnapshot() {
            return descriptionSnapshot;
        }

        public void setDescriptionSnapshot(String descriptionSnapshot) {
            this.descriptionSnapshot = descriptionSnapshot;
        }

        public int getDaysSnapshot() {
            return daysSnapshot;
        }

        public void setDaysSnapshot(int daysSnapshot) {
            this.daysSnapshot = daysSnapshot;
        }

        public Instant getAwardedAt() {
            return awardedAt;
        }

        public void setAwardedAt(Instant awardedAt) {
            this.awardedAt = awardedAt;
        }
    }
}
