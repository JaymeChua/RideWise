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

    private var refreshJob: Job? = null
    private var favoriteRefreshJob: Job? = null

    init {
        // Automatically start observing the database and refreshing favorites
        startFavoriteUpdates()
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

    /**
     * Logic for Favorite Bus Stops
     */
    private fun startFavoriteUpdates() {
        favoriteRefreshJob?.cancel()
        favoriteRefreshJob = viewModelScope.launch {
            // Flow collects whenever the database changes (add/remove heart)
            favoriteDao.getAll().collectLatest { savedStops ->
                while (isActive) {
                    val updatedList = savedStops.mapNotNull { stop ->
                        apiService.getArrivalsByCode(stop.busStopCode, stop.description, stop.roadName)
                    }
                    favoriteArrivals = updatedList

                    // We also refresh favorites every 30s to keep timings fresh
                    delay(30_000L)
                }
            }
        }
    }

    fun toggleFavorite(stop: BusStopArrival) {
        viewModelScope.launch {
            val entity = FavoriteStop(stop.busStopCode, stop.description, stop.roadName)
            if (favoriteDao.isFavorite(stop.busStopCode)) {
                favoriteDao.delete(entity)
            } else {
                favoriteDao.insert(entity)
            }
        }
    }

    // Used by UI to determine if heart should be filled (red) or outline (gray)
    suspend fun isStopFavorite(code: String): Boolean {
        return favoriteDao.isFavorite(code)
    }

    override fun onCleared() {
        super.onCleared()
        refreshJob?.cancel()
        favoriteRefreshJob?.cancel()
    }
}

sealed class BusUiState {
    object Loading : BusUiState()
    data class Success(val data: BusStopArrival) : BusUiState()
    data class Error(val message: String) : BusUiState()
}