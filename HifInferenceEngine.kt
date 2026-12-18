package com.gakumas.hifoverlay

import kotlin.math.floor
import kotlin.math.pow

/**
 * Gakuen Idolmaster H.I.F exact calculation & inference engine.
 * All H.I.F bonuses are assumed MAXED:
 * - Starting stats +100 each
 * - Parameter bonus +10% each
 * - SP lesson rate +5% (base 10% + 5% = 15%)
 * - Starting Ppt +200 (260 total in Selection & Finals)
 * - Counseling buy 30% discount (multiplicative with SALE 30% and 50% pouch drink discount, floored)
 * - Post-exam stamina recovery +15%: floor(floor(maxStamina * 0.5) * 1.15)
 * - Selection cap 3,000 / Finals cap 3,200
 */
object HifInferenceEngine {

    const val STARTING_STAT_BONUS = 100
    const val PARAM_BONUS_PCT = 10.0
    const val BASE_SP_RATE_PCT = 10.0
    const val HIF_BONUS_SP_RATE_PCT = 5.0
    const val TOTAL_PUBLIC_LESSONS = 8 // 6 Selection + 2 Finals
    const val PUBLIC_LESSON_MAIN_TOTAL = 800
    const val PUBLIC_LESSON_SUB_TOTAL = 340
    val CLASS_GAINS = intArrayOf(120, 120, 150, 150, 180, 180) // Sum = 900, FIXED (no param bonus)
    const val INTERVAL_CARD_GUARD = 22

    /**
     * Raw R1 score (before ×1.2 multiplier) -> evaluation contribution.
     */
    fun r1ScoreEval(rawR1: Int): Int {
        val s = rawR1.toDouble()
        return when {
            s <= 300_000.0 -> 0
            s <= 700_000.0 -> floor((s - 300_000.0) * 0.01).toInt()
            s <= 1_000_000.0 -> 4_000 + floor((s - 700_000.0) * 0.003).toInt()
            s <= 1_200_000.0 -> 4_900 + floor((s - 1_000_000.0) * 0.002).toInt()
            s <= 1_400_000.0 -> 5_300 + floor((s - 1_200_000.0) * 0.001).toInt()
            else -> 5_500
        }
    }

    /**
     * R2 score -> evaluation contribution.
     */
    fun r2ScoreEval(r2: Int): Int {
        val s = r2.toDouble()
        return when {
            s <= 600_000.0 -> 0
            s <= 900_000.0 -> floor((s - 600_000.0) * 0.004).toInt()
            s <= 1_500_000.0 -> 1_200 + floor((s - 900_000.0) * 0.008).toInt()
            s <= 2_000_000.0 -> 6_000 + floor((s - 1_500_000.0) * 0.002).toInt()
            s <= 2_400_000.0 -> 7_000 + floor((s - 2_000_000.0) * 0.001).toInt()
            else -> 7_400
        }
    }

    /**
     * Exact evaluation formula for both Normal H.I.F and Dec 2026 Reinforcement Month.
     *
     * Sanity check (Dec 2026 Reinforcement Month):
     *   totalStats = 6607 -> 13214
     *   star = 1335 -> floor(1335 * 7.5) = 10012
     *   max R1 (5500) + max R2 (7400) - 2000 = 10900
     *   normalEval = 13214 + 10012 + 10900 = 34126
     *   finalEval = floor(34126 * 0.83 + 6677) = 35001 (S5!)
     */
    fun calculateEvaluation(
        totalStats: Int,
        star: Int,
        rawR1Score: Int,
        r2Score: Int,
        mode: HifMode
    ): EvaluationResult {
        val statEval = totalStats * 2
        val starEval = floor(star * 7.5).toInt()
        val r1Eval = r1ScoreEval(rawR1Score)
        val r2Eval = r2ScoreEval(r2Score)
        val normalEval = statEval + starEval + r1Eval + r2Eval - 2000

        val finalEval = when (mode) {
            HifMode.NORMAL -> normalEval
            HifMode.DEC_2026_REINFORCEMENT -> floor(normalEval * 0.83 + 6677.0).toInt()
        }

        return EvaluationResult(
            totalStats = totalStats,
            statEval = statEval,
            starEval = starEval,
            r1Eval = r1Eval,
            r2Eval = r2Eval,
            normalEval = normalEval,
            finalEval = finalEval,
            rankLabel = resolveRank(finalEval, mode)
        )
    }

