package de.radcoach.wakku

import android.content.Context
import android.util.Base64
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.HttpResponseState
import io.hammerhead.karooext.models.OnHttpResponse
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Holt FTP, W′ und die Form aus intervals.icu. Die Anfrage läuft über die Verbindung des Karoo
 * (WLAN oder Handy). Ohne Verbindung bleiben die zuletzt abgerufenen Werte gültig.
 */
object IntervalsSync {
    private const val BASE = "https://intervals.icu/api/v1/athlete/0"
    private const val TIMEOUT_MS = 30_000L

    sealed class Result {
        data class Ok(val values: IcuValues) : Result()
        data object NoKey : Result()
        data class Failed(val message: String) : Result()
    }

    suspend fun sync(context: Context, karoo: KarooSystemService): Result {
        val store = IcuStore(context)
        return try {
            syncInner(store, karoo)
        } catch (e: org.json.JSONException) {
            fail(store, "Unerwartete Antwort von Intervals")
        }
    }

    private suspend fun syncInner(store: IcuStore, karoo: KarooSystemService): Result {
        val key = store.apiKey() ?: return Result.NoKey
        val auth = "Basic " + Base64.encodeToString("API_KEY:$key".toByteArray(), Base64.NO_WRAP)
        val headers = mapOf("Authorization" to auth, "Accept" to "application/json")

        val sport = get(karoo, "$BASE/sport-settings/Ride", headers)
        if (sport.statusCode == 401 || sport.statusCode == 403) {
            return fail(store, "Schlüssel abgelehnt (Fehler ${sport.statusCode})")
        }
        if (sport.statusCode !in 200..299 || sport.body == null) {
            return fail(store, sport.error ?: "Keine Verbindung (Fehler ${sport.statusCode})")
        }

        val s = JSONObject(sport.body)
        val ftp = s.optInt("ftp", 0).takeIf { it in 100..600 }
        val wPrime = s.optInt("w_prime", 0).takeIf { it in 5_000..60_000 }

        // Form zum Tagesbeginn: Stand am Ende von gestern
        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val today = dayFormat.format(Calendar.getInstance().time)
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val day = dayFormat.format(yesterday.time)
        val wellness = get(karoo, "$BASE/wellness/$day", headers)
        val form = if (wellness.statusCode in 200..299 && wellness.body != null) {
            val w = JSONObject(wellness.body)
            val ctl = w.optDouble("ctl", Double.NaN)
            val atl = w.optDouble("atl", Double.NaN)
            // So rechnet Intervals die Form: beide Werte gerundet, dann voneinander abgezogen
            if (ctl.isNaN() || atl.isNaN()) null else ctl.roundToInt() - atl.roundToInt()
        } else {
            null
        }

        val values = IcuValues(ftp, wPrime, form, System.currentTimeMillis(), if (form != null) today else null)
        store.saveValues(values)
        return Result.Ok(values)
    }

    private fun fail(store: IcuStore, msg: String): Result {
        store.saveError(msg)
        return Result.Failed(msg)
    }

    private data class Response(val statusCode: Int, val body: String?, val error: String?)

    private suspend fun get(karoo: KarooSystemService, url: String, headers: Map<String, String>): Response {
        val done = runCatching {
            withTimeoutOrNull(TIMEOUT_MS) {
                callbackFlow<HttpResponseState.Complete> {
                    val id = karoo.addConsumer(
                        OnHttpResponse.MakeHttpRequest("GET", url, headers, waitForConnection = false),
                        onError = { msg -> close(IllegalStateException(msg)) },
                    ) { event: OnHttpResponse ->
                        val st = event.state
                        if (st is HttpResponseState.Complete) {
                            trySend(st)
                            close()
                        }
                    }
                    awaitClose { karoo.removeConsumer(id) }
                }.firstOrNull()
            }
        }
        val c = done.getOrNull() ?: return Response(0, null, done.exceptionOrNull()?.message ?: "Zeitüberschreitung")
        return Response(c.statusCode, c.body?.decodeToString(), c.error)
    }
}
