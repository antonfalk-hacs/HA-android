package io.homeassistant.companion.android.trustalund

import android.graphics.Color
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders as L
import androidx.wear.protolayout.ModifiersBuilders as M
import androidx.wear.protolayout.ResourceBuilders.Resources
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.tiles.EventBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import io.homeassistant.companion.android.common.data.servers.ServerManager
import io.homeassistant.companion.android.tiles.requestUpdateOnEnter
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.withTimeout
import timber.log.Timber

internal val GOLD = Color.rgb(255, 213, 79)
internal val ORANGE = Color.rgb(255, 171, 112)
internal val BLUE = Color.rgb(144, 202, 249)
internal val GREEN = Color.rgb(129, 199, 132)
internal val RED = Color.rgb(255, 110, 110)
internal val MUTED = Color.rgb(185, 197, 207)
internal val PANEL = Color.rgb(35, 40, 46)
internal val WHITE = Color.WHITE

internal fun socColor(soc: Double?) = when {
    soc == null -> MUTED
    soc < 20 -> RED
    soc < 60 -> GOLD
    else -> GREEN
}
internal fun tempColor(value: Double?) = when {
    value == null -> MUTED
    value < 10 -> BLUE
    value < 18 -> Color.rgb(179, 229, 252)
    value >= 23 -> ORANGE
    else -> WHITE
}

enum class WatchPage(val title: String, val color: Int) {
    ENERGY("⚡ ENERGI", GOLD), HEAT("🔥 VÄRMEDRIFT", ORANGE), CLIMATE("🌡 KLIMAT", BLUE),
    CAR("🚗 VOLVO", GREEN), FIRE("🔥 ELDVAKT", ORANGE), GUARD("🛡 DRIFTVAKT", BLUE)
}