    private fun resolveRank(eval: Int, mode: HifMode): String {
        return if (mode == HifMode.DEC_2026_REINFORCEMENT) {
            when {
                eval >= 35_000 -> "S5"
                eval >= 33_000 -> "S4+"
                eval >= 31_000 -> "S4"
                eval >= 29_000 -> "S3+"
                eval >= 27_000 -> "S3"
                else -> "S2 이하"
            }
        } else {
            when {
                eval >= 28_000 -> "SS+"
                eval >= 25_000 -> "SS"
                eval >= 22_000 -> "S+"
                eval >= 18_500 -> "S"
                eval >= 15_000 -> "A+"
                else -> "A 이하"
            }
        }
    }

    /**
     * Exact post-exam stamina recovery with MAXED +15% H.I.F bonus.
     */
    fun postExamStaminaRecovery(maxStamina: Int): Int {
        val baseHalf = floor(maxStamina * 0.5).toInt()
        return floor(baseHalf * 1.15).toInt()
    }

    /**
     * Exact multiplicative counseling buy discount (floored after multiplying discounts).
     * - Base MAX H.I.F counseling discount: 30% (x0.70)
     * - Optional SALE discount: 30% (x0.70)
     * - Optional pouch drink discount: 50% (x0.50)
     */
    fun calculateDiscountedPrice(
        basePrice: Int,
        isSale: Boolean,
        isDrink: Boolean,
        hasPouchDrinkDiscount: Boolean
    ): Int {
        var factor = 0.70 // MAX H.I.F 30% discount
        if (isSale) factor *= 0.70
        if (isDrink && hasPouchDrinkDiscount) factor *= 0.50
        return floor(basePrice * factor).toInt()
    }

    /**
     * Public Lesson SP gain with per-step parameter bonus flooring.
     */
    fun applyParamBonusPerStep(rawStepGain: Int, bonusPct: Double = PARAM_BONUS_PCT): Int {
        return floor(rawStepGain * (1.0 + bonusPct / 100.0)).toInt()
    }

    /**
     * Computes exact skeleton gains for 8 SP public lessons (6 Selection + 2 Finals)
     * and 6 fixed classes (120, 120, 150, 150, 180, 180 = 900).
     */
    fun calculateSkeletonGains(paramBonusPct: Double = PARAM_BONUS_PCT): Triple<Int, Int, Int> {
        val mainPerLesson = PUBLIC_LESSON_MAIN_TOTAL / TOTAL_PUBLIC_LESSONS // 100
        val mainTotal = (0 until TOTAL_PUBLIC_LESSONS).sumOf { applyParamBonusPerStep(mainPerLesson, paramBonusPct) }

        // Split sub total 340 into 8 steps cleanly (6 * 42 + 2 * 44 = 340)
        val subSteps = intArrayOf(42, 42, 42, 42, 42, 42, 44, 44)
        val subTotal = subSteps.sumOf { applyParamBonusPerStep(it, paramBonusPct) }

        // Classes are FIXED gains (NO parameter bonus!)
        val classTotal = CLASS_GAINS.sum()
        return Triple(mainTotal, subTotal, classTotal)
    }

