package np.capstone.ridewise

import android.annotation.SuppressLint
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

class BusViewModel(
    private val apiService: ApiService,
    private val fusedLocationClient: FusedLocationProviderClient
) : ViewModel() {

    var uiState by mutableStateOf<BusUiState>(BusUiState.Loading)
        private set

    private var refreshJob: Job? = null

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

                delay(30_000L)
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
}

sealed class BusUiState {
    object Loading : BusUiState()
    data class Success(val data: BusStopArrival) : BusUiState()
    data class Error(val message: String) : BusUiState()
}