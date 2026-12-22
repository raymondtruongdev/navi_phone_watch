package dev.gpsmock.nav

import dev.gpsmock.core.GeoPoint
import dev.gpsmock.core.RouteOption
import dev.gpsmock.data.Profile
import kotlinx.coroutines.flow.MutableStateFlow

enum class NavStatus { IDLE, NAVIGATING, REROUTING, ARRIVED }

/** Where the real phone is on the route it is being guided along. */
data class NavState(
    val status: NavStatus = NavStatus.IDLE,
    val option: RouteOption? = null,
    val position: GeoPoint? = null,
    val bearing: Float? = null,
    /** Metres per second, as the phone reports it. */
    val speed: Float = 0f,
    /** Metres of the route already covered. */
    val along: Double = 0.0,
    val error: String? = null,
)

/** What to navigate: the way chosen, and where to ask for a new one if the traveller leaves it. */
data class NavRequest(val option: RouteOption, val destination: GeoPoint, val profile: Profile)

/** Shared between the UI and the service, which live in the same process. */
object Nav {
    val state = MutableStateFlow(NavState())

    /** What the next START navigates. */
    var request: NavRequest? = null
}
