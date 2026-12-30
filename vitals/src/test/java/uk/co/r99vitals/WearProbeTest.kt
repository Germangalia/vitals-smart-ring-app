package uk.co.r99vitals

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The wear-probe cadences are the one steady cost Vitals puts on the ring's optical sensor, so
 * their shape and the exact factor between modes are checked here rather than by eye.
 */
@RunWith(RobolectricTestRunner::class)
class WearProbeTest {

    private fun prefs() =
        RuntimeEnvironment.getApplication().getSharedPreferences("ring", Context.MODE_PRIVATE)

    @Before fun clear() = prefs().edit().clear().apply()

    @Test fun `the default is balanced and survives a round trip`() {
        assertEquals(WearProbeMode.Balanced, WearProbeMode.read(prefs()))
        WearProbeMode.write(prefs(), WearProbeMode.Eco)
        assertEquals(WearProbeMode.Eco, WearProbeMode.read(prefs()))
    }

    @Test fun `an unknown or corrupt mode falls back to the default`() {
        prefs().edit().putString("wearProbe", "Turbo").apply()
        assertEquals(WearProbeMode.Balanced, WearProbeMode.read(prefs()))
    }

    /** Every active mode keeps the same shape: window = 8 fast probes, steady = 3 fast intervals. */
    @Test fun `all active modes keep the same shape`() {
        listOf(WearProbeMode.Fast, WearProbeMode.Balanced, WearProbeMode.Eco).forEach { mode ->
            assertEquals("window of ${mode.name}", mode.fastMs * 8, mode.windowMs)
            assertEquals("steady interval of ${mode.name}", mode.fastMs * 3, mode.steadyMs)
        }
    }

    /** Eco is 4x slower than Fast and Balanced 2x slower, with no jump between steps. */
    @Test fun `each step is an exact factor of two over Fast`() {
        for (field in listOf<WearProbeMode.() -> Long>(
            { fastMs }, { steadyMs }, { windowMs }
        )) {
            val fast = WearProbeMode.Fast.field()
            assertEquals(fast * 2, WearProbeMode.Balanced.field())
            assertEquals(fast * 4, WearProbeMode.Eco.field())
        }
    }

    @Test fun `Off never schedules a probe`() {
        assertNull(WearProbe.firstAsk(WearProbeMode.Off))
        assertNull(WearProbe.interval(WearProbeMode.Off, 1_000L, 2_000L))
        assertEquals(0L, WearProbe.window(WearProbeMode.Off))
    }

    @Test fun `an active mode probes fast inside its window and steady outside`() {
        val mode = WearProbeMode.Balanced
        assertEquals(mode.fastMs, WearProbe.firstAsk(mode))
        assertEquals(mode.windowMs, WearProbe.window(mode))
        assertEquals(mode.fastMs, WearProbe.interval(mode, 1_000L, 5_000L))
        assertEquals(mode.steadyMs, WearProbe.interval(mode, 5_000L, 5_000L))
    }

    /** Starting in Off must not inherit an old "off finger" flag that suppresses every vital. */
    @Test fun `Off clears a carried-over off-finger state on start`() {
        assertFalse(WearProbe.initialWorn(WearProbeMode.Balanced, false))
        assertTrue(WearProbe.initialWorn(WearProbeMode.Off, false))
        assertTrue(WearProbe.initialWorn(WearProbeMode.Fast, true))
        assertFalse(WearProbe.tracksWorn(WearProbeMode.Off))
        assertTrue(WearProbe.tracksWorn(WearProbeMode.Eco))
        assertTrue(WearProbe.tracksWorn(WearProbeMode.Balanced))
        assertTrue(WearProbe.tracksWorn(WearProbeMode.Fast))
    }
}
