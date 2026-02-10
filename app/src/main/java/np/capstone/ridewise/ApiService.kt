package np.capstone.ridewise

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.math.*

class ApiService(private val client: OkHttpClient, private val ltaApiKey: String) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val ltaBaseUrl = "https://datamall2.mytransport.sg/ltaodataservice"

    /**
     * Finds the nearest bus stop by fetching all LTA bus stops and calculating distance.
     */
    suspend fun getNearestBusStopCodeAndName(userLat: Double, userLon: Double): BusStopArrival? = withContext(Dispatchers.IO) {
        // 1. Fetch ALL bus stops from LTA using pagination ($skip)
        val allStops = fetchAllBusStops()
        if (allStops.isEmpty()) return@withContext null

        var nearestStop: LtaBusStopValue? = null
        var minDistance = Double.MAX_VALUE

        // 2. Iterate and find the nearest one using Double coordinates
        allStops.forEach { stop ->
            val distance = calculateHaversineDistance(userLat, userLon, stop.Latitude, stop.Longitude)

            if (distance < minDistance) {
                minDistance = distance
                nearestStop = stop
            }
        }

        val stop = nearestStop ?: return@withContext null

        // 3. Fetch arrival data for the single nearest stop using V3 API [cite: 241, 252]
        val arrivalResponse = fetchBusArrivals(stop.BusStopCode)

        // 4. Transform data into the display model
        arrivalResponse?.let { response ->
            val arrivals = response.Services.mapNotNull { service ->
                service.NextBus?.let { bus ->
                    if (bus.EstimatedArrival.isNotBlank()) {
                        ArrivalInfo(
                            serviceNo = service.ServiceNo,
                            arrivalTimeMinutes = calculateMinutesToArrival(bus.EstimatedArrival),
                            load = bus.Load ?: "N/A",
                            isWab = bus.Feature == "WAB"
                        )
                    } else null
                }
            }
                .filter { it.arrivalTimeMinutes >= 0 }
                .sortedBy { it.arrivalTimeMinutes } // Sort so the grid is ordered by arrival time

            return@withContext BusStopArrival(
                busStopCode = stop.BusStopCode,
                roadName = stop.RoadName,
                description = stop.Description,
                distanceMeters = minDistance.roundToInt(),
                arrivals = arrivals
            )
        }
        return@withContext null
    }

    /**
     * Loops through LTA BusStops API using $skip until all records are retrieved[cite: 138, 141].
     */
    private suspend fun fetchAllBusStops(): List<LtaBusStopValue> {
        val allStops = mutableListOf<LtaBusStopValue>()
        var skip = 0
        var shouldContinue = true

        while (shouldContinue) {
            val url = "$ltaBaseUrl/BusStops?\$skip=$skip"
            val request = Request.Builder()
                .url(url)
                .header("AccountKey", ltaApiKey)
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        shouldContinue = false
                        return@use
                    }

                    val responseBody = response.body?.string() ?: ""
                    val decoded = json.decodeFromString<LtaBusStopResponse>(responseBody)

                    if (decoded.value.isNotEmpty()) {
                        allStops.addAll(decoded.value)
                        skip += 500 // Increase skip to get the next batch [cite: 139, 141]
                    } else {
                        shouldContinue = false
                    }
                }
            } catch (e: Exception) {
                Log.e("LTA_API", "Error in pagination at skip $skip", e)
                shouldContinue = false
            }
        }
        return allStops
    }

    private suspend fun fetchBusArrivals(busStopCode: String): BusArrivalResponse? {
        // Use V3 Bus Arrival endpoint
        val url = "$ltaBaseUrl/v3/BusArrival?BusStopCode=$busStopCode"

        val request = Request.Builder()
            .url(url)
            .header("AccountKey", ltaApiKey)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val responseBody = response.body?.string() ?: return null
                json.decodeFromString<BusArrivalResponse>(responseBody)
            }
        } catch (e: Exception) {
            Log.e("LTA_API", "Error fetching arrivals", e)
            null
        }
    }

    private fun calculateHaversineDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val R = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return R * c
    }

    suspend fun getArrivalsByCode(code: String, description: String, road: String): BusStopArrival? = withContext(Dispatchers.IO) {
        val arrivalResponse = fetchBusArrivals(code)

        arrivalResponse?.let { response ->
            val arrivals = response.Services.flatMap { service ->
                listOfNotNull(service.NextBus, service.NextBus2, service.NextBus3)
                    .filter { it.EstimatedArrival.isNotBlank() }
                    .map { bus ->
                        ArrivalInfo(
                            serviceNo = service.ServiceNo,
                            arrivalTimeMinutes = calculateMinutesToArrival(bus.EstimatedArrival),
                            load = bus.Load ?: "N/A",
                            isWab = bus.Feature == "WAB"
                        )
                    }
            }.filter { it.arrivalTimeMinutes >= 0 }.sortedBy { it.arrivalTimeMinutes }

            return@withContext BusStopArrival(
                busStopCode = code,
                roadName = road,
                description = description,
                distanceMeters = 0, // Distance is not relevant for manual favorites
                arrivals = arrivals
            )
        }
        return@withContext null
    }
}