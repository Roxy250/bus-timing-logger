package app.bustracker

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import app.bustracker.data.AppDatabase
import app.bustracker.data.Bus
import app.bustracker.data.BusStop
import app.bustracker.data.CsvExport
import app.bustracker.data.CsvFile
import app.bustracker.data.CsvImport
import app.bustracker.data.Duplicates
import app.bustracker.data.ImportPlan
import app.bustracker.data.Journey
import app.bustracker.data.JourneyStop
import app.bustracker.data.Observation
import app.bustracker.data.RawFile
import app.bustracker.data.Route
import app.bustracker.data.ShareUtil
import app.bustracker.data.Snapshot
import app.bustracker.data.TimeFmt
import app.bustracker.location.GpsFix
import app.bustracker.location.LocationHelper
import app.bustracker.location.distanceMeters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

data class AppSettings(
    val name: String = "",
    val nameAsked: Boolean = false,
    val amoled: Boolean = false,
    val autoStop: Boolean = false,
    /** 0 = duplicate warnings off. */
    val dupMinutes: Int = 5
)

/** Offered when the bus has come to a halt. Time and fix are from the moment it stopped, not from the tap. */
class StopPrompt(val time: Long, val fix: GpsFix?)

/** In-progress "Bus Stop" observation. Survives screen rotation because it lives in the ViewModel. */
class ObsDraft {
    var fix by mutableStateOf<GpsFix?>(null)
    var capturedAt by mutableLongStateOf(0L)
    var observedAt by mutableLongStateOf(0L)
    var stopId by mutableStateOf<String?>(null)
    var stopName by mutableStateOf("")
    var busId by mutableStateOf<String?>(null)
    var routeId by mutableStateOf<String?>(null)

    fun reset() {
        val now = System.currentTimeMillis()
        fix = null; capturedAt = now; observedAt = now
        stopId = null; stopName = ""; busId = null; routeId = null
    }
}

class AppViewModel(private val app: Application) : AndroidViewModel(app) {
    private val db = AppDatabase.get(app)
    private val dao = db.dao()
    val loc = LocationHelper(app)
    val gpsStatus = loc.status
    val draft = ObsDraft()

