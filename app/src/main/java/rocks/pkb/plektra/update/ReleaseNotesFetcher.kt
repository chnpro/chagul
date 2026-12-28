package rocks.pkb.plektra.update

import android.content.Context
import rocks.pkb.plektra.BuildConfig

data class ReleaseNotesSummary(
    val version: String,
    val title: String,
    val highlights: List<String>,
    val improvements: List<String> = emptyList(),
    val bugFixes: List<String> = emptyList(),
    val docsUrl: String? = null
) {
    companion object {
        fun fallback(version: String, languageTag: String = "en"): ReleaseNotesSummary {
            val korean = languageTag.substringBefore('-').equals("ko", ignoreCase = true)
            return ReleaseNotesSummary(
                version = version,
                title = "${BuildConfig.PRODUCT_NAME} $version",
                highlights = listOf(
                    if (korean) "개인판과 별도로 설치되는 Chagul 챠글입니다."
                    else "Chagul 챠글 installs separately from Plektra."
                )
            )
        }
    }
}

/** This edition uses bundled notes only. No upstream or draft release URL. */
fun fetchReleaseNotesForVersion(
    context: Context,
    version: String,
    languageTag: String,
    callback: (ReleaseNotesSummary?) -> Unit
) {
    android.os.Handler(context.mainLooper).post { callback(null) }
}
