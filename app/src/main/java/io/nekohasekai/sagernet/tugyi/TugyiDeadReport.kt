package io.nekohasekai.sagernet.tugyi

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.fmt.trojan.TrojanBean
import io.nekohasekai.sagernet.fmt.v2ray.VMessBean
import io.nekohasekai.sagernet.ktx.Logs
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Myanmar dead-node reporting (Hsu, 2026-12-10: "အခုလုပ်နေတဲ့
 * process တွေအကုန် engine က လုပ်ရမယ်" - the engine must do all
 * of it itself).
 *
 * The GitHub engine probes nodes from a datacenter and cannot see
 * Myanmar carrier blocking; only a phone in Myanmar can. After a
 * settled ping test, TugyiPing hands the failed profiles here and
 * their server identities are POSTed to the Lovable proxy. The
 * engine merges identities reported by >= 2 devices into its
 * blocklist on its next run, so a Myanmar-dead node stops being
 * published - no manual Termux test any more.
 *
 * Fire-and-forget: any failure is only logged. The all-dead case
 * is never reported (that means the phone's network is down, not
 * the nodes - same guard as the auto-remove in TugyiPing, which
 * only calls this when at least one node was live).
 */
object TugyiDeadReport {

    private const val REPORT_URL =
        "https://tugyi-pro-download-hub.lovable.app/api/nodes/dead"

    /** Random per-install id, so the engine can count distinct
     * devices per dead node. No personal data. */
    private const val KEY_INSTALL_ID = "install_id"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun installId(): String {
        val prefs = TugyiEngine.prefs()
        prefs.getString(KEY_INSTALL_ID, null)?.let { return it }
        val id = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_INSTALL_ID, id).apply()
        return id
    }

    /** Engine identity (scheme, credential, host, port) for a
     * profile, matching node_identity() in engine/test_nodes.py:
     * SS credential is "method:password" (the engine normalizes
     * base64 userinfo to the same form), other credentials are the
     * raw password/uuid. VMess has no engine identity (its URI
     * body is base64 JSON) and is not reported. */
    private fun identityOf(profile: ProxyEntity): JSONObject? {
        val bean = try {
            profile.requireBean()
        } catch (e: Exception) {
            return null
        }
        val host = bean.serverAddress?.trim()?.lowercase() ?: return null
        val port = bean.serverPort ?: return null
        if (host.isEmpty() || port !in 1..65535) return null
        val (scheme, credential) = when (bean) {
            is TrojanBean -> "trojan" to (bean.password ?: "")
            is VMessBean ->
                if (bean.isVLESS) "vless" to (bean.uuid ?: "") else return null
            is ShadowsocksBean -> "ss" to "${bean.method}:${bean.password}"
            is HysteriaBean ->
                (if (bean.protocolVersion == 2) "hysteria2" else "hysteria") to
                    (bean.authPayload ?: "")
            else -> return null
        }
        if (credential.isEmpty()) return null
        return JSONObject()
            .put("scheme", scheme)
            .put("credential", credential)
            .put("host", host)
            .put("port", port)
    }

    /** Report ping-dead profiles to the engine. Called from a
     * background dispatcher; failures only log. */
    fun reportDead(profiles: List<ProxyEntity>) {
        val identities = JSONArray()
        for (profile in profiles) {
            identityOf(profile)?.let { identities.put(it) }
            if (identities.length() >= 50) break
        }
        if (identities.length() == 0) return
        try {
            val body = JSONObject()
                .put("device", installId())
                .put("identities", identities)
                .toString()
            val request = Request.Builder()
                .url(REPORT_URL)
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                Logs.d(
                    "Tugyi dead-report: ${identities.length()} nodes " +
                        "-> ${response.code}"
                )
            }
        } catch (e: Exception) {
            Logs.d("Tugyi dead-report failed: ${e.message}")
        }
    }
}
