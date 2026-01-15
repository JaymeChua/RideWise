package np.capstone.ridewise

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.*
import android.speech.tts.TextToSpeech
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
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.util.*
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class BusDetectorActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private lateinit var viewFinder: PreviewView
    private lateinit var btnCapture: Button
    private lateinit var txtResult: TextView

    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService

    // STATE
    private var isScanning = false
    private var scanJob: Job? = null
    private var targetBusNumber: String? = null

    // ACCESSIBILITY
    private var tts: TextToSpeech? = null
    private lateinit var vibrator: Vibrator

    // CONFIG - REPLACE WITH YOUR ACTUAL NGROK URL
    private val SERVER_URL = "https://hypernitrogenous-unfussing-shirly.ngrok-free.dev/detect-bus"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        targetBusNumber = intent.getStringExtra("TARGET_BUS")
        tts = TextToSpeech(this, this)
        vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator

        createLayout()

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            requestPermissions.launch(Manifest.permission.CAMERA)
        }

        btnCapture.setOnClickListener { toggleScanning() }
        cameraExecutor = Executors.newSingleThreadExecutor()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
        }
    }

    private fun announce(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, null)
    }

    private fun createLayout() {
        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        viewFinder = PreviewView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        rootLayout.addView(viewFinder)

        txtResult = TextView(this).apply {
            text = "Ready to scan"
            textSize = 18f
            setPadding(32, 32, 32, 32)
        }
        rootLayout.addView(txtResult)

        btnCapture = Button(this).apply {
            text = "Start Live Scan"
            setBackgroundColor(ContextCompat.getColor(context, android.R.color.holo_blue_light))
        }
        rootLayout.addView(btnCapture)

        setContentView(rootLayout)
    }

    private fun toggleScanning() {
        if (isScanning) {
            isScanning = false
            scanJob?.cancel()
            btnCapture.text = "Start Live Scan"
            txtResult.text = "Stopped."
            announce("Scanning stopped")
        } else {
            isScanning = true
            btnCapture.text = "Stop Scanning"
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

    private suspend fun takePhotoAndUpload() {
        val imageCapture = imageCapture ?: return
        val photoFile = File(externalCacheDir, "scan_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

        withContext(Dispatchers.Main) {
            imageCapture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(this@BusDetectorActivity),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        uploadImage(photoFile)
                    }
                    override fun onError(exc: ImageCaptureException) {
                        Log.e("Scan", "Photo failed: ${exc.message}")
                    }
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

        // UI Update: Let the user know an upload is happening
        lifecycleScope.launch(Dispatchers.Main) {
            txtResult.text = "Processing image..."
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = client.newCall(request).execute()
                val responseData = response.body?.string()
                withContext(Dispatchers.Main) {
                    if (isScanning) {
                        if (response.isSuccessful) {
                            parseResponse(responseData)
                        } else {
                            txtResult.text = "Server Error: ${response.code}"
                        }
                    }
                    // Clean up the local file after upload to save phone space
                    if (file.exists()) file.delete()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    txtResult.text = "Connection Error: ${e.message}"
                }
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

                    // Alert Logic
                    if (targetBusNumber != null && number.contains(targetBusNumber!!)) {
                        announce("Your bus $number is here!")
                        vibrator.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        announce("Bus $number detected")
                    }
                }
                // UI Update: Show the detected numbers on screen
                txtResult.text = "Last Detected: ${foundNumbers.joinToString(", ")}"
            } else {
                // UI Update: Still scanning but nothing found in this specific frame
                txtResult.text = "Scanning... (No bus in view)"
            }
        } catch (e: Exception) {
            Log.e("JSON", "Parsing Error: ${e.message}")
            txtResult.text = "Error parsing server response"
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
                cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
            } catch (exc: Exception) {
                Log.e("CameraX", "Binding failed", exc)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private val requestPermissions = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else finish()
    }

    private fun allPermissionsGranted() = ContextCompat.checkSelfPermission(
        baseContext, Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        tts?.shutdown()
    }
}