package com.example.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ShoeItem(
    val id: String,
    val name: String,
    val brand: String = "",
    val initialKm: Double = 0.0,
    val maxKm: Double = 600.0,
    val retired: Boolean = false
)

data class SururuPrefs(
    val peso: Double = 0.0,
    val altura: Double = 0.0,
    val fuso: Double = -3.0,
    val pausa: Int = 300,
    val minDist: Double = 150.0,
    val bateriaMinima: Double = 35.0,
    val ledSegundos: Int = 5,
    val address: String = "",
    val tema: String = "auto", // auto | claro | escuro
    val coresDinamicas: Boolean = true,
    val icone: String = "adaptativo", // adaptativo | classico
    val idioma: String = "auto",
    val cortes: List<String> = emptyList(),
    val fonte: String = "",
    val shoes: List<ShoeItem> = emptyList(),
    val defaultShoeId: String = "",
    val activityShoes: Map<String, String> = emptyMap()
)

class SururuConfig(private val context: Context) {

    val podDataDir: File = File(context.filesDir, "pod_data").apply { mkdirs() }
    val importsDir: File = File(context.filesDir, "imports").apply { mkdirs() }
    private val configFile: File = File(context.filesDir, "config.json")

    val stateFile: File get() = File(podDataDir, "sessions_state.json")
    val outCsvFile: File get() = File(podDataDir, "corridas.csv")
    val outBinFile: File get() = File(podDataDir, "corridas.csv.bin")
    val conflictsCsvFile: File get() = File(podDataDir, "conflicts.csv")

    companion object {
        val SOURCE_CANDIDATES = listOf("sessions_state.json", "corridas.csv.bin", "corridas.bin")
    }

    fun load(): SururuPrefs {
        if (!configFile.exists()) return SururuPrefs()
        return try {
            val obj = JSONObject(configFile.readText(Charsets.UTF_8))
            val cortesArr = obj.optJSONArray("cortes")
            val cortes = if (cortesArr != null) {
                (0 until cortesArr.length()).mapNotNull { i ->
                    cortesArr.optString(i).takeIf { it.isNotBlank() }
                }
            } else emptyList()

            val shoesArr = obj.optJSONArray("shoes")
            val shoes = if (shoesArr != null) {
                (0 until shoesArr.length()).mapNotNull { i ->
                    val s = shoesArr.optJSONObject(i) ?: return@mapNotNull null
                    val id = s.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val name = s.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    ShoeItem(
                        id = id,
                        name = name,
                        brand = s.optString("brand", ""),
                        initialKm = s.optDouble("initial_km", 0.0).let { if (it.isNaN()) 0.0 else it.coerceAtLeast(0.0) },
                        maxKm = s.optDouble("max_km", 600.0).let { if (it.isNaN() || it <= 0.0) 600.0 else it },
                        retired = s.optBoolean("retired", false)
                    )
                }
            } else emptyList()

            val actShoesObj = obj.optJSONObject("activity_shoes")
            val activityShoes = buildMap {
                if (actShoesObj != null) {
                    val keys = actShoesObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = actShoesObj.optString(k)
                        if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                    }
                }
            }

            SururuPrefs(
                peso = obj.optDouble("peso", 0.0).let { if (it.isNaN()) 0.0 else it },
                altura = obj.optDouble("altura", 0.0).let { if (it.isNaN()) 0.0 else it },
                fuso = obj.optDouble("fuso", -3.0).let { if (it.isNaN()) -3.0 else it },
                pausa = obj.optInt("pausa", 300),
                minDist = obj.optDouble("min_dist", 150.0).let { if (it.isNaN()) 150.0 else it },
                bateriaMinima = obj.optDouble("bateria_minima", 35.0).let { if (it.isNaN()) 35.0 else it },
                ledSegundos = obj.optInt("led_segundos", 5),
                address = obj.optString("address", ""),
                tema = obj.optString("tema", "auto").ifBlank { "auto" },
                coresDinamicas = obj.optBoolean("cores_dinamicas", true),
                icone = obj.optString("icone", "adaptativo").ifBlank { "adaptativo" },
                idioma = obj.optString("idioma", "auto").ifBlank { "auto" },
                cortes = cortes,
                fonte = obj.optString("fonte", ""),
                shoes = shoes,
                defaultShoeId = obj.optString("default_shoe_id", ""),
                activityShoes = activityShoes
            )
        } catch (_: Exception) {
            SururuPrefs()
        }
    }

    fun save(prefs: SururuPrefs) {
        val shoesJson = JSONArray().apply {
            prefs.shoes.forEach { s ->
                put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("name", s.name)
                        put("brand", s.brand)
                        put("initial_km", s.initialKm)
                        put("max_km", s.maxKm)
                        put("retired", s.retired)
                    }
                )
            }
        }
        val actShoesJson = JSONObject().apply {
            prefs.activityShoes.forEach { (k, v) -> put(k, v) }
        }
        val obj = JSONObject().apply {
            put("peso", prefs.peso)
            put("altura", prefs.altura)
            put("fuso", prefs.fuso)
            put("pausa", prefs.pausa)
            put("min_dist", prefs.minDist)
            put("bateria_minima", prefs.bateriaMinima)
            put("led_segundos", prefs.ledSegundos)
            put("address", prefs.address)
            put("tema", prefs.tema)
            put("cores_dinamicas", prefs.coresDinamicas)
            put("icone", prefs.icone)
            put("idioma", prefs.idioma)
            put("cortes", JSONArray(prefs.cortes))
            put("fonte", prefs.fonte)
            put("shoes", shoesJson)
            put("default_shoe_id", prefs.defaultShoeId)
            put("activity_shoes", actShoesJson)
        }
        configFile.parentFile?.mkdirs()
        configFile.writeText(obj.toString(2), Charsets.UTF_8)
    }

    fun findSource(prefs: SururuPrefs): File? {
        if (prefs.fonte.isNotBlank()) {
            val f = File(prefs.fonte)
            if (f.exists() && f.isFile) return f
        }
        for (name in SOURCE_CANDIDATES) {
            val f = File(podDataDir, name)
            if (f.exists() && f.isFile) return f
        }
        return null
    }
}
