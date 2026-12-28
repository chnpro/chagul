package rocks.pkb.plektra.inputmethod

import android.view.View
import androidx.annotation.StringRes
import rocks.pkb.plektra.R

// Keep only the presentation arguments. Rebinding must not replay a button update or its animation.
private class ImeDescription(@StringRes val id: Int, val args: Array<out Any>)

internal fun View.bindImeDescription(@StringRes id: Int, vararg args: Any) {
    setTag(R.id.tag_ime_description, ImeDescription(id, args))
    refreshImeDescription()
}

internal fun View.refreshImeDescription() {
    val spec = getTag(R.id.tag_ime_description) as? ImeDescription ?: return
    val strings = context.imeStrings
    val text = if (spec.args.isEmpty()) strings.getString(spec.id) else strings.getString(spec.id, *spec.args)
    if (contentDescription?.toString() != text) contentDescription = text
}
