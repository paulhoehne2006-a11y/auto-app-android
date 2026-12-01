package de.autoapp.obd.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus

/** Kostenübersicht aus Tankungen, Serviceheft, Rechnungen und Anbauteilen (ohne doppelt zu zählen). */
object Costs {
    data class Item(val date: LocalDate, val group: String, val amount: Double)

    data class Period(
        val label: String,
        val total: Double,
        /** Gruppe → Betrag, größte zuerst. */
        val groups: List<Pair<String, Double>>,
        val km: Int?,
    ) {
        val perKm: Double? get() = km?.takeIf { it >= 50 }?.let { total / it }
    }

    fun items(d: AppData): List<Item> = buildList {
        d.refuels.filter { it.total > 0 }.forEach { add(Item(it.date, "Tanken", it.total)) }
        d.services.forEach { s -> s.cost?.takeIf { it > 0 }?.let { add(Item(s.date, "Service", it)) } }
        d.invoices.forEach { i -> i.amount?.takeIf { it > 0 }?.let { add(Item(i.date, i.category.label, it)) } }
        // Teile mit eigener Rechnung stehen schon dort
        d.parts.filter { it.invoiceId == null && !it.removed }.forEach { p ->
            val date = p.boughtOn ?: p.installedOn ?: return@forEach
            p.price?.takeIf { it > 0 }?.let { add(Item(date, "Teile & Zubehör", it)) }
        }
    }

    /** Gefahrene km im Zeitraum: aus dem Fahrtenbuch, sonst aus den Kilometerständen der Belege. */
    fun km(d: AppData, from: LocalDate, until: LocalDate): Int? {
        val trips = d.trips.filter { it.start.date in from..until }.mapNotNull { it.km }
        if (trips.isNotEmpty()) return trips.sum()
        val readings = d.refuels.filter { it.date in from..until }.map { it.odometerKm } +
            d.services.filter { it.date in from..until }.mapNotNull { it.odometerKm } +
            d.invoices.filter { it.date in from..until }.mapNotNull { it.odometerKm }
        if (readings.size < 2) return null
        return (readings.max() - readings.min()).takeIf { it > 0 }
    }

    fun period(d: AppData, label: String, from: LocalDate, until: LocalDate): Period {
        val inRange = items(d).filter { it.date in from..until }
        val groups = inRange.groupBy { it.group }.map { (g, l) -> g to l.sumOf { it.amount } }.sortedByDescending { it.second }
        return Period(label, inRange.sumOf { it.amount }, groups, km(d, from, until))
    }

    fun year(d: AppData, year: Int): Period =
        period(d, year.toString(), LocalDate(year, 1, 1), LocalDate(year, 12, 31))

    /** Die letzten [months] Monate bis [until], neuester zuerst. */
    fun months(d: AppData, months: Int, until: LocalDate): List<Period> = (0 until months).map { back ->
        val m = until.minus(back, DateTimeUnit.MONTH)
        val from = LocalDate(m.year, m.month.number, 1)
        val to = from.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
        period(d, "${Consumption.monthLabel(m.month.number)} ${m.year}", from, to)
    }
}

/** Fahrtenbuch als CSV (Semikolon, deutsches Excel). */
object TripExport {
    fun csv(trips: List<Trip>): String = buildString {
        appendLine("Datum;Start;Ende;Von;Nach;km-Stand Start;km-Stand Ende;km;Art;Verbrauch l;l/100 km;Notiz")
        trips.sortedBy { it.start }.forEach { t ->
            fun q(s: String) = "\"" + s.replace("\"", "'") + "\""
            appendLine(
                listOf(
                    t.start.date.de(), t.start.hhmm(), t.end?.hhmm() ?: "",
                    q(t.startAddress), q(t.endAddress),
                    t.startKm?.toString() ?: "", t.endKm?.toString() ?: "", t.km?.toString() ?: "",
                    if (t.business) "dienstlich" else "privat",
                    t.liters?.de(2) ?: "", t.litersPer100?.de(1) ?: "", q(t.note),
                ).joinToString(";")
            )
        }
    }
}
