package rocks.pkb.plektra.inputmethod

import android.view.KeyEvent

/** Only claimed commands and actual modifier holds are remembered. Never debounce typing. */
internal class CommandPress {
    private data class Key(val device: Int, val code: Int)
    private data class Press(val down: Long, val generation: Long)
    private val commands = mutableMapOf<Key, Press>()
    private val modifiers = mutableMapOf<Key, Press>()
    private var generation = 0L
    private fun KeyEvent.id() = Key(deviceId, keyCode)
    private fun KeyEvent.press() = Press(downTime, generation)

    fun editorChanged() {
        generation++
        // Retain ownership until release, including when Android reuses the connection.
    }

    fun ignoreDown(event: KeyEvent): Boolean {
        val key = event.id()
        val old = commands[key] ?: return false
        if (event.repeatCount != 0 || old.down == event.downTime) return true
        commands.remove(key)
        return false
    }

    fun claim(event: KeyEvent?): Boolean {
        if (event == null) return true
        if (event.isCanceled || event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) return false
        if (ignoreDown(event)) return false
        commands[event.id()] = event.press()
        return true
    }

    fun modifierDown(event: KeyEvent): Boolean {
        if (event.repeatCount != 0) return modifiers[event.id()]?.generation == generation
        modifiers[event.id()] = event.press()
        return true
    }

    fun consumeUp(event: KeyEvent): Boolean {
        val key = event.id()
        val command = commands[key]
        if (command != null) {
            if (event.downTime == command.down || event.downTime == 0L) commands.remove(key)
            return true
        }
        val hold = modifiers[key] ?: return false
        if (hold.down != event.downTime && event.downTime != 0L && event.downTime < hold.down) return true
        modifiers.remove(key)
        return hold.generation != generation
    }
}
