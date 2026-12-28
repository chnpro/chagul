package rocks.pkb.plektra

import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT as DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED as DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED as ENABLED
import org.junit.Assert.*
import org.junit.Test
import rocks.pkb.plektra.AppIconVariant.*

class AppIconManagerTest {
    private class Store : LauncherStore {
        var preference: String? = null
        var failSave = false
        var failChangeAt = -1
        var hidden: AppIconVariant? = null
        var changeCount = 0
        val states = AppIconVariant.entries.associateWith { DEFAULT }.toMutableMap()
        val history = mutableListOf<Set<AppIconVariant>>()
        override fun stored() = preference
        override fun save(value: String?): Boolean {
            preference = value // Android can update memory before a failed disk write
            return !failSave
        }
        override fun overrides() = states.toMap()
        override fun launchable() = states.filter { (variant, state) ->
            variant != hidden && (state == ENABLED || (variant == Chagul && state == DEFAULT))
        }.keys.toSet()

        override fun change(settings: Map<AppIconVariant, Int>) {
            if (++changeCount == failChangeAt) throw SecurityException("denied")
            assertEquals(mapOf(Chagul to DEFAULT), settings)
            states.putAll(settings)
            history.add(launchable())
        }

    }

    private val legacy = listOf("closed_orange", "open_orange", "closed_blue", "open_blue",
        "orange", "blue", "kr")

    @Test fun firstInstallHasExactlyOneImplicitAlias() {
        val store = Store()
        assertEquals(listOf(Chagul), AppIconVariant.entries.toList())
        assertEquals(IconResult(Chagul, true), LauncherSelection(store).apply())
        assertNull(store.preference)
        assertEquals(0, store.changeCount)
    }

    @Test fun everyLegacySpellingAndPackageOverrideConvergesWithoutRewritingOnLaunch() {
        for (raw in legacy) for (state in listOf(DEFAULT, DISABLED, ENABLED)) {
            val store = Store().apply { preference = raw; states[Chagul] = state }
            assertEquals(Chagul, AppIconVariant.decode(raw))
            repeat(2) {
                assertEquals(IconResult(Chagul, true), LauncherSelection(store).apply())
                assertEquals(raw, store.preference)
                assertEquals(setOf(Chagul), store.launchable())
            }
            assertEquals(if (state == DEFAULT) 0 else 1, store.changeCount)
            assertEquals(DEFAULT, store.states[Chagul])
        }
    }

    @Test fun everyOrderedPairRestoresTheDefaultWithoutRevivingLegacyComponents() {
        for (from in legacy) for (to in legacy) {
            val store = Store().apply { preference = from; states[Chagul] = DISABLED }
            val manager = LauncherSelection(store)
            assertTrue(manager.apply(AppIconVariant.decode(to)).success)
            assertEquals("kr", store.preference)
            assertTrue(manager.apply().success)
            assertEquals(listOf(setOf(Chagul)), store.history)
        }
    }

    @Test fun missingUnknownAndWrongTypesCannotRequestAChange() {
        for (raw in listOf(null, 1, "unknown", "rocks.pkb.plektra.MainActivity")) {
            val store = Store().apply { preference = "blue" }
            val decoded = AppIconVariant.decode(raw)
            assertNull(decoded)
            assertTrue(LauncherSelection(store).apply(decoded).success)
            assertEquals("blue", store.preference)
            assertEquals(0, store.changeCount)
        }
    }

    @Test fun failedSaveRestoresMemoryAndKeepsD1() {
        val store = Store().apply { preference = "orange"; failSave = true }
        assertEquals(IconResult(Chagul, false), LauncherSelection(store).apply(Chagul))
        assertEquals("orange", store.preference)
        assertEquals(0, store.changeCount)
    }

    @Test fun packageErrorIsReportedEvenWhenRepairSucceeds() {
        val store = Store().apply { preference = "open_blue"; states[Chagul] = DISABLED; failChangeAt = 1 }
        assertEquals(IconResult(Chagul, false), LauncherSelection(store).apply(Chagul))
        assertEquals("open_blue", store.preference)
        assertEquals(2, store.changeCount)
        assertEquals(setOf(Chagul), store.launchable())
    }

    @Test fun hiddenAliasCannotBeReportedAsSuccessEvenAfterCompensationFailure() {
        val store = Store().apply { hidden = Chagul }
        assertEquals(IconResult(null, false), LauncherSelection(store).apply(Chagul))
        assertNull(store.preference)
        store.failSave = true
        assertFalse(LauncherSelection(store).apply(Chagul).success)
    }
}
