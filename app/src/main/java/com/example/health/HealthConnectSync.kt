package com.example.health

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Velocity
import com.example.analysis.ActivityData
import com.example.analysis.BlockKind
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE
}

@RequiresApi(Build.VERSION_CODES.P)
object HealthConnectSync {

    val REQUIRED_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getWritePermission(SpeedRecord::class),
        HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class)
    )

    fun availability(context: Context): HealthConnectAvailability {
        return when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.UPDATE_REQUIRED
            else -> HealthConnectAvailability.UNAVAILABLE
        }
    }

    suspend fun hasAllPermissions(context: Context): Boolean {
        if (availability(context) != HealthConnectAvailability.AVAILABLE) return false
        val client = HealthConnectClient.getOrCreate(context)
        val granted = client.permissionController.getGrantedPermissions()
        return granted.containsAll(REQUIRED_PERMISSIONS)
    }

    suspend fun exportActivity(
        context: Context,
        activity: ActivityData,
        title: String,
        notes: String
    ): Int {
        val client = HealthConnectClient.getOrCreate(context)
        val startInstant = Instant.ofEpochSecond(activity.inicioUtcSec)
        val durSec = activity.totalS.roundToLong().coerceAtLeast(1L)
        val endInstant = startInstant.plusSeconds(durSec)

        val zoneOffsetSec = ((activity.inicioLocalSec - activity.inicioUtcSec).toInt())
            .coerceIn(-18 * 3600, 18 * 3600)
        val zoneOffset = ZoneOffset.ofTotalSeconds(zoneOffsetSec)

        val device = Device(
            manufacturer = "Milestone",
            model = "Pod",
            type = Device.TYPE_FITNESS_BAND
        )

        fun meta(suffix: String) = Metadata.autoRecorded(
            device = device,
            clientRecordId = "sururu_${activity.nome}_$suffix"
        )

        val records = mutableListOf<androidx.health.connect.client.records.Record>()

        val exType = if (activity.tipo == "corrida") {
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
        } else {
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING
        }

        records.add(
            ExerciseSessionRecord(
                startTime = startInstant,
                startZoneOffset = zoneOffset,
                endTime = endInstant,
                endZoneOffset = zoneOffset,
                metadata = meta("session"),
                exerciseType = exType,
                title = title,
                notes = notes
            )
        )

        if (activity.distanciaM > 0.0) {
            records.add(
                DistanceRecord(
                    startTime = startInstant,
                    startZoneOffset = zoneOffset,
                    endTime = endInstant,
                    endZoneOffset = zoneOffset,
                    distance = Length.meters(activity.distanciaM),
                    metadata = meta("distance")
                )
            )
        }

        val stepsCount = activity.passosEstimados.roundToLong()
        if (stepsCount > 0L) {
            records.add(
                StepsRecord(
                    startTime = startInstant,
                    startZoneOffset = zoneOffset,
                    endTime = endInstant,
                    endZoneOffset = zoneOffset,
                    count = stepsCount,
                    metadata = meta("steps")
                )
            )
        }

        activity.calorias?.takeIf { it > 0.0 }?.let { kcal ->
            records.add(
                TotalCaloriesBurnedRecord(
                    startTime = startInstant,
                    startZoneOffset = zoneOffset,
                    endTime = endInstant,
                    endZoneOffset = zoneOffset,
                    energy = Energy.kilocalories(kcal),
                    metadata = meta("kcal")
                )
            )
        }

        val recBlocks = activity.blocks
            .filter { it.kind == BlockKind.REC }
            .sortedBy { it.t }

        val speedSamples = recBlocks.mapNotNull { b ->
            val sp = b.speed?.takeIf { it >= 0.0 } ?: return@mapNotNull null
            val sampleTime = startInstant.plusMillis((b.t * 1000.0).roundToLong().coerceIn(0L, durSec * 1000L))
            SpeedRecord.Sample(time = sampleTime, speed = Velocity.metersPerSecond(sp))
        }
        if (speedSamples.isNotEmpty()) {
            records.add(
                SpeedRecord(
                    startTime = startInstant,
                    startZoneOffset = zoneOffset,
                    endTime = endInstant,
                    endZoneOffset = zoneOffset,
                    samples = speedSamples,
                    metadata = meta("speed")
                )
            )
        }

        val cadSamples = recBlocks.mapNotNull { b ->
            val cad = b.cad?.takeIf { it > 0 } ?: return@mapNotNull null
            val sampleTime = startInstant.plusMillis((b.t * 1000.0).roundToLong().coerceIn(0L, durSec * 1000L))
            StepsCadenceRecord.Sample(time = sampleTime, rate = cad.toDouble())
        }
        if (cadSamples.isNotEmpty()) {
            records.add(
                StepsCadenceRecord(
                    startTime = startInstant,
                    startZoneOffset = zoneOffset,
                    endTime = endInstant,
                    endZoneOffset = zoneOffset,
                    samples = cadSamples,
                    metadata = meta("cadence")
                )
            )
        }

        // Batch insert using clientRecordId deduplication (chunked safely under 1000 limit)
        records.chunked(500).forEach { chunk ->
            client.insertRecords(chunk)
        }
        return activity.derivadas.blocos.takeIf { it > 0 } ?: recBlocks.size.coerceAtLeast(1)
    }

    fun formatDurationMinutes(totalS: Double): Int = (totalS / 60.0).roundToInt()
}