    private fun <T> Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initial)

    val buses = dao.busesFlow().state(emptyList())
    val stops = dao.busStopsFlow().state(emptyList())
    val routes = dao.routesFlow().state(emptyList())
    val observations = dao.observationsFlow().state(emptyList())
    val journeys = dao.journeysFlow().state(emptyList())
    val allJourneyStops = dao.allJourneyStopsFlow().state(emptyList())
    val activeJourney = dao.activeJourneyFlow().state(null)

    fun journeyFlow(id: String) = dao.journeyFlow(id)
    fun stopsFlow(journeyId: String) = dao.stopsForJourneyFlow(journeyId)

    val importPlan = MutableStateFlow<ImportPlan?>(null)

    // ------------------------------------------------------------------ settings
    private val prefs = app.getSharedPreferences("bustracker", Context.MODE_PRIVATE)
    val settings = MutableStateFlow(
        AppSettings(
            name = prefs.getString("name", "") ?: "",
            nameAsked = prefs.getBoolean("nameAsked", false),
            amoled = prefs.getBoolean("amoled", false),
            autoStop = prefs.getBoolean("autoStop", false),
            dupMinutes = prefs.getInt("dupMinutes", 5)
        )
    )

    fun updateSettings(change: (AppSettings) -> AppSettings) {
        val s = change(settings.value)
        settings.value = s
        prefs.edit()
            .putString("name", s.name).putBoolean("nameAsked", s.nameAsked)
            .putBoolean("amoled", s.amoled).putBoolean("autoStop", s.autoStop)
            .putInt("dupMinutes", s.dupMinutes)
            .apply()
    }

    private fun dupWindowMs() = settings.value.dupMinutes * 60_000L

    init {
        viewModelScope.launch { seedDefaults() }
    }

    private fun toast(msg: String) = Toast.makeText(app, msg, Toast.LENGTH_LONG).show()

    /** The default route (and its reverse) is created once, on first launch. Users can edit or delete it. */
    private suspend fun seedDefaults() {
        val prefs = app.getSharedPreferences("bustracker", Context.MODE_PRIVATE)
        if (prefs.getBoolean("seeded", false)) return
        if (dao.routesNow().isEmpty()) {
            dao.upsertRoutes(listOf(Route(routeName = "Mangaluru-Karkala", origin = "Mangaluru", destination = "Karkala")))
            dao.upsertRoutes(listOf(Route(routeName = "Mangaluru-Karkala", origin = "Karkala", destination = "Mangaluru")))
        }
        prefs.edit().putBoolean("seeded", true).apply()
    }

    // ------------------------------------------------------------------ master data

    fun saveBus(b: Bus) = viewModelScope.launch { dao.upsertBuses(listOf(b)) }
    fun saveStop(s: BusStop) = viewModelScope.launch { dao.upsertBusStops(listOf(s)) }
    fun saveRoutes(r: List<Route>) = viewModelScope.launch { r.forEach { dao.upsertRoutes(listOf(it)) } }

    fun deleteBus(b: Bus) = viewModelScope.launch {
        if (dao.busUsage(b.id) > 0) toast("This bus is used by recorded data. Delete those records first.")
        else dao.deleteBus(b.id)
    }

    fun deleteRoute(r: Route) = viewModelScope.launch {
        if (dao.routeUsage(r.id) > 0) toast("This route is used by recorded data. Delete those records first.")
        else dao.deleteRoute(r.id)
    }

    fun deleteStop(s: BusStop) = viewModelScope.launch { dao.deleteBusStop(s.id) }

    // ------------------------------------------------------------------ bus stop observation

    fun startObservation() {
        draft.reset()
        refreshDraftFix()
    }

    private fun refreshDraftFix() {
        viewModelScope.launch { loc.currentFix()?.let { draft.fix = it } }
    }

    fun saveObservation(onSaved: (Observation) -> Unit) {
        val d = draft
        val busId = d.busId ?: return
        val routeId = d.routeId ?: return
        val obs = Observation(
            busStopId = d.stopId, busStopName = d.stopName,
            latitude = d.fix?.lat, longitude = d.fix?.lon, accuracy = d.fix?.accuracy,
            busId = busId, routeId = routeId,
            observedAt = d.observedAt, capturedAt = d.capturedAt,
            recordedAt = System.currentTimeMillis()
        )
        viewModelScope.launch {
            dao.upsertObservations(listOf(obs))
            onSaved(obs)
        }
    }

    /** Looks for an earlier sighting of the same bus, direction and stop within the warning window. */
    fun findDuplicate(onResult: (Observation?) -> Unit) {
        val d = draft
        val busId = d.busId
        val routeId = d.routeId
        if (busId == null || routeId == null || dupWindowMs() <= 0L) {
            onResult(null)
            return
        }
        val probe = Observation(
            busStopId = null, busStopName = d.stopName, latitude = null, longitude = null, accuracy = null,
            busId = busId, routeId = routeId, observedAt = d.observedAt, capturedAt = 0L, recordedAt = 0L
        )
        viewModelScope.launch {
            onResult(Duplicates.near(dao.observationsNow(), probe, dupWindowMs()))
        }
    }

    /** Keeps stop and direction, clears the bus, and takes a fresh GPS fix + timestamp. */
    fun recordAnother() {
        val now = System.currentTimeMillis()
        draft.busId = null
        draft.observedAt = now
        draft.capturedAt = now
        refreshDraftFix()
    }

    fun setObservationTime(id: String, t: Long) = viewModelScope.launch { dao.setObservationTime(id, t) }
    fun deleteObservation(id: String) = viewModelScope.launch { dao.deleteObservation(id) }

    // ------------------------------------------------------------------ journeys

    fun warmUpGps() = refreshDraftFix()

    fun startJourney(busId: String, routeId: String, onCreated: (String) -> Unit) {
        val now = System.currentTimeMillis()
        val j = Journey(busId = busId, routeId = routeId, startedAt = now, recordedAt = now)
        viewModelScope.launch {
            val fix = async { loc.currentFix() }
            dao.upsertJourneys(listOf(j))
            onCreated(j.id)
            fix.await()?.let { dao.setStartGps(j.id, it.lat, it.lon, it.accuracy) }
        }
    }

    /**
     * Timestamp is taken here, synchronously, and the GPS request is started before the database write,
     * so the user can take as long as they like to type the stop name afterwards.
     */
    fun addJourneyStop(
        journeyId: String,
        atTime: Long? = null,
        knownFix: GpsFix? = null,
        onCreated: (String) -> Unit
    ) {
        val now = System.currentTimeMillis()
        val stop = JourneyStop(
            journeyId = journeyId, eventTime = atTime ?: now, recordedAt = now,
            latitude = knownFix?.lat, longitude = knownFix?.lon, accuracy = knownFix?.accuracy
        )
        viewModelScope.launch {
            val fixJob = async { if (knownFix == null) loc.currentFix() else null }
            dao.upsertJourneyStops(listOf(stop))
            onCreated(stop.id)
            val fix = fixJob.await() ?: return@launch
            dao.setStopGps(stop.id, fix.lat, fix.lon, fix.accuracy)
            dao.journeyStopById(stop.id)?.busStopId?.let { dao.fillStopCoords(it, fix.lat, fix.lon) }
        }
    }

    /** Changes only the name/link. GPS coordinates of the stop are never touched. */
    fun nameJourneyStop(rowId: String, name: String, existing: BusStop?, addToList: Boolean) {
        viewModelScope.launch {
            var linkId = existing?.id
            if (addToList) {
                val row = dao.journeyStopById(rowId)
                val s = BusStop(name = name, latitude = row?.latitude, longitude = row?.longitude)
                dao.upsertBusStops(listOf(s))
                linkId = s.id
            }
            dao.setStopName(rowId, name, linkId)
        }
    }

    fun setStopTime(rowId: String, t: Long) = viewModelScope.launch { dao.setStopTime(rowId, t) }
    fun deleteJourneyStop(rowId: String) = viewModelScope.launch { dao.deleteJourneyStop(rowId) }
    fun deleteJourney(id: String) = viewModelScope.launch { dao.deleteJourney(id) }

    fun endJourney(id: String) {
        stopWatch()
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            val fix = async { loc.currentFix() }
            dao.endJourney(id, now)
            fix.await()?.let { dao.setEndGps(id, it.lat, it.lon, it.accuracy) }
        }
    }

    // ------------------------------------------------------------------ automatic stop detection

    /** Current speed in km/h while the stop watch runs, null when unknown. */
    val liveSpeedKmh = MutableStateFlow<Float?>(null)
    val stopPrompt = MutableStateFlow<StopPrompt?>(null)
    private var watchJob: Job? = null

    /**
     * Runs only while the journey screen is open and visible. Treats the bus as "moving" above ~15 km/h and as
     * "stopped" once it stays under ~5 km/h for 8 seconds, then offers to add a stop. It will not offer again
     * until the bus has moved again. Nothing is recorded unless the user taps "Add stop".
     */
    fun startWatch(journeyId: String) {
        if (watchJob?.isActive == true) return
        watchJob = viewModelScope.launch {
            var previous: GpsFix? = null
            var moving = false
            var slowSince: Long? = null
            var slowFix: GpsFix? = null
            loc.updates().collect { fix ->
                val prev = previous
                previous = fix
                val mps = fix.speed ?: if (prev != null && fix.time > prev.time + 500) {
                    distanceMeters(prev.lat, prev.lon, fix.lat, fix.lon) /
                            ((fix.time - prev.time) / 1000f)
                } else null
                liveSpeedKmh.value = mps?.let { it * 3.6f }
                if (mps == null || (fix.accuracy ?: 0f) > 50f) return@collect

                stopPrompt.value?.let { if (fix.time - it.time > 120_000L) stopPrompt.value = null }

                when {
                    mps > MOVING_MPS -> {
                        moving = true
                        slowSince = null
                        slowFix = null
                    }
                    mps < STOPPED_MPS && moving -> {
                        val since = slowSince
                        if (since == null) {
                            slowSince = fix.time
                            slowFix = fix
                        } else if (fix.time - since >= STOP_HOLD_MS && stopPrompt.value == null) {
                            moving = false
                            val t = since
                            val f = slowFix
                            slowSince = null
                            slowFix = null
                            // Skip if the user already added a stop around this moment.
                            val recent = dao.stopsForJourneyNow(journeyId).any { kotlin.math.abs(it.eventTime - t) < 60_000L }
                            if (!recent) stopPrompt.value = StopPrompt(t, f)
                        }
                    }
                    else -> slowSince = null
                }
            }
        }
    }

    fun stopWatch() {
        watchJob?.cancel()
        watchJob = null
        liveSpeedKmh.value = null
        stopPrompt.value = null
    }

    fun dismissStopPrompt() {
        stopPrompt.value = null
    }

    // ------------------------------------------------------------------ export / share

    private suspend fun snapshot() = Snapshot(
        dao.busesNow(), dao.busStopsNow(), dao.routesNow(),
        dao.observationsNow(), dao.journeysNow(), dao.allJourneyStopsNow()
    )

    fun shareAll(ctx: Context) {
        viewModelScope.launch {
            val files = CsvExport.all(snapshot())
            ShareUtil.share(ctx, files, zipName = "bus_data_${TimeFmt.fileStamp(System.currentTimeMillis())}.zip")
        }
    }

    fun shareObservations(ctx: Context, list: List<Observation>, label: String) {
        viewModelScope.launch {
            val s = snapshot()
            val file = CsvExport.observations(list, s.buses, s.routes, "observation_$label.csv")
            ShareUtil.share(ctx, listOf(file), subject = "Bus observation")
        }
    }

    fun shareJourney(ctx: Context, id: String) {
        viewModelScope.launch {
            val s = snapshot()
            val j = s.journeys.filter { it.id == id }
            val st = s.journeyStops.filter { it.journeyId == id }
            val label = j.firstOrNull()?.let { TimeFmt.fileStamp(it.startedAt) } ?: id.take(8)
            val files: List<CsvFile> = listOf(
                CsvExport.journeys(j, s.buses, s.routes, "journey_${label}_journeys.csv"),
                CsvExport.journeyStops(st, "journey_${label}_stops.csv")
            )
            ShareUtil.share(ctx, files, subject = "Bus journey")
        }
    }

    fun saveZipTo(uri: Uri) {
        viewModelScope.launch {
            val bytes = ShareUtil.zipBytes(CsvExport.all(snapshot()))
            val ok = withContext(Dispatchers.IO) {
                try {
                    app.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null
                } catch (e: Exception) {
                    false
                }
            }
            toast(if (ok) "Saved all data as a ZIP of CSV files" else "Could not save the file")
        }
    }

    // ------------------------------------------------------------------ import

    fun prepareImport(uris: List<Uri>) {
        viewModelScope.launch {
            val raws = withContext(Dispatchers.IO) {
                val out = mutableListOf<RawFile>()
                for (uri in uris) {
                    try {
                        val name = displayName(uri)
                        val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: continue
                        if (bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                                var e = zis.nextEntry
                                while (e != null) {
                                    if (!e.isDirectory && e.name.endsWith(".csv", true)) {
                                        out.add(RawFile(e.name.substringAfterLast('/'), String(zis.readBytes(), Charsets.UTF_8)))
                                    }
                                    e = zis.nextEntry
                                }
                            }
                        } else {
                            out.add(RawFile(name, String(bytes, Charsets.UTF_8)))
                        }
                    } catch (e: Exception) {
                        out.add(RawFile(uri.lastPathSegment ?: "file", ""))
                    }
                }
                out
            }
            importPlan.value = CsvImport.prepare(raws, snapshot(), dupWindowMs())
        }
    }

    private fun displayName(uri: Uri): String =
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: (uri.lastPathSegment ?: "file.csv")

    /** [skipObservationIds]: imported sightings the user chose not to keep after reviewing possible duplicates. */
    fun commitImport(skipObservationIds: Set<String> = emptySet()) {
        val p = importPlan.value ?: return
        val keep = p.observations.filter { it.id !in skipObservationIds }
        val total = p.totalNew - (p.observations.size - keep.size)
        viewModelScope.launch {
            db.withTransaction {
                dao.upsertBuses(p.buses)
                dao.upsertBusStops(p.stops)
                p.routes.forEach { dao.upsertRoutes(listOf(it)) }
                dao.upsertObservations(keep)
                dao.upsertJourneys(p.journeys)
                dao.upsertJourneyStops(p.journeyStops)
            }
            importPlan.value = null
            toast("Imported $total records")
        }
    }

    fun clearImport() {
        importPlan.value = null
    }

    private companion object {
        const val MOVING_MPS = 4.2f      // ~15 km/h
        const val STOPPED_MPS = 1.4f     // ~5 km/h
        const val STOP_HOLD_MS = 8_000L
    }
}