package ir.codeland.app.data.remote.model

import kotlinx.serialization.Serializable

@Serializable
data class CurriculumBundleDto(
    val schemaVersion: Int,
    val exportedAt: String,
    val instagramHandle: String,
    val regions: List<RegionWithLevelsDto>,
    val dailyTips: List<DailyTipDto>,
    val dailyChallenges: List<DailyChallengeDto>
)

@Serializable
data class RegionWithLevelsDto(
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
    val levels: List<LevelDto> = emptyList()
)

@Serializable
data class LevelDto(
    val id: String,
    val regionId: String,
    val orderIndex: Int,
    val titleFa: String,
    val titleEn: String,
    val xpReward: Int,
    val estimatedMinutes: Int,
    val lesson: LessonDto,
    val questions: List<QuizQuestionDto>
)

@Serializable
data class LessonDto(
    val titleFa: String,
    val titleEn: String,
    val summaryFa: String,
    val bodyFa: String,
    val keyTakeawayFa: String,
    val codeLanguage: String,
    val codeSnippet: String
)

@Serializable
data class QuizQuestionDto(
    val id: String,
    val questionFa: String,
    val optionsFa: List<String>,
    val correctIndex: Int,
    val explanationFa: String,
    val hintFa: String
)

@Serializable
data class DailyTipDto(
    val id: String,
    val titleFa: String,
    val tipFa: String,
    val codeLanguage: String,
    val codeSnippet: String,
    val shareCaptionFa: String
)

@Serializable
data class DailyChallengeDto(
    val id: String,
    val regionId: String,
    val xpBonus: Int,
    val questionFa: String,
    val codeSnippet: String,
    val codeLanguage: String,
    val optionsFa: List<String>,
    val correctIndex: Int,
    val explanationFa: String
)
