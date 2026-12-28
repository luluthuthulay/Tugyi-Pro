package io.nekohasekai.sagernet.tugyi

import io.nekohasekai.sagernet.ktx.Logs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tugyi Pro log markers (Hsu, 2026-12-28: previous apps' logs
 * lacked what was needed and had to be fixed again and again -
 * take the lesson and make this log complete in one go).
 *
 * Lessons applied:
 * - Every decision point logs, with the values that pin the cause
 *   (country, counts, node index/id, state, timing).
 * - Failure paths log BEFORE returning - a marker placed after an
 *   early return logs nothing exactly when it is needed.
 * - Markers go through Logs (neko.log, shown on the drawer Logs
 *   screen and included in Send log), never android.util.Log.
 * - Each line carries the time, so a screenshot of the Logs screen
 *   can be matched to what the user just did.
 */
object TugyiLog {
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private fun stamp(): String = synchronized(fmt) { fmt.format(Date()) }

    fun i(message: String) = Logs.i("[${stamp()}] $message")
    fun w(message: String) = Logs.w("[${stamp()}] $message")
    fun e(message: String) = Logs.e("[${stamp()}] $message")
}
