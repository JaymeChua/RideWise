package np.capstone.ridewise

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                RideWiseMainScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RideWiseMainScreen() {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showAlert by remember { mutableStateOf(false) }
    var alertBusNumber by remember { mutableStateOf("") }

    // Mock bus data: bus number to arrival time in minutes
    val busData = mapOf(
        "52" to 5,
        "18" to 8,
        "61" to 12,
        "67" to 15,
        "151" to 3,
        "154" to 7,
        "184" to 10,
        "154B" to 20
    )

    // Alert Dialog for arriving bus
    if (showAlert) {
        AlertDialog(
            onDismissRequest = { showAlert = false },
            title = {
                Text(
                    "Bus Arriving Soon!",
                    modifier = Modifier.semantics {
                        contentDescription = "Alert: Bus arriving soon"
                    }
                )
            },
            text = {
                Text(
                    "Bus $alertBusNumber is arriving in ${busData[alertBusNumber]} minutes. Start camera detection?",
                    modifier = Modifier.semantics {
                        contentDescription = "Bus $alertBusNumber is arriving in ${busData[alertBusNumber]} minutes. Would you like to start camera detection?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAlert = false
                        // Launch Bus Detector
                        val intent = Intent(context, BusDetectorActivity::class.java)
                        intent.putExtra("TARGET_BUS", alertBusNumber)
                        context.startActivity(intent)
                    },
                    modifier = Modifier.semantics {
                        contentDescription = "Yes, start camera detection"
                    }
                ) {
                    Text("Yes, Scan")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAlert = false },
                    modifier = Modifier.semantics {
                        contentDescription = "No, cancel"
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(16.dp)
            ) {
                Text(
                    text = "Welcome to RideWise",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1A2DA3),
                    modifier = Modifier
                        .padding(bottom = 16.dp)
                        .semantics {
                            heading()
                            contentDescription = "Welcome to RideWise - Your accessible bus information app"
                        }
                )

                // Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search bus number...") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = "Search for bus numbers. Enter a bus number to check arrival time"
                        },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                // Check if bus is arriving soon (< 10 minutes)
                                val arrivalTime = busData[searchQuery]
                                if (arrivalTime != null && arrivalTime <= 10) {
                                    alertBusNumber = searchQuery
                                    showAlert = true
                                } else if (arrivalTime != null) {
                                    // Show toast for buses not arriving soon
                                    android.widget.Toast.makeText(
                                        context,
                                        "Bus $searchQuery arrives in $arrivalTime minutes",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Bus number not found",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier.semantics {
                                contentDescription = "Search button"
                            }
                        ) {
                            Icon(Icons.Default.DirectionsBus, "Search")
                        }
                    },
                    singleLine = true
                )
            }
        },
        bottomBar = {
            NavigationBar(
                modifier = Modifier.semantics {
                    contentDescription = "Bottom navigation menu"
                }
            ) {
                NavigationBarItem(
                    icon = { Icon(Icons.Default.DirectionsBus, "Bus") },
                    label = { Text("Bus") },
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    modifier = Modifier.semantics {
                        contentDescription = if (selectedTab == 0) "Bus tab, currently selected" else "Bus tab"
                    }
                )
                NavigationBarItem(
                    icon = { Icon(Icons.Default.QrCodeScanner, "Scanner") },
                    label = { Text("Scanner") },
                    selected = selectedTab == 1,
                    onClick = {
                        selectedTab = 1
                        // Launch Bus Detector directly from navigation
                        val intent = Intent(context, BusDetectorActivity::class.java)
                        context.startActivity(intent)
                    },
                    modifier = Modifier.semantics {
                        contentDescription = "Scanner tab. Opens camera for bus detection"
                    }
                )
                NavigationBarItem(
                    icon = { Icon(Icons.Default.Favorite, "Favorites") },
                    label = { Text("Favorites") },
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    modifier = Modifier.semantics {
                        contentDescription = if (selectedTab == 2) "Favorites tab, currently selected" else "Favorites tab"
                    }
                )
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .background(Color(0xFFF5F5F5))
        ) {
            // Tabs (Bus / Favourites)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Button(
                    onClick = { /* Switch to Bus tab */ },
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            contentDescription = "Bus tab, currently selected"
                        },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1A2DA3)
                    )
                ) {
                    Text("🚍 BUS")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { /* Switch to Favourites */ },
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            contentDescription = "Favourites tab"
                        },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.LightGray
                    )
                ) {
                    Text("⭐ FAVOURITES", color = Color.Black)
                }
            }

            // Current Bus Stop Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .semantics {
                        contentDescription = "Current bus stop information card"
                    },
                elevation = CardDefaults.cardElevation(4.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "Current Bus Stop",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics {
                            heading()
                            contentDescription = "Current Bus Stop section"
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Ngee Ann Poly",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1A2DA3),
                        modifier = Modifier.semantics {
                            contentDescription = "Bus stop: Ngee Ann Poly"
                        }
                    )
                    Text(
                        text = "12101 | Clementi Rd | 10m",
                        fontSize = 12.sp,
                        color = Color.Gray,
                        modifier = Modifier.semantics {
                            contentDescription = "Bus stop code 12101, on Clementi Road, 10 meters away"
                        }
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Bus Number Grid
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.height(200.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        busData.forEach { (busNumber, arrivalTime) ->
                            item {
                                Button(
                                    onClick = {
                                        if (arrivalTime <= 10) {
                                            alertBusNumber = busNumber
                                            showAlert = true
                                        } else {
                                            android.widget.Toast.makeText(
                                                context,
                                                "Bus $busNumber arrives in $arrivalTime minutes",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .semantics {
                                            contentDescription = "Bus number $busNumber, arriving in $arrivalTime minutes. Tap to view details"
                                        },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF1A2DA3)
                                    )
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = busNumber,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${arrivalTime}m",
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Disclaimer
            Text(
                text = "Data may be inaccurate based on operator schedules",
                fontSize = 12.sp,
                color = Color.Gray,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .semantics {
                        contentDescription = "Note: Data may be inaccurate based on operator schedules"
                    }
            )
        }
    }
}