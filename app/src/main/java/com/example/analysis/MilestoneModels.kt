package com.example.analysis

enum class RecordStatus(val wireName: String) {
    OK("ok"),
    DAMAGED("danificado"),
    SUSPECT("suspeito"),
    MISSING("faltando")
}

data class PodRecord(
    val index: Int,
    val status: RecordStatus,
    val type: Int = 0,
    val ts: Long = 0L, // seconds since 2000-01-01 UTC
    val dateUtcSec: Long = 0L, // Unix seconds UTC
    val timeSynced: Int = 0,
    val checksumOk: Boolean = false,
    val rawHex: String = "",
    val officeWalk: Int = 0,
    val steps: Int = 0,
    val stance: Int = 0,
    val sec10Count: Int = 0,
    val dist: Int = 0,
    val footStrike: String = "?",
    val rateOfImpact: String = "?",
    val legAngle: String = "?"
) {
    fun withStatus(newStatus: RecordStatus): PodRecord = copy(status = newStatus)
}

enum class BlockKind { REC, GAP }

data class ActivityBlock(
    val kind: BlockKind,
    val t: Double, // seconds from activity start
    val w: Double, // duration width in chart (s)
    val time: Double, // moving time (s), 0 if in_gap
    val wt: Double, // weight for averaging (s)
    val dist: Double?, // meters
    val speed: Double?, // m/s
    val i: Int, // record index
    val cad: Int? = null,
    val stance: Int? = null,
    val foot: String? = null,
    val impact: String? = null,
    val leg: String? = null,
    val run: Boolean? = null,
    val inGap: Boolean = false,
    val step: Double? = null,
    val flight: Double? = null,
    val ratio: Double? = null,
    // Spring-mass estimates (only when run == true and flight >= 5ms)
    val fmaxBw: Double? = null,
    val oscCm: Double? = null,
    val vratioPct: Double? = null,
    val flightRatio: Double? = null,
    val kvert: Double? = null,
    val kleg: Double? = null
)

data class KmSplit(
    val km: Double,
    val paceSecPerKm: Double,
    val xSec: Double,
    val partial: Boolean
)

data class SpringMassResult(
    val fmaxBw: Double,
    val dyCm: Double,
    val oscCm: Double,
    val vratioPct: Double?,
    val flightRatio: Double,
    val kvert: Double?,
    val kleg: Double?
)

data class DerivedSummary(
    val fmaxBw: Double? = null,
    val oscCm: Double? = null,
    val vratioPct: Double? = null,
    val flightRatio: Double? = null,
    val kvert: Double? = null,
    val kleg: Double? = null,
    val blocos: Int = 0,
    val massaKg: Double? = null,
    val alturaCm: Double? = null
)

data class ActivityData(
    val n: Int,
    val tipo: String, // "corrida" | "caminhada"
    val nome: String,
    val rows: List<PodRecord>,
    val blocks: List<ActivityBlock>,
    val baseDistM: Double,
    val first: PodRecord,
    val last: PodRecord,
    val inicioUtcSec: Long,
    val inicioLocalSec: Long,
    val totalS: Double,
    val movimentoS: Double,
    val distanciaM: Double,
    val ritmoMedio: Double?,
    val ritmoMovimento: Double?,
    val ritmoCorrendo: Double?,
    val ritmoCaminhando: Double?,
    val minCorrida: Double,
    val minCaminhada: Double,
    val cadCorrida: Double?,
    val cadCaminhada: Double?,
    val contatoMs: Double?,
    val vooMs: Double?,
    val contatoPct: Double?,
    val contatoMsCam: Double?,
    val contatoPctCam: Double?,
    val pisada: Map<String, Double?>,
    val impacto: Map<String, Double?>,
    val angulo: Map<String, Double?>,
    val danificados: Int,
    val registros: Int,
    val sincronizado: Boolean,
    val officeWalk: Int,
    val passoCorrida: Double?,
    val passoCaminhada: Double?,
    val passosEstimados: Double,
    val zona170190: Double?,
    val cvRitmo: Double?,
    val cvCadencia: Double?,
    val variacaoRitmo: Double?,
    val splits: List<KmSplit>,
    val ritmoMaisRapido: Double?,
    val cadMax: Int?,
    val contatoMaxMs: Int?,
    val calorias: Double?,
    val ajustada: Boolean,
    val derivadas: DerivedSummary
)

data class LoadedDataset(
    val sourcePath: String,
    val sourceName: String,
    val rawData: ByteArray,
    val known: BooleanArray?,
    val recs: List<PodRecord>,
    val acts: List<ActivityData>,
    val shortActs: List<ActivityData>
)
