package dev.pschmitt.alles

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Process
import android.util.AtomicFile
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import java.io.PrintWriter
import java.io.Writer
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

internal object CrashTrace {
    private const val MAX_TRACE = 64 * 1024

    data class Report(val trace: String, val modifiedAt: Long)

    private fun file(context: Context) = context.noBackupFilesDir.resolve("last-crash.txt")

    private fun preferences(context: Context) =
        context.getSharedPreferences("alles-local-crash", Context.MODE_PRIVATE)

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val writing = AtomicBoolean(false)
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            if (writing.compareAndSet(false, true)) {
                runCatching { save(context, thread, error) }
            }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }

    fun latest(context: Context): Report? {
        val file = file(context)
        return runCatching {
                val trace = AtomicFile(file).openRead().bufferedReader().use { it.readText() }
                Report(trace, file.lastModified())
            }
            .getOrNull()
    }

    fun unseen(context: Context): Report? =
        latest(context)?.takeIf {
            it.modifiedAt != preferences(context).getLong("seenAt", 0)
        }

    fun markSeen(context: Context, report: Report) {
        preferences(context).edit { putLong("seenAt", report.modifiedAt) }
    }

    private fun save(context: Context, thread: Thread, error: Throwable) {
        val buffer = StringBuilder()
        val bounded =
            object : Writer() {
                override fun write(chars: CharArray, offset: Int, count: Int) {
                    val length = minOf(count, MAX_TRACE - buffer.length)
                    if (length > 0) buffer.append(chars, offset, length)
                }

                override fun flush() = Unit

                override fun close() = Unit
            }
        PrintWriter(bounded).use { out ->
            out.println("Alles Android ${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_REVISION})")
            out.println("${Instant.now()} · Thread: ${thread.name}")
            out.println()
            error.printStackTrace(out)
        }
        if (buffer.length == MAX_TRACE) buffer.append("\n[Trace truncated]\n")
        val destination = AtomicFile(file(context))
        val output = destination.startWrite()
        try {
            output.write(buffer.toString().toByteArray(Charsets.UTF_8))
            destination.finishWrite(output)
        } catch (failure: Throwable) {
            destination.failWrite(output)
            throw failure
        }
    }
}

@Composable
internal fun CrashTraceDialog(report: CrashTrace.Report, onClose: () -> Unit) {
    val context = LocalContext.current
    var copied by remember(report) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Alles stopped unexpectedly") },
        text = {
            SelectionContainer {
                Text(
                    report.trace,
                    modifier =
                        Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    context
                        .getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("Alles stack trace", report.trace))
                    copied = true
                }
            ) {
                Text(if (copied) "Copied" else "Copy stack trace")
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Continue") } },
    )
}
