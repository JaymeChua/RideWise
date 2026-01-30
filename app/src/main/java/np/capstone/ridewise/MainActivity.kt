package np.capstone.ridewise

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import okhttp3.OkHttpClient

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Initialize API and Location Dependencies
        val client = OkHttpClient()
        val apiService = ApiService(client, BuildConfig.LTA_API_KEY)
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        // 2. Initialize ViewModel
        val viewModel = BusViewModel(apiService, fusedLocationClient)

        setContent {
            MaterialTheme {
                // 3. Wrap everything in Permission Check
                LocationPermissionWrapper(viewModel) {
                    RideWiseMainScreen(viewModel)
                }
            }
        }
    }
}

@Composable
fun LocationPermissionWrapper(
    viewModel: BusViewModel,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED
        )
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.values.all { it }) {
            hasPermission = true
            viewModel.refreshLocationAndBuses()
        }
    }

    if (hasPermission) {
        LaunchedEffect(Unit) { viewModel.refreshLocationAndBuses() }
        content()
    } else {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(64.dp), tint = Color(0xFF1A2DA3))
            Spacer(modifier = Modifier.height(16.dp))
            Text("RideWise needs location access to find nearby bus stops.", textAlign = TextAlign.Center)
            Button(
                onClick = {
                    launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                },
                modifier = Modifier.padding(top = 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1A2DA3))
            ) {
                Text("Enable Location")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RideWiseMainScreen(viewModel: BusViewModel) {
    val context = LocalContext.current
    val uiState = viewModel.uiState
    var selectedTab by remember { mutableStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showAlert by remember { mutableStateOf(false) }
    var alertBusNumber by remember { mutableStateOf("") }

    // Alert Dialog logic remains the same
    if (showAlert) {
        AlertDialog(
            onDismissRequest = { showAlert = false },
            title = { Text("Bus Arriving Soon!") },
            text = { Text("Bus $alertBusNumber is arriving. Start camera detection?") },
            confirmButton = {
                Button(onClick = {
                    showAlert = false
                    val intent = Intent(context, BusDetectorActivity::class.java).apply {
                        putExtra("TARGET_BUS", alertBusNumber)
                    }
                    context.startActivity(intent)
                }) { Text("Yes, Scan") }
            },
            dismissButton = { TextButton(onClick = { showAlert = false }) { Text("Cancel") } }
        )
    }

    Scaffold(
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(Color.White).padding(16.dp)) {
                Text(
                    text = "Welcome to RideWise",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1A2DA3),
                    modifier = Modifier.semantics { heading() }
                )
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    icon = { Icon(Icons.Default.DirectionsBus, "Bus") },
                    label = { Text("Bus") },
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 }
                )
                NavigationBarItem(
                    icon = { Icon(Icons.Default.QrCodeScanner, "Scanner") },
                    label = { Text("Scanner") },
                    selected = selectedTab == 1,
                    onClick = {
                        val intent = Intent(context, BusDetectorActivity::class.java)
                        context.startActivity(intent)
                    }
                )
                NavigationBarItem(
                    icon = { Icon(Icons.Default.Favorite, "Favorites") },
                    label = { Text("Favorites") },
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 }
                )
            }
        }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            when (uiState) {
                is BusUiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                is BusUiState.Error -> {
                    Text(uiState.message, modifier = Modifier.align(Alignment.Center), color = Color.Red)
                }
                is BusUiState.Success -> {
                    val data = uiState.data
                    val digitReader = { text: String -> text.map { it }.joinToString(" ") }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .background(Color(0xFFF5F5F5))
                    ) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                                .semantics(mergeDescendants = true) {

                                    contentDescription = "Current Bus Stop: ${data.description}. " +
                                            "Road: ${data.roadName}. " +
                                            "Stop Code: ${digitReader(data.busStopCode)}"
                                },
                            elevation = CardDefaults.cardElevation(4.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {

                                Text("Current Bus Stop", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(data.description, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1A2DA3))
                                Text("${data.busStopCode} | ${data.roadName} | ${data.distanceMeters}m", fontSize = 12.sp, color = Color.Gray)

                                Spacer(modifier = Modifier.height(16.dp))

                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(3),
                                    modifier = Modifier.heightIn(max = 500.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(data.arrivals) { arrival ->
                                        BusArrivalBox(arrival) {
                                            alertBusNumber = it
                                            showAlert = true
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            text = "Data provided by LTA DataMall",
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            textAlign = TextAlign.Center,
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                }
            }
        }
    }
}
private fun formatBusServiceForTalkBack(serviceNo: String): String {
    return if (serviceNo.length >= 3 && serviceNo.all { it.isDigit() }) {
        serviceNo.map { it }.joinToString(", ")
    } else {
        serviceNo
    }
}

@Composable
fun BusArrivalBox(arrival: ArrivalInfo, onClick: (String) -> Unit) {
    val formattedServiceNo = formatBusServiceForTalkBack(arrival.serviceNo)

    val talkBackDescription = if (arrival.arrivalTimeMinutes <= 0) {
        "$formattedServiceNo arriving now"
    } else {
        "$formattedServiceNo in ${arrival.arrivalTimeMinutes} minutes"
    }
    Button(
        onClick = { onClick(arrival.serviceNo) },
        modifier = Modifier
            .aspectRatio(1f)
            .clearAndSetSemantics {
                contentDescription = talkBackDescription
                role = Role.Button
            },
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1A2DA3)),
        contentPadding = PaddingValues(2.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = arrival.serviceNo, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(
                text = if(arrival.arrivalTimeMinutes <= 0) "Arr" else "${arrival.arrivalTimeMinutes}m",
                fontSize = 11.sp
            )
        }
    }
}