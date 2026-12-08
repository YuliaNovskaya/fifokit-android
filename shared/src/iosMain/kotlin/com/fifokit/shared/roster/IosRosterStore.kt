package com.fifokit.shared.roster

import platform.Foundation.NSUserDefaults

internal data class IosRosterSnapshot(
    val id: Int? = null,
    val name: String = "New Roster",
    val startDate: RosterStartDate,
    val schedule: RosterSchedule = RosterSchedule()
)

internal class IosRosterStore(private val preferences: NSUserDefaults) {
    private val idsKey = "com.fifokit.rosters.ids"
    private val activeKey = "com.fifokit.rosters.active"
    private val regionsKey = "com.fifokit.settings.holidayRegions"
    private val legacy = "com.fifokit.roster."
    private fun prefix(id: Int) = "com.fifokit.rosters.$id."

    fun migrate(today: RosterStartDate) {
        if (preferences.stringForKey(idsKey) == null) {
            val name = preferences.stringForKey(legacy + "name")
            val start = preferences.stringForKey(legacy + "startDate")
            val pattern = preferences.stringForKey(legacy + "pattern")
            if (name != null || start != null || pattern != null) {
                save(IosRosterSnapshot(
                    name = name ?: "My Roster",
                    startDate = RosterStartDate.parseIso(start.orEmpty()) ?: today,
                    schedule = RosterSchedule(patternFrom(pattern))
                ))
            } else {
                preferences.setObject("", forKey = idsKey)
            }
        }
        if (preferences.stringForKey(regionsKey) == null) {
            val region = active()?.id?.let { preferences.stringForKey(prefix(it) + "region") }
                ?: preferences.stringForKey(legacy + "holidayRegion")
            setRegions(setOf(HolidayRegion.entries.find { it.name == region } ?: HolidayRegion.WA))
        }
    }

    fun regions(): Set<HolidayRegion> {
        val names = preferences.stringForKey(regionsKey).orEmpty().split(',')
        return HolidayRegion.entries.filterTo(mutableSetOf()) { it.name in names }
    }

    fun setRegions(regions: Set<HolidayRegion>) {
        preferences.setObject(regions.joinToString(",") { it.name }, forKey = regionsKey)
    }

    private fun ids(): List<Int> = preferences.stringForKey(idsKey).orEmpty()
        .split(',').mapNotNull { it.toIntOrNull() }.distinct()

    private fun patternFrom(value: String?) =
        RosterPattern.entries.find { it.name == value } ?: RosterPattern.TWO_ONE

    fun all(): List<IosRosterSnapshot> = ids().map(::load)

    fun active(): IosRosterSnapshot? {
        val ids = ids()
        val selected = preferences.stringForKey(activeKey)?.toIntOrNull()?.takeIf { it in ids }
        return (selected ?: ids.firstOrNull())?.let(::load)
    }

    private fun load(id: Int): IosRosterSnapshot {
        val prefix = prefix(id)
        val pattern = patternFrom(preferences.stringForKey(prefix + "pattern"))
        return IosRosterSnapshot(
            id = id,
            name = preferences.stringForKey(prefix + "name") ?: "My Roster",
            startDate = RosterStartDate.parseIso(preferences.stringForKey(prefix + "start").orEmpty())
                ?: RosterStartDate(2026, 11, 1),
            schedule = RosterSchedule.decode(pattern, preferences.stringForKey(prefix + "periods").orEmpty())
                ?: RosterSchedule(pattern)
        )
    }

    fun sharingKey(id: Int): String {
        val name = prefix(id) + "sharingKey"
        return preferences.stringForKey(name) ?: platform.Foundation.NSUUID().UUIDString.also {
            preferences.setObject(it, forKey = name)
        }
    }

    fun install(data: IosRosterData) {
        val start = RosterStartDate.parseIso(data.start) ?: return
        val pattern = RosterPattern.entries.find { it.name == data.pattern } ?: return
        val schedule = RosterSchedule.decode(pattern, data.sequence) ?: return
        val previous = active()?.id
        val id = ids().find { sharingKey(it) == data.key }
        val saved = save(IosRosterSnapshot(id, data.name, start, schedule))
        preferences.setObject(data.key, forKey = prefix(requireNotNull(saved.id)) + "sharingKey")
        previous?.let(::activate)
    }

    fun activate(id: Int) = preferences.setObject(id.toString(), forKey = activeKey)

    fun save(draft: IosRosterSnapshot): IosRosterSnapshot {
        val ids = ids()
        val id = draft.id ?: ((ids.maxOrNull() ?: 0) + 1)
        val roster = draft.copy(id = id, name = draft.name.trim().ifBlank { "My Roster" })
        val prefix = prefix(id)
        preferences.setObject(roster.name, forKey = prefix + "name")
        preferences.setObject(roster.startDate.toIsoString(), forKey = prefix + "start")
        preferences.setObject(roster.schedule.pattern.name, forKey = prefix + "pattern")
        preferences.setObject(roster.schedule.encodePeriods(), forKey = prefix + "periods")
        if (id !in ids) preferences.setObject((ids + id).joinToString(","), forKey = idsKey)
        activate(id)
        return roster
    }

    fun delete(id: Int): IosRosterSnapshot? {
        val remaining = ids() - id
        preferences.setObject(remaining.joinToString(","), forKey = idsKey)
        for (key in listOf("name", "start", "pattern", "periods", "region", "sharingKey")) {
            preferences.removeObjectForKey(prefix(id) + key)
        }
        for (key in listOf("name", "startDate", "pattern", "holidayRegion")) {
            preferences.removeObjectForKey(legacy + key)
        }
        val next = remaining.firstOrNull()
        if (next == null) preferences.removeObjectForKey(activeKey) else activate(next)
        return next?.let(::load)
    }
}

class IosWidgetRoster(
    val name: String, val start: String, val shutdown: Boolean,
    val periods: List<RosterPeriod>, val holidays: List<String>
)

/** Settings and cloud imports use the same storage and stable IDs as the calendar. */
class IosSettingsStore {
    private val store = IosRosterStore(NSUserDefaults.standardUserDefaults).apply {
        val formatter = platform.Foundation.NSDateFormatter().apply { dateFormat = "yyyy-MM-dd" }
        RosterStartDate.parseIso(formatter.stringFromDate(platform.Foundation.NSDate()))?.let(::migrate)
    }
    fun rosters(): List<IosRosterData> = store.all().map {
        it.transfer(store.sharingKey(requireNotNull(it.id)), store.regions())
    }
    fun widgetRoster(): IosWidgetRoster? {
        val roster = store.active() ?: return null
        val schedule = roster.schedule
        val periods = schedule.periods.ifEmpty {
            listOf(RosterPeriod(PeriodType.WORK, schedule.pattern.workDays),
                RosterPeriod(PeriodType.OFF, schedule.pattern.offDays))
        }
        val regions = store.regions().ifEmpty { setOf(HolidayRegion.WA) }
        // Android's widget holiday provider covers 2026 and 2027.
        val holidays = (2026..2027).flatMap { year ->
            regions.flatMap { region ->
                when (region) {
                    HolidayRegion.WA -> WesternAustraliaHolidays.forYear(year)
                    HolidayRegion.NSW -> NewSouthWalesHolidays.forYear(year)
                    else -> OtherStateHolidays.forYear(region, year)
                }
            }
        }.map { RosterStartDate(it.year, it.month, it.day).toIsoString() }.distinct().sorted()
        return IosWidgetRoster(roster.name, roster.startDate.toIsoString(), schedule.shutdown, periods, holidays)
    }

    fun activeKey(): String = store.active()?.id?.let(store::sharingKey).orEmpty()
    fun regions(): String = store.regions().joinToString(",") { it.name }
    fun setRegions(codes: String) = store.setRegions(HolidayRegion.entries.filter { it.name in codes.split(',') }.toSet())
    private fun id(key: String): Int? = store.all().mapNotNull { it.id }.find { store.sharingKey(it) == key }
    fun activate(key: String) { id(key)?.let(store::activate) }
    fun install(roster: IosRosterData) = store.install(roster)
    fun remove(key: String) {
        val target = id(key) ?: return
        val previous = store.active()?.id
        store.delete(target)
        if (previous != null && previous != target) store.activate(previous)
    }
}
