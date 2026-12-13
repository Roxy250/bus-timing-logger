package app.bustracker.data

import java.util.Locale

/** Minimal RFC-4180 reader/writer. Output starts with a UTF-8 BOM so Excel shows Kannada etc. correctly. */
object Csv {
    fun write(headers: List<String>, rows: List<List<String>>): String {
        val sb = StringBuilder("﻿")
        fun line(cells: List<String>) {
            sb.append(cells.joinToString(",") { escape(it) }).append("\r\n")
        }
        line(headers)
        rows.forEach { line(it) }
        return sb.toString()
    }

    private fun escape(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' })
            "\"" + s.replace("\"", "\"\"") + "\""
        else s

    /** Returns all non-blank rows (the first one is normally the header). */
    fun parse(input: String): List<List<String>> {
        val text = input.removePrefix("﻿")
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"'); i++
                    } else inQuotes = false
                } else cell.append(c)
            } else when (c) {
                '"' -> inQuotes = true
                ',' -> { row.add(cell.toString()); cell.setLength(0) }
                '\r' -> {}
                '\n' -> {
                    row.add(cell.toString()); cell.setLength(0)
                    rows.add(row); row = mutableListOf()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString()); rows.add(row)
        }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }
}

class Snapshot(
    val buses: List<Bus>,
    val stops: List<BusStop>,
    val routes: List<Route>,
    val observations: List<Observation>,
    val journeys: List<Journey>,
    val journeyStops: List<JourneyStop>
)

data class CsvFile(val name: String, val content: String)

object CsvExport {
    private fun n(d: Double?) = d?.let { String.format(Locale.ROOT, "%.7f", it) } ?: ""
    private fun acc(a: Float?) = a?.let { String.format(Locale.ROOT, "%.1f", it) } ?: ""
    private fun t(ms: Long?) = ms?.let { TimeFmt.iso(it) } ?: ""

    fun buses(list: List<Bus>) = CsvFile(
        "buses.csv",
        Csv.write(
            listOf("bus_id", "registration_no", "name", "description"),
            list.map { listOf(it.id, it.regNo, it.name, it.description) })
    )

    fun stops(list: List<BusStop>) = CsvFile(
        "bus_stops.csv",
        Csv.write(
            listOf("bus_stop_id", "name", "latitude", "longitude"),
            list.map { listOf(it.id, it.name, n(it.latitude), n(it.longitude)) })
    )

    fun routes(list: List<Route>) = CsvFile(
        "routes.csv",
        Csv.write(
            listOf("route_id", "route_name", "origin", "destination"),
            list.map { listOf(it.id, it.routeName, it.origin, it.destination) })
    )

    fun observations(
        list: List<Observation>, buses: List<Bus>, routes: List<Route>,
        fileName: String = "observations.csv"
    ): CsvFile {
        val busMap = buses.associateBy { it.id }
        val routeMap = routes.associateBy { it.id }
        return CsvFile(
            fileName,
            Csv.write(
                listOf(
                    "observation_id", "date", "bus_stop_id", "bus_stop", "latitude", "longitude",
                    "gps_accuracy", "bus_id", "bus_label", "route_id", "route", "direction",
                    "observed_time", "gps_captured_at", "recorded_at"
                ),
                list.map {
                    val r = routeMap[it.routeId]
                    listOf(
                        it.id, TimeFmt.date(it.observedAt), it.busStopId ?: "", it.busStopName,
                        n(it.latitude), n(it.longitude), acc(it.accuracy),
                        it.busId, busMap[it.busId]?.label() ?: "",
                        it.routeId, r?.routeName ?: "", r?.direction() ?: "",
                        t(it.observedAt), t(it.capturedAt), t(it.recordedAt)
                    )
                })
        )
    }

    fun journeys(
        list: List<Journey>, buses: List<Bus>, routes: List<Route>,
        fileName: String = "journeys.csv"
    ): CsvFile {
        val busMap = buses.associateBy { it.id }
        val routeMap = routes.associateBy { it.id }
        return CsvFile(
            fileName,
            Csv.write(
                listOf(
                    "journey_id", "date", "bus_id", "bus_label", "route_id", "route", "direction",
                    "start_time", "end_time", "start_latitude", "start_longitude", "start_gps_accuracy",
                    "end_latitude", "end_longitude", "end_gps_accuracy", "recorded_at"
                ),
                list.map {
                    val r = routeMap[it.routeId]
                    listOf(
                        it.id, TimeFmt.date(it.startedAt), it.busId, busMap[it.busId]?.label() ?: "",
                        it.routeId, r?.routeName ?: "", r?.direction() ?: "",
                        t(it.startedAt), t(it.endedAt),
                        n(it.startLat), n(it.startLon), acc(it.startAcc),
                        n(it.endLat), n(it.endLon), acc(it.endAcc), t(it.recordedAt)
                    )
                })
        )
    }