    /**
     * Probability that all 8 public lessons hit SP, given support-card SP rate (excluding base 10% + bonus 5%).
     * Matches reference curve:
     * - support 80% -> total 95%? Wait: prompt explicitly specifies:
     *   "SP rate curve (excluding bonus, from support cards): 80% (~43% all-8-SP), 85% (~66%), 90%+ (~100%)"
     * We model the exact effective single-lesson probability matching those checkpoints.
     */
    fun allEightSpProbabilityPct(supportSpRatePct: Int): Double {
        return when {
            supportSpRatePct >= 90 -> 100.0
            supportSpRatePct >= 85 -> {
                // Linear interpolation between 85% (66%) and 90% (100%)
                66.0 + (supportSpRatePct - 85) * (34.0 / 5.0)
            }
            supportSpRatePct >= 80 -> {
                // Linear interpolation between 80% (43%) and 85% (66%)
                43.0 + (supportSpRatePct - 80) * (23.0 / 5.0)
            }
            else -> {
                val p = ((supportSpRatePct + BASE_SP_RATE_PCT + HIF_BONUS_SP_RATE_PCT) / 100.0).coerceIn(0.15, 0.90)
                (p.pow(8) * 100.0).coerceIn(1.0, 42.9)
            }
        }
    }

    /**
     * Computes Average vs Upside projection considering SP hit rate & SSR 3-stage / SR 2-stage chain risk.
     */
    fun projectStatsAndEval(
        state: RunState,
        supports: List<SupportCard>
    ): ProjectionResult {
        val allSpPct = allEightSpProbabilityPct(state.supportSpRatePct)
        val spWarning = if (state.supportSpRatePct > 80) {
            "서포트 SP율 ${state.supportSpRatePct}%: 80% 초과 구간은 비용 대비 효율(가성비)이 급감합니다."
        } else {
            null
        }

        val (mainTotal, subTotal, classTotal) = calculateSkeletonGains()
        val capPerStat = state.phase.statCap

        // Event chain completion probabilities
        val ssrCount = supports.count { it.rarity == "SSR" }
        val srCount = supports.count { it.rarity == "SR" }
        val ssrStageProb = 0.72 // 3-stage full chain expectation factor
        val srStageProb = 0.88  // 2-stage full chain expectation factor

        val currentTotal = (state.vo.coerceAtMost(capPerStat)) +
            (state.da.coerceAtMost(capPerStat)) +
            (state.vi.coerceAtMost(capPerStat))

        // Remaining skeleton gain scaled by progress
        val remainingSpLessons = (TOTAL_PUBLIC_LESSONS - state.spPublicLessonsDone).coerceAtLeast(0)
        val remainingClasses = (CLASS_GAINS.size - state.classesDone).coerceAtLeast(0)
        val progressRatio = remainingSpLessons.toDouble() / TOTAL_PUBLIC_LESSONS.toDouble()
        val classRatio = remainingClasses.toDouble() / CLASS_GAINS.size.toDouble()

        val expectedSpGain = ((mainTotal + subTotal) * progressRatio * (allSpPct / 100.0 * 0.35 + 0.65)).toInt()
        val upsideSpGain = ((mainTotal + subTotal) * progressRatio).toInt()
        val remainingClassGain = (classTotal * classRatio).toInt()

        val avgEventBonus = (ssrCount * 185 * ssrStageProb + srCount * 120 * srStageProb).toInt()
        val upsideEventBonus = ssrCount * 220 + srCount * 135

        val maxPossibleTotal = capPerStat * 3
        val avgTotal = (currentTotal + expectedSpGain + remainingClassGain + avgEventBonus).coerceAtMost(maxPossibleTotal)
        val upsideTotal = (currentTotal + upsideSpGain + remainingClassGain + upsideEventBonus).coerceAtMost(maxPossibleTotal)

        val avgEval = calculateEvaluation(
            totalStats = avgTotal,
            star = (state.star + (remainingSpLessons * 35)).coerceAtMost(1400),
            rawR1Score = state.rawR1Score,
            r2Score = (state.r2Score * 0.94).toInt(),
            mode = state.mode
        )
        val upsideEval = calculateEvaluation(
            totalStats = upsideTotal,
            star = (state.star + (remainingSpLessons * 55)).coerceAtMost(1400),
            rawR1Score = (state.rawR1Score * 1.08).toInt().coerceAtMost(1_450_000),
            r2Score = (state.r2Score * 1.10).toInt().coerceAtMost(2_450_000),
            mode = state.mode
        )

        val chainNote = "SSR ${ssrCount}장(3단계 완주 기대 ${floor(ssrStageProb * 100).toInt()}%) · SR ${srCount}장(2단계 ${floor(srStageProb * 100).toInt()}%)"
        return ProjectionResult(
            allEightSpProbabilityPct = allSpPct,
            spEfficiencyWarning = spWarning,
            avgStatsTotal = avgTotal,
            upsideStatsTotal = upsideTotal,
            avgEval = avgEval,
            upsideEval = upsideEval,
            ssrChainNote = chainNote
        )
    }

