package com.prismglass.launcher.settings

/** Work mode: selected folders are visible only during working hours. */
data class WorkModeSettings(
    val enabled: Boolean = false,
    val folders: Set<String> = emptySet(),
    /** ISO days, 1 = Monday … 7 = Sunday. */
    val days: Set<Int> = setOf(1, 2, 3, 4, 5),
    /** Minutes after midnight; end may be before start (overnight shift). */
    val start: Int = 8 * 60, val end: Int = 17 * 60,
)

object WorkMode {
    fun isWorkTime(s: WorkModeSettings, isoDay: Int, minuteOfDay: Int): Boolean {
        if (s.start == s.end) return isoDay in s.days
        return if (s.start < s.end) isoDay in s.days && minuteOfDay in s.start until s.end
        // Overnight: the part after midnight belongs to the previous day's shift.
        else (isoDay in s.days && minuteOfDay >= s.start) || (((isoDay + 5) % 7 + 1) in s.days && minuteOfDay < s.end)
    }
    /** Folder ids hidden right now. */
    fun hiddenFolders(s: WorkModeSettings, isoDay: Int, minuteOfDay: Int): Set<String> =
        if (!s.enabled || s.folders.isEmpty() || isWorkTime(s, isoDay, minuteOfDay)) emptySet() else s.folders
}
