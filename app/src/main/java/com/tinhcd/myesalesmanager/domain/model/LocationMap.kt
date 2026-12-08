package com.tinhcd.myesalesmanager.domain.model

/** One recorded position on a rep's path. */
data class TracePoint(val lat: Double, val lng: Double, val at: String)

/** An outlet called on, where the rep checked in. */
data class MapVisit(
    val customerCode: String,
    val customerName: String,
    val lat: Double?,
    val lng: Double?,
    val checkInAt: String?,
    val checkOutAt: String?,
    val status: String?,
    val distanceM: Double?,
    /** The phone said the check-in fix came from a mock location app. */
    val mock: Boolean = false,
)

/** A rep's day on the map (legacy OM30400). */
data class RepDay(
    val rep: StaffBrief,
    /** A supervisor's own day, which an area or regional manager sees too. */
    val isSupervisor: Boolean = false,
    val clockIn: String?,
    /** The clock-in fix came from a mock location app, as the phone said. */
    val clockInMock: Boolean = false,
    val clockOut: String?,
    val path: List<TracePoint>,
    val visits: List<MapVisit>,
) {
    /** How many of the day's fixes the phone said were mocked: the clock-in and the check-ins. */
    val mockCount: Int
        get() = (if (clockInMock) 1 else 0) + visits.count { it.mock }

    /** Where the rep was last seen: the end of the path, or the last call. */
    val lastSeen: TracePoint?
        get() = path.lastOrNull()
            ?: visits.lastOrNull {
                it.lat != null && it.lng != null
            }?.let { TracePoint(it.lat!!, it.lng!!, it.checkInAt.orEmpty()) }
}
