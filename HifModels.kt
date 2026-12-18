package com.gakumas.hifoverlay

enum class HifMode(val id: String, val labelKo: String) {
    NORMAL("NORMAL", "일반 H.I.F"),
    DEC_2026_REINFORCEMENT("DEC_2026_REINFORCEMENT", "2026년 12월 강화월간")
}

enum class HifPhase(val labelKo: String, val maxDays: Int, val statCap: Int) {
    SELECTION("선발(Selection)", 20, 3000),
    FINALS("결선(Finals)", 7, 3200)
}

enum class StatType(val labelKo: String) {
    VO("Vo"),
    DA("Da"),
    VI("Vi")
}

data class ModeConfig(
    val id: String,
    val nameKo: String,
    val selectionDays: Int,
    val finalsDays: Int,
    val selectionCap: Int,
    val finalsCap: Int,
    val evalMultiplier: Double,
    val evalOffset: Double,
    val recommendedEffects: List<String>,
    val bonusIdols: List<String>
)

data class IdolProfile(
    val id: String,
    val nameKo: String,
    val type: String,
    val voFocus: Double,
    val daFocus: Double,
    val viFocus: Double,
    val primaryStat: StatType,
    val secondaryStat: StatType,
    val defaultArchetypeId: String,
    val altArchetypeIds: List<String>,
    val topPIdols: List<String>,
    val uniqueMechanic: String,
    val primasteraLegendNote: String,
    val bestPouch: String,
    val altPouch: String,
    val trapWarning: String
)

data class ArchetypeProfile(
    val id: String,
    val nameKo: String,
    val plan: String,
    val coreSkills: List<String>,
    val customPriority: List<String>,
    val recommendedDrinks: List<String>,
    val intervalTarget: Int
)

data class SupportCard(
    val id: String,
    val nameKo: String,
    val rarity: String,
    val stat: StatType,
    val spRate: Int,
    val tags: List<String>,
    val stageCount: Int,
    val baseScore: Int,
    val archetypes: List<String>
)

data class PouchInfo(
    val id: String,
    val nameKo: String,
    val effectKo: String
)

data class DrinkInfo(
    val id: String,
    val nameKo: String,
    val basePrice: Int,
    val tags: List<String>
)

data class OcrAliasMap(
    val idols: Map<String, String>,
    val actions: Map<String, String>,
    val stats: Map<String, String>,
    val drinks: Map<String, String>,
    val pouches: Map<String, String>,
    val shopKeywords: Map<String, String>
)

data class HifDatabase(
    val schemaVersion: String,
    val modeConfigs: Map<HifMode, ModeConfig>,
    val idols: List<IdolProfile>,
    val archetypes: List<ArchetypeProfile>,
    val supports: List<SupportCard>,
    val pouches: List<PouchInfo>,
    val drinks: List<DrinkInfo>,
    val ocrAliases: OcrAliasMap
)

data class RunState(
    val mode: HifMode = HifMode.NORMAL,
    val phase: HifPhase = HifPhase.SELECTION,
    val day: Int = 1,
    val idolId: String = "lilja",
    val archetypeId: String = "logic_motivation",
    val pLv: Int = 80,
    val affection: Int = 37,
    val stamina: Int = 40,
    val maxStamina: Int = 40,
    val ppt: Int = 260,
    val vo: Int = 100,
    val da: Int = 100,
    val vi: Int = 100,
    val star: Int = 800,
    val rawR1Score: Int = 1200000,
    val r2Score: Int = 1800000,
    val deckCardCount: Int = 18,
    val spPublicLessonsDone: Int = 0,
    val classesDone: Int = 0,
    val supportSpRatePct: Int = 80,
    val isSaleActive: Boolean = false,
    val hasPouchDrinkDiscount: Boolean = true,
    val lastOcrSummary: String = "수동 입력 대기 중"
)

data class EvaluationResult(
    val totalStats: Int,
    val statEval: Int,
    val starEval: Int,
    val r1Eval: Int,
    val r2Eval: Int,
    val normalEval: Int,
    val finalEval: Int,
    val rankLabel: String
)

data class ProjectionResult(
    val allEightSpProbabilityPct: Double,
    val spEfficiencyWarning: String?,
    val avgStatsTotal: Int,
    val upsideStatsTotal: Int,
    val avgEval: EvaluationResult,
    val upsideEval: EvaluationResult,
    val ssrChainNote: String
)

data class DeckRecommendation(
    val idol: IdolProfile,
    val archetype: ArchetypeProfile,
    val recommendedSupports: List<SupportCard>,
    val bestPouch: String,
    val coreSkills: List<String>,
    val drinkPriorities: List<String>,
    val lessonPlanSummary: String,
    val trapWarning: String
)

data class ChoiceRecommendation(
    val titleKo: String,
    val priorityBadge: String,
    val actionLines: List<String>,
    val discountPreview: String,
    val postExamRecoveryPreview: String,
    val intervalGuardWarning: String?,
    val projection: ProjectionResult
)
