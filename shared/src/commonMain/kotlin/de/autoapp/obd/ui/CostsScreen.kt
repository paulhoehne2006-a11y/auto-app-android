package de.autoapp.obd.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.Costs
import de.autoapp.obd.data.de
import de.autoapp.obd.data.today

/** Was kostet das Auto? Tanken, Werkstatt, Teile, Versicherung … pro Monat, Jahr und km. */
@Composable
fun CostsScreen(data: AppData, onBack: () -> Unit) {
    val c = colors()
    val now = today()
    ScreenColumn {
        ScreenHeader("Kosten", "Tanken, Service, Rechnungen und Teile", onBack = onBack)

        val year = Costs.year(data, now.year)
        val last = Costs.year(data, now.year - 1)
        AppCard {
            CardTitle("Dieses Jahr (${now.year})")
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column { BigValue(year.total.de(0), "€", color = c.accent) }
                year.perKm?.let { Column { Label("pro km"); BigValue(it.de(2), "€") } }
                year.km?.let { Column { Label("gefahren"); BigValue(it.de(), "km") } }
            }
            if (year.groups.isEmpty()) {
                Text("Noch keine Kosten. Tankbelege, Rechnungen und Serviceeinträge mit Betrag erscheinen hier automatisch.",
                    color = c.muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
            val max = year.groups.maxOfOrNull { it.second } ?: 1.0
            year.groups.forEach { (group, amount) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(group, color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("${amount.de(2)} €", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    ProgressBar((amount / max).toFloat())
                }
            }
            if (last.total > 0) {
                CardDivider()
                Text("Letztes Jahr (${now.year - 1}): ${last.total.de(0)} €" + (last.perKm?.let { " · ${it.de(2)} €/km" } ?: ""),
                    color = c.muted, fontSize = 13.sp)
            }
        }

        val months = Costs.months(data, 12, now)
        val maxMonth = months.maxOfOrNull { it.total }?.takeIf { it > 0 } ?: 1.0
        AppCard {
            CardTitle("Letzte 12 Monate")
            months.forEach { m ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(m.label, color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        val detail = m.groups.take(2).joinToString(", ") { "${it.first} ${it.second.de(0)} €" }
                        if (detail.isNotEmpty()) Text(detail, color = c.muted, fontSize = 11.sp, modifier = Modifier.weight(1.4f))
                        Text("${m.total.de(0)} €", color = if (m.total > 0) c.text else c.muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    ProgressBar((m.total / maxMonth).toFloat())
                }
            }
        }

        Text(
            "Gezählt werden Tankungen mit Preis, Serviceeinträge mit Kosten, Rechnungen mit Betrag und Teile ohne eigene Rechnung. " +
                "Kilometer aus dem Fahrtenbuch, sonst aus den Kilometerständen der Belege.",
            color = c.muted, fontSize = 12.sp, lineHeight = 17.sp,
        )
    }
}
