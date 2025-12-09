package np.capstone.ridewise

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class BusDetectorActivity : AppCompatActivity() {
    private lateinit var viewFinder: PreviewView
    private lateinit var btnCapture: Button
    private lateinit var txtResult: TextView

    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService

    // CONFIGURATION - UPDATE THIS TO YOUR NGROK URL
    private val SERVER_URL = "https://hypernitrogenous-unfussing-shirly.ngrok-free.dev/detect-bus"
    private val SCAN_INTERVAL_MS = 3000L // 3 seconds

    // STATE
    private var isScanning = false
    private var scanJob: Job? = null
    private var targetBusNumber: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Get target bus number if passed from MainActivity
        targetBusNumber = intent.getStringExtra("TARGET_BUS")

        // Create UI programmatically
        createLayout()

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            requestPermissions.launch(Manifest.permission.CAMERA)
        }

        btnCapture.setOnClickListener { toggleScanning() }
        cameraExecutor = Executors.newSingleThreadExecutor()
    }

    private fun createLayout() {
        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Camera Preview
        viewFinder = PreviewView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        rootLayout.addView(viewFinder)

        // Result Text
        txtResult = TextView(this).apply {
            text = "Ready to scan"
            textSize = 18f
            setPadding(32, 32, 32, 32)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        rootLayout.addView(txtResult)

        // Capture Button
        btnCapture = Button(this).apply {
            text = "Start Live Scan"
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(32, 16, 32, 32)
            }
            setBackgroundColor(ContextCompat.getColor(context, android.R.color.holo_blue_light))
        }
        rootLayout.addView(btnCapture)

        setContentView(rootLayout)
    }

    private fun toggleScanning() {
        if (isScanning) {
            // STOP Scanning
            isScanning = false
            scanJob?.cancel()
            btnCapture.text = "Start Live Scan"
            btnCapture.setBackgroundColor(
                ContextCompat.getColor(this, android.R.color.holo_blue_light)
            )
            txtResult.text = "Stopped."
        } else {
            // START Scanning
            isScanning = true
            btnCapture.text = "Stop Scanning"
            btnCapture.setBackgroundColor(
                ContextCompat.getColor(this, android.R.color.holo_red_light)
            )
            startLoop()
        }
    }

    private fun startLoop() {
        scanJob = lifecycleScope.launch(Dispatchers.IO) {
            while (isScanning) {
                takePhotoAndUpload()
                delay(SCAN_INTERVAL_MS)
            }
        }
    }

    private suspend fun takePhotoAndUpload() {
        val imageCapture = imageCapture ?: return

        withContext(Dispatchers.Main) {
            txtResult.text = "Scanning..."
        }

        val photoFile = File(externalCacheDir, "live_scan.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

        return withContext(Dispatchers.Main) {
            imageCapture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(this@BusDetectorActivity),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onError(exc: ImageCaptureException) {
                        Log.e("Scan", "Photo failed: ${exc.message}")
                    }

                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        uploadImage(photoFile)
                    }
                }
            )
        }
    }

    private fun uploadImage(file: File) {
        lifecycleScope.launch(Dispatchers.IO) {
            val client = OkHttpClient()
            val requestBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "image",  // Changed from "video" to "image"
                    "scan.jpg",
                    file.asRequestBody("image/jpeg".toMediaTypeOrNull())
                )
                .build()

            val request = Request.Builder().url(SERVER_URL).post(requestBody).build()

            try {
                val response = client.newCall(request).execute()
                val responseData = response.body?.string()

                withContext(Dispatchers.Main) {
                    if (!isScanning) return@withContext

                    if (response.isSuccessful) {
                        parseResponse(responseData)
                    } else {
                        txtResult.text = "Server Error: ${response.code}"
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (isScanning) txtResult.text = "Connection Error: ${e.message}"
                }
            }
        }
    }

    private fun parseResponse(jsonData: String?) {
        try {
            val json = JSONObject(jsonData ?: "")
            if (json.has("buses")) {
                val buses = json.getJSONArray("buses")
                if (buses.length() > 0) {
                    val detectedBuses = mutableListOf<String>()
                    for (i in 0 until buses.length()) {
                        val bus = buses.getJSONObject(i)
                        val number = bus.getString("number")
                        detectedBuses.add(number)
                    }

                    val resultText = "DETECTED: ${detectedBuses.joinToString(", ")}"
                    txtResult.text = resultText

                    // Check if target bus is found
                    if (targetBusNumber != null && detectedBuses.contains(targetBusNumber)) {
                        txtResult.text = "✅ TARGET BUS $targetBusNumber FOUND!"
                        // Optional: Stop scanning when found
                        // toggleScanning()
                    }
                } else {
                    txtResult.text = "Scanning... (No Bus)"
                }
            }
        } catch (e: Exception) {
            txtResult.text = "Parsing Error: ${e.message}"
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(viewFinder.surfaceProvider)
            }

            imageCapture = ImageCapture.Builder().build()

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture
                )
            } catch (exc: Exception) {
                Log.e("CameraX", "Binding failed", exc)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private val requestPermissions = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCamera()
        } else {
            Toast.makeText(this, "Camera Permission Denied", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun allPermissionsGranted() = ContextCompat.checkSelfPermission(
        baseContext, Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }
}