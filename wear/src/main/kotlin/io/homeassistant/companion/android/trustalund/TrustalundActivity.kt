package io.homeassistant.companion.android.trustalund

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.wear.tiles.TileService
import dagger.hilt.android.AndroidEntryPoint
import io.homeassistant.companion.android.common.data.integration.IntegrationRepository
import io.homeassistant.companion.android.common.data.servers.ServerManager
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import timber.log.Timber

@AndroidEntryPoint
class TrustalundActivity : ComponentActivity() {
    @Inject lateinit var serverManager: ServerManager

    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView
    private var snapshot: Snapshot? = null
    private var serverId: Int? = null
    private var route = "menu"
    private var message = ""
    private var busy = false
    private var logCount = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        route = savedInstanceState?.getString("route") ?: intent.getStringExtra("route") ?: "menu"
        if (route !in WatchPage.entries.map { it.name } + listOf("menu", "preset", "heat_controls") + rooms.map { "room:" + it.key }) route = "menu"
        scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.BLACK)
            isFocusableInTouchMode = true
        }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(px(24), px(22), px(24), px(28))
        }
        scroll.addView(body)
        setContentView(scroll)
        reload()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("route", route)
        super.onSaveInstanceState(outState)
    }

    private fun px(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun text(value: String, size: Float = 15f, color: Int = WHITE, bold: Boolean = false) {
        body.addView(TextView(this).apply {
            this.text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, px(3), 0, px(3))
        }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun button(value: String, enabled: Boolean = true, color: Int = WHITE, action: () -> Unit) {
        body.addView(Button(this).apply {
            text = value
            textSize = 14f
            isAllCaps = false
            isEnabled = enabled && !busy
            setTextColor(if (isEnabled) color else MUTED)
            background = GradientDrawable().apply {
                setColor(PANEL)
                cornerRadius = px(21).toFloat()
            }
            minHeight = px(44)
            minimumHeight = px(44)
            setPadding(px(8), px(5), px(8), px(5))
            setOnClickListener { if (!busy) action() }
        }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, px(3), 0, px(3)) })
    }

    private fun bar(value: Double?, maximum: Double, color: Int) {
        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply { setColor(PANEL); cornerRadius = px(4).toFloat() }
        }
        val ratio = ((value ?: 0.0) / maximum).coerceIn(0.0, 1.0).toFloat()
        if (ratio > 0) track.addView(View(this).apply { setBackgroundColor(color) }, LinearLayout.LayoutParams(0, px(8), ratio))
        if (ratio < 1) track.addView(View(this), LinearLayout.LayoutParams(0, px(8), 1f - ratio))
        body.addView(track, LinearLayout.LayoutParams(-1, px(8)).apply { setMargins(px(4), px(2), px(4), px(7)) })
    }

    private fun graph(key: String, color: Int) {
        val points = WatchHistory.get(this, serverId.toString(), key)
        text("Senaste 60 min · klockans egna avläsningar", 12f, MUTED)
        if (points.size < 2) {
            text("Samlar mätpunkter", 13f, MUTED)
        } else {
            body.addView(HistoryGraph(this, points, color), LinearLayout.LayoutParams(-1, px(62)))
            text("Min " + formatNumber(points.minOf { it.value }, 1) + " · Max " + formatNumber(points.maxOf { it.value }, 1), 12f, MUTED)
        }
    }

    private fun open(next: String) {
        route = next
        render()
        scroll.scrollTo(0, 0)
    }

    private fun render() {
        body.removeAllViews()
        val page = WatchPage.entries.firstOrNull { it.name == route }
        text(page?.title ?: when (route) { "preset" -> "🔥 DRIFTLÄGE"; "heat_controls" -> "🔥 IVT"; else -> if (route.startsWith("room:")) "🌡 RUM" else "TRUSTALUND" }, 16f, page?.color ?: BLUE, true)
        if (message.isNotBlank()) text(message, 13f, GOLD)
        val s = snapshot
        if (s == null) {
            text(if (busy) "Hämtar från HA…" else "Inga aktuella data", 15f, MUTED)
            button("Försök igen") { reload() }
            return
        }
        text("Avläst " + s.timeLabel(), 12f, MUTED)
        when (route) {
            "menu" -> WatchPage.entries.forEach { button(it.title, color = it.color) { open(it.name) } }
            "ENERGY" -> energy(s)
            "HEAT", "heat_controls", "preset" -> heat(s)
            "CLIMATE" -> climate(s)
            "CAR" -> car(s)
            "FIRE" -> fire(s)
            "GUARD" -> guard(s)
            else -> rooms.firstOrNull { route == "room:" + it.key }?.let { room(s, it) }
        }
        button("↻ Uppdatera", color = BLUE) { reload() }
        if (route.startsWith("room:")) button("‹ Alla rum") { open("CLIMATE") }
        if (route != "menu") button("‹ Trustalund") { open("menu") }
        button("Stäng") { finish() }
    }

    private fun energy(s: Snapshot) {
        text(s.format("houseW") + " W", 29f, WHITE, true)
        text(s.daily() + " kWh idag · " + s.dailySource(), 13f, GOLD)
        if (s.dailySource() != "Trustalund Energi" && s.number("day") != null) text("Trustalund sedan senaste reset: " + s.format("day", 1) + " kWh", 12f, MUTED)
        text(s.format("price", 2) + " kr/kWh", 15f, GOLD)
        graph("houseW", GOLD)
        text("Fasbelastning · 20 A", 15f, BLUE, true)
        listOf("l1", "l2", "l3").forEach { key ->
            val a = s.number(key)
            text(key.uppercase() + "  " + s.format(key, 1) + " A", 14f, if (a != null && a >= 18) RED else WHITE)
            bar(a, 20.0, if (a != null && a >= 18) RED else BLUE)
        }
        text("Momentana laster", 15f, ORANGE, true)
        loads.forEach { (key, label) ->
            text("$label  " + s.format(key) + " W")
            s.number("houseW")?.takeIf { it > 0 }?.let { bar(s.number(key), it, ORANGE) }
        }
        text("≈ uppskattad last. Separata avläsningar kan överlappa; inte en exakt fördelning.", 12f, MUTED)
        text("Energi idag", 15f, GOLD, true)
        loadEnergy.forEach { (key, label) -> text("$label  " + s.format(key, 1) + " kWh") }
        text("Räkneverk: " + s.text("ledgerStatus"), 12f, MUTED)
    }

    private fun heat(s: Snapshot) {
        val manual = s.raw("preset") == "Manuellt"
        text(s.format("ivtW") + " W · " + s.format("ivtDay", 1) + " kWh", 18f, ORANGE, true)
        text(when (s.raw("compressor")) { "on" -> "● Kompressor aktiv (uppsk.)"; "off" -> "○ Kompressor vilar (uppsk.)"; else -> "? Kompressorstatus" }, 13f, if (s.raw("compressor") == "on") GREEN else MUTED)
        text("IR · HA:s antagna tillstånd", 12f, MUTED)
        text("Bör " + s.format("target") + "° · Fläkt " + fanLabel(s.text("fan")), 15f)
        if (route == "preset") {
            s.options("presets").filter { it in listOf("Husauto", "Manuellt", "Full effekt", "10 °C") }.forEach { preset ->
                button((if (s.raw("preset") == preset) "✓ " else "") + preset, s.raw("preset") != preset, ORANGE) {
                    confirm("Ändra IVT till $preset?") {
                        execute("Driftläge", validate = { preset in it.options("presets") && it.raw("climateState") != null },
                            domain = "climate", action = "set_preset_mode", values = mapOf("entity_id" to IVT, "preset_mode" to preset),
                            verified = { _, after -> after.raw("preset") == preset })
                    }
                }
            }
            button("‹ Temperatur & fläkt") { open("heat_controls") }
            return
        }
        button(s.text("preset") + " ▾", s.options("presets").isNotEmpty(), ORANGE) { open("preset") }
        if (s.raw("preset") == "Husauto") {
            text("Profil: " + s.text("profile"), 14f, BLUE)
            text(s.text("decision"), 13f)
        }
        text("Manuell styrning", 15f, ORANGE, true)
        if (!manual) text("Byt till Manuellt för att ändra börvärde och fläkt.", 13f, MUTED)
        listOf(-1, 1).forEach { delta ->
            val current = s.number("target")
            val step = s.number("step") ?: 1.0
            val new = current?.plus(delta * step)
            val min = s.number("minimum")
            val max = s.number("maximum")
            val allowed = manual && new != null && min != null && max != null && new in min..max && s.raw("climateState") == "heat"
            button((if (delta < 0) "− " else "+ ") + formatNumber(step, if (step % 1 == 0.0) 0 else 1) + "° → " + formatNumber(new, 1) + "°", allowed) {
                if (new != null) execute("Börvärde", validate = {
                    it.raw("preset") == "Manuellt" && it.raw("climateState") == "heat" && it.number("target") == current &&
                        it.number("minimum")?.let { low -> new >= low } == true && it.number("maximum")?.let { high -> new <= high } == true
                }, domain = "climate", action = "set_temperature", values = mapOf("entity_id" to IVT, "temperature" to new),
                    verified = { _, after -> after.number("target") == new })
            }
        }
        s.options("fans").filter { it in listOf("auto", "low", "medium", "high") }.forEach { fan ->
            button((if (s.raw("fan") == fan) "✓ " else "") + "Fläkt " + fanLabel(fan), manual && s.raw("climateState") == "heat" && s.raw("fan") != fan) {
                execute("Fläkt", validate = { it.raw("preset") == "Manuellt" && it.raw("climateState") == "heat" && fan in it.options("fans") },
                    domain = "climate", action = "set_fan_mode", values = mapOf("entity_id" to IVT, "fan_mode" to fan),
                    verified = { _, after -> after.raw("fan") == fan })
            }
        }
        graph("ivtW", ORANGE)
        button("Eldvakt ›", color = ORANGE) { open("FIRE") }
    }

    private fun climate(s: Snapshot) {
        text("Ute " + s.format("outside", 1) + "°C", 23f, BLUE, true)
        text("Tryck på ett rum", 12f, MUTED)
        rooms.forEach { room ->
            button(room.icon + " " + room.name + " " + s.roomText(room), color = tempColor(s.roomValue(room))) { open("room:" + room.key) }
        }
        text("≈ uppskattad temperatur", 12f, MUTED)
        text("🏡 Husläge", 16f, BLUE, true)
        s.options("houseOptions").filter { it in listOf("Hemma", "Borta", "Bortrest", "Natt", "Bio", "Gäst", "Städ") }.forEach { mode ->
            button((if (s.raw("houseMode") == mode) "✓ " else "") + mode, s.raw("houseMode") != mode) {
                confirm("Ändra husläge till $mode?") {
                    execute("Husläge", validate = { mode in it.options("houseOptions") && it.raw("houseMode") != null },
                        domain = "input_select", action = "select_option", values = mapOf("entity_id" to HOUSE_MODE, "option" to mode),
                        verified = { _, after -> after.raw("houseMode") == mode })
                }
            }
        }
    }

    private fun room(s: Snapshot, room: Room) {
        text(room.icon + " " + room.name, 18f, BLUE, true)
        text(s.roomText(room), 29f, tempColor(s.roomValue(room)), true)
        if (room.estimated) text("Uppskattat värde", 13f, MUTED)
        else {
            text("RF " + s.format(room.key + "RH", 1) + "%")
            text("Trend 60 min: " + s.format(room.key + "Trend", 2) + "°C", 14f)
            text("Kvalitet: " + s.text(room.key + "Quality"), 13f, MUTED)
            text(when(s.raw(room.key + "Alarm")) { "on" -> "⚠ Klimatavvikelse"; "off" -> "Ingen rapporterad avvikelse"; else -> "Avvikelsestatus okänd" }, 13f)
        }
        graph(room.key, BLUE)
    }

    private fun car(s: Snapshot) {
        text(s.format("soc") + "%", 32f, socColor(s.number("soc")), true)
        bar(s.number("soc"), 100.0, socColor(s.number("soc")))
        text(s.carStatus() + " · " + s.format("carW") + " W")
        text(s.format("carDay", 1) + " kWh idag")
        text("⏰ " + s.text("schedule"))
        text("📍 " + s.text("location"))
        text("Laddläge: " + s.text("chargeMode"), 15f, BLUE, true)
        val labels = mapOf("preheat" to "Förvärm bilen", "charge" to "Ladda nu", "auto" to "Automatisk laddning", "block" to "Blockera laddning", "deadline" to "Klar inom 2 h")
        scripts.forEach { (key, entity) ->
            val available = s.raw(key) == "off"
            button(labels.getValue(key) + if (available) "" else " (ej tillg.)", available, GREEN) {
                confirm(labels.getValue(key) + "?") {
                    execute(labels.getValue(key), validate = { it.raw(key) == "off" },
                        domain = "script", action = "turn_on", values = mapOf("entity_id" to entity),
                        verified = { before, after ->
                            val mode = when (key) { "auto" -> "Auto"; "charge" -> "Ladda nu"; else -> null }
                            if (mode != null) after.raw("chargeMode") == mode
                            else after.raw(key + "Triggered") != null && after.raw(key + "Triggered") != before.raw(key + "Triggered")
                        })
                }
            }
        }
        text("Skriptbekräftelse är inte bevis på fysisk laddning eller uppvärmning.", 12f, MUTED)
    }

    private fun fire(s: Snapshot) {
        text(if (s.away()) "Bortrest – inga råd" else s.text("fire"), 17f, ORANGE, true)
        text(s.text("firePhase"))
        text(s.format("fireStock") + " klabbar kvar", 21f)
        text(s.format("fireRegistered") + " registrerade idag")
        s.options("fireWhy").take(4).forEach { text(it, 13f, MUTED) }
        text("Registrera faktiskt inlagd ved", 15f, ORANGE, true)
        button("− Klabb", logCount > 1) { logCount--; render() }
        text(logCount.toString(), 26f, WHITE, true)
        button("+ Klabb", logCount < 10) { logCount++; render() }
        button("Registrera $logCount klabbar", !s.away() && s.raw("fire") != null && s.number("fireStock") != null, ORANGE) {
            val count = logCount
            confirm("Registrera $count klabbar? Vedlagret minskar.") {
                execute("Vedregistrering", validate = { !it.away() && it.raw("fire") != null && (it.number("fireStock") ?: -1.0) >= count },
                    domain = "kamin_advisor", action = "add_logs", values = mapOf("logs" to count),
                    verified = { before, after -> before.number("fireStock")?.let { after.number("fireStock") == it - count } == true })
            }
        }
    }

    private fun guard(s: Snapshot) {
        val alerts = s.alerts()
        text(if (alerts.isEmpty()) "● Normal rapporterad drift" else alerts.size.toString() + " avvikelser", 20f, if (alerts.isEmpty()) GREEN else GOLD, true)
        alerts.forEach { text("⚠ $it", 14f, GOLD) }
        text("Status gäller senaste avläsningen. Driftvakt ersätter inte HA:s pushlarm.", 13f, MUTED)
        button("Energi ›") { open("ENERGY") }
        button("Värmedrift ›") { open("HEAT") }
        button("Klimat ›") { open("CLIMATE") }
    }

    private fun confirm(prompt: String, action: () -> Unit) {
        if (busy) return
        AlertDialog.Builder(this).setMessage(prompt)
            .setNegativeButton("Avbryt", null)
            .setPositiveButton("Bekräfta") { _, _ -> if (!busy) action() }
            .show()
    }

    private fun reload() {
        if (busy) return
        busy = true
        message = "Hämtar…"
        render()
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    withTimeout(15_000L) {
                        val server = checkNotNull(serverManager.getServer())
                        val s = readSnapshot(serverManager.integrationRepository(server.id))
                        WatchHistory.record(this@TrustalundActivity, server.id.toString(), s)
                        server.id to s
                    }
                }
                serverId = result.first
                snapshot = result.second
                message = ""
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                snapshot = null
                message = "HA svarar inte"
            } catch (e: Exception) {
                snapshot = null
                message = "Ingen kontakt med HA"
                Timber.w(e, "Trustalund refresh failed")
            } finally {
                busy = false
                render()
            }
        }
    }

    private fun execute(
        label: String,
        validate: (Snapshot) -> Boolean,
        domain: String,
        action: String,
        values: Map<String, Any?>,
        verified: (Snapshot, Snapshot) -> Boolean,
    ) {
        val id = serverId ?: return
        if (busy) return
        busy = true
        message = "$label: väntar på HA…"
        render()
        lifecycleScope.launch {
            var sent = false
            try {
                val result = withContext(Dispatchers.IO) {
                    withTimeout(25_000L) {
                        check(serverManager.getServer()?.id == id)
                        val repository: IntegrationRepository = serverManager.integrationRepository(id)
                        val before = readSnapshot(repository)
                        check(validate(before)) { "State changed" }
                        // One explicit call only; no automatic retry by this screen.
                        sent = true
                        repository.callAction(domain, action, values)
                        var after = readSnapshot(repository)
                        repeat(4) {
                            if (!verified(before, after)) {
                                delay(700)
                                after = readSnapshot(repository)
                            }
                        }
                        WatchHistory.record(this@TrustalundActivity, id.toString(), after)
                        after to verified(before, after)
                    }
                }
                snapshot = result.first
                message = if (result.second) "✓ $label bekräftat i HA" else "⚠ $label skickat, ej bekräftat"
                updateTiles()
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                snapshot = null
                message = if (sent) "Utfall okänt – uppdatera före nytt försök" else "Ingen åtgärd skickad"
            } catch (e: Exception) {
                snapshot = null
                message = if (sent) "Utfall okänt – uppdatera före nytt försök" else "Ändrat läge eller anslutningsfel. Uppdatera."
                Timber.w(e, "Trustalund action not verified")
            } finally {
                busy = false
                render()
            }
        }
    }

    private fun updateTiles() {
        val updater = TileService.getUpdater(this)
        listOf(TrustalundEnergyTile::class.java, TrustalundHeatTile::class.java, TrustalundClimateTile::class.java,
            TrustalundCarTile::class.java, TrustalundFireTile::class.java, TrustalundGuardTile::class.java).forEach {
            try { updater.requestUpdate(it) } catch (e: Exception) { Timber.w(e, "Tile update failed") }
        }
    }
}

private class HistoryGraph(context: Context, private val samples: List<Sample>, color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = 2f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (samples.size < 2) return
        val now = System.currentTimeMillis()
        val start = now - 3_600_000L
        val min = samples.minOf { it.value }
        val max = samples.maxOf { it.value }
        val range = (max - min).coerceAtLeast(0.5)
        fun x(s: Sample) = ((s.time - start).toDouble() / (now - start) * width).toFloat()
        fun y(s: Sample) = (height - 5f - (s.value - min) / range * (height - 10f)).toFloat()
        samples.forEach { canvas.drawCircle(x(it), y(it), paint.strokeWidth / 2f, paint) }
        samples.zipWithNext().filter { (a, b) -> b.time - a.time <= 600_000L }.forEach { (a, b) ->
            canvas.drawLine(x(a), y(a), x(b), y(b), paint)
        }
    }
}