    fun journeyStops(list: List<JourneyStop>, fileName: String = "journey_stops.csv"): CsvFile {
        val rows = list.groupBy { it.journeyId }.flatMap { (_, stops) ->
            stops.sortedBy { it.eventTime }.mapIndexed { i, s -> s to i + 1 }
        }.sortedWith(compareBy({ it.first.journeyId }, { it.second }))
        return CsvFile(
            fileName,
            Csv.write(
                listOf(
                    "stop_id", "journey_id", "sequence", "stop_name", "bus_stop_id",
                    "latitude", "longitude", "gps_accuracy", "recorded_time", "saved_at"
                ),
                rows.map { (s, seq) ->
                    listOf(
                        s.id, s.journeyId, seq.toString(), s.name, s.busStopId ?: "",
                        n(s.latitude), n(s.longitude), acc(s.accuracy), t(s.eventTime), t(s.recordedAt)
                    )
                })
        )
    }

    fun all(s: Snapshot): List<CsvFile> = listOf(
        buses(s.buses), stops(s.stops), routes(s.routes),
        observations(s.observations, s.buses, s.routes),
        journeys(s.journeys, s.buses, s.routes),
        journeyStops(s.journeyStops)
    )
}

enum class Kind(val title: String) {
    BUSES("Buses"),
    STOPS("Bus stops"),
    ROUTES("Routes"),
    OBSERVATIONS("Observations"),
    JOURNEYS("Journeys"),
    JOURNEY_STOPS("Journey stops")
}

class RawFile(val name: String, val text: String)

data class FileSummary(
    val fileName: String,
    val kind: Kind?,
    val rows: Int,
    val toImport: Int,
    val duplicates: Int,
    val errors: List<String>
)

class ImportPlan(
    val summaries: List<FileSummary>,
    val buses: List<Bus>,
    val stops: List<BusStop>,
    val routes: List<Route>,
    val observations: List<Observation>,
    val journeys: List<Journey>,
    val journeyStops: List<JourneyStop>,
    val possibleDuplicates: List<DupPair> = emptyList()
) {
    val newObservationIds: Set<String> by lazy { observations.mapTo(HashSet()) { it.id } }
    val totalNew: Int
        get() = buses.size + stops.size + routes.size + observations.size + journeys.size + journeyStops.size
    val totalErrors: Int get() = summaries.sumOf { it.errors.size }
}

/**
 * Pure function: parses CSV files and works out what would be inserted, without touching the database.
 * Duplicates are detected by id (and by name/label for hand-made bus, stop and route lists).
 */
object CsvImport {
    private val arrow = Regex("\\s*(→|->|—>|–>|\\bto\\b)\\s*", RegexOption.IGNORE_CASE)

    private fun norm(s: String) = s.lowercase().replace("->", "→").replace(Regex("\\s+"), " ").trim()

    private fun Map<String, String>.s(vararg keys: String): String =
        keys.firstNotNullOfOrNull { k -> this[k]?.takeIf { it.isNotBlank() } } ?: ""

    private fun Map<String, String>.num(vararg keys: String): Double? {
        val v = s(*keys)
        if (v.isBlank()) return null
        return v.toDoubleOrNull() ?: throw IllegalArgumentException("'$v' is not a number")
    }

    private fun Map<String, String>.lat(): Double? = num("latitude", "lat")?.also {
        require(it in -90.0..90.0) { "latitude $it out of range" }
    }

    private fun Map<String, String>.lon(): Double? = num("longitude", "lon", "lng")?.also {
        require(it in -180.0..180.0) { "longitude $it out of range" }
    }

    private fun detect(headers: List<String>, fileName: String): Kind? {
        val h = headers.toSet()
        val f = fileName.lowercase()
        return when {
            "observation_id" in h -> Kind.OBSERVATIONS
            "stop_id" in h && "journey_id" in h -> Kind.JOURNEY_STOPS
            "journey_id" in h -> Kind.JOURNEYS
            "route_id" in h && "origin" in h -> Kind.ROUTES
            "origin" in h && "destination" in h -> Kind.ROUTES
            "bus_stop_id" in h -> Kind.STOPS
            "bus_id" in h || "registration_no" in h -> Kind.BUSES
            "route" in f -> Kind.ROUTES
            "stop" in f -> Kind.STOPS
            "bus" in f -> Kind.BUSES
            else -> null
        }
    }

    private class Parsed(val file: RawFile, val kind: Kind?, val headerError: String?, val rows: List<Map<String, String>>)

