package com.gakumas.hifoverlay

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object HifDatabaseRepository {

    @Volatile
    private var cachedDb: HifDatabase? = null

    fun load(context: Context): HifDatabase {
        cachedDb?.let { return it }
        synchronized(this) {
            cachedDb?.let { return it }
            val jsonString = context.assets.open("hif_db.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parsed = parseJson(jsonString)
            cachedDb = parsed
            return parsed
        }
    }

    private fun parseJson(raw: String): HifDatabase {
        val root = JSONObject(raw)
        val schemaVersion = root.optString("schemaVersion", "2026.12.1")

        val modeObj = root.getJSONObject("modeConfigs")
        val modeConfigs = mutableMapOf<HifMode, ModeConfig>()
        HifMode.values().forEach { mode ->
            val m = modeObj.getJSONObject(mode.id)
            modeConfigs[mode] = ModeConfig(
                id = m.getString("id"),
                nameKo = m.getString("nameKo"),
                selectionDays = m.getInt("selectionDays"),
                finalsDays = m.getInt("finalsDays"),
                selectionCap = m.getInt("selectionCap"),
                finalsCap = m.getInt("finalsCap"),
                evalMultiplier = m.getDouble("evalMultiplier"),
                evalOffset = m.getDouble("evalOffset"),
                recommendedEffects = m.optJSONArray("recommendedEffects").toStringList(),
                bonusIdols = m.optJSONArray("bonusIdols").toStringList()
            )
        }

        val idolsArr = root.getJSONArray("idols")
        val idols = buildList {
            for (i in 0 until idolsArr.length()) {
                val o = idolsArr.getJSONObject(i)
                val focus = o.getJSONObject("statFocus")
                add(
                    IdolProfile(
                        id = o.getString("id"),
                        nameKo = o.getString("nameKo"),
                        type = o.getString("type"),
                        voFocus = focus.getDouble("vo"),
                        daFocus = focus.getDouble("da"),
                        viFocus = focus.getDouble("vi"),
                        primaryStat = parseStat(o.getString("primaryStat")),
                        secondaryStat = parseStat(o.getString("secondaryStat")),
                        defaultArchetypeId = o.getString("defaultArchetypeId"),
                        altArchetypeIds = o.optJSONArray("altArchetypeIds").toStringList(),
                        topPIdols = o.optJSONArray("topPIdols").toStringList(),
                        uniqueMechanic = o.getString("uniqueMechanic"),
                        primasteraLegendNote = o.getString("primasteraLegendNote"),
                        bestPouch = o.getString("bestPouch"),
                        altPouch = o.getString("altPouch"),
                        trapWarning = o.getString("trapWarning")
                    )
                )
            }
        }

        val archArr = root.getJSONArray("archetypes")
        val archetypes = buildList {
            for (i in 0 until archArr.length()) {
                val o = archArr.getJSONObject(i)
                add(
                    ArchetypeProfile(
                        id = o.getString("id"),
                        nameKo = o.getString("nameKo"),
                        plan = o.getString("plan"),
                        coreSkills = o.optJSONArray("coreSkills").toStringList(),
                        customPriority = o.optJSONArray("customPriority").toStringList(),
                        recommendedDrinks = o.optJSONArray("recommendedDrinks").toStringList(),
                        intervalTarget = o.optInt("intervalTarget", 22)
                    )
                )
            }
        }

        val supArr = root.getJSONArray("supports")
        val supports = buildList {
            for (i in 0 until supArr.length()) {
                val o = supArr.getJSONObject(i)
                add(
                    SupportCard(
                        id = o.getString("id"),
                        nameKo = o.getString("nameKo"),
                        rarity = o.getString("rarity"),
                        stat = parseStat(o.getString("stat")),
                        spRate = o.getInt("spRate"),
                        tags = o.optJSONArray("tags").toStringList(),
                        stageCount = o.getInt("stageCount"),
                        baseScore = o.getInt("baseScore"),
                        archetypes = o.optJSONArray("archetypes").toStringList()
                    )
                )
            }
        }

        val pouchArr = root.getJSONArray("pouches")
        val pouches = buildList {
            for (i in 0 until pouchArr.length()) {
                val o = pouchArr.getJSONObject(i)
                add(PouchInfo(o.getString("id"), o.getString("nameKo"), o.getString("effectKo")))
            }
        }

        val drinkArr = root.getJSONArray("drinks")
        val drinks = buildList {
            for (i in 0 until drinkArr.length()) {
                val o = drinkArr.getJSONObject(i)
                add(
                    DrinkInfo(
                        id = o.getString("id"),
                        nameKo = o.getString("nameKo"),
                        basePrice = o.getInt("basePrice"),
                        tags = o.optJSONArray("tags").toStringList()
                    )
                )
            }
        }

        val aliasObj = root.getJSONObject("ocrAliases")
        val ocrAliases = OcrAliasMap(
            idols = aliasObj.getJSONObject("idols").toStringMap(),
            actions = aliasObj.getJSONObject("actions").toStringMap(),
            stats = aliasObj.getJSONObject("stats").toStringMap(),
            drinks = aliasObj.getJSONObject("drinks").toStringMap(),
            pouches = aliasObj.getJSONObject("pouches").toStringMap(),
            shopKeywords = aliasObj.getJSONObject("shopKeywords").toStringMap()
        )

        return HifDatabase(
            schemaVersion = schemaVersion,
            modeConfigs = modeConfigs,
            idols = idols,
            archetypes = archetypes,
            supports = supports,
            pouches = pouches,
            drinks = drinks,
            ocrAliases = ocrAliases
        )
    }

    private fun parseStat(raw: String): StatType {
        return when (raw.trim().lowercase()) {
            "vo" -> StatType.VO
            "da" -> StatType.DA
            else -> StatType.VI
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return List(length()) { idx -> optString(idx) }
    }

    private fun JSONObject.toStringMap(): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val keys = keys()
        while (keys.hasNext()) {
            val k = keys.next()
            result[k] = optString(k)
        }
        return result
    }
}
