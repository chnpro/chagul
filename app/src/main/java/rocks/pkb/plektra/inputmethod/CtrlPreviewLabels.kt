package rocks.pkb.plektra.inputmethod

import rocks.pkb.plektra.ctrlPreviewDescriptionRes
import rocks.pkb.plektra.data.mappings.KeyMappingLoader.CtrlMapping

/** Visual keycaps and spoken names refer to the same resolved key, even on a remapped layout. */
internal class CtrlPreviewLabels private constructor(
    val labels: Map<Int, String>,
    val descriptions: Map<Int, Int>
) {
    companion object {
        val EMPTY = CtrlPreviewLabels(emptyMap(), emptyMap())

        fun build(
            keys: Iterable<Int>,
            resolve: (Int) -> CtrlMapping?,
            keycap: (CtrlMapping) -> String?
        ): CtrlPreviewLabels {
            val labels = mutableMapOf<Int, String>()
            val descriptions = mutableMapOf<Int, Int>()
            for (code in keys) {
                val mapping = resolve(code) ?: continue
                labels[code] = keycap(mapping) ?: continue
                ctrlPreviewDescriptionRes(mapping)?.let { descriptions[code] = it }
            }
            return CtrlPreviewLabels(labels, descriptions)
        }
    }
}
