package com.example.i18n

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import org.json.JSONObject
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToLong

class I18nManager(private val context: Context) {

    companion object {
        const val DEFAULT_LANG = "en-US"
        const val AUTO = "auto"

        fun normalizeTag(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            val clean = raw.trim().split('.', '@', limit = 2)[0].replace('_', '-')
            val parts = clean.split('-').filter { it.isNotEmpty() }
            if (parts.isEmpty()) return ""
            val lang = parts[0]
            if (!lang.matches(Regex("[A-Za-z]{2,3}")) || lang.equals("c", true) || lang.equals("posix", true)) {
                return ""
            }
            val out = mutableListOf(lang.lowercase(Locale.US))
            for (p in parts.drop(1)) {
                when {
                    p.length == 4 && p.all { it.isLetter() } ->
                        out.add(p.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) })
                    (p.length == 2 && p.all { it.isLetter() }) || (p.length == 3 && p.all { it.isDigit() }) ->
                        out.add(p.uppercase(Locale.US))
                    else -> break
                }
            }
            return out.joinToString("-")
        }

        private fun splitTag(tag: String): Triple<String, String, String> {
            val parts = tag.split('-')
            val lang = parts.getOrElse(0) { "" }
            var script = ""
            var region = ""
            for (p in parts.drop(1)) {
                if (p.length == 4 && p.all { it.isLetter() }) script = p else region = p
            }
            return Triple(lang, script, region)
        }

        fun bestMatch(wanted: List<String>, codes: Collection<String>): String? {
            val lower = codes.associateBy { it.lowercase(Locale.US) }
            for (w in wanted) {
                val n = normalizeTag(w)
                if (n.isEmpty()) continue
                lower[n.lowercase(Locale.US)]?.let { return it }
                val (lang, script, _) = splitTag(n)
                val same = codes.filter { splitTag(it).first == lang }
                if (same.isEmpty()) continue
                if (script.isNotEmpty()) {
                    same.firstOrNull { splitTag(it).second == script }?.let { return it }
                }
                lower[lang]?.let { return it }
                return same.sorted().first()
            }
            return null
        }

        fun strftimeToSimpleDateFormat(pattern: String): String {
            val sb = StringBuilder()
            var i = 0
            while (i < pattern.length) {
                val c = pattern[i]
                if (c == '%' && i + 1 < pattern.length) {
                    val code = pattern[i + 1]
                    when (code) {
                        'd' -> sb.append("dd")
                        'm' -> sb.append("MM")
                        'Y' -> sb.append("yyyy")
                        'y' -> sb.append("yy")
                        'H' -> sb.append("HH")
                        'I' -> sb.append("hh")
                        'M' -> sb.append("mm")
                        'S' -> sb.append("ss")
                        'p' -> sb.append("a")
                        'b' -> sb.append("MMM")
                        'B' -> sb.append("MMMM")
                        '%' -> sb.append("%")
                        else -> sb.append(code)
                    }
                    i += 2
                } else {
                    if (c.isLetter()) {
                        sb.append("'").append(c).append("'")
                    } else {
                        sb.append(c)
                    }
                    i++
                }
            }
            return sb.toString()
        }
    }

    private val catalogs = mutableMapOf<String, Map<String, String>>()
    private val names = sortedMapOf<String, String>()

    var currentCode: String = DEFAULT_LANG
        private set

    init {
        scanAssets()
    }

    fun scanAssets() {
        catalogs.clear()
        names.clear()
        val files = try {
            context.assets.list("locales")?.sorted() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        for (fn in files) {
            if (!fn.lowercase(Locale.US).endsWith(".json")) continue
            val code = normalizeTag(fn.dropLast(5))
            if (code.isEmpty()) continue
            val map = readJsonAsset("locales/$fn")
            if (map != null) {
                catalogs[code] = map
                names[code] = map["language.name"] ?: code
            }
        }
    }

    private fun readJsonAsset(assetPath: String): Map<String, String>? {
        return try {
            val raw = context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val clean = if (raw.startsWith("\uFEFF")) raw.substring(1) else raw
            val obj = JSONObject(clean)
            val out = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.opt(k)
                if (v is String) {
                    out[k] = v
                }
            }
            out
        } catch (_: Exception) {
            null
        }
    }

    fun available(): Map<String, String> = names.toMap()

    fun systemLanguages(): List<String> {
        val list = mutableListOf<String>()
        val cfg: Configuration = context.resources.configuration
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val locales = cfg.locales
            for (i in 0 until locales.size()) {
                val loc = locales[i]
                val norm = normalizeTag(loc.toLanguageTag())
                if (norm.isNotEmpty() && norm !in list) list.add(norm)
            }
        } else {
            @Suppress("DEPRECATION")
            val norm = normalizeTag(cfg.locale?.toLanguageTag() ?: Locale.getDefault().toLanguageTag())
            if (norm.isNotEmpty()) list.add(norm)
        }
        val defNorm = normalizeTag(Locale.getDefault().toLanguageTag())
        if (defNorm.isNotEmpty() && defNorm !in list) list.add(defNorm)
        return list
    }

    fun detect(): String {
        return bestMatch(systemLanguages(), catalogs.keys)
            ?: if (DEFAULT_LANG in catalogs) DEFAULT_LANG else (catalogs.keys.firstOrNull() ?: DEFAULT_LANG)
    }

    fun resolve(choice: String?): String {
        if (!choice.isNullOrBlank() && choice != AUTO) {
            bestMatch(listOf(choice), catalogs.keys)?.let { return it }
        }
        return detect()
    }

    fun setLanguage(choice: String?): String {
        currentCode = resolve(choice)
        return currentCode
    }

    fun has(key: String): Boolean =
        catalogs[currentCode]?.containsKey(key) == true || catalogs[DEFAULT_LANG]?.containsKey(key) == true

    fun t(key: String, args: Map<String, Any?> = emptyMap()): String {
        var txt = catalogs[currentCode]?.get(key)
            ?: (if (currentCode != DEFAULT_LANG) catalogs[DEFAULT_LANG]?.get(key) else null)
            ?: return key
        if (args.isNotEmpty()) {
            for ((k, v) in args) {
                txt = txt.replace("{$k}", v?.toString() ?: "")
            }
        }
        return txt
    }

    val isRtl: Boolean
        get() = catalogs[currentCode]?.get("language.direction") == "rtl"

    fun decimalSep(): String = if (has("format.decimal")) t("format.decimal") else "."

    fun thousandsSep(): String = if (has("format.thousands")) t("format.thousands") else ","

    fun fmtNum(x: Double, nd: Int = 1): String {
        val raw = String.format(Locale.US, "%.${nd}f", x)
        val sep = decimalSep()
        return if (sep == ".") raw else raw.replace(".", sep)
    }

    fun localizeDecimal(text: String): String {
        val sep = decimalSep()
        return if (sep == ".") text else text.replace(".", sep)
    }

    fun fmtInt(x: Double): String {
        val rounded = x.roundToLong()
        val syms = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = thousandsSep().firstOrNull() ?: ','
        }
        return DecimalFormat("#,##0", syms).format(rounded)
    }

    private fun localeForFormatting(): Locale {
        val parts = currentCode.split('-')
        return if (parts.size >= 2) Locale(parts[0], parts[1]) else Locale(parts[0])
    }

    private fun formatUtcInstant(localUnixSec: Long, strftimeKey: String): String {
        val sdfPattern = strftimeToSimpleDateFormat(t(strftimeKey))
        val sdf = SimpleDateFormat(sdfPattern, localeForFormatting()).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(localUnixSec * 1000L))
    }

    fun fmtDate(localUnixSec: Long): String = formatUtcInstant(localUnixSec, "format.date")

    fun fmtDateShort(localUnixSec: Long): String = formatUtcInstant(localUnixSec, "format.date_short")

    fun fmtDatetime(localUnixSec: Long): String = formatUtcInstant(localUnixSec, "format.datetime")

    fun fmtTime(localUnixSec: Long): String = formatUtcInstant(localUnixSec, "format.time")

    fun fmtMonth(localUnixSec: Long): String = formatUtcInstant(localUnixSec, "format.month_short")

    fun fmtDateLong(localUnixSec: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = localUnixSec * 1000L
        }
        val pyWeekday = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Calendar.MONDAY(2)->0 .. SUNDAY(1)->6
        val wd = t("weekday.$pyWeekday")
        val wdCap = wd.replaceFirstChar { it.titlecase(localeForFormatting()) }
        return t(
            "format.date_long",
            mapOf(
                "weekday" to wdCap,
                "date" to fmtDate(localUnixSec),
                "time" to fmtTime(localUnixSec)
            )
        )
    }

    fun kindLabel(tipo: String, title: Boolean = false): String =
        if (tipo == "corrida") {
            t(if (title) "kind.run.title" else "kind.run")
        } else {
            t(if (title) "kind.walk.title" else "kind.walk")
        }

    fun footLabel(code: String?, default: String = "?"): String = when (code) {
        "low" -> t("foot.low")
        "mid" -> t("foot.mid")
        "high" -> t("foot.high")
        else -> default
    }

    fun levelLabel(code: String?, default: String = "?"): String = when (code) {
        "low" -> t("level.low")
        "mid" -> t("level.mid")
        "high" -> t("level.high")
        else -> default
    }
}