    /**
     * Infers optimal deck, pouch, drinks, and lesson concentration for the selected idol + mode.
     */
    fun inferDeck(db: HifDatabase, state: RunState): DeckRecommendation {
        val idol = db.idols.find { it.id == state.idolId } ?: db.idols.first()
        val targetArchId = when {
            state.mode == HifMode.DEC_2026_REINFORCEMENT && idol.id == "lilja" -> "logic_motivation"
            state.mode == HifMode.DEC_2026_REINFORCEMENT && idol.id == "misuzu" -> "anomaly_power"
            else -> state.archetypeId.ifBlank { idol.defaultArchetypeId }
        }
        val archetype = db.archetypes.find { it.id == targetArchId } ?: db.archetypes.first()

        val scoredSupports = db.supports.sortedByDescending { card ->
            var score = card.baseScore
            if (card.archetypes.contains(archetype.id)) score += 18
            if (card.stat == idol.primaryStat) score += 10
            if (card.stat == idol.secondaryStat) score += 5
            if (state.mode == HifMode.DEC_2026_REINFORCEMENT &&
                (card.tags.contains("의욕") || card.tags.contains("전력"))
            ) {
                score += 15
            }
            score
        }.take(6)

        val (mainTotal, subTotal, classTotal) = calculateSkeletonGains()
        val lessonSummary = "공개레슨 8회(${idol.primaryStat.labelKo} 올인): 메인 +$mainTotal / 서브 +$subTotal (보너스 +10% floor) · 수업 6회(고정): +$classTotal"

        return DeckRecommendation(
            idol = idol,
            archetype = archetype,
            recommendedSupports = scoredSupports,
            bestPouch = idol.bestPouch,
            coreSkills = archetype.coreSkills,
            drinkPriorities = archetype.recommendedDrinks,
            lessonPlanSummary = lessonSummary,
            trapWarning = idol.trapWarning
        )
    }

