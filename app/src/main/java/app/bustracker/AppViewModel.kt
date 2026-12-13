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
import kotlinx.coroutines.Dispatchers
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
    fun addJourneyStop(journeyId: String, onCreated: (String) -> Unit) {
        val now = System.currentTimeMillis()
        val stop = JourneyStop(journeyId = journeyId, eventTime = now, recordedAt = now)
        viewModelScope.launch {
            val fixJob = async { loc.currentFix() }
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
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            val fix = async { loc.currentFix() }
            dao.endJourney(id, now)
            fix.await()?.let { dao.setEndGps(id, it.lat, it.lon, it.accuracy) }
        }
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
            importPlan.value = CsvImport.prepare(raws, snapshot())
        }
    }

    private fun displayName(uri: Uri): String =
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: (uri.lastPathSegment ?: "file.csv")

    fun commitImport() {
        val p = importPlan.value ?: return
        viewModelScope.launch {
            db.withTransaction {
                dao.upsertBuses(p.buses)
                dao.upsertBusStops(p.stops)
                p.routes.forEach { dao.upsertRoutes(listOf(it)) }
                dao.upsertObservations(p.observations)
                dao.upsertJourneys(p.journeys)
                dao.upsertJourneyStops(p.journeyStops)
            }
            importPlan.value = null
            toast("Imported ${p.totalNew} records")
        }
    }

    fun clearImport() {
        importPlan.value = null
    }
}
