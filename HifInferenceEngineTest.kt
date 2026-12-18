package com.gakumas.hifoverlay

import org.junit.Assert.assertEquals
import org.junit.Test

class HifInferenceEngineTest {

    @Test
    fun dec2026ReinforcementS5SanityCheck() {
        // totalStats=6607 (13214), star=1335 (floor(10012.5)=10012), max R1+R2-2000 (10900)
        // normalEval = 13214 + 10012 + 10900 = 34126
        // Dec 2026 = floor(34126 * 0.83 + 6677) = 35001 (S5!)
        val result = HifInferenceEngine.calculateEvaluation(
            totalStats = 6607,
            star = 1335,
            rawR1Score = 1_500_000,
            r2Score = 2_500_000,
            mode = HifMode.DEC_2026_REINFORCEMENT
        )
        assertEquals(34_126, result.normalEval)
        assertEquals(35_001, result.finalEval)
        assertEquals("S5", result.rankLabel)
    }

    @Test
    fun exactRankThresholdsCheck() {
        assertEquals("S5", HifInferenceEngine.resolveRank(35_000))
        assertEquals("S4+", HifInferenceEngine.resolveRank(30_000))
        assertEquals("S4", HifInferenceEngine.resolveRank(26_000))
        assertEquals("SSS+", HifInferenceEngine.resolveRank(23_000))
        assertEquals("SSS", HifInferenceEngine.resolveRank(20_000))
        assertEquals("SS+", HifInferenceEngine.resolveRank(18_000))
        assertEquals("SS", HifInferenceEngine.resolveRank(16_000))
        assertEquals("S+", HifInferenceEngine.resolveRank(14_500))
        assertEquals("S", HifInferenceEngine.resolveRank(13_000))
        assertEquals("A+ 이하", HifInferenceEngine.resolveRank(12_999))
    }

    @Test
    fun counselingDiscountMultiplicativeFloorCheck() {
        // 140 * 0.7 (HIF 30%) * 0.7 (SALE 30%) * 0.5 (Pouch 50%) = 34.3 -> 34
        val saleDrink = HifInferenceEngine.calculateDiscountedPrice(
            basePrice = 140,
            isSale = true,
            isDrink = true,
            hasPouchDrinkDiscount = true
        )
        assertEquals(34, saleDrink)

        // 140 * 0.7 * 0.5 = 49
        val normalDrink = HifInferenceEngine.calculateDiscountedPrice(
            basePrice = 140,
            isSale = false,
            isDrink = true,
            hasPouchDrinkDiscount = true
        )
        assertEquals(49, normalDrink)
    }

    @Test
    fun postExamStaminaRecoveryBonusCheck() {
        // maxStamina = 72 -> floor(72 * 0.5) = 36 -> floor(36 * 1.15) = floor(41.4) = 41
        assertEquals(41, HifInferenceEngine.postExamStaminaRecovery(72))
        // maxStamina = 40 -> floor(40 * 0.5) = 20 -> floor(20 * 1.15) = 23
        assertEquals(23, HifInferenceEngine.postExamStaminaRecovery(40))
    }

    @Test
    fun spRateProbabilityCheck() {
        assertEquals(43.0, HifInferenceEngine.allEightSpProbabilityPct(80), 0.1)
        assertEquals(66.0, HifInferenceEngine.allEightSpProbabilityPct(85), 0.1)
        assertEquals(100.0, HifInferenceEngine.allEightSpProbabilityPct(90), 0.1)
    }
}
