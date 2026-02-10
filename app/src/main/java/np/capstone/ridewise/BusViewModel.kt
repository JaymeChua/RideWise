package np.capstone.ridewise

import android.annotation.SuppressLint
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

class BusViewModel(
    private val apiService: ApiService,
    private val fusedLocationClient: FusedLocationProviderClient,
    private val favoriteDao: FavoriteDao // Added for database access
) : ViewModel() {

    var uiState by mutableStateOf<BusUiState>(BusUiState.Loading)
        private set

    // Holds current arrival data for the user's favorite bus stops
    var favoriteArrivals by mutableStateOf<List<BusStopArrival>>(emptyList())
        private set

    var searchResults by mutableStateOf<List<LtaBusStopValue>>(emptyList())
    private var allStopsCache: List<LtaBusStopValue> = emptyList()
    var isCacheLoading by mutableStateOf(true)
    private var refreshJob: Job? = null
    private var favRefreshJob: Job? = null

    init {
        // Automatically start observing the database and refreshing favorites
        startFavoriteUpdates()
        viewModelScope.launch(Dispatchers.IO) {
            allStopsCache = apiService.fetchAllBusStops()
            isCacheLoading = false
        }
    }

    /**
     * Logic for your Nearest Bus Stop (Refreshes every 30s)
     */
    @SuppressLint("MissingPermission")
    fun refreshLocationAndBuses() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            while (isActive) {
                fusedLocationClient.getCurrentLocation(
                    com.google.android.gms.location.Priority.PRIORITY_HIGH_ACCURACY,
                    CancellationTokenSource().token
                ).addOnSuccessListener { location ->
                    if (location != null) {
                        fetchBuses(location.latitude, location.longitude)
                    } else {
                        if (uiState !is BusUiState.Success) {
                            uiState = BusUiState.Error("Could not retrieve location. Is GPS on?")
                        }
                    }
                }
                delay(30_000L) // Your 30s refresh interval
            }
        }
    }

    private fun fetchBuses(lat: Double, lon: Double) {
        viewModelScope.launch {
            val result = apiService.getNearestBusStopCodeAndName(lat, lon)
            if (result != null) {
                uiState = BusUiState.Success(result)
            } else if (uiState !is BusUiState.Success) {
                uiState = BusUiState.Error("Failed to fetch bus data.")
            }
        }
    }
    // Used by UI to determine if heart should be filled (red) or outline (gray)
    suspend fun isStopFavorite(code: String): Boolean {
        return favoriteDao.isFavorite(code)
    }
    fun searchBusStops(query: String) {
        if (query.isEmpty()) {
            searchResults = emptyList()
            return
        }
        viewModelScope.launch {
            // Filter the cache. This works even with 1 character.
            searchResults = allStopsCache.filter {
                it.BusStopCode.contains(query, ignoreCase = true) ||
                        it.Description.contains(query, ignoreCase = true)
            }.take(20) // Limit to top 20 for speed
        }
    }
    private fun startFavoriteUpdates() {
        favRefreshJob?.cancel()
        favRefreshJob = viewModelScope.launch {
            favoriteDao.getAll().collectLatest { savedStops ->
                while (isActive) {
                    favoriteArrivals = savedStops.mapNotNull { stop ->
                        apiService.getArrivalsByCode(stop.busStopCode, stop.description, stop.roadName)
                    }
                    delay(30_000L)
                }
            }
        }
    }

    fun toggleFavorite(stop: BusStopArrival) {
        viewModelScope.launch {
            val entity = FavoriteStop(stop.busStopCode, stop.description, stop.roadName)
            if (favoriteDao.isFavorite(stop.busStopCode)) favoriteDao.delete(entity)
            else favoriteDao.insert(entity)
        }
    }
}

sealed class BusUiState {
    object Loading : BusUiState()
    data class Success(val data: BusStopArrival) : BusUiState()
    data class Error(val message: String) : BusUiState()
}