    private fun parseFile(f: RawFile): Parsed {
        val table = Csv.parse(f.text)
        if (table.isEmpty()) return Parsed(f, null, "File is empty", emptyList())
        val headers = table.first().map { it.trim().lowercase() }
        val kind = detect(headers, f.name)
            ?: return Parsed(f, null, "Could not tell what kind of data this is (unknown headers: ${headers.joinToString()})", emptyList())
        val rows = table.drop(1).map { cells ->
            headers.indices.associate { i -> headers[i] to cells.getOrElse(i) { "" }.trim() }
        }
        return Parsed(f, kind, null, rows)
    }

    fun prepare(
        files: List<RawFile>,
        existing: Snapshot,
        dupWindowMs: Long = 0L,
        now: Long = System.currentTimeMillis()
    ): ImportPlan {
        val allBuses = existing.buses.toMutableList()
        val allStops = existing.stops.toMutableList()
        val allRoutes = existing.routes.toMutableList()
        val obsIds = existing.observations.mapTo(HashSet()) { it.id }
        val journeyIds = existing.journeys.mapTo(HashSet()) { it.id }
        val stopIds = existing.journeyStops.mapTo(HashSet()) { it.id }

        val newBuses = mutableListOf<Bus>()
        val newStops = mutableListOf<BusStop>()
        val newRoutes = mutableListOf<Route>()
        val newObs = mutableListOf<Observation>()
        val newJourneys = mutableListOf<Journey>()
        val newJStops = mutableListOf<JourneyStop>()
        val summaries = mutableListOf<FileSummary>()

        fun findBus(id: String, label: String): Bus? =
            allBuses.firstOrNull { id.isNotBlank() && it.id == id }
                ?: allBuses.firstOrNull { label.isNotBlank() && it.label().equals(label, true) }

        fun resolveBus(row: Map<String, String>): String {
            val id = row.s("bus_id")
            val label = row.s("bus_label", "bus", "bus_name")
            findBus(id, label)?.let { return it.id }
            require(id.isNotBlank() || label.isNotBlank()) { "bus is missing" }
            val parts = label.split(" – ", limit = 2)
            val bus = when {
                label.isBlank() -> Bus(id = id, name = "Imported bus")
                parts.size == 2 -> Bus(id = id.ifBlank { newId() }, regNo = parts[0].trim(), name = parts[1].trim())
                else -> Bus(id = id.ifBlank { newId() }, name = label)
            }
            allBuses.add(bus); newBuses.add(bus)
            return bus.id
        }

        fun findRoute(id: String, direction: String): Route? =
            allRoutes.firstOrNull { id.isNotBlank() && it.id == id }
                ?: allRoutes.firstOrNull { direction.isNotBlank() && norm(it.direction()) == norm(direction) }

        fun resolveRoute(row: Map<String, String>): String {
            val id = row.s("route_id")
            val direction = row.s("direction")
            findRoute(id, direction)?.let { return it.id }
            require(direction.isNotBlank()) { "route/direction is missing" }
            val parts = direction.split(arrow).map { it.trim() }.filter { it.isNotEmpty() }
            require(parts.size == 2) { "direction '$direction' must look like 'A → B'" }
            val r = Route(
                id = id.ifBlank { newId() },
                routeName = row.s("route").ifBlank { "${parts[0]}-${parts[1]}" },
                origin = parts[0], destination = parts[1]
            )
            allRoutes.add(r); newRoutes.add(r)
            return r.id
        }

        val parsed = files.map { parseFile(it) }.sortedBy { it.kind?.ordinal ?: Int.MAX_VALUE }

        for (p in parsed) {
            val errors = mutableListOf<String>()
            if (p.headerError != null) {
                summaries.add(FileSummary(p.file.name, null, 0, 0, 0, listOf(p.headerError)))
                continue
            }
            var added = 0
            var dupes = 0
            p.rows.forEachIndexed { index, row ->
                val line = index + 2
                try {
                    when (p.kind!!) {
                        Kind.BUSES -> {
                            val id = row.s("bus_id", "id")
                            val reg = row.s("registration_no", "reg_no", "registration", "bus_number")
                            val name = row.s("name", "bus_name")
                            require(reg.isNotBlank() || name.isNotBlank()) { "needs registration_no or name" }
                            val bus = Bus(id = id.ifBlank { newId() }, regNo = reg, name = name, description = row.s("description"))
                            if (findBus(id, bus.label()) != null) dupes++
                            else { allBuses.add(bus); newBuses.add(bus); added++ }
                        }
                        Kind.STOPS -> {
                            val id = row.s("bus_stop_id", "stop_id", "id")
                            val name = row.s("name", "stop_name", "bus_stop")
                            require(name.isNotBlank()) { "stop name is missing" }
                            val stop = BusStop(id = id.ifBlank { newId() }, name = name, latitude = row.lat(), longitude = row.lon())
                            if (allStops.any { (id.isNotBlank() && it.id == id) || it.name.equals(name, true) }) dupes++
                            else { allStops.add(stop); newStops.add(stop); added++ }
                        }
                        Kind.ROUTES -> {
                            val id = row.s("route_id", "id")
                            val origin = row.s("origin", "from")
                            val dest = row.s("destination", "to")
                            require(origin.isNotBlank() && dest.isNotBlank()) { "origin/destination missing" }
                            val route = Route(
                                id = id.ifBlank { newId() },
                                routeName = row.s("route_name", "route", "name").ifBlank { "$origin-$dest" },
                                origin = origin, destination = dest
                            )
                            if (findRoute(id, route.direction()) != null) dupes++
                            else { allRoutes.add(route); newRoutes.add(route); added++ }
                        }
                        Kind.OBSERVATIONS -> {
                            val id = row.s("observation_id").ifBlank { newId() }
                            if (id in obsIds) { dupes++; return@forEachIndexed }
                            val observedAt = TimeFmt.parseDateAndTime(row.s("date"), row.s("observed_time", "observed_at"))
                                ?: throw IllegalArgumentException("observed_time is missing or not a valid date/time")
                            val stopName = row.s("bus_stop", "bus_stop_name")
                            require(stopName.isNotBlank()) { "bus_stop is missing" }
                            val lat = row.lat()
                            val lon = row.lon()
                            val busId = resolveBus(row)
                            val routeId = resolveRoute(row)
                            obsIds.add(id)
                            newObs.add(
                                Observation(
                                    id = id,
                                    busStopId = row.s("bus_stop_id").ifBlank { null },
                                    busStopName = stopName, latitude = lat, longitude = lon,
                                    accuracy = row.num("gps_accuracy", "accuracy")?.toFloat(),
                                    busId = busId, routeId = routeId, observedAt = observedAt,
                                    capturedAt = TimeFmt.parse(row.s("gps_captured_at")) ?: observedAt,
                                    recordedAt = TimeFmt.parse(row.s("recorded_at")) ?: now
                                )
                            )
                            added++
                        }
                        Kind.JOURNEYS -> {
                            val id = row.s("journey_id").ifBlank { newId() }
                            if (id in journeyIds) { dupes++; return@forEachIndexed }
                            val start = TimeFmt.parseDateAndTime(row.s("date"), row.s("start_time"))
                                ?: throw IllegalArgumentException("start_time is missing or not a valid date/time")
                            val end = row.s("end_time").let { if (it.isBlank()) null else TimeFmt.parseDateAndTime(row.s("date"), it) }
                            val busId = resolveBus(row)
                            val routeId = resolveRoute(row)
                            journeyIds.add(id)
                            newJourneys.add(
                                Journey(
                                    id = id, busId = busId, routeId = routeId, startedAt = start, endedAt = end,
                                    startLat = row.num("start_latitude"), startLon = row.num("start_longitude"),
                                    startAcc = row.num("start_gps_accuracy")?.toFloat(),
                                    endLat = row.num("end_latitude"), endLon = row.num("end_longitude"),
                                    endAcc = row.num("end_gps_accuracy")?.toFloat(),
                                    recordedAt = TimeFmt.parse(row.s("recorded_at")) ?: now
                                )
                            )
                            added++
                        }
                        Kind.JOURNEY_STOPS -> {
                            val id = row.s("stop_id").ifBlank { newId() }
                            if (id in stopIds) { dupes++; return@forEachIndexed }
                            val journeyId = row.s("journey_id")
                            require(journeyId in journeyIds) { "journey '$journeyId' not found (import journeys first or together)" }
                            val time = TimeFmt.parse(row.s("recorded_time", "time"))
                                ?: throw IllegalArgumentException("recorded_time is missing or not a valid date/time")
                            stopIds.add(id)
                            newJStops.add(
                                JourneyStop(
                                    id = id, journeyId = journeyId, name = row.s("stop_name", "name"),
                                    busStopId = row.s("bus_stop_id").ifBlank { null },
                                    latitude = row.lat(), longitude = row.lon(),
                                    accuracy = row.num("gps_accuracy")?.toFloat(),
                                    eventTime = time, recordedAt = TimeFmt.parse(row.s("saved_at")) ?: now
                                )
                            )
                            added++
                        }
                    }
                } catch (e: Exception) {
                    errors.add("Row $line: ${e.message}")
                }
            }
            summaries.add(FileSummary(p.file.name, p.kind, p.rows.size, added, dupes, errors))
        }
        val dupes = if (dupWindowMs > 0 && newObs.isNotEmpty()) {
            val newIds = newObs.mapTo(HashSet()) { it.id }
            Duplicates.pairs(existing.observations + newObs, dupWindowMs)
                .filter { it.a.id in newIds || it.b.id in newIds }
        } else emptyList()
        return ImportPlan(summaries, newBuses, newStops, newRoutes, newObs, newJourneys, newJStops, dupes)
    }
}
