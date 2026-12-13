package app.bustracker.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    // ---- buses ----
    @Query("SELECT * FROM buses ORDER BY name COLLATE NOCASE, regNo COLLATE NOCASE")
    fun busesFlow(): Flow<List<Bus>>

    @Query("SELECT * FROM buses")
    suspend fun busesNow(): List<Bus>

    @Upsert
    suspend fun upsertBuses(items: List<Bus>)

    @Query("DELETE FROM buses WHERE id = :id")
    suspend fun deleteBus(id: String)

    @Query(
        "SELECT (SELECT COUNT(*) FROM observations WHERE busId = :id) + " +
            "(SELECT COUNT(*) FROM journeys WHERE busId = :id)"
    )
    suspend fun busUsage(id: String): Int

    // ---- bus stops ----
    @Query("SELECT * FROM bus_stops ORDER BY name COLLATE NOCASE")
    fun busStopsFlow(): Flow<List<BusStop>>

    @Query("SELECT * FROM bus_stops")
    suspend fun busStopsNow(): List<BusStop>

    @Upsert
    suspend fun upsertBusStops(items: List<BusStop>)

    @Query("DELETE FROM bus_stops WHERE id = :id")
    suspend fun deleteBusStop(id: String)

    /** Only fills coordinates that are still missing, never overwrites. */
    @Query("UPDATE bus_stops SET latitude = :lat, longitude = :lon WHERE id = :id AND latitude IS NULL")
    suspend fun fillStopCoords(id: String, lat: Double, lon: Double)

    // ---- routes (insertion order, so the seeded default stays first) ----
    @Query("SELECT * FROM routes ORDER BY rowid")
    fun routesFlow(): Flow<List<Route>>

    @Query("SELECT * FROM routes ORDER BY rowid")
    suspend fun routesNow(): List<Route>

    @Upsert
    suspend fun upsertRoutes(items: List<Route>)

    @Query("DELETE FROM routes WHERE id = :id")
    suspend fun deleteRoute(id: String)

    @Query(
        "SELECT (SELECT COUNT(*) FROM observations WHERE routeId = :id) + " +
            "(SELECT COUNT(*) FROM journeys WHERE routeId = :id)"
    )
    suspend fun routeUsage(id: String): Int

    // ---- observations ----
    @Query("SELECT * FROM observations ORDER BY observedAt DESC")
    fun observationsFlow(): Flow<List<Observation>>

    @Query("SELECT * FROM observations ORDER BY observedAt")
    suspend fun observationsNow(): List<Observation>

    @Upsert
    suspend fun upsertObservations(items: List<Observation>)

    @Query("UPDATE observations SET observedAt = :t WHERE id = :id")
    suspend fun setObservationTime(id: String, t: Long)

    @Query("DELETE FROM observations WHERE id = :id")
    suspend fun deleteObservation(id: String)

    // ---- journeys ----
    @Query("SELECT * FROM journeys ORDER BY startedAt DESC")
    fun journeysFlow(): Flow<List<Journey>>

    @Query("SELECT * FROM journeys ORDER BY startedAt")
    suspend fun journeysNow(): List<Journey>

    @Query("SELECT * FROM journeys WHERE id = :id")
    fun journeyFlow(id: String): Flow<Journey?>

    @Query("SELECT * FROM journeys WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    fun activeJourneyFlow(): Flow<Journey?>

    @Upsert
    suspend fun upsertJourneys(items: List<Journey>)

    @Query("UPDATE journeys SET startLat = :lat, startLon = :lon, startAcc = :acc WHERE id = :id")
    suspend fun setStartGps(id: String, lat: Double, lon: Double, acc: Float?)

    @Query("UPDATE journeys SET endedAt = :t WHERE id = :id")
    suspend fun endJourney(id: String, t: Long)

    @Query("UPDATE journeys SET endLat = :lat, endLon = :lon, endAcc = :acc WHERE id = :id")
    suspend fun setEndGps(id: String, lat: Double, lon: Double, acc: Float?)

    @Query("DELETE FROM journeys WHERE id = :id")
    suspend fun deleteJourney(id: String)

    // ---- journey stops ----
    @Query("SELECT * FROM journey_stops WHERE journeyId = :journeyId ORDER BY eventTime")
    fun stopsForJourneyFlow(journeyId: String): Flow<List<JourneyStop>>

    @Query("SELECT * FROM journey_stops WHERE journeyId = :journeyId ORDER BY eventTime")
    suspend fun stopsForJourneyNow(journeyId: String): List<JourneyStop>

    @Query("SELECT * FROM journey_stops ORDER BY eventTime")
    fun allJourneyStopsFlow(): Flow<List<JourneyStop>>

    @Query("SELECT * FROM journey_stops ORDER BY eventTime")
    suspend fun allJourneyStopsNow(): List<JourneyStop>

    @Query("SELECT * FROM journey_stops WHERE id = :id")
    suspend fun journeyStopById(id: String): JourneyStop?

    @Upsert
    suspend fun upsertJourneyStops(items: List<JourneyStop>)

    @Query("UPDATE journey_stops SET latitude = :lat, longitude = :lon, accuracy = :acc WHERE id = :id")
    suspend fun setStopGps(id: String, lat: Double, lon: Double, acc: Float?)

    @Query("UPDATE journey_stops SET name = :name, busStopId = :busStopId WHERE id = :id")
    suspend fun setStopName(id: String, name: String, busStopId: String?)

    @Query("UPDATE journey_stops SET eventTime = :t WHERE id = :id")
    suspend fun setStopTime(id: String, t: Long)

    @Query("DELETE FROM journey_stops WHERE id = :id")
    suspend fun deleteJourneyStop(id: String)
}

@Database(
    entities = [Bus::class, BusStop::class, Route::class, Observation::class, Journey::class, JourneyStop::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, AppDatabase::class.java, "bustracker.db"
            ).build().also { instance = it }
        }
    }
}
