package com.gakumas.hifoverlay

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

data class OcrParseResult(
    val detectedMode: HifMode?,
    val detectedIdolId: String?,
    val detectedIdolNameKo: String?,
    val detectedActionsKo: List<String>,
    val detectedDrinksKo: List<String>,
    val isSaleDetected: Boolean,
    val detectedStamina: Pair<Int, Int>?,
    val detectedPpt: Int?,
    val detectedDay: Int?,
    val summaryKo: String
)

/**
 * On-device OCR analyzer using Google ML Kit Japanese Text Recognition v2 (with Latin fallback).
 * Maps Japanese screenshot text strictly through hif_db.json aliases to Korean names.
 */
class OcrAnalyzer(private val db: HifDatabase) {

    private val japaneseRecognizer = TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
    private val latinRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    fun analyzeBitmap(bitmap: Bitmap, onResult: (OcrParseResult) -> Unit) {
        val image = InputImage.fromBitmap(bitmap, 0)
        japaneseRecognizer.process(image)
            .addOnSuccessListener { jpResult ->
                val jpText = jpResult.text.orEmpty()
                if (jpText.isBlank()) {
                    latinRecognizer.process(image)
                        .addOnSuccessListener { latResult ->
                            onResult(parseRawText(latResult.text.orEmpty()))
                        }
                        .addOnFailureListener {
                            onResult(emptyResult("OCR 인식 실패"))
                        }
                } else {
                    onResult(parseRawText(jpText))
                }
            }
            .addOnFailureListener {
                onResult(emptyResult("일본어 OCR 처리 실패"))
            }
    }

    fun parseRawText(rawText: String): OcrParseResult {
        val normalized = rawText.replace(" ", "").replace("　", "")

        val detectedMode = if (normalized.contains("強化月間") || normalized.contains("강화월간")) {
            HifMode.DEC_2026_REINFORCEMENT
        } else {
            null
        }

        // Idol matching (Japanese aliases + Korean names)
        var detectedIdolNameKo: String? = null
        var detectedIdolId: String? = null
        for ((jpAlias, koName) in db.ocrAliases.idols) {
            if (normalized.contains(jpAlias) || normalized.contains(koName.replace(" ", ""))) {
                detectedIdolNameKo = koName
                detectedIdolId = db.idols.find { it.nameKo == koName }?.id
                break
            }
        }

        // Action keywords
        val detectedActions = mutableListOf<String>()
        for ((jpAlias, koName) in db.ocrAliases.actions) {
            if (normalized.contains(jpAlias) || normalized.contains(koName)) {
                if (!detectedActions.contains(koName)) detectedActions.add(koName)
            }
        }

        // Drink keywords
        val detectedDrinks = mutableListOf<String>()
        for ((jpAlias, koName) in db.ocrAliases.drinks) {
            if (normalized.contains(jpAlias) || normalized.contains(koName.replace(" ", ""))) {
                if (!detectedDrinks.contains(koName)) detectedDrinks.add(koName)
            }
        }

        // Sale detection
        val isSale = db.ocrAliases.shopKeywords.keys.any { normalized.contains(it, ignoreCase = true) }

        // Stamina e.g. 42/72
        val staminaRegex = Regex("""(\d{1,2})/(\d{2,3})""")
        val staminaMatch = staminaRegex.find(rawText)
        val detectedStamina = staminaMatch?.let {
            val cur = it.groupValues[1].toIntOrNull()
            val max = it.groupValues[2].toIntOrNull()
            if (cur != null && max != null && max in 40..120 && cur <= max) cur to max else null
        }

        // Ppt e.g. 260Ppt or 260 pt
        val pptRegex = Regex("""(\d{2,4})\s*(?:Ppt|Pt|P포인트|pt)""", RegexOption.IGNORE_CASE)
        val detectedPpt = pptRegex.find(rawText)?.groupValues?.get(1)?.toIntOrNull()

        // Day e.g. 12日目 / 残り8日 / 12일차
        val dayRegex = Regex("""(\d{1,2})\s*(?:日目|일차|일)""")
        val detectedDay = dayRegex.find(rawText)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..20 }

        val parts = mutableListOf<String>()
        detectedIdolNameKo?.let { parts += "아이돌:$it" }
        detectedMode?.let { parts += "모드:${it.labelKo}" }
        detectedStamina?.let { parts += "체력:${it.first}/${it.second}" }
        detectedPpt?.let { parts += "Ppt:$it" }
        detectedDay?.let { parts += "${it}일차" }
        if (detectedActions.isNotEmpty()) parts += "선택지:${detectedActions.take(2).joinToString("/")}"
        if (isSale) parts += "SALE 감지"

        val summary = if (parts.isEmpty()) {
            "인식된 키워드 없음 (수동 버튼 사용)"
        } else {
            parts.joinToString(" · ")
        }

        return OcrParseResult(
            detectedMode = detectedMode,
            detectedIdolId = detectedIdolId,
            detectedIdolNameKo = detectedIdolNameKo,
            detectedActionsKo = detectedActions,
            detectedDrinksKo = detectedDrinks,
            isSaleDetected = isSale,
            detectedStamina = detectedStamina,
            detectedPpt = detectedPpt,
            detectedDay = detectedDay,
            summaryKo = summary
        )
    }

    private fun emptyResult(msg: String) = OcrParseResult(
        detectedMode = null,
        detectedIdolId = null,
        detectedIdolNameKo = null,
        detectedActionsKo = emptyList(),
        detectedDrinksKo = emptyList(),
        isSaleDetected = false,
        detectedStamina = null,
        detectedPpt = null,
        detectedDay = null,
        summaryKo = msg
    )

    fun close() {
        try {
            japaneseRecognizer.close()
        } catch (_: Exception) {
        }
        try {
            latinRecognizer.close()
        } catch (_: Exception) {
        }
    }
}
