package com.example.analysis

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.min
import kotlin.math.roundToInt

object MilestoneExporters {

    private fun isoUtc(unixSec: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(unixSec * 1000L))
    }

    private fun fmtLocal(unixSec: Long, pattern: String = "yyyy-MM-dd HH:mm"): String {
        val sdf = SimpleDateFormat(pattern, Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(unixSec * 1000L))
    }

    fun buildTcx(a: ActivityData): String {
        val sport = if (a.tipo == "corrida") "Running" else "Other"
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2">""")
        sb.appendLine("""  <Activities>""")
        sb.appendLine("""    <Activity Sport="$sport">""")
        sb.appendLine("""      <Id>${isoUtc(a.inicioUtcSec)}</Id>""")
        sb.appendLine("""      <Lap StartTime="${isoUtc(a.inicioUtcSec)}">""")
        sb.appendLine("""        <TotalTimeSeconds>${a.totalS.roundToInt()}</TotalTimeSeconds>""")
        sb.appendLine("""        <DistanceMeters>${"%.1f".format(Locale.US, a.distanciaM)}</DistanceMeters>""")
        sb.appendLine("""        <Calories>${(a.calorias ?: 0.0).roundToInt()}</Calories>""")
        sb.appendLine("""        <Intensity>Active</Intensity>""")
        sb.appendLine("""        <TriggerMethod>Manual</TriggerMethod>""")
        sb.appendLine("""        <Track>""")
        for (r in a.rows) {
            sb.appendLine("""          <Trackpoint>""")
            sb.appendLine("""            <Time>${isoUtc(r.dateUtcSec)}</Time>""")
            val dist = maxOf(0.0, r.dist - a.baseDistM)
            sb.appendLine("""            <DistanceMeters>${"%.1f".format(Locale.US, dist)}</DistanceMeters>""")
            if (r.sec10Count > 0 && r.steps > 0) {
                val cadHalf = min(254, (r.steps / 2.0).roundToInt())
                sb.appendLine("""            <Cadence>$cadHalf</Cadence>""")
            }
            sb.appendLine("""          </Trackpoint>""")
        }
        sb.appendLine("""        </Track>""")
        sb.appendLine("""      </Lap>""")
        sb.appendLine("""      <Creator xsi:type="Device_t" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><Name>Milestone Pod</Name></Creator>""")
        sb.appendLine("""    </Activity>""")
        sb.appendLine("""  </Activities>""")
        sb.appendLine("""</TrainingCenterDatabase>""")
        return sb.toString()
    }

    private fun f(x: Double?, nd: Int = 1): String =
        if (x == null || x.isNaN()) "" else "%.${nd}f".format(Locale.US, x)

    fun buildSummaryCsv(acts: List<ActivityData>): String {
        val cols = listOf(
            "atividade", "tipo", "inicio_local", "inicio_utc", "tempo_total", "tempo_movimento", "distancia_km",
            "ritmo_medio_min_km", "ritmo_movimento_min_km", "ritmo_correndo_min_km", "ritmo_andando_min_km",
            "cadencia_corrida_ppm", "cadencia_caminhada_ppm", "contato_ms", "voo_ms", "fator_contato_pct",
            "passo_corrida_m", "passo_caminhada_m", "passos_estimados", "calcanhar_pct", "medio_pct",
            "antepe_pct", "impacto_alto_pct", "angulo_perna_alto_pct", "cadencia_170_190_pct",
            "variacao_ritmo_pct", "variacao_ritmo_2a_metade_s_km", "calorias_kcal", "registros",
            "danificados_no_meio", "relogio_sincronizado", "ajustada_a_mao", "imagem", "tcx",
            "impacto_baixo_pct", "impacto_medio_pct", "angulo_perna_baixo_pct", "angulo_perna_medio_pct",
            "ritmo_mais_rapido_min_km", "cadencia_max_ppm", "contato_max_ms", "fit",
            "rigidez_vertical_est_kn_m", "rigidez_perna_est_kn_m", "oscilacao_vertical_est_cm",
            "razao_vertical_est_pct", "forca_pico_est_pc", "razao_voo_contato"
        )
        val sb = StringBuilder()
        sb.appendLine(cols.joinToString(","))
        for (a in acts) {
            val dv = a.derivadas
            val p = a.pisada
            val im = a.impacto
            val an = a.angulo
            val row = listOf(
                a.n.toString(),
                a.tipo,
                fmtLocal(a.inicioLocalSec),
                fmtLocal(a.inicioUtcSec),
                MilestoneAnalyzer.fmtDur(a.totalS),
                MilestoneAnalyzer.fmtDur(a.movimentoS),
                "%.3f".format(Locale.US, a.distanciaM / 1000.0),
                MilestoneAnalyzer.fmtPace(a.ritmoMedio),
                MilestoneAnalyzer.fmtPace(a.ritmoMovimento),
                MilestoneAnalyzer.fmtPace(a.ritmoCorrendo),
                MilestoneAnalyzer.fmtPace(a.ritmoCaminhando),
                f(a.cadCorrida, 0),
                f(a.cadCaminhada, 0),
                f(a.contatoMs, 0),
                f(a.vooMs, 0),
                f(a.contatoPct, 0),
                f(a.passoCorrida, 2),
                f(a.passoCaminhada, 2),
                "%.0f".format(Locale.US, a.passosEstimados),
                f(p["low"], 0),
                f(p["mid"], 0),
                f(p["high"], 0),
                f(im["high"], 0),
                f(an["high"], 0),
                f(a.zona170190, 0),
                f(a.cvRitmo, 1),
                f(a.variacaoRitmo, 0),
                f(a.calorias, 0),
                a.registros.toString(),
                a.danificados.toString(),
                if (a.sincronizado) "sim" else "não",
                if (a.ajustada) "sim" else "não",
                "atividades/${a.nome}.png",
                "atividades/${a.nome}.tcx",
                f(im["low"], 0),
                f(im["mid"], 0),
                f(an["low"], 0),
                f(an["mid"], 0),
                MilestoneAnalyzer.fmtPace(a.ritmoMaisRapido),
                a.cadMax?.toString() ?: "",
                a.contatoMaxMs?.toString() ?: "",
                "atividades/${a.nome}.fit",
                f(dv.kvert, 1),
                f(dv.kleg, 1),
                f(dv.oscCm, 1),
                f(dv.vratioPct, 1),
                f(dv.fmaxBw, 2),
                f(dv.flightRatio, 2)
            )
            sb.appendLine(row.joinToString(","))
        }
        return sb.toString()
    }

    fun buildMinutesCsv(recs: List<PodRecord>, acts: List<ActivityData>, fusoHours: Double): String {
        val runOf = mutableMapOf<Int, Int>()
        val blockOf = mutableMapOf<Int, ActivityBlock>()
        for (a in acts) {
            for (r in a.rows) runOf[r.index] = a.n
            for (b in a.blocks) {
                if (b.kind == BlockKind.REC) blockOf[b.i] = b
            }
        }
        val sb = StringBuilder()
        sb.appendLine(
            "registro,atividade,inicio_utc,inicio_local,status,cadencia_ppm,contato_ms,trechos_10s," +
                "odometro_m,delta_m,velocidade_kmh,ritmo_min_km,passo_m,voo_ms,tipo_minuto,pisada," +
                "impacto,angulo_perna,relogio_sincronizado,checksum_ok,hex"
        )
        for (r in recs) {
            val ok = r.status == RecordStatus.OK
            val b = if (ok) blockOf[r.index] else null
            val sp = b?.speed
            val localSec = r.dateUtcSec + (fusoHours * 3600.0).toLong()
            val row = listOf(
                r.index.toString(),
                runOf[r.index]?.toString() ?: "",
                if (ok) fmtLocal(r.dateUtcSec, "yyyy-MM-dd HH:mm:ss") else "",
                if (ok) fmtLocal(localSec, "yyyy-MM-dd HH:mm:ss") else "",
                r.status.wireName,
                if (ok) r.steps.toString() else "",
                if (ok) r.stance.toString() else "",
                if (ok) r.sec10Count.toString() else "",
                if (ok) r.dist.toString() else "",
                if (b?.dist != null) f(b.dist, 0) else "",
                if (sp != null) f(sp * 3.6, 2) else "",
                if (sp != null && sp > 0.3) MilestoneAnalyzer.fmtPace(1000.0 / sp) else "",
                if (b?.step != null) f(b.step, 2) else "",
                if (b?.flight != null) f(b.flight, 0) else "",
                if (ok && r.sec10Count > 0) (if (r.steps > MilestoneAnalyzer.RUN_CADENCE) "corrida" else "caminhada") else "",
                if (ok) (MilestoneAnalyzer.FOOT_LABEL_PT[r.footStrike] ?: "") else "",
                if (ok) (MilestoneAnalyzer.LEVEL_LABEL_PT[r.rateOfImpact] ?: "") else "",
                if (ok) (MilestoneAnalyzer.LEVEL_LABEL_PT[r.legAngle] ?: "") else "",
                r.timeSynced.toString(),
                r.checksumOk.toString(),
                r.rawHex
            )
            sb.appendLine(row.joinToString(","))
        }
        return sb.toString()
    }

    fun buildAdjustTemplate(acts: List<ActivityData>, fusoHours: Double): String {
        val sb = StringBuilder()
        sb.appendLine("# Edite 'inicio' e/ou 'fim' (hora local, AAAA-MM-DD HH:MM:SS) para cortar o começo ou o fim da atividade.")
        sb.appendLine("inicio,fim,tipo,distancia_km,duracao")
        for (a in acts) {
            val endUtc = a.last.dateUtcSec + maxOf(10 * a.last.sec10Count, 1)
            val endLocal = endUtc + (fusoHours * 3600.0).toLong()
            sb.appendLine(
                "${fmtLocal(a.inicioLocalSec, "yyyy-MM-dd HH:mm:ss")}," +
                    "${fmtLocal(endLocal, "yyyy-MM-dd HH:mm:ss")}," +
                    "${a.tipo},${"%.3f".format(Locale.US, a.distanciaM / 1000.0)},${MilestoneAnalyzer.fmtDur(a.totalS)}"
            )
        }
        return sb.toString()
    }
}
