package app.pakka.agent

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One step of the on-device agent: what ran, with which tool, and how long it took. */
data class TraceStep(
    val name: String,
    val tool: String,
    val millis: Long,
    val detail: String,
    val ok: Boolean = true,
)

/**
 * Records every agent step so the user (and judges, and HackTracker) can see exactly what
 * the AI did, on which engine, and at what cost. Nothing here is mocked: timings are wall-clock.
 */
class Tracer {
    private val _steps = MutableStateFlow<List<TraceStep>>(emptyList())
    val steps: StateFlow<List<TraceStep>> = _steps.asStateFlow()

    private val _running = MutableStateFlow<String?>(null)
    /** Name of the step in progress, for live UI. */
    val running: StateFlow<String?> = _running.asStateFlow()

    suspend fun <T> step(
        name: String,
        tool: String,
        describe: (T) -> String = { "" },
        block: suspend () -> T,
    ): T {
        _running.value = name
        val t0 = SystemClock.elapsedRealtime()
        try {
            val result = block()
            record(TraceStep(name, tool, SystemClock.elapsedRealtime() - t0, describe(result)))
            return result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            record(TraceStep(name, tool, SystemClock.elapsedRealtime() - t0, e.message ?: e.javaClass.simpleName, ok = false))
            throw e
        } finally {
            _running.value = null
        }
    }

    private fun record(s: TraceStep) = _steps.update { it + s }

    val totalMillis: Long get() = _steps.value.sumOf { it.millis }
}

/** Device state around a run: the same signals HackTracker scores (temperature, battery, network). */
data class Vitals(
    val batteryTempC: Float?,
    val batteryPct: Int?,
    val thermal: String,
    /** Bytes this app sent + received on the network; null if the device doesn't report it. */
    val appNetworkBytes: Long?,
) {
    companion object {
        fun read(context: Context): Vitals {
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?.takeIf { it != Int.MIN_VALUE }?.let { it / 10f }
            val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) level * 100 / scale else null
            val pm = context.getSystemService(PowerManager::class.java)
            val thermal = when (pm?.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "Cool"
                PowerManager.THERMAL_STATUS_LIGHT -> "Light"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Critical"
                else -> "Unknown"
            }
            val uid = Process.myUid()
            val tx = TrafficStats.getUidTxBytes(uid)
            val rx = TrafficStats.getUidRxBytes(uid)
            val net = if (tx == TrafficStats.UNSUPPORTED.toLong() || rx == TrafficStats.UNSUPPORTED.toLong()) null else tx + rx
            return Vitals(temp, pct, thermal, net)
        }
    }
}
