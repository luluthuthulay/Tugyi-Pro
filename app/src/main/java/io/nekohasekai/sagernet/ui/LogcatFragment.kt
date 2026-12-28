package io.nekohasekai.sagernet.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
import android.text.style.ForegroundColorSpan
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.LayoutLogcatBinding
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.widget.ListListener
import libcore.Libcore
import moe.matsuri.nb4a.utils.SendLog

class LogcatFragment : ToolbarFragment(R.layout.layout_logcat),
    Toolbar.OnMenuItemClickListener {

    lateinit var binding: LayoutLogcatBinding

    @SuppressLint("RestrictedApi", "WrongConstant")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        toolbar.setTitle(R.string.menu_log)

        toolbar.inflateMenu(R.menu.logcat_menu)
        toolbar.setOnMenuItemClickListener(this)

        binding = LayoutLogcatBinding.bind(view)

        if (Build.VERSION.SDK_INT >= 23) {
            binding.textview.breakStrategy = 0 // simple
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root, ListListener)

        reloadSession()
    }

    private fun getColorForLine(line: String): ForegroundColorSpan {
        var color = ForegroundColorSpan(Color.GRAY)
        when {
            line.contains("INFO[") || line.contains(" [Info]") -> {
                color = ForegroundColorSpan((0xFF86C166).toInt())
            }

            line.contains("ERROR[") || line.contains(" [Error]") -> {
                color = ForegroundColorSpan(Color.RED)
            }

            line.contains("WARN[") || line.contains(" [Warning]") -> {
                color = ForegroundColorSpan(Color.RED)
            }
        }
        return color
    }

    private fun reloadSession() {
        val span = SpannableString(
            // Tugyi Pro: show the last 512KB on screen (was 50KB,
            // ~500 lines - the Phoenix eviction trap). Send log
            // still exports the full file.
            String(SendLog.getNekoLog(512 * 1024))
        )
        var offset = 0
        for (line in span.lines()) {
            // Tugyi Pro: only colour INFO/ERROR/WARN lines. A span
            // per line over 512KB makes the Logs screen slow to
            // open, worst on low-RAM phones.
            if (line.contains("INFO[") || line.contains(" [Info]") ||
                line.contains("ERROR[") || line.contains(" [Error]") ||
                line.contains("WARN[") || line.contains(" [Warning]")
            ) {
                span.setSpan(
                    getColorForLine(line), offset, offset + line.length,
                    SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            offset += line.length + 1
        }
        binding.textview.text = span
        binding.textview.clearFocus()
        // 等 textview 完成最终 layout 再滚动到底部
        binding.textview.doOnLayout {
            binding.scroolview.scrollTo(0, binding.textview.height)
        }
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_clear_logcat -> {
                runOnDefaultDispatcher {
                    try {
                        Libcore.nekoLogClear()
                        Runtime.getRuntime().exec("/system/bin/logcat -c")
                    } catch (e: Exception) {
                        onMainDispatcher {
                            snackbar(e.readableMessage).show()
                        }
                        return@runOnDefaultDispatcher
                    }
                    onMainDispatcher {
                        binding.textview.text = ""
                    }
                }

            }

            R.id.action_send_logcat -> {
                val context = requireContext()
                runOnDefaultDispatcher {
                    SendLog.sendLog(context, "NB4A")
                }
            }

            R.id.action_refresh -> {
                reloadSession()
            }

            R.id.action_export_logcat -> {
                exportLog()
            }
        }
        return true
    }


    // Tugyi Pro log export (Hsu 2026-12-28, Phoenix Pro form):
    // full log to local storage as
    // tugyi-log-v{version}-{yyyyMMdd-HHmmss}.txt with a diagnostic
    // header and a self-verifying end line (line count), so a
    // truncated file is detectable. API 29+: public
    // Downloads/TugyiPro via MediaStore, retry plain Downloads,
    // then app-scoped fallback. The toast names the real place.
    private fun exportLog() {
        val context = requireContext()
        runOnDefaultDispatcher {
            try {
                val now = java.util.Date()
                val stamp = java.text.SimpleDateFormat(
                    "yyyyMMdd-HHmmss", java.util.Locale.US
                ).format(now)
                val version =
                    io.nekohasekai.sagernet.tugyi.TugyiUpdateService.TUGYI_VERSION_TAG
                val name = "tugyi-log-$version-$stamp.txt"
                val logBytes = SendLog.getNekoLog(0)
                val logText = String(logBytes, Charsets.UTF_8)
                val lines = logText.count { it == '\n' }
                val header = buildString {
                    append("Tugyi Pro log export\n")
                    append("version: $version\n")
                    append("phone: ${Build.MANUFACTURER} ${Build.MODEL}\n")
                    append("android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
                    append("exported: $stamp\n")
                    append("log bytes: ${logBytes.size} lines: $lines\n")
                    append("----\n")
                }
                val content = header + logText +
                    "\n---- end of log lines=$lines ----\n"
                val where = writeExport(context, name, content.toByteArray(Charsets.UTF_8))
                onMainDispatcher {
                    snackbar("Saved: $where").show()
                }
            } catch (e: Exception) {
                onMainDispatcher {
                    snackbar(e.readableMessage).show()
                }
            }
        }
    }

    private fun writeExport(
        context: android.content.Context, name: String, bytes: ByteArray
    ): String {
        if (Build.VERSION.SDK_INT >= 29) {
            for (relative in listOf(
                android.os.Environment.DIRECTORY_DOWNLOADS + "/TugyiPro",
                android.os.Environment.DIRECTORY_DOWNLOADS
            )) {
                try {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
                        put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain")
                        put(android.provider.MediaStore.Downloads.RELATIVE_PATH, relative)
                        put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val uri = context.contentResolver.insert(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                    ) ?: continue
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: continue
                    values.clear()
                    values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                    return "$relative/$name"
                } catch (e: Exception) {
                    // try the next place
                }
            }
        }
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        val file = java.io.File(dir, name)
        file.writeBytes(bytes)
        return file.absolutePath
    }
}
