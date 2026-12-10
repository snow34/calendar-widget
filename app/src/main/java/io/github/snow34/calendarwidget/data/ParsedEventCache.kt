package io.github.snow34.calendarwidget.data

import io.github.snow34.calendarwidget.core.IcsParser
import io.github.snow34.calendarwidget.core.RawEvent
import java.time.ZoneId

/**
 * Parsed events of each calendar, kept in memory while the app process lives.
 *
 * Without it every widget redraw (e.g. each tap on the Month widget's arrows) decrypted the whole calendar file with
 * the Keystore key and parsed it again. Keystore decryption runs in secure hardware and is slow for large files
 * (seconds for a big Google calendar on some phones). Now that happens once per calendar file; month changes only
 * redo the cheap repeat-rule expansion.
 *
 * An entry is valid while the encrypted file's stamp (modified time + size) and the phone's time zone are unchanged,
 * so a sync that writes a new file is picked up on the next read. [SecureStore] also drops entries when it writes or
 * removes a calendar file. Decrypted events stay in this app's private memory only; nothing is written to disk.
 */
internal object ParsedEventCache {
    private class Entry(val key: String, val events: List<RawEvent>)

    private val entries = HashMap<String, Entry>()

    /** Events of [calendarId], or null if the calendar has no cached file (never synced) or it cannot be decrypted. */
    fun events(store: SecureStore, calendarId: String, zone: ZoneId): List<RawEvent>? {
        val stamp = store.icsStamp(calendarId) ?: run { invalidate(calendarId); return null }
        val key = "$stamp|${zone.id}"
        synchronized(this) { entries[calendarId]?.takeIf { it.key == key }?.let { return it.events } }
        // Read the stamp before the file: if a sync replaces the file in between, the stored stamp is the old one,
        // so the next call simply parses again (never keeps stale events).
        val text = store.loadIcs(calendarId) ?: return null
        val events = IcsParser(zone).parse(text)
        synchronized(this) { entries[calendarId] = Entry(key, events) }
        return events
    }

    fun invalidate(calendarId: String) {
        synchronized(this) { entries.remove(calendarId) }
    }
}
