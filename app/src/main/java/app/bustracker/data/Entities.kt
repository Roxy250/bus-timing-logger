package app.bustracker.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

@Entity(tableName = "buses")
data class Bus(
    @PrimaryKey val id: String = newId(),
    val regNo: String = "",
    val name: String = "",
    val description: String = ""
) {
    fun label(): String =
        listOf(regNo, name).filter { it.isNotBlank() }.joinToString(" – ").ifBlank { "Unnamed bus" }
}

/** latitude/longitude are optional: imported stop lists often have none. */
@Entity(tableName = "bus_stops")
data class BusStop(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val latitude: Double? = null,
    val longitude: Double? = null
)

@Entity(tableName = "routes")
data class Route(
    @PrimaryKey val id: String = newId(),
    val routeName: String,
    val origin: String,
    val destination: String
) {
    fun direction(): String = "$origin → $destination"
}

/**
 * One bus seen from a bus stop.
 * observedAt = event time (editable), capturedAt = when the GPS fix was taken,
 * recordedAt = when the row was saved (never edited).
 */
@Entity(tableName = "observations")
data class Observation(
    @PrimaryKey val id: String = newId(),
    val busStopId: String?,
    val busStopName: String,
    val latitude: Double?,
    val longitude: Double?,
    val accuracy: Float?,
    val busId: String,
    val routeId: String,
    val observedAt: Long,
    val capturedAt: Long,
    val recordedAt: Long
)

@Entity(tableName = "journeys")
data class Journey(
    @PrimaryKey val id: String = newId(),
    val busId: String,
    val routeId: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val startLat: Double? = null,
    val startLon: Double? = null,
    val startAcc: Float? = null,
    val endLat: Double? = null,
    val endLon: Double? = null,
    val endAcc: Float? = null,
    val recordedAt: Long
)

/**
 * A stop recorded during a journey. eventTime/latitude/longitude are set the instant
 * "+ ADD STOP" is pressed; the name is filled in afterwards and never touches the GPS columns.
 */
@Entity(
    tableName = "journey_stops",
    foreignKeys = [ForeignKey(
        entity = Journey::class,
        parentColumns = ["id"],
        childColumns = ["journeyId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("journeyId")]
)
data class JourneyStop(
    @PrimaryKey val id: String = newId(),
    val journeyId: String,
    val name: String = "",
    val busStopId: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracy: Float? = null,
    val eventTime: Long,
    val recordedAt: Long
)
