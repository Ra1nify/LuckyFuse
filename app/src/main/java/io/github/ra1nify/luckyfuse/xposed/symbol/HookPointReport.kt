package io.github.ra1nify.luckyfuse.xposed.symbol

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/** State of one hook point. */
enum class HookPointStatus {
    FOUND,
    MISSING,
    OPTIONAL,
    ERROR
}

/** One reported hook point with a locatable reason. */
data class HookPoint(
    val name: String,
    val status: HookPointStatus,
    val reason: String? = null
)

/** Per-host scan report: hook point states plus isolated scan errors. */
class HookPointReport(private val tag: String) {

    private val points = ArrayList<HookPoint>()
    private val errors = ArrayList<String>()

    fun found(name: String, reason: String? = null) {
        points += HookPoint(name, HookPointStatus.FOUND, reason)
    }

    fun missing(name: String, reason: String) {
        points += HookPoint(name, HookPointStatus.MISSING, reason)
    }

    fun optional(name: String, reason: String) {
        points += HookPoint(name, HookPointStatus.OPTIONAL, reason)
    }

    fun error(name: String, reason: String) {
        points += HookPoint(name, HookPointStatus.ERROR, reason)
        errors += "$name: $reason"
    }

    fun error(name: String, throwable: Throwable) {
        error(name, describe(throwable))
        Log.e(tag, "HookPoint[$name] state=ERROR", throwable)
    }

    /** Runs one scan group; a throw becomes an ERROR point plus a scan error, never a crash. */
    fun <T> isolate(point: String, block: () -> T?): T? = try {
        block()
    } catch (t: Throwable) {
        error(point, t)
        null
    }

    fun points(): List<HookPoint> = points.toList()

    fun scanErrors(): List<String> = errors.toList()

    fun statusOf(name: String): HookPointStatus =
        points.firstOrNull { it.name == name }?.status ?: HookPointStatus.MISSING

    /** Uniform log format: one line per hook point plus a summary and the scan errors. */
    fun log(summary: String) {
        logPoints(tag, points)
        if (errors.isNotEmpty()) Log.w(tag, "scanErrors(${errors.size}): $errors")
        Log.i(tag, summary)
    }

    /** Logs the point lines plus the uniform status line. */
    fun logStatus(
        spec: String,
        pkg: String,
        source: String,
        installed: Int = -1,
        total: Int = -1
    ) {
        log(statusLine(spec, pkg, source, points(), scanErrors(), installed, total))
    }

    fun toJson(): JSONArray = pointsToJson(points)

    companion object {

        fun describe(t: Throwable): String = "${t.javaClass.simpleName}: ${t.message}"

        /** Serializes hook points for symbol-cache persistence. */
        fun pointsToJson(points: List<HookPoint>): JSONArray {
            val arr = JSONArray()
            for (point in points) {
                arr.put(
                    JSONObject()
                        .put("name", point.name)
                        .put("status", point.status.name)
                        .put("reason", point.reason ?: "")
                )
            }
            return arr
        }

        /** One line per hook point, in the same format [log] prints. */
        fun logPoints(tag: String, points: List<HookPoint>) {
            for (point in points) {
                val line = buildString {
                    append("HookPoint[").append(point.name).append("] state=").append(point.status)
                    point.reason?.let { append(" reason=").append(it) }
                }
                when (point.status) {
                    HookPointStatus.FOUND -> Log.i(tag, line)
                    HookPointStatus.OPTIONAL -> Log.d(tag, line)
                    HookPointStatus.MISSING -> Log.w(tag, line)
                    HookPointStatus.ERROR -> Log.e(tag, line)
                }
            }
        }

        /** Shared `points=N (found=.. missing=.. optional=.. error=..) scanErrors=M` suffix. */
        fun countsSuffix(points: List<HookPoint>, scanErrors: List<String>): String {
            val found = points.count { it.status == HookPointStatus.FOUND }
            val missing = points.count { it.status == HookPointStatus.MISSING }
            val optional = points.count { it.status == HookPointStatus.OPTIONAL }
            val error = points.count { it.status == HookPointStatus.ERROR }
            return "points=${points.size} (found=$found missing=$missing optional=$optional " +
                "error=$error) scanErrors=${scanErrors.size}"
        }

        /** Builds the shared status line. */
        fun statusLine(
            spec: String,
            pkg: String,
            source: String,
            points: List<HookPoint>,
            scanErrors: List<String>,
            installed: Int = -1,
            total: Int = -1
        ): String = buildString {
            append("status spec=").append(spec)
            append(" pkg=").append(pkg)
            append(" source=").append(source)
            append(" points=").append(points.size)
            append(" found=").append(points.count { it.status == HookPointStatus.FOUND })
            append(" missing=").append(points.count { it.status == HookPointStatus.MISSING })
            append(" optional=").append(points.count { it.status == HookPointStatus.OPTIONAL })
            append(" error=").append(points.count { it.status == HookPointStatus.ERROR })
            if (scanErrors.isNotEmpty()) append(" scanErrors=").append(scanErrors.size)
            if (total >= 0) append(" installed=").append(installed).append('/').append(total)
        }

        fun pointsFromJson(arr: JSONArray?): List<HookPoint> {
            if (arr == null) return emptyList()
            val out = ArrayList<HookPoint>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "")
                if (name.isEmpty()) continue
                val status = runCatching {
                    HookPointStatus.valueOf(obj.optString("status", HookPointStatus.MISSING.name))
                }.getOrDefault(HookPointStatus.MISSING)
                out += HookPoint(name, status, obj.optString("reason", "").takeIf { it.isNotEmpty() })
            }
            return out
        }

        fun stringsFromJson(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).map { arr.optString(it) }
        }
    }
}
