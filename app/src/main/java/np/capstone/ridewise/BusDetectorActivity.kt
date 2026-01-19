package np.capstone.ridewise

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.*
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.util.*
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class BusDetectorActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    // State variables for Compose to observe
    private var isScanning by mutableStateOf(false)
    private var resultText by mutableStateOf("Ready to scan")
    private var targetBusNumber: String? = null

    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService
    private var scanJob: Job? = null
    private var tts: TextToSpeech? = null
    private lateinit var vibrator: Vibrator

    private val SERVER_URL = "https://hypernitrogenous-unfussing-shirly.ngrok-free.dev/detect-bus"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        targetBusNumber = intent.getStringExtra("TARGET_BUS")
        tts = TextToSpeech(this, this)
        vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        cameraExecutor = Executors.newSingleThreadExecutor()

        if (!allPermissionsGranted()) {
            requestPermissions.launch(Manifest.permission.CAMERA)
        }

        setContent {
            MaterialTheme {
                BusDetectorScreen()
            }
        }
    }

    @Composable
    fun BusDetectorScreen() {
        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                factory = { context ->
                    val previewView = PreviewView(context)
                    startCamera(previewView)
                    previewView
                },
                modifier = Modifier.fillMaxSize()
            )

            IconButton(
                onClick = {
                    announce("Going back")
                    finish()
                },
                modifier = Modifier
                    .padding(top = 40.dp, start = 16.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Go back", tint = Color.White)
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = resultText,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = { toggleScanning() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isScanning) Color.Red else Color(0xFF1A2DA3)
                    ),
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) {
                    Text(if (isScanning) "STOP SCANNING" else "START LIVE SCAN", fontSize = 18.sp)
                }
            }
        }
    }

    private fun toggleScanning() {
        if (isScanning) {
            isScanning = false
            scanJob?.cancel()
            resultText = "Stopped."
            announce("Scanning stopped")
        } else {
            isScanning = true
            resultText = "Scanning..."
            announce("Scanning started")
            startLoop()
        }
    }

    private fun startLoop() {
        scanJob = lifecycleScope.launch(Dispatchers.IO) {
            while (isScanning) {
                takePhotoAndUpload()
                delay(3500)
            }
        }
    }

    private fun announce(text: String) {
        val accessibleText = text.map { if (it.isDigit()) "$it " else it }.joinToString("")
        tts?.speak(accessibleText, TextToSpeech.QUEUE_FLUSH, null, null)
    }

    private fun startCamera(previewView: PreviewView) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            imageCapture = ImageCapture.Builder().build()
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
            } catch (exc: Exception) {
                Log.e("Camera", "Binding failed", exc)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private suspend fun takePhotoAndUpload() {
        val capture = imageCapture ?: return
        val photoFile = File(externalCacheDir, "scan_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

        withContext(Dispatchers.Main) {
            capture.takePicture(outputOptions, ContextCompat.getMainExecutor(this@BusDetectorActivity),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        uploadImage(photoFile)
                    }
                    override fun onError(exc: ImageCaptureException) {}
                }
            )
        }
    }

    private fun uploadImage(file: File) {
        val client = OkHttpClient()
        val requestBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("image", file.name, file.asRequestBody("image/jpeg".toMediaTypeOrNull()))
            .build()

        val request = Request.Builder().url(SERVER_URL).post(requestBody).build()

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = client.newCall(request).execute()
                val responseData = response.body?.string()
                withContext(Dispatchers.Main) {
                    if (isScanning && response.isSuccessful) parseResponse(responseData)
                    if (file.exists()) file.delete()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { resultText = "Connection Error" }
            }
        }
    }

    private fun parseResponse(jsonData: String?) {
        try {
            val json = JSONObject(jsonData ?: "")
            val buses = json.getJSONArray("buses")
            if (buses.length() > 0) {
                val foundNumbers = mutableListOf<String>()
                for (i in 0 until buses.length()) {
                    val number = buses.getJSONObject(i).getString("number")
                    foundNumbers.add(number)

                    if (targetBusNumber != null && number.contains(targetBusNumber!!)) {
                        announce("Your bus $number is here!")
                        vibrator.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        announce("Bus $number detected")
                    }
                }
                resultText = "Detected: ${foundNumbers.joinToString(", ")}"
            } else {
                resultText = "Scanning... (No bus in view)"
            }
        } catch (e: Exception) { resultText = "Parsing Error" }
    }

    override fun onInit(status: Int) { if (status == TextToSpeech.SUCCESS) tts?.language = Locale.US }
    private val requestPermissions = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) finish()
    }
    private fun allPermissionsGranted() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        tts?.shutdown()
    }
}