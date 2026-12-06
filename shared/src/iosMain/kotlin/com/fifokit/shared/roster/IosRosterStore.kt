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