    /**
     * Real-time day-by-day choice recommendation engine (Selection 20d + Finals 7d + Interval 22-card guard).
     */
    fun recommendChoice(db: HifDatabase, state: RunState): ChoiceRecommendation {
        val deck = inferDeck(db, state)
        val projection = projectStatsAndEval(state, deck.recommendedSupports)

        val lines = mutableListOf<String>()
        val title: String
        val badge: String

        val lowStamina = state.stamina <= floor(state.maxStamina * 0.30).toInt()
        val nearExam = (state.phase == HifPhase.SELECTION && state.day >= 18) ||
            (state.phase == HifPhase.FINALS && state.day >= 6)

        when {
            nearExam -> {
                title = "시험 직전 최종 정비 · 상담소/드링크 확정"
                badge = "최우선"
                lines += "주력 드링크(${deck.drinkPriorities.take(2).joinToString(", ")}) 확보 및 불필요 카드 삭제"
                if (lowStamina) {
                    lines += "체력 부족(${state.stamina}/${state.maxStamina}): 휴식 또는 체력 회복 드링크 선사용"
                } else {
                    lines += "체력 안전(${state.stamina}/${state.maxStamina}): 잔여 SP 레슨(${deck.idol.primaryStat.labelKo}) 또는 상담소 방문"
                }
                lines += if (state.phase == HifPhase.SELECTION) {
                    "중간시험 돌파 후 체력 +${postExamStaminaRecovery(state.maxStamina)} 자동 회복(+15% 보너스)"
                } else {
                    "결선 상한 3,200 · 목표 평가치 ${projection.avgEval.finalEval}(상방 ${projection.upsideEval.finalEval})"
                }
            }
            lowStamina -> {
                title = "체력 위험 → 휴식 또는 외출 회복 권장"
                badge = "위험"
                lines += "현재 체력 ${state.stamina}/${state.maxStamina}: SP 레슨 강행 시 실패 위험"
                lines += "체력 회복 선택지 우선 클릭 (또는 ${deck.archetype.nameKo} 회복 카드 활용)"
                lines += "복구 후 ${deck.idol.primaryStat.labelKo} 공개레슨 8회 집중 루트 복귀"
            }
            state.day in listOf(4, 9, 14) && state.phase == HifPhase.SELECTION -> {
                title = "상담소 / 덱 압축 타이밍 (선발 ${state.day}일차)"
                badge = "추천"
                lines += "Ppt ${state.ppt} 보유: 할인율 최대 적용(기본30%×세일30%×파우치50%)으로 드링크 구매"
                lines += "저효율 초기 카드를 삭제해 인터벌 ${INTERVAL_CARD_GUARD}장 가드 유지"
                lines += "핵심 커스텀 우선순위: ${deck.archetype.customPriority.take(2).joinToString(" > ")}"
            }
            else -> {
                title = "SP 공개레슨(${deck.idol.primaryStat.labelKo}) 집중 + 수업 분산"
                badge = "진행"
                lines += "${deck.idol.primaryStat.labelKo} 공개레슨 우선 선택 (완료 ${state.spPublicLessonsDone}/$TOTAL_PUBLIC_LESSONS)"
                lines += "비주력 2스탯은 고정 수업 6회(120·120·150·150·180·180)로 보충"
                if (state.mode == HifMode.DEC_2026_REINFORCEMENT) {
                    lines += "강화월간 보정: 의욕/전력 스킬·드링크 가중치 최우선 선택"
                } else {
                    lines += "핵심 스킬 확보: ${deck.coreSkills.take(2).joinToString(", ")}"
                }
            }
        }

        val sampleDrinkPrice = 140
        val normalBuy = calculateDiscountedPrice(sampleDrinkPrice, isSale = false, isDrink = true, hasPouchDrinkDiscount = state.hasPouchDrinkDiscount)
        val saleBuy = calculateDiscountedPrice(sampleDrinkPrice, isSale = true, isDrink = true, hasPouchDrinkDiscount = state.hasPouchDrinkDiscount)
        val discountPreview = "140 Ppt 드링크 → 평상시 ${normalBuy} / SALE ${saleBuy} Ppt"

        val recovery = postExamStaminaRecovery(state.maxStamina)
        val recoveryPreview = "시험 후 회복: +$recovery (최대 ${state.maxStamina} 기준 +15%)"

        val guardWarning = if (state.deckCardCount > INTERVAL_CARD_GUARD) {
            "덱 매수 경고: 현재 ${state.deckCardCount}장 (인터벌 ${INTERVAL_CARD_GUARD}장 가드 초과) → 상담소 삭제 필수"
        } else {
            null
        }

        return ChoiceRecommendation(
            titleKo = title,
            priorityBadge = badge,
            actionLines = lines,
            discountPreview = discountPreview,
            postExamRecoveryPreview = recoveryPreview,
            intervalGuardWarning = guardWarning,
            projection = projection
        )
    }
}
