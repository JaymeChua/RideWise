package np.capstone.ridewise

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.room.Room
import com.google.android.gms.location.LocationServices
import okhttp3.OkHttpClient
import androidx.compose.material3.Divider

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Initialize Room Database
        val db = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java, "ridewise-db"
        ).build()

        // 2. Initialize Dependencies
        val client = OkHttpClient()
        val apiService = ApiService(client, BuildConfig.LTA_API_KEY)
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        // 3. Initialize ViewModel with the DAO
        val viewModel = BusViewModel(apiService, fusedLocationClient, db.favoriteDao())

        setContent {
            MaterialTheme {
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
    var showAlert by remember { mutableStateOf(false) }
    var alertBusNumber by remember { mutableStateOf("") }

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
                    text = "RideWise",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1A2DA3),
                    modifier = Modifier.semantics { heading() }
                )
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    icon = { Icon(Icons.Default.DirectionsBus, null) },
                    label = { Text("Nearby") },
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 }
                )
                NavigationBarItem(
                    icon = { Icon(Icons.Default.QrCodeScanner, null) },
                    label = { Text("Scanner") },
                    selected = selectedTab == 1,
                    onClick = {
                        val intent = Intent(context, BusDetectorActivity::class.java)
                        context.startActivity(intent)
                    }
                )
                NavigationBarItem(
                    icon = { Icon(Icons.Default.Favorite, null) },
                    label = { Text("Favorites") },
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 }
                )
            }
        }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            when (selectedTab) {
                0 -> { // Nearby Tab
                    when (uiState) {
                        is BusUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        is BusUiState.Error -> Text(uiState.message, modifier = Modifier.align(Alignment.Center), color = Color.Red)
                        is BusUiState.Success -> BusStopContent(uiState.data, viewModel) {
                            alertBusNumber = it
                            showAlert = true
                        }
                    }
                }
                2 -> { // Favorites Tab
                    var searchQuery by remember { mutableStateOf("") }

                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        // Search Input
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                                viewModel.searchBusStops(it)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(if (viewModel.isCacheLoading) "Loading Bus Stops..." else "Search Stop Name or Code") },
                            enabled = !viewModel.isCacheLoading,
                            leadingIcon = {
                                if (viewModel.isCacheLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Default.Search, null)
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = {
                                        searchQuery = ""
                                        viewModel.searchBusStops("")
                                    }) { Icon(Icons.Default.Close, null) }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        if (searchQuery.isNotEmpty()) {
                            Text("Search Results", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                            LazyColumn(modifier = Modifier.weight(1f)) {
                                items(viewModel.searchResults) { stop ->
                                    SearchResultItem(stop, viewModel)
                                }
                            }
                        } else {
                            // ... (Keep the "Saved Favorites" display logic here)
                            Text("Your Favorites", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            if (viewModel.favoriteArrivals.isEmpty()) {
                                Text("No favorites. Search above to add one.", modifier = Modifier.padding(top = 20.dp))
                            } else {
                                LazyColumn {
                                    items(viewModel.favoriteArrivals) { favStop ->
                                        BusStopContent(favStop, viewModel) { alertBusNumber = it; showAlert = true }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BusStopContent(data: BusStopArrival, viewModel: BusViewModel, onBusClick: (String) -> Unit) {
    val digitReader = { text: String -> text.map { it }.joinToString(" ") }
    var isFavorite by remember { mutableStateOf(false) }

    // Check if stop is favorite
    LaunchedEffect(data.busStopCode) {
        isFavorite = viewModel.isStopFavorite(data.busStopCode)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .background(Color(0xFFF5F5F5))
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    contentDescription = "Bus Stop: ${data.description}. Road: ${data.roadName}. Stop Code: ${digitReader(data.busStopCode)}"
                },
            elevation = CardDefaults.cardElevation(4.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(data.description, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1A2DA3))
                        Text("${data.busStopCode} | ${data.roadName}", fontSize = 14.sp, color = Color.Gray)
                    }
                    IconButton(onClick = {
                        viewModel.toggleFavorite(data)
                        isFavorite = !isFavorite
                    }) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (isFavorite) "Remove Favorite" else "Add Favorite",
                            tint = if (isFavorite) Color.Red else Color.Gray
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.heightIn(max = 1000.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(data.arrivals) { arrival ->
                        BusArrivalBox(arrival, onBusClick)
                    }
                }
            }
        }
    }
}

@Composable
fun BusArrivalBox(arrival: ArrivalInfo, onClick: (String) -> Unit) {
    val spokenBusNumber = arrival.serviceNo.map { "$it " }.joinToString("")
    val (displayText, spokenTime) = when {
        arrival.arrivalTimeMinutes <= 0 -> "Arr" to "Arriving now"
        else -> "${arrival.arrivalTimeMinutes}m" to "in ${arrival.arrivalTimeMinutes} minutes"
    }

    Button(
        onClick = { onClick(arrival.serviceNo) },
        modifier = Modifier
            .aspectRatio(1f)
            .semantics {
                contentDescription = "Bus $spokenBusNumber, $spokenTime. Double tap to track."
                role = Role.Button
            },
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1A2DA3)),
        contentPadding = PaddingValues(4.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = arrival.serviceNo, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text(text = displayText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun SearchResultItem(stop: LtaBusStopValue, viewModel: BusViewModel) {
    var isFav by remember { mutableStateOf(false) }

    // Check database to see if this stop is already a favorite
    LaunchedEffect(stop.BusStopCode) {
        isFav = viewModel.isStopFavorite(stop.BusStopCode)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stop.Description, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("${stop.BusStopCode} • ${stop.RoadName}", fontSize = 12.sp, color = Color.Gray)
        }
        IconButton(onClick = {
            // Toggling the favorite
            viewModel.toggleFavorite(BusStopArrival(stop.BusStopCode, stop.RoadName, stop.Description, 0, emptyList()))
            isFav = !isFav
        }) {
            Icon(
                imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = "Favorite",
                tint = if (isFav) Color.Red else Color.Gray
            )
        }
    }
    Divider(color = Color.LightGray, thickness = 0.5.dp)
}