package dev.gpsmock.sim

import dev.gpsmock.core.GeoPoint
import dev.gpsmock.core.Maneuver
import dev.gpsmock.core.RepeatMode
import kotlinx.coroutines.flow.MutableStateFlow

enum class Status { IDLE, RUNNING, PAUSED, ARRIVED }

/** Can be changed while a simulation is running. */
data class SimSettings(
    val speedKmh: Double = 5.0,
    val repeat: RepeatMode = RepeatMode.ONCE,
    val jitter: Boolean = true,
)

data class SimState(
    val status: Status = Status.IDLE,
    val position: GeoPoint? = null,
    val bearing: Float = 0f,
    val travelled: Double = 0.0,
    val routeLength: Double = 0.0,
    val error: String? = null,
)

/** Shared between the UI and the service, which live in the same process. */
object Sim {
    val state = MutableStateFlow(SimState())
    val settings = MutableStateFlow(SimSettings())

    /** The polyline the next START will follow. */
    var path: List<GeoPoint> = emptyList()

    /** The turns along [path], for the banner; empty when there are none to show. */
    var maneuvers: List<Maneuver> = emptyList()
}
