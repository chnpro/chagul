package rocks.pkb.plektra.data.layout

import android.content.Context
import android.content.res.AssetManager
import android.util.Log

/**
 * Loads layout mappings from either bundled JSON assets or user-provided files.
 */
object JsonLayoutLoader {
    private const val TAG = "JsonLayoutLoader"

    fun loadLayout(
        assets: AssetManager,
        layoutName: String,
        context: Context? = null
    ): Map<Int, LayoutMapping>? = loadWithSource(assets, layoutName, context)?.mappings

    internal class LoadedLayout(val mappings: Map<Int, LayoutMapping>, val bundled: Boolean)

    // Report the file actually parsed. A custom file can shadow a bundled ID or fail to load.
    internal fun loadWithSource(
        assets: AssetManager,
        layoutName: String,
        context: Context?,
        preview: Boolean = false
    ): LoadedLayout? {
        if (context != null) {
            val file = if (preview) LayoutFileStore.findExistingLayoutFile(context, layoutName)
                else LayoutFileStore.getLayoutFile(context, layoutName)
            val customLayout = file?.let(LayoutFileStore::loadLayoutFromFile)
            if (customLayout != null) {
                Log.d(TAG, "Loaded custom layout: $layoutName with ${customLayout.size} mappings")
                return LoadedLayout(customLayout, bundled = false)
            }
        }

        return loadLayoutFromAssets(assets, layoutName)?.let { LoadedLayout(it, bundled = true) }
    }

    private fun loadLayoutFromAssets(
        assets: AssetManager,
        layoutName: String
    ): Map<Int, LayoutMapping>? {
        return try {
            val inputStream = BundledLayoutAssets.openLayout(assets, layoutName) ?: return null
            inputStream.use {
                LayoutFileStore.loadLayoutFromStream(it)
            }?.also {
                Log.d(TAG, "Loaded layout from assets: $layoutName with ${it.size} mappings")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading layout from assets: $layoutName", e)
            null
        }
    }

    fun getAvailableLayouts(
        assets: AssetManager,
        context: Context? = null
    ): List<String> {
        val layouts = mutableSetOf<String>()
        context?.let { layouts.addAll(LayoutFileStore.getCustomLayoutNames(it)) }

        return try {
            val layoutFiles = assets.list("common/layouts")
            layoutFiles?.forEach { fileName ->
                if (fileName.endsWith(".json")) {
                    layouts.add(fileName.removeSuffix(".json"))
                }
            }
            layouts.sorted()
        } catch (e: Exception) {
            Log.e(TAG, "Error getting available layouts from assets", e)
            layouts.sorted()
        }
    }
}
