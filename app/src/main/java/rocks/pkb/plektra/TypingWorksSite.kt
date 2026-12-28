package rocks.pkb.plektra

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

internal enum class TypingWorksSite(
    val linkId: String,
    val titleRes: Int,
    val descriptionRes: Int,
    private val url: String
) {
    PRACTICE(
        "advanced.typing_works",
        R.string.typing_works_title,
        R.string.typing_works_description,
        "https://typing.works/"
    ),
    TEST(
        "advanced.typing_works_test",
        R.string.typing_works_test_title,
        R.string.typing_works_test_description,
        "https://test.typing.works/"
    );

    fun open(context: Context): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