abstract class TrustalundTile : TileService() {
    protected abstract val page: WatchPage
    protected abstract val manager: ServerManager
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<Tile> = scope.future {
        val content = try {
            withTimeout(12_000L) {
                val server = checkNotNull(manager.getServer())
                val snapshot = readSnapshot(manager.integrationRepository(server.id))
                WatchHistory.record(this@TrustalundTile, server.id.toString(), snapshot)
                panel(snapshot)
            }
        } catch (e: CancellationException) {
            if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            errorPanel("Ingen kontakt med HA")
        } catch (e: Exception) {
            Timber.w(e, "Trustalund tile could not fetch data")
            errorPanel("Data saknas · öppna appen")
        }

        Tile.Builder()
            .setResourcesVersion("trustalund1")
            .setFreshnessIntervalMillis(300_000L)
            .setTileTimeline(Timeline.fromLayoutElement(content))
            .build()
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<Resources> = scope.future {
        Resources.Builder().setVersion(requestParams.version).build()
    }

    override fun onRecentInteractionEventsAsync(events: List<EventBuilders.TileInteractionEvent>): ListenableFuture<Void?> = scope.future {
        requestUpdateOnEnter(events) { true }
        null
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun label(text: String, size: Float = 14f, color: Int = WHITE, bold: Boolean = false): L.Text =
        L.Text.Builder().setText(text).setMaxLines(1)
            .setFontStyle(L.FontStyle.Builder().setSize(sp(size)).setColor(argb(color)).apply {
                if (bold) setWeight(L.FONT_WEIGHT_BOLD)
            }.build()).build()

    private fun spacer(height: Float) = L.Spacer.Builder().setHeight(dp(height)).build()
    private fun line() = L.Box.Builder().setWidth(dp(132f)).setHeight(dp(1f))
        .setModifiers(M.Modifiers.Builder().setBackground(M.Background.Builder().setColor(argb(PANEL)).build()).build()).build()

    private fun button(text: String, route: String = page.name, color: Int = page.color, width: Float = 148f): L.Box {
        val launch = ActionBuilders.LaunchAction.Builder().setAndroidActivity(
            ActionBuilders.AndroidActivity.Builder().setPackageName(packageName)
                .setClassName(TrustalundActivity::class.java.name)
                .addKeyToExtraMapping("route", ActionBuilders.AndroidStringExtra.Builder().setValue(route).build()).build(),
        ).build()
        return L.Box.Builder().setWidth(dp(width)).setHeight(dp(40f))
            .setModifiers(M.Modifiers.Builder()
                .setBackground(M.Background.Builder().setColor(argb(PANEL)).setCorner(M.Corner.Builder().setRadius(dp(18f)).build()).build())
                .setClickable(M.Clickable.Builder().setId("open_" + route).setOnClick(launch).build()).build())
            .addContent(label(text, 14f, color, true)).build()
    }

    private fun battery(value: Double?): L.Row {
        val row = L.Row.Builder()
        val filled = ((value ?: 0.0).coerceIn(0.0, 100.0) / 10.0).toInt()
        repeat(10) { i ->
            row.addContent(L.Box.Builder().setWidth(dp(11f)).setHeight(dp(7f))
                .setModifiers(M.Modifiers.Builder().setBackground(M.Background.Builder()
                    .setColor(argb(if (i < filled) socColor(value) else PANEL))
                    .setCorner(M.Corner.Builder().setRadius(dp(2f)).build()).build()).build()).build())
            if (i < 9) row.addContent(L.Spacer.Builder().setWidth(dp(2f)).build())
        }
        return row.build()
    }

    private fun column() = L.Column.Builder().addContent(label(page.title, 15f, page.color, true)).addContent(spacer(5f))
    private fun box(column: L.Column.Builder): L.Box = L.Box.Builder().addContent(column.build()).build()
    private fun errorPanel(message: String): L.Box = box(column().addContent(label(message, 13f, GOLD)).addContent(spacer(8f)).addContent(button("Öppna ›")))

    private fun panel(s: Snapshot): L.Box {
        val c = column()
        when (page) {
            WatchPage.ENERGY -> {
                c.addContent(label(s.format("houseW") + " W", 29f, WHITE, true))
                c.addContent(label(s.daily() + " kWh" + (if (s.dailySource() == "Tibber reservkälla") "*" else "") + " · " + s.format("price", 2) + " kr/kWh", 13f, GOLD))
                c.addContent(spacer(5f)).addContent(line()).addContent(spacer(4f))
                c.addContent(label("IVT " + s.format("ivtW") + " · GV " + s.format("floorW"), 14f))
                c.addContent(label("RAD " + s.format("radW") + " · VV " + s.format("waterW"), 14f))
                c.addContent(spacer(5f)).addContent(button("Faser & energi ›"))
            }
            WatchPage.HEAT -> {
                c.addContent(label(s.format("ivtW") + " W", 27f, WHITE, true))
                val comp = s.raw("compressor")
                c.addContent(label((when(comp) { "on" -> "● Drift"; "off" -> "○ Vila"; else -> "? Drift" }) + " · " + s.format("ivtDay", 1) + " kWh", 14f, if (comp == "on") GREEN else MUTED))
                c.addContent(spacer(4f))
                c.addContent(button(s.text("preset").take(18) + " ▾", "preset"))
                c.addContent(spacer(3f))
                c.addContent(button(s.format("target") + "° · Fläkt " + fanLabel(s.text("fan")) + " ›", "heat_controls"))
            }
            WatchPage.CLIMATE -> {
                c.addContent(label("Ute " + s.format("outside", 1) + "°", 19f, BLUE, true))
                listOf(listOf("vardagsrum", "kok"), listOf("sovrum", "hall_uppe"), listOf("ytterhall", "kallare")).forEach { pair ->
                    val r = L.Row.Builder()
                    pair.map { key -> rooms.first { it.key == key } }.forEach { room ->
                        r.addContent(L.Box.Builder().setWidth(dp(76f)).setHeight(dp(25f))
                            .addContent(label(room.icon + " " + s.roomText(room), 14f, tempColor(s.roomValue(room)))).build())
                    }
                    c.addContent(r.build())
                }
                c.addContent(spacer(3f)).addContent(button("Rum & husläge ›"))
            }
            WatchPage.CAR -> {
                val soc = s.number("soc")
                c.addContent(label(s.format("soc") + "%", 29f, socColor(soc), true))
                c.addContent(battery(soc)).addContent(spacer(5f))
                c.addContent(label(s.carStatus().take(19) + " · " + s.format("carW") + " W"))
                c.addContent(label(s.format("carDay", 1) + " kWh · " + s.text("schedule").take(12), 13f, MUTED))
                c.addContent(spacer(4f)).addContent(button("Laddning & klimat ›"))
            }
            WatchPage.FIRE -> {
                c.addContent(label(s.text("firePhase").take(23), 14f, ORANGE))
                c.addContent(label(if (s.away()) "Bortrest" else s.text("fire").take(23), 14f, WHITE, true))
                c.addContent(label(s.format("fireStock") + " klabbar kvar", 17f))
                c.addContent(label(s.format("fireRegistered") + " registrerade idag", 13f, MUTED))
                c.addContent(spacer(6f)).addContent(button("Eldvakt ›"))
            }
            WatchPage.GUARD -> {
                val alerts = s.alerts()
                c.addContent(label(if (alerts.isEmpty()) "● Normal drift" else alerts.size.toString() + " avvikelser", 19f, if (alerts.isEmpty()) GREEN else GOLD, true))
                alerts.take(2).forEach { c.addContent(label(it.take(23), 13f, GOLD)) }
                c.addContent(label("Hus: " + s.text("houseMode"), 14f))
                c.addContent(spacer(6f)).addContent(button("Driftstatus ›"))
            }
        }
        return box(c)
    }
}

internal fun fanLabel(fan: String) = when (fan) { "auto" -> "Auto"; "low" -> "Låg"; "medium" -> "Med"; "high" -> "Hög"; else -> "–" }

@AndroidEntryPoint
class TrustalundEnergyTile : TrustalundTile() {
    @Inject override lateinit var manager: ServerManager
    override val page = WatchPage.ENERGY
}
@AndroidEntryPoint
class TrustalundHeatTile : TrustalundTile() {
    @Inject override lateinit var manager: ServerManager
    override val page = WatchPage.HEAT
}
@AndroidEntryPoint
class TrustalundClimateTile : TrustalundTile() {
    @Inject override lateinit var manager: ServerManager
    override val page = WatchPage.CLIMATE
}
@AndroidEntryPoint
class TrustalundCarTile : TrustalundTile() {
    @Inject override lateinit var manager: ServerManager
    override val page = WatchPage.CAR
}
@AndroidEntryPoint
class TrustalundFireTile : TrustalundTile() {
    @Inject override lateinit var manager: ServerManager
    override val page = WatchPage.FIRE
}
@AndroidEntryPoint
class TrustalundGuardTile : TrustalundTile() {
    @Inject override lateinit var manager: ServerManager
    override val page = WatchPage.GUARD
}
