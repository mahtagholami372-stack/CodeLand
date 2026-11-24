package ir.codeland.app.model

import kotlinx.serialization.Serializable

@Serializable
data class CurriculumRoot(
    val schemaVersion: Int,
    val exportedAt: String,
    val instagramHandle: String,
    val regions: List<Region>,
    val dailyTips: List<DailyTip>,
    val dailyChallenges: List<DailyChallenge>
)

@Serializable
data class Region(
    val id: String,
    val orderIndex: Int,
    val titleFa: String,
    val titleEn: String,
    val subtitleFa: String,
    val descriptionFa: String,
    val accentHex: String,
    val mapNodeKey: String,
    val isPremium: Boolean,
    val requiredSku: String? = null,
    val levels: List<Level> = emptyList()
)

@Serializable
data class Level(
    val id: String,
    val regionId: String,
    val orderIndex: Int,
    val titleFa: String,
    val titleEn: String,
    val xpReward: Int,
    val estimatedMinutes: Int,
    val lesson: Lesson,
    val questions: List<Question>
)

@Serializable
data class Lesson(
    val titleFa: String,
    val titleEn: String,
    val summaryFa: String,
    val bodyFa: String,
    val keyTakeawayFa: String,
    val codeLanguage: String,
    val codeSnippet: String
)

@Serializable
data class Question(
    val id: String,
    val questionFa: String,
    val optionsFa: List<String>,
    val correctIndex: Int,
    val explanationFa: String,
    val hintFa: String
)

@Serializable
data class DailyTip(
    val id: String,
    val titleFa: String,
    val tipFa: String,
    val codeLanguage: String,
    val codeSnippet: String,
    val shareCaptionFa: String
)

@Serializable
data class DailyChallenge(
    val id: String,
    val regionId: String,
    val xpBonus: Int,
    val questionFa: String,
    val codeLanguage: String,
    val codeSnippet: String,
    val optionsFa: List<String>,
    val correctIndex: Int,
    val explanationFa: String
)
