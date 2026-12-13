package app.bustracker.data

import kotlin.math.abs

/** Two observations that look like the same sighting: same bus, direction and stop, within a few minutes. */
data class DupPair(val a: Observation, val b: Observation)

object Duplicates {
    private fun key(o: Observation) = Triple(o.busId, o.routeId, o.busStopName.trim().lowercase())

    /** The closest existing observation that looks like [o], or null. */
    fun near(list: List<Observation>, o: Observation, windowMs: Long): Observation? =
        list.filter { it.id != o.id && key(it) == key(o) && abs(it.observedAt - o.observedAt) <= windowMs }
            .minByOrNull { abs(it.observedAt - o.observedAt) }

    /** Neighbouring look-alikes inside [list], newest first. */
    fun pairs(list: List<Observation>, windowMs: Long): List<DupPair> =
        list.groupBy { key(it) }.values.flatMap { group ->
            group.sortedBy { it.observedAt }
                .zipWithNext()
                .filter { (x, y) -> y.observedAt - x.observedAt <= windowMs }
                .map { (x, y) -> DupPair(x, y) }
        }.sortedByDescending { it.b.observedAt }
}
