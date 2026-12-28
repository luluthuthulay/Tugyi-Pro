package io.nekohasekai.sagernet.tugyi

import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Tugyi Pro auto-pull.
 *
 * - On app open, and while the app is open, check the four small GitHub
 *   live files (output/th.txt, sg.txt, jp.txt, us.txt).
 * - Download only if the content hash changed, to save mobile data.
 * - Silent: no dialog, no toast on success or on failure.
 * - Never affects a live tunnel: if connected, a changed list is only
 *   marked pending. It is applied on the next country tap, before the
 *   new connection starts, or when the tunnel stops.
 * - If a fetch fails, the last saved live list stays in place.
 *
 * The poll interval below is only the phone's check interval. Real
 * freshness is limited by the GitHub engine's publish interval
 * (for example every 6 hours); polling faster does not make GitHub
 * publish faster.
 */
object TugyiAutoPull {

    /** Check every 15 minutes while the app is open. */
    private const val POLL_INTERVAL_MS = 15 * 60 * 1000L

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private var pollJob: Job? = null

    /** One silent check of all three countries. Safe to call repeatedly. */
    fun checkNow() {
        runOnDefaultDispatcher {
            for (country in TugyiCountry.all()) {
                try {
                    val text = fetch(country) ?: continue
                    val hash = TugyiEngine.hashOf(text)
                    if (hash == TugyiEngine.lastHash(country)) continue
                    // Changed list found.
                    if (DataStore.serviceState.connected) {
                        // Apply later (next tap / tunnel stop); record
                        // the hash now so the pending list is not
                        // re-detected every poll. If the later apply
                        // fails, pending stays set and retries.
                        TugyiEngine.saveHash(country, hash)
                        TugyiEngine.setPending(country, true)
                    } else if (TugyiEngine.applyUpdateIfIdle(country)) {
                        // Record the hash ONLY after a successful
                        // apply. Saving it first (the old order) left
                        // the group stale when the apply fetch failed:
                        // the hash said "current" while the group
                        // still held the old nodes (phone evidence
                        // 2026-12-10: carrier reset the fetch).
                        TugyiEngine.saveHash(country, hash)
                        // New list in the app: ping-check it in the
                        // background (dead nodes removed, ms kept,
                        // lowest first).
                        TugyiPing.testCountryAsync(country, force = true)
                    } else {
                        // Apply failed (fetch blocked?): keep the old
                        // hash so the next poll retries instead of
                        // waiting for a new engine publish.
                        TugyiLog.i("Tugyi auto-pull ${country.code}: apply failed, will retry")
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // Normal lifecycle (home paused): not a failure,
                    // do not log it as one (Hsu field log 2026-12-28:
                    // "auto-pull failed: ScopeCoroutine was cancelled"
                    // on every open).
                    throw e
                } catch (e: Exception) {
                    // Silent fallback: keep the last saved live list.
                    TugyiLog.i("Tugyi auto-pull ${country.code} failed: ${e.message}")
                }
            }
        }
    }

    /** Start the while-open poll loop. Idempotent; call from onResume. */
    fun startWhileOpen() {
        if (pollJob?.isActive == true) return
        pollJob = runOnDefaultDispatcher {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                checkNow()
            }
        }
    }

    fun stopWhileOpen() {
        pollJob?.cancel()
        pollJob = null
    }

    /** Fetch the live file: GitHub raw first (freshest), then the
     * jsDelivr mirror of the same file. Phone evidence 2026-12-10:
     * the carrier reset direct connections to
     * raw.githubusercontent.com, so the refresh failed while the
     * tunnel worked. The mirror is a different host serving the
     * identical repo content. */
    private fun fetch(country: TugyiCountry): String? =
        fetchFrom(TugyiCountry.liveUrl(country))
            ?: fetchFrom(TugyiCountry.mirrorUrl(country))

    private fun fetchFrom(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "TugyiPro/1.0")
            .header("Cache-Control", "no-cache")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null
                else response.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (e: Exception) {
            null
        }
    }
}
