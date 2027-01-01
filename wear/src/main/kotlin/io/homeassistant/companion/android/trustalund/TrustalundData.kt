package io.homeassistant.companion.android.trustalund

import android.content.Context
import io.homeassistant.companion.android.common.data.integration.IntegrationRepository
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal const val IVT = "climate.ivt_llvp"
internal const val HOUSE_MODE = "input_select.house_mode"
internal const val CHARGE_MODE = "input_select.v60_charge_mode"
internal const val FIRE = "sensor.kamin_advisor"

internal data class Room(val key: String, val name: String, val icon: String, val entity: String, val estimated: Boolean = false) {
    val prefix get() = "sensor.klimatvakt_" + key
}

internal val rooms = listOf(
    Room("vardagsrum", "Vardagsrum", "🛋", "sensor.klimatvakt_vardagsrum_temperatur"),
    Room("kok", "Kök", "🍳", "sensor.klimatvakt_kok_temperatur"),
    Room("sovrum", "Sovrum", "🛏", "sensor.klimatvakt_sovrum_temperatur"),
    Room("hall_uppe", "Hall uppe", "⬆", "sensor.klimatvakt_hall_uppe_temperatur"),
    Room("ytterhall", "Ytterhall", "🚪", "sensor.klimatvakt_ytterhall_temperatur"),
    Room("tvattstuga", "Tvättstuga", "🧺", "sensor.klimatvakt_tvattstuga_temperatur"),
    Room("kallare", "Källare", "🧱", "sensor.klimatvakt_kallare_temperatur"),
    Room("kontor", "Kontor", "💻", "sensor.kontorstemperatur_uppskattad", true),
    Room("garage", "Garage", "🚗", "sensor.garagetemperatur_uppskattad_filter", true),
    Room("uterum", "Uterum", "🌿", "sensor.uterumstemperatur_uppskattad_filter", true),
)

internal val loads = linkedMapOf("ivtW" to "IVT", "floorW" to "Golvvärme ≈", "radW" to "Radiatorer ≈", "waterW" to "Varmvatten ≈", "carW" to "Bil")
internal val loadEnergy = linkedMapOf("ivtDay" to "IVT", "hallDay" to "GV hall ≈", "bathDay" to "GV badrum ≈", "radDay" to "Radiatorer ≈", "waterDay" to "Varmvatten ≈", "carDay" to "Bil")

internal val scripts = linkedMapOf(
    "preheat" to "script.v60_preheat_now",
    "charge" to "script.v60_charging_allow",
    "auto" to "script.v60_auto",
    "block" to "script.v60_charging_block",
    "deadline" to "script.v60_klar_inom_2_h",
)

private val stateSources = linkedMapOf(
    "houseW" to "sensor.trustalund_husforbrukning",
    "day" to "sensor.trustalund_energi_idag",
    "dayFallback" to "sensor.tibber_pulse_trustalund_accumulated_consumption",
    "ledger" to "sensor.trustalund_total_energiimport_realtid",
    "price" to "sensor.trustalund_aktuellt_elpris",
    "ivtW" to "sensor.ivt_llvp_uppmatt_effekt",
    "ivtDay" to "sensor.ivt_llvp_energi_idag",
    "floorW" to "sensor.golvvarme_effekt",
    "hallDay" to "sensor.golvvarme_hall_energi_idag",
    "bathDay" to "sensor.golvvarme_badrum_energi_idag",
    "radW" to "sensor.load_detector_radiatorer_effekt",
    "radDay" to "sensor.radiatorer_energi_idag",
    "waterW" to "sensor.load_detector_vvb_effekt_uppskattad",
    "waterDay" to "sensor.vvb_uppskattad_energi_idag",
    "carW" to "sensor.goe_418148_nrg_11",
    "carDay" to "sensor.go_e_laddare_energi_idag",
    "l1" to "sensor.tibber_pulse_trustalund_current_l1",
    "l2" to "sensor.tibber_pulse_trustalund_current_l2",
    "l3" to "sensor.tibber_pulse_trustalund_current_l3",
    "compressor" to "binary_sensor.ivt_llvp_kompressor_aktiv_uppskattad",
    "climateState" to IVT,
    "houseMode" to HOUSE_MODE,
    "profile" to "sensor.ivt_llvp_husauto_profil",
    "decision" to "sensor.ivt_llvp_husauto_beslut",
    "outside" to "sensor.utetemperatur_smhi",
    "soc" to "sensor.v60_battery_soc",
    "carStatus" to "sensor.goe_418148_car_value",
    "chargeMode" to CHARGE_MODE,
    "schedule" to "sensor.v60_planerad_laddning_klocka_2",
    "location" to "sensor.v60_location_pretty",
    "fire" to FIRE,
    "pulseHealth" to "binary_sensor.trustalund_drift_tibber_pulse_frisk",
    "ivtHealth" to "binary_sensor.trustalund_drift_ivt_matning_frisk",
    "goeHealth" to "binary_sensor.trustalund_drift_go_e_frisk",
    "cellarHealth" to "binary_sensor.trustalund_drift_kallargivare_frisk",
    "ivtAlarm" to "input_boolean.trustalund_drift_ivt_lageffekt_larmat",
).apply {
    rooms.forEach { room ->
        put(room.key, room.entity)
        if (!room.estimated) {
            put(room.key + "RH", room.prefix + "_luftfuktighet")
            put(room.key + "Trend", room.prefix + "_temperaturtrend_60_min")
            put(room.key + "Quality", room.prefix + "_temperaturkvalitet")
            put(room.key + "Alarm", "binary_sensor.klimatvakt_" + room.key + "_avvikelse")
        }
    }
    scripts.forEach { (key, entity) -> put(key, entity) }
}

