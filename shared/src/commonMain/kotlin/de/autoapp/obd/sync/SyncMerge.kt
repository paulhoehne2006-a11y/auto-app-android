package de.autoapp.obd.sync

import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.Invoices
import de.autoapp.obd.data.Parts

/**
 * Führt zwei Stände zusammen (dieses Gerät + Server).
 * Listen: pro ID gewinnt die neuere Änderung, Gelöschtes bleibt gelöscht.
 * Profil, Kilometerstand, Tankerkönig-Schlüssel: der neuere Stand. Parkplatz: der jüngste. Hell/Dunkel bleibt pro Gerät.
 */
object SyncMerge {
    fun merge(local: AppData, remote: AppData): AppData {
        val deleted = (local.deleted + remote.deleted).distinct()
        val gone = deleted.toHashSet()

        fun <T> join(a: List<T>, b: List<T>, kind: String, id: (T) -> Long, changed: (T) -> Long): List<T> =
            (a + b).groupBy(id).values
                .map { versions -> versions.maxBy(changed) } // bei Gleichstand gewinnt dieses Gerät
                .filterNot { "$kind:${id(it)}" in gone }

        val settings = if (remote.settingsUpdatedAt > local.settingsUpdatedAt) remote else local
        val fuel = when {
            remote.fuelUpdated == null -> local
            local.fuelUpdated == null -> remote
            remote.fuelUpdated > local.fuelUpdated -> remote
            else -> local
        }
        return local.copy(
            profile = settings.profile,
            odometerKm = settings.odometerKm,
            tankerkoenigKey = settings.tankerkoenigKey,
            settingsUpdatedAt = maxOf(local.settingsUpdatedAt, remote.settingsUpdatedAt),
            fuelLiters = fuel.fuelLiters,
            fuelUpdated = fuel.fuelUpdated,
            parking = listOfNotNull(local.parking, remote.parking).maxByOrNull { it.time },
            vehicle = listOfNotNull(local.vehicle, remote.vehicle).maxByOrNull { it.time },
            refuels = join(local.refuels, remote.refuels, "refuel", { it.id }, { it.updatedAt }).sortedBy { it.odometerKm },
            services = join(local.services, remote.services, "service", { it.id }, { it.updatedAt }).sortedByDescending { it.date },
            reminders = join(local.reminders, remote.reminders, "reminder", { it.id }, { it.updatedAt }).sortedBy { it.due },
            invoices = join(local.invoices, remote.invoices, "invoice", { it.id }, { it.updatedAt }).sortedWith(Invoices.order),
            parts = join(local.parts, remote.parts, "part", { it.id }, { it.updatedAt }).sortedWith(Parts.order),
            deleted = deleted,
            isSample = false,
        )
    }

    /** Alle Dateien, auf die Rechnungen und Anbauteile verweisen. */
    fun referencedFiles(d: AppData): Set<String> =
        (d.invoices.flatMap { it.files } + d.parts.flatMap { it.files }).map { it.file }.toSet()

    /** Dateien, die irgendwo gelöscht wurden. */
    fun deletedFiles(d: AppData): Set<String> =
        d.deleted.filter { it.startsWith("file:") }.map { it.removePrefix("file:") }.toSet()
}
