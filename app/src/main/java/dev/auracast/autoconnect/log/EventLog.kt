package dev.auracast.autoconnect.log

import android.content.Context
import android.util.Log
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class LogLevel { INFO, SUCCESS, WARNING, ERROR }

data class LogEntry(
    val timestamp: Long,
    val level: LogLevel,
    val source: String,
    val message: String,
) {
    val timeText: String get() = FORMAT.format(Instant.ofEpochMilli(timestamp))

    fun toLine() = "$timeText [${level.name}] $source: $message"

    private companion object {
        val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
    }
}

/**
 * Zichtbaar logboek: in-memory voor de UI, gespiegeld naar logcat (tag "AuracastAuto")
 * en naar een tekstbestand in de app-opslag (wordt gedeeld via "Logboek delen").
 */
object EventLog {
    private const val TAG = "AuracastAuto"
    private const val MAX_ENTRIES = 500
    private const val MAX_FILE_BYTES = 512 * 1024

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    @Volatile private var file: File? = null

    fun init(context: Context) {
        file = File(context.filesDir, "events.log")
    }

    fun logFile(): File? = file

    fun info(source: String, message: String) = add(LogLevel.INFO, source, message)
    fun success(source: String, message: String) = add(LogLevel.SUCCESS, source, message)
    fun warn(source: String, message: String) = add(LogLevel.WARNING, source, message)
    fun error(source: String, message: String, t: Throwable? = null) =
        add(LogLevel.ERROR, source, if (t != null) "$message (${t.javaClass.simpleName}: ${t.message})" else message)

    fun clear() {
        _entries.value = emptyList()
        file?.delete()
    }

    private fun add(level: LogLevel, source: String, message: String) {
        val entry = LogEntry(System.currentTimeMillis(), level, source, message)
        when (level) {
            LogLevel.ERROR -> Log.e(TAG, "$source: $message")
            LogLevel.WARNING -> Log.w(TAG, "$source: $message")
            else -> Log.i(TAG, "$source: $message")
        }
        _entries.update { (listOf(entry) + it).take(MAX_ENTRIES) }
        try {
            file?.let { f ->
                if (f.exists() && f.length() > MAX_FILE_BYTES) f.writeText("")
                f.appendText(entry.toLine() + "\n")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Kon logbestand niet schrijven", e)
        }
    }
}
