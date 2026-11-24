package ir.codeland.app.data.repository

import android.content.Context
import ir.codeland.app.data.remote.CodeLandApiService
import ir.codeland.app.data.remote.model.CurriculumBundleDto
import ir.codeland.app.model.CurriculumRoot
import ir.codeland.app.model.DailyChallenge
import ir.codeland.app.model.DailyTip
import ir.codeland.app.model.Level
import ir.codeland.app.model.Lesson
import ir.codeland.app.model.Question
import ir.codeland.app.model.Region
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

 data class CurriculumLoadResult(
    val curriculum: CurriculumRoot,
    val loadedFromRemote: Boolean,
    val remoteError: String? = null
)

/**
 * Loads the server curriculum when possible and falls back to the bundled asset
 * so the existing 3D app keeps working without an internet connection.
 */
class HybridCurriculumRepository(
    private val context: Context,
    private val api: CodeLandApiService,
    private val json: Json
) {
    suspend fun loadCurriculum(preferRemote: Boolean = true): CurriculumLoadResult =
        withContext(Dispatchers.IO) {
            if (preferRemote) {
                try {
                    val remote = api.fetchCurriculum()
                    return@withContext CurriculumLoadResult(
                        curriculum = remote.toDomain(),
                        loadedFromRemote = true
                    )
                } catch (error: Exception) {
                    val fallback = loadBundledAssetsCurriculum()
                    return@withContext CurriculumLoadResult(
                        curriculum = fallback,
                        loadedFromRemote = false,
                        remoteError = error.message ?: error::class.java.simpleName
                    )
                }
            }

            CurriculumLoadResult(
                curriculum = loadBundledAssetsCurriculum(),
                loadedFromRemote = false
            )
        }

    fun loadBundledAssetsCurriculum(): CurriculumRoot {
        val raw = context.assets.open("curriculum.json")
            .bufferedReader()
            .use { it.readText() }
        return json.decodeFromString(CurriculumRoot.serializer(), raw)
    }
}

private fun CurriculumBundleDto.toDomain() = CurriculumRoot(
    schemaVersion = schemaVersion,
    exportedAt = exportedAt,
    instagramHandle = instagramHandle,
    regions = regions.map { region ->
        Region(
            id = region.id,
            orderIndex = region.orderIndex,
            titleFa = region.titleFa,
            titleEn = region.titleEn,
            subtitleFa = region.subtitleFa,
            descriptionFa = region.descriptionFa,
            accentHex = region.accentHex,
            mapNodeKey = region.mapNodeKey,
            isPremium = region.isPremium,
            requiredSku = region.requiredSku,
            levels = region.levels.map { level ->
                Level(
                    id = level.id,
                    regionId = level.regionId,
                    orderIndex = level.orderIndex,
                    titleFa = level.titleFa,
                    titleEn = level.titleEn,
                    xpReward = level.xpReward,
                    estimatedMinutes = level.estimatedMinutes,
                    lesson = Lesson(
                        titleFa = level.lesson.titleFa,
                        titleEn = level.lesson.titleEn,
                        summaryFa = level.lesson.summaryFa,
                        bodyFa = level.lesson.bodyFa,
                        keyTakeawayFa = level.lesson.keyTakeawayFa,
                        codeLanguage = level.lesson.codeLanguage,
                        codeSnippet = level.lesson.codeSnippet
                    ),
                    questions = level.questions.map { question ->
                        Question(
                            id = question.id,
                            questionFa = question.questionFa,
                            optionsFa = question.optionsFa,
                            correctIndex = question.correctIndex,
                            explanationFa = question.explanationFa,
                            hintFa = question.hintFa
                        )
                    }
                )
            }
        )
    },
    dailyTips = dailyTips.map { tip ->
        DailyTip(
            id = tip.id,
            titleFa = tip.titleFa,
            tipFa = tip.tipFa,
            codeLanguage = tip.codeLanguage,
            codeSnippet = tip.codeSnippet,
            shareCaptionFa = tip.shareCaptionFa
        )
    },
    dailyChallenges = dailyChallenges.map { challenge ->
        DailyChallenge(
            id = challenge.id,
            regionId = challenge.regionId,
            xpBonus = challenge.xpBonus,
            questionFa = challenge.questionFa,
            codeLanguage = challenge.codeLanguage,
            codeSnippet = challenge.codeSnippet,
            optionsFa = challenge.optionsFa,
            correctIndex = challenge.correctIndex,
            explanationFa = challenge.explanationFa
        )
    }
)
