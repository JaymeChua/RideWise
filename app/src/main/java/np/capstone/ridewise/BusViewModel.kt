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

class BusViewModel(
    private val apiService: ApiService,
    private val fusedLocationClient: FusedLocationProviderClient
) : ViewModel() {

    var uiState by mutableStateOf<BusUiState>(BusUiState.Loading)
        private set

    @SuppressLint("MissingPermission")
    fun refreshLocationAndBuses() {
        uiState = BusUiState.Loading

        // Get current GPS coordinates
        fusedLocationClient.getCurrentLocation(
            com.google.android.gms.location.Priority.PRIORITY_HIGH_ACCURACY,
            CancellationTokenSource().token
        ).addOnSuccessListener { location ->
            if (location != null) {
                fetchBuses(location.latitude, location.longitude)
            } else {
                uiState = BusUiState.Error("Could not retrieve location. Is GPS on?")
            }
        }.addOnFailureListener {
            uiState = BusUiState.Error("Location permission or GPS error.")
        }
    }

    private fun fetchBuses(lat: Double, lon: Double) {
        viewModelScope.launch {
            val result = apiService.getNearestBusStopCodeAndName(lat, lon)
            uiState = if (result != null) {
                BusUiState.Success(result)
            } else {
                BusUiState.Error("Failed to fetch bus data from LTA.")
            }
        }
    }
}

sealed class BusUiState {
    object Loading : BusUiState()
    data class Success(val data: BusStopArrival) : BusUiState()
    data class Error(val message: String) : BusUiState()
}