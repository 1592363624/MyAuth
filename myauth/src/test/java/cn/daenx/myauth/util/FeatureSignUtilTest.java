package cn.daenx.myauth.util;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 限时活动（promotions）规则评估测试。
 * 时间点统一用 UTC Instant 表示，避免测试结果受运行机器时区影响。
 */
class FeatureSignUtilTest {

    private static final Instant BEFORE_CHRISTMAS = Instant.parse("2026-12-23T15:59:59Z");
    private static final Instant DURING_CHRISTMAS = Instant.parse("2026-12-24T12:00:00Z");
    private static final Instant AFTER_CHRISTMAS = Instant.parse("2026-12-26T16:00:00Z");

    private static final String RULES = """
            {
              "defaultVisible": true,
              "disabledModules": [],
              "features": {
                "webshop": {
                  "minPoint": 88,
                  "allowedUsers": [],
                  "deniedUsers": [],
                  "promotions": [
                    {"name":"圣诞节活动","start":"2026-12-24T00:00:00+08:00","end":"2026-12-26T23:59:59+08:00","minPoint":0},
                    {"name":"元旦活动","start":"2026-12-31T00:00:00+08:00","end":"2027-01-03T23:59:59+08:00","minPoint":44}
                  ]
                },
                "boss_operations": {
                  "minPoint": 44,
                  "allowedUsers": [],
                  "deniedUsers": [],
                  "promotions": [
                    {"name":"圣诞节活动","start":"2026-12-24T00:00:00+08:00","end":"2026-12-26T23:59:59+08:00","minPoint":22}
                  ]
                }
              }
            }
            """;

    @Test
    void usesBasePointOutsidePromotion() {
        List<String> disabled = new ArrayList<>();
        Map<String, Boolean> features = FeatureSignUtil.evaluateFeatures(
                RULES, "alice", 0, disabled, BEFORE_CHRISTMAS);
        assertEquals(Boolean.FALSE, features.get("webshop"));
        assertEquals(Boolean.FALSE, features.get("boss_operations"));
        assertTrue(disabled.isEmpty());

        Map<String, Boolean> rich = FeatureSignUtil.evaluateFeatures(
                RULES, "alice", 88, new ArrayList<>(), BEFORE_CHRISTMAS);
        assertEquals(Boolean.TRUE, rich.get("webshop"));
        assertEquals(Boolean.TRUE, rich.get("boss_operations"));
    }

    @Test
    void freePromotionUnlocksEveryoneDuringWindow() {
        Map<String, Boolean> features = FeatureSignUtil.evaluateFeatures(
                RULES, "alice", 0, new ArrayList<>(), DURING_CHRISTMAS);
        // webshop 活动价 0，零点数也能用
        assertEquals(Boolean.TRUE, features.get("webshop"));
        // boss_operations 活动价 22，零点数仍不够
        assertEquals(Boolean.FALSE, features.get("boss_operations"));

        Map<String, Boolean> with22 = FeatureSignUtil.evaluateFeatures(
                RULES, "alice", 22, new ArrayList<>(), DURING_CHRISTMAS);
        assertEquals(Boolean.TRUE, with22.get("boss_operations"));
    }

    @Test
    void restoresBasePointAfterPromotion() {
        Map<String, Boolean> features = FeatureSignUtil.evaluateFeatures(
                RULES, "alice", 0, new ArrayList<>(), AFTER_CHRISTMAS);
        assertEquals(Boolean.FALSE, features.get("webshop"));
        assertEquals(Boolean.FALSE, features.get("boss_operations"));

        Map<String, Boolean> with88 = FeatureSignUtil.evaluateFeatures(
                RULES, "alice", 88, new ArrayList<>(), AFTER_CHRISTMAS);
        assertEquals(Boolean.TRUE, with88.get("webshop"));
        assertEquals(Boolean.TRUE, with88.get("boss_operations"));
    }

    @Test
    void lastOverlappingPromotionWins() {
        String rules = """
                {
                  "features": {
                    "webshop": {
                      "minPoint": 88,
                      "promotions": [
                        {"start":"2026-12-24T00:00:00+08:00","end":"2026-12-26T23:59:59+08:00","minPoint":0},
                        {"start":"2026-12-25T00:00:00+08:00","end":"2026-12-25T23:59:59+08:00","minPoint":44}
                      ]
                    }
                  }
                }
                """;
        Instant day25 = Instant.parse("2026-12-25T04:00:00Z");
        Map<String, Boolean> features = FeatureSignUtil.evaluateFeatures(
                rules, "alice", 10, new ArrayList<>(), day25);
        // 两条都命中时靠后的 44 覆盖前面的 0
        assertEquals(Boolean.FALSE, features.get("webshop"));

        Instant day24 = Instant.parse("2026-12-24T04:00:00Z");
        Map<String, Boolean> day24Features = FeatureSignUtil.evaluateFeatures(
                rules, "alice", 0, new ArrayList<>(), day24);
        assertEquals(Boolean.TRUE, day24Features.get("webshop"));
    }

    @Test
    void requiredPointsFollowActivePromotion() {
        Map<String, Integer> before = FeatureSignUtil.evaluateRequiredPoints(RULES, BEFORE_CHRISTMAS);
        assertEquals(88, before.get("webshop"));
        assertEquals(44, before.get("boss_operations"));

        Map<String, Integer> during = FeatureSignUtil.evaluateRequiredPoints(RULES, DURING_CHRISTMAS);
        assertEquals(0, during.get("webshop"));
        assertEquals(22, during.get("boss_operations"));

        Map<String, Integer> after = FeatureSignUtil.evaluateRequiredPoints(RULES, AFTER_CHRISTMAS);
        assertEquals(88, after.get("webshop"));
        assertEquals(44, after.get("boss_operations"));
    }

    @Test
    void promotionCanReopenDisabledModule() {
        String rules = """
                {
                  "defaultVisible": true,
                  "disabledModules": ["event_only"],
                  "features": {
                    "event_only": {
                      "minPoint": -1,
                      "promotions": [
                        {"name":"限时开放","start":"2026-12-24T00:00:00+08:00","end":"2026-12-26T23:59:59+08:00","minPoint":0}
                      ]
                    }
                  }
                }
                """;
        List<String> duringDisabled = new ArrayList<>();
        Map<String, Boolean> during = FeatureSignUtil.evaluateFeatures(
                rules, "alice", 0, duringDisabled, DURING_CHRISTMAS);
        assertEquals(Boolean.TRUE, during.get("event_only"));
        assertTrue(duringDisabled.isEmpty());

        List<String> afterDisabled = new ArrayList<>();
        Map<String, Boolean> after = FeatureSignUtil.evaluateFeatures(
                rules, "alice", 0, afterDisabled, AFTER_CHRISTMAS);
        assertEquals(Boolean.FALSE, after.get("event_only"));
        assertEquals(List.of("event_only"), afterDisabled);
    }

    @Test
    void malformedPromotionIsIgnoredAndFallsBackToBasePoint() {
        String rules = """
                {
                  "features": {
                    "webshop": {
                      "minPoint": 88,
                      "promotions": [
                        {"start":"2026-12-24T00:00:00+08:00","end":"2026-12-26T23:59:59+08:00"},
                        {"start":"bad-time","end":"2026-12-26T23:59:59+08:00","minPoint":0}
                      ]
                    }
                  }
                }
                """;
        Map<String, Boolean> features = FeatureSignUtil.evaluateFeatures(
                rules, "alice", 0, new ArrayList<>(), DURING_CHRISTMAS);
        assertEquals(Boolean.FALSE, features.get("webshop"));
    }

    @Test
    void validateRulesAcceptsValidPromotions() {
        assertNull(FeatureSignUtil.validateRules(RULES));
    }

    @Test
    void validateRulesRejectsBadPromotions() {
        String badTime = """
                {"features":{"webshop":{"minPoint":88,"promotions":[
                  {"start":"not-a-time","end":"2026-12-26 23:59:59","minPoint":0}]}}}
                """;
        assertNotNull(FeatureSignUtil.validateRules(badTime));
        assertTrue(FeatureSignUtil.validateRules(badTime).contains("时间格式"));

        String reversed = """
                {"features":{"webshop":{"minPoint":88,"promotions":[
                  {"start":"2026-12-26 23:59:59","end":"2026-12-24 00:00:00","minPoint":0}]}}}
                """;
        assertNotNull(FeatureSignUtil.validateRules(reversed));
        assertTrue(FeatureSignUtil.validateRules(reversed).contains("开始时间"));

        String notArray = """
                {"features":{"webshop":{"minPoint":88,"promotions":{"start":"2026-12-24","end":"2026-12-26","minPoint":0}}}}
                """;
        assertNotNull(FeatureSignUtil.validateRules(notArray));

        String badPoint = """
                {"features":{"webshop":{"minPoint":88,"promotions":[
                  {"start":"2026-12-24 00:00:00","end":"2026-12-26 23:59:59","minPoint":"free"}]}}}
                """;
        assertNotNull(FeatureSignUtil.validateRules(badPoint));

        String tooLow = """
                {"features":{"webshop":{"minPoint":88,"promotions":[
                  {"start":"2026-12-24 00:00:00","end":"2026-12-26 23:59:59","minPoint":-2}]}}}
                """;
        assertNotNull(FeatureSignUtil.validateRules(tooLow));
    }

    @Test
    void featureKeysStillExtractedWithPromotions() {
        List<String> keys = FeatureSignUtil.extractFeatureKeys(RULES);
        assertTrue(keys.contains("webshop"));
        assertTrue(keys.contains("boss_operations"));
        assertFalse(keys.isEmpty());
    }
}
