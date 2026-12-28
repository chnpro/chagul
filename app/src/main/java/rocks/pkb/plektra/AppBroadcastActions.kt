package rocks.pkb.plektra

/** App-only broadcasts. Both runtime registration and sending use the installed ID. */
object AppBroadcastActions {
    val KEYBOARD_FILES_RESTORED = "${BuildConfig.APPLICATION_ID}.KEYBOARD_FILES_RESTORED"
    val USER_DICTIONARY_UPDATED = "${BuildConfig.APPLICATION_ID}.ACTION_USER_DICTIONARY_UPDATED"
    val ADDITIONAL_SUBTYPES_UPDATED = "${BuildConfig.APPLICATION_ID}.ACTION_ADDITIONAL_SUBTYPES_UPDATED"
}
