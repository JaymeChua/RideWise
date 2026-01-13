package np.capstone.ridewise

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.ZonedDateTime

// --- LTA BUS STOP MODELS ---
// Used for /BusStops endpoint [cite: 460, 463]

@Serializable
data class LtaBusStopResponse(
    @SerialName("value") val value: List<LtaBusStopValue> // LTA uses "value" as the list key
)

@Serializable
data class LtaBusStopValue(
    @SerialName("BusStopCode") val BusStopCode: String,
    @SerialName("RoadName") val RoadName: String,
    @SerialName("Description") val Description: String,
    @SerialName("Latitude") val Latitude: Double, // JSON returns numbers, not strings
    @SerialName("Longitude") val Longitude: Double
)

// --- LTA BUS ARRIVAL MODELS ---
// Matches Bus Arrival v3 specifications

@Serializable
data class BusArrivalResponse(
    @SerialName("BusStopCode") val BusStopCode: String,
    @SerialName("Services") val Services: List<BusService>
)

@Serializable
data class BusService(
    @SerialName("ServiceNo") val ServiceNo: String,
    @SerialName("Operator") val Operator: String,
    @SerialName("NextBus") val NextBus: NextBus? = null,
    @SerialName("NextBus2") val NextBus2: NextBus? = null,
    @SerialName("NextBus3") val NextBus3: NextBus? = null
)

@Serializable
data class NextBus(
    @SerialName("EstimatedArrival") val EstimatedArrival: String,
    @SerialName("Load") val Load: String? = null,    // SEA, SDA, LSD
    @SerialName("Feature") val Feature: String? = null, // WAB
    @SerialName("Type") val Type: String? = null       // SD, DD, BD
)

// --- UI DISPLAY MODELS ---

data class BusStopArrival(
    val busStopCode: String,
    val roadName: String,
    val description: String,
    val distanceMeters: Int,
    val arrivals: List<ArrivalInfo>
)

data class ArrivalInfo(
    val serviceNo: String,
    val arrivalTimeMinutes: Int,
    val load: String,
    val isWab: Boolean
)

// --- HELPER FUNCTIONS ---

/**
 * Calculates minutes to arrival.
 * Per LTA Guide: 0:59 mins should be rounded down to "Arr" (0 mins)[cite: 410, 424, 426].
 */
fun calculateMinutesToArrival(estimatedArrival: String): Int {
    if (estimatedArrival.isBlank()) return -1

    val arrivalTime = try {
        ZonedDateTime.parse(estimatedArrival)
    } catch (e: Exception) {
        return -1
    }

    val now = ZonedDateTime.now(arrivalTime.zone)
    val duration = Duration.between(now.toInstant(), arrivalTime.toInstant())

    // All durations are rounded down to the nearest minute
    return duration.toMinutes().toInt().coerceAtLeast(0)
}