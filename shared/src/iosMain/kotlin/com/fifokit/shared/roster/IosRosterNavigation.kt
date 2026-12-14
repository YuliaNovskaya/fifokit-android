package com.fifokit.shared.roster

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import platform.UIKit.UIViewController

class IosRosterNavigation {
    internal var dateRevision by mutableStateOf(0)
    fun refreshCalendarDate() { dateRevision++ }
    internal var appearance by mutableStateOf("system")
    fun updateAppearance(value: String) { appearance = value }

    internal var settingsRevision by mutableStateOf(0)
    internal var accountBusy by mutableStateOf(false)
    fun settingsChanged() { settingsRevision++ }
    fun setAccountOperation(running: Boolean) { accountBusy = running }
    internal var financeRevision by mutableStateOf(0)
    internal var financeSession by mutableStateOf("")
    internal var pro by mutableStateOf(false)
    internal var payLinkPending by mutableStateOf(false)
    fun financeChanged() { financeRevision++ }
    fun changeFinanceSession(identifier: String) { financeSession = identifier; financeChanged() }
    fun updatePro(active: Boolean) { pro = active }
    internal var widgetProPending by mutableStateOf(false)
    fun openWidgetPro() { payLinkPending = false; widgetProPending = true }
    internal fun consumeWidgetPro() { widgetProPending = false }
    fun openPay() { widgetProPending = false; payLinkPending = true }
    internal fun consumePayLink() { payLinkPending = false }
    internal var signedIn by mutableStateOf(false)
    internal var page by mutableStateOf<String?>(null)
    internal var inviteId by mutableStateOf("")
    fun updateSession(authenticated: Boolean) { signedIn = authenticated }
    fun closePage() { page = null; inviteId = "" }
    fun showReceived() { inviteId = ""; page = "received" }
    fun openInvite(identifier: String) { widgetProPending = false; payLinkPending = false; inviteId = identifier; page = "accept" }
}

interface IosRosterActions {
    fun readFinance(kind: String): String
    fun writeFinance(kind: String, json: String)
    fun screen(page: String, roster: IosRosterData?, month: String, invite: String): UIViewController
    fun selectionChanged()
    fun reviewEligible(): Boolean
    fun reviewAnswered(accepted: Boolean)
    fun rosterSaved(roster: IosRosterData)
    fun rosterDeleted(key: String)
}

/** Swift uses the same shift and holiday calculations as the Compose calendar. */
class IosRosterData(val key: String, val name: String, val start: String, val pattern: String,
                    val sequence: String, val states: String) {
    private val startDate = RosterStartDate.parseIso(start)
    private val preset = RosterPattern.entries.find { it.name == pattern }
    private val schedule = preset?.let { RosterSchedule.decode(it, sequence) }
    private val regions = HolidayRegion.entries.filter { it.name in states.split(",") }
    val valid: Boolean get() = startDate != null && schedule != null
    val label: String get() = schedule?.label.orEmpty()

    fun shift(iso: String): String {
        val date = RosterStartDate.parseIso(iso) ?: return ""
        val origin = startDate ?: return ""
        return schedule?.status((date.toEpochMillis() - origin.toEpochMillis()) / 86_400_000L)?.period?.type?.name.orEmpty()
    }

    fun exportShift(iso: String): String {
        if (sequence.isNotEmpty()) return shift(iso)
        val date = RosterStartDate.parseIso(iso) ?: return ""
        val origin = startDate ?: return ""
        val offset = (date.toEpochMillis() - origin.toEpochMillis()) / 86_400_000L
        return if (preset?.let { RosterCalculator.isWorkDay(offset, it) } == true) "WORK" else "OFF"
    }

    fun holiday(iso: String): Boolean {
        val date = RosterStartDate.parseIso(iso) ?: return false
        return regions.any { it.holidayOn(date.year, date.month, date.day) != null }
    }
}

internal fun IosRosterSnapshot.transfer(key: String, regions: Set<HolidayRegion>) =
    IosRosterData(key, name, startDate.toIsoString(), schedule.pattern.name, schedule.encodePeriods(),
        regions.joinToString(",") { it.name })