private val attrSources = linkedMapOf(
    "preset" to (IVT to "preset_mode"),
    "presets" to (IVT to "preset_modes"),
    "target" to (IVT to "temperature"),
    "minimum" to (IVT to "min_temp"),
    "maximum" to (IVT to "max_temp"),
    "step" to (IVT to "target_temp_step"),
    "fan" to (IVT to "fan_mode"),
    "fans" to (IVT to "fan_modes"),
    "houseOptions" to (HOUSE_MODE to "options"),
    "chargeOptions" to (CHARGE_MODE to "options"),
    "fireText" to (FIRE to "watch_text"),
    "firePhase" to (FIRE to "fire_phase_text"),
    "fireStock" to (FIRE to "wood_stock_logs"),
    "fireRegistered" to (FIRE to "registered_logs_today"),
    "fireWhy" to (FIRE to "why"),
    "ledgerStatus" to ("sensor.trustalund_total_energiimport_realtid" to "status"),
).apply { scripts.forEach { (key, entity) -> put(key + "Triggered", entity to "last_triggered") } }

private val snapshotTemplate = buildString {
    append("{{ {")
    stateSources.forEach { (key, entity) -> append("'$key': states('$entity'),") }
    attrSources.forEach { (key, pair) ->
        append("'$key': state_attr('" + pair.first + "','" + pair.second + "')")
        if (pair.second == "last_triggered") append(" | string")
        append(",")
    }
    append("'dayFull': (((as_timestamp(state_attr('sensor.trustalund_energi_idag','last_reset'),0) - as_timestamp(today_at('00:00'))) | abs) < 60),")
    append("'time': as_timestamp(now())} | to_json }}")
}

