package rocks.pkb.plektra.share

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.webkit.MimeTypeMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.AppLocaleManager
import rocks.pkb.plektra.R

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class ShareDisplayTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val ko by lazy { AppLocaleManager.wrapContext(app, "ko") }
    private val files = ShareAction.SaveFiles()

    @Test
    fun displayContextResolvesOnlyMissingFolderNamesAndFormatsTheActualQuantity() {
        val saved = ShareItemResult.Saved("A.txt", null)
        val completion = ShareUiState().completed(files, listOf(saved)).completion!!
        assertEquals("선택한 폴더에 파일 1개를 저장했습니다.", completion.message(ko))
        assertEquals("1 file saved in Selected folder", completion.message(app))
        val named = saved.copy(location = "Selected folder")
        val pair = ShareUiState().completed(files, listOf(named, named.copy(name = "B.txt"))).completion!!
        assertEquals("Selected folder에 파일 2개를 저장했습니다.", pair.message(ko))
        assertEquals("2 files saved in Selected folder", pair.message(app))
        val photo = ShareCompletion(ShareAction.SaveToGallery, 3, "Pictures/Plektra")
        assertEquals("Pictures/Plektra에 사진 3장을 추가했습니다.", photo.message(ko))
        assertEquals("전체 8개 중 사진 3장 · 저장 위치 Pictures", ko.getString(R.string.share_gallery_partial, 3, 8, "Pictures"))
        assertEquals("전체 8개 중 3개 완료", ko.getString(R.string.share_progress, 3, 8))
        for (count in listOf(0, 1, 4)) {
            assertEquals("공유 항목 ${count}개", ko.resources.getQuantityString(R.plurals.share_item_count, count, count))
        }
    }

    @Test
    @Config(qualifiers = "ko-rKR")
    fun englishDisplayWithKoreanApplicationFormatsAtConsumption() {
        val en = AppLocaleManager.wrapContext(app, "en")
        val done = ShareCompletion(ShareAction.SaveToGallery, 1, "Pictures")
        assertEquals("Pictures에 사진 1장을 추가했습니다.", done.message(app))
        assertEquals("1 picture added to Pictures", done.message(en))
        assertEquals("Copied to the clipboard", ShareCompletion(ShareAction.CopyToClipboard(0), 1, null).message(en))
    }

    @Test
    fun displayOnlyFallbackDoesNotBecomeTheFileOrClipboardName() {
        val stream = SharedItem.Stream(1, Uri.parse("content://example/file"), "text/plain", null, null)
        assertEquals("공유 파일", ko.getString(R.string.share_file_display_name))
        assertEquals("Shared file", app.getString(R.string.share_file_display_name))
        // Robolectric starts with no MIME mappings. Cover both platform cases.
        assertEquals("Shared file", ShareOperations.suggestedName(ko, stream))
        shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("txt", "text/plain")
        assertEquals("Shared file.txt", ShareOperations.suggestedName(ko, stream))
        assertEquals(ShareOperations.suggestedName(app, stream), ShareOperations.suggestedName(ko, stream))
        assertEquals("original.txt", ShareOperations.suggestedName(ko, stream.copy(displayName = "original.txt")))
        for (id in listOf(R.string.share_file_fallback_name, R.string.share_image_fallback_name,
            R.string.share_clip_label, R.string.share_text_file_name)) {
            assertEquals(app.getString(id), ko.getString(id))
        }
    }

    @Test
    fun partialFailureKeepsTheSavedItemAndRetriesOnlyTheRemainder() {
        val text = SharedItem.Text(0, "synthetic", null, null)
        val image = SharedItem.Stream(1, Uri.EMPTY, "image/png", "b.png", null)
        val saved = ShareItemResult.Saved("a.txt", "folder")
        val failed = ShareItemResult.Failed(ShareFailure.FolderAccessRevoked)
        val state = ShareUiState(
            loading = false, payload = SharePayload(listOf(text, image), 0),
            progress = ShareProgress(files, 2, 2), results = mapOf(0 to saved, 1 to failed)
        ).completed(files, listOf(saved, failed))
        assertFalse(state.busy)
        assertTrue(state.folderUnusable)
        assertNull(state.completion)
        assertNull(ShareUiState().completed(files, emptyList()).completion)
        val retry = ShareAction.SaveFiles(forceDownloads = true)
        assertEquals(listOf(image), state.targets(retry))
        assertEquals(listOf(image), state.targets(ShareAction.SaveToGallery))
        assertEquals(listOf(text, image), state.targets(files))
        val retried = state.completed(retry, listOf(ShareItemResult.Saved("b.png", "Download")))
        assertEquals("Download에 파일 1개를 저장했습니다.", retried.completion!!.message(ko))
        assertEquals(saved, retried.results[0])
    }

    @Test
    fun cancellingThenCopyingInTheShadowClipboardProducesExactlyOneCompletion() {
        val vm = ShareReceiverViewModel(app)
        vm.load(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "synthetic"))
        awaitIdle { vm.state.loading }
        val copy = ShareAction.CopyToClipboard(vm.state.payload.items.single().id)
        vm.run(copy)
        vm.cancel()
        awaitIdle { vm.state.busy }
        assertTrue(vm.state.cancelled)
        assertNull(vm.takeCompletion())
        vm.run(copy)
        awaitIdle { vm.state.busy }
        assertFalse(vm.state.cancelled)
        assertNotNull(vm.state.completion)
        vm.run(copy)
        assertFalse(vm.state.busy)
        assertEquals("클립보드에 복사했습니다.", vm.takeCompletion()!!.message(ko))
        assertNull(vm.takeCompletion())
    }

    private fun awaitIdle(waiting: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (waiting() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertFalse(waiting())
    }
}
