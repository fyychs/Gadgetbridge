/*  Copyright (C) 2026  Sean Chezzi

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman

import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREFS_DEVICE_CHARTS_TABS
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.PREF_SLEEP_CHART_ADDED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Plain JUnit: the preferences are a map behind a mocked [SharedPreferences]. The chart names are those of the charts
 * provider, the lists are synthetic.
 */
class UltrahumanChartTabsTest {
    /** The preferences of a ring, the values are kept in [store]. */
    private val store = mutableMapOf<String, Any?>()
    private val prefs = mockk<SharedPreferences>()

    init {
        val editor = mockk<SharedPreferences.Editor>()
        every { editor.putString(any(), any()) } answers { store[firstArg()] = secondArg<String?>(); editor }
        every { editor.putBoolean(any(), any()) } answers { store[firstArg()] = secondArg<Boolean>(); editor }
        every { editor.apply() } returns Unit
        every { prefs.edit() } returns editor
        every { prefs.getString(any(), any()) } answers { store[firstArg()] as String? ?: secondArg() }
        every { prefs.getBoolean(any(), any()) } answers { store[firstArg()] as Boolean? ?: secondArg() }
    }

    private fun tabs(): String? = store[PREFS_DEVICE_CHARTS_TABS] as String?
    private fun added(): Boolean = store[PREF_SLEEP_CHART_ADDED] == true

    @Test
    fun sleepGoesAfterTheActivityList() {
        assertEquals(
            "overview,activity,activitylist,sleep,hrvstatus,heartrate",
            UltrahumanChartTabs.withSleep("overview,activity,activitylist,hrvstatus,heartrate")
        )
        // the activity list wins over the activity chart, wherever each one is
        assertEquals("heartrate,activitylist,sleep,activity", UltrahumanChartTabs.withSleep("heartrate,activitylist,activity"))
        assertEquals("activity,activitylist,sleep", UltrahumanChartTabs.withSleep("activity,activitylist"))
    }

    @Test
    fun sleepGoesAfterTheActivityWithoutTheActivityList() {
        assertEquals("overview,activity,sleep,heartrate,spo2", UltrahumanChartTabs.withSleep("overview,activity,heartrate,spo2"))
        assertEquals("heartrate,activity,sleep", UltrahumanChartTabs.withSleep("heartrate,activity"))
    }

    @Test
    fun sleepGoesAfterTheOverviewWithoutBothActivityCharts() {
        assertEquals("overview,sleep,heartrate,spo2", UltrahumanChartTabs.withSleep("overview,heartrate,spo2"))
        assertEquals("heartrate,overview,sleep", UltrahumanChartTabs.withSleep("heartrate,overview"))
    }

    @Test
    fun sleepGoesInFrontWithoutAnyOfThem() {
        assertEquals("sleep,heartrate,spo2", UltrahumanChartTabs.withSleep("heartrate,spo2"))
        assertEquals("sleep,heartrate", UltrahumanChartTabs.withSleep("heartrate"))
    }

    @Test
    fun aNameThatOnlyContainsAChartNameIsNotThatChart() {
        assertEquals("sleep,activitylistx,heartrate", UltrahumanChartTabs.withSleep("activitylistx,heartrate"))
        assertEquals("overview,sleep,sleepx", UltrahumanChartTabs.withSleep("overview,sleepx"))
    }

    @Test
    fun unsetOrBlankTabsStayAsTheyAre() {
        assertNull(UltrahumanChartTabs.withSleep(null))
        assertEquals("", UltrahumanChartTabs.withSleep(""))
        assertEquals("  ", UltrahumanChartTabs.withSleep("  "))
    }

    @Test
    fun tabsWithSleepStayAsTheyAre() {
        for (tabs in listOf("sleep", "overview,sleep,heartrate", "overview,activity,activitylist,heartrate,sleep", "sleep,overview")) {
            assertEquals(tabs, UltrahumanChartTabs.withSleep(tabs))
        }
    }

    @Test
    fun addingSleepTwiceChangesNothingTheSecondTime() {
        val once = UltrahumanChartTabs.withSleep("overview,activity,activitylist,heartrate")
        assertEquals("overview,activity,activitylist,sleep,heartrate", once)
        assertEquals(once, UltrahumanChartTabs.withSleep(once))
    }

    @Test
    fun savedTabsGetSleepOnceAndTheRingRemembersIt() {
        store[PREFS_DEVICE_CHARTS_TABS] = "overview,activity,activitylist,hrvstatus,heartrate,stepsweek,livestats,spo2,temperature"

        UltrahumanChartTabs.addSleepOnce(prefs)

        assertEquals("overview,activity,activitylist,sleep,hrvstatus,heartrate,stepsweek,livestats,spo2,temperature", tabs())
        assertTrue(added())
    }

    @Test
    fun aRingWithoutSavedTabsOnlyGetsTheFlag() {
        UltrahumanChartTabs.addSleepOnce(prefs)
        assertFalse(store.containsKey(PREFS_DEVICE_CHARTS_TABS))
        assertTrue(added())

        store.clear()
        store[PREFS_DEVICE_CHARTS_TABS] = ""
        UltrahumanChartTabs.addSleepOnce(prefs)
        assertEquals("", tabs())
        assertTrue(added())
    }

    @Test
    fun aRingThatHasSleepOnlyGetsTheFlag() {
        store[PREFS_DEVICE_CHARTS_TABS] = "overview,sleep,heartrate"
        UltrahumanChartTabs.addSleepOnce(prefs)
        assertEquals("overview,sleep,heartrate", tabs())
        assertTrue(added())
    }

    @Test
    fun aUserWhoRemovesSleepAgainKeepsItRemoved() {
        store[PREFS_DEVICE_CHARTS_TABS] = "overview,activity,heartrate"
        UltrahumanChartTabs.addSleepOnce(prefs)
        assertEquals("overview,activity,sleep,heartrate", tabs())

        // the user removes the chart in the settings, the next connections leave the tabs alone
        store[PREFS_DEVICE_CHARTS_TABS] = "overview,activity,heartrate"
        UltrahumanChartTabs.addSleepOnce(prefs)
        UltrahumanChartTabs.addSleepOnce(prefs)
        assertEquals("overview,activity,heartrate", tabs())
        assertTrue(added())
    }

    @Test
    fun aRingThatWasDoneLeavesItsTabsAlone() {
        store[PREF_SLEEP_CHART_ADDED] = true
        store[PREFS_DEVICE_CHARTS_TABS] = "overview,heartrate"
        UltrahumanChartTabs.addSleepOnce(prefs)
        assertEquals("overview,heartrate", tabs())
    }
}