internal class Snapshot(private val json: JSONObject) {
    fun raw(key: String): String? = json.optString(key, "").takeUnless {
        it.isBlank() || it in listOf("unknown", "unavailable", "null", "None")
    }
    fun text(key: String): String = raw(key) ?: "–"
    fun number(key: String): Double? = raw(key)?.toDoubleOrNull()?.takeIf { it.isFinite() }
    fun format(key: String, digits: Int = 0): String = formatNumber(number(key), digits)
    fun options(key: String): List<String> {
        val arr = json.optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).map { arr.getString(it) }
    }
    private fun completeDay() = number("day") != null && json.optBoolean("dayFull", false)
    fun daily(): String = if (completeDay()) format("day", 1) else format("dayFallback", 1)
    fun dailySource() = if (completeDay()) "Trustalund Energi" else if (number("dayFallback") != null) "Tibber reservkälla" else "Dygnsdata saknas"
    fun timeLabel(): String = number("time")?.let {
        java.text.SimpleDateFormat("HH:mm", Locale.forLanguageTag("sv-SE")).format(java.util.Date((it * 1000).toLong()))
    } ?: "–"
    fun carStatus() = when (raw("carStatus")) {
        "Idle" -> "Viloläge"
        "Charging" -> "Laddar"
        "Finished" -> "Klar"
        "Waiting", "Wait for car" -> "Väntar på bil"
        else -> text("carStatus")
    }
    fun roomValue(room: Room): Double? = if (!room.estimated && raw(room.key + "Quality") != "valid") null else number(room.key)
    fun roomText(room: Room): String = (if (room.estimated) "≈" else "") + formatNumber(roomValue(room), 1) + "°"
    fun alerts(): List<String> = buildList {
        val health = mapOf("pulseHealth" to "Pulse", "ivtHealth" to "IVT-mätning", "goeHealth" to "go-e", "cellarHealth" to "Källargivare")
        health.forEach { (key, name) ->
            when (raw(key)) {
                "off" -> add("$name: fel")
                "on" -> Unit
                else -> add("$name: okänd")
            }
        }
        if (raw("ivtAlarm") == "on") add("IVT: låg effekt i värmeläge")
        if (raw("ivtAlarm") == null) add("IVT-larm: okänt")
        if (raw("ledgerStatus") != "live") add("Energiräkneverk: " + text("ledgerStatus"))
        listOf("l1", "l2", "l3").forEach { key ->
            val amps = number(key)
            if (amps == null) add(key.uppercase() + ": okänd")
            else if (amps >= 18) add(key.uppercase() + ": " + format(key, 1) + " A")
        }
        rooms.filterNot { it.estimated }.forEach { room ->
            if (raw(room.key + "Alarm") == "on") add(room.name + ": klimatavvikelse")
            if (roomValue(room) == null || raw(room.key + "Alarm") == null) add(room.name + ": datakvalitet")
        }
    }
    fun away(): Boolean = raw("houseMode") in listOf("Borta", "Bortrest")
}

internal fun formatNumber(value: Double?, digits: Int = 0): String =
    value?.let { String.format(Locale.forLanguageTag("sv-SE"), "%." + digits + "f", it) } ?: "–"

internal suspend fun readSnapshot(repository: IntegrationRepository): Snapshot {
    val result = checkNotNull(repository.renderTemplate(snapshotTemplate, emptyMap()))
    return Snapshot(JSONObject(result))
}

// Local, opportunistic samples only; not HA Recorder history. Never fabricate missing points.
internal data class Sample(val time: Long, val value: Double)
internal object WatchHistory {
    private val keys = listOf("houseW", "ivtW") + rooms.map { it.key }
    private const val WINDOW_MS = 24 * 60 * 60 * 1000L

    @Synchronized
    fun record(context: Context, serverKey: String, snapshot: Snapshot) {
        val prefs = context.getSharedPreferences("trustalund_samples_" + serverKey, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val editor = prefs.edit()
        keys.forEach { key ->
            val room = rooms.firstOrNull { it.key == key }
            val value = if (room == null) snapshot.number(key) else snapshot.roomValue(room)
            if (value != null) {
                val existing = parse(prefs.getString(key, null)).filter { it.time in (now - WINDOW_MS)..now }
                if (existing.lastOrNull()?.let { now - it.time >= 60_000L } != false) {
                    val updated = (existing + Sample(now, value)).takeLast(720)
                    editor.putString(key, JSONArray().apply {
                        updated.forEach { put(JSONArray().put(it.time).put(it.value)) }
                    }.toString())
                }
            }
        }
        editor.apply()
    }

    @Synchronized
    fun get(context: Context, serverKey: String, key: String, windowMs: Long = 3_600_000L): List<Sample> {
        val prefs = context.getSharedPreferences("trustalund_samples_" + serverKey, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        return parse(prefs.getString(key, null)).filter { it.time in (now - windowMs)..now }
    }

    private fun parse(text: String?): List<Sample> = try {
        val array = JSONArray(text ?: "[]")
        (0 until array.length()).map { i ->
            val point = array.getJSONArray(i)
            Sample(point.getLong(0), point.getDouble(1))
        }
    } catch (_: Exception) {
        emptyList()
    }
}
