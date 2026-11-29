package com.kau.alert

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvCorridorName: TextView
    private lateinit var tvLimitInfo: TextView
    private lateinit var tvRemainingDistance: TextView
    private lateinit var tvRemainingTime: TextView
    private lateinit var tvCurrentSpeed: TextView
    private lateinit var tvAverageSpeed: TextView
    private lateinit var tvTargetSpeed: TextView
    private lateinit var spinnerVehicle: Spinner

    private lateinit var tvRecordInfo: TextView
    private lateinit var etRecordName: EditText
    private lateinit var etRecordLimit: EditText
    private lateinit var btnRecordPoint: Button
    private lateinit var btnCancelRecord: Button

    private lateinit var etManualDistance: EditText
    private lateinit var etManualLimit: EditText
    private lateinit var btnManualStart: Button
    private lateinit var btnToggleService: Button

    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private var recordStartLocation: Location? = null
    private var recordLastLocation: Location? = null
    private var recordAccumulatedMeters: Float = 0f
    private var recordCallback: LocationCallback? = null

    private val vehicleLabels = listOf(
        "Otomobil",
        "Kamyonet / Panelvan",
        "Otobüs / Minibüs",
        "Kamyon / Çekici",
        "Motosiklet"
    )
    private val vehicleKeys = listOf(
        "otomobil",
        "kamyonet",
        "otobus",
        "kamyon",
        "motosiklet"
    )

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val fineGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fineGranted) {
            requestBackgroundLocationIfNeeded()
            startTrackingService()
        } else {
            Toast.makeText(this, "GPS hız ölçümü için konum izni gerekli.", Toast.LENGTH_LONG).show()
        }
    }

    private val uiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != TrackingService.ACTION_UI_UPDATE) return
            val status = intent.getStringExtra("status") ?: "BEKLEMEDE"
            val corridorName = intent.getStringExtra("corridorName") ?: "Aktif EDS Koridoru Yok"
            val limitInfo = intent.getStringExtra("limitInfo") ?: ""
            val remDist = intent.getStringExtra("remainingDistText") ?: "Kalan: -- km"
            val remTime = intent.getStringExtra("remainingTimeText") ?: "Güvenli Süre: --:--"
            val currentSpeed = intent.getIntExtra("currentSpeed", 0)
            val avgSpeed = intent.getIntExtra("avgSpeed", 0)
            val targetSpeed = intent.getStringExtra("targetSpeedText") ?: "-- km/s"
            val isDanger = intent.getBooleanExtra("isDanger", false)

            tvStatus.text = status
            tvStatus.setTextColor(if (isDanger) Color.parseColor("#FF5252") else Color.parseColor("#00E676"))
            tvCorridorName.text = corridorName
            tvLimitInfo.text = limitInfo
            tvRemainingDistance.text = remDist
            tvRemainingTime.text = remTime
            tvCurrentSpeed.text = currentSpeed.toString()
            tvAverageSpeed.text = avgSpeed.toString()
            tvAverageSpeed.setTextColor(if (isDanger) Color.parseColor("#FF5252") else Color.parseColor("#00E676"))
            tvTargetSpeed.text = targetSpeed
            tvTargetSpeed.setTextColor(if (isDanger) Color.parseColor("#FF5252") else Color.WHITE)

            updateToggleButtonUI()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        bindViews()
        setupVehicleSpinner()
        setupClickListeners()
        updateToggleButtonUI()
    }

    private fun bindViews() {
        tvStatus = findViewById(R.id.tvStatus)
        tvCorridorName = findViewById(R.id.tvCorridorName)
        tvLimitInfo = findViewById(R.id.tvLimitInfo)
        tvRemainingDistance = findViewById(R.id.tvRemainingDistance)
        tvRemainingTime = findViewById(R.id.tvRemainingTime)
        tvCurrentSpeed = findViewById(R.id.tvCurrentSpeed)
        tvAverageSpeed = findViewById(R.id.tvAverageSpeed)
        tvTargetSpeed = findViewById(R.id.tvTargetSpeed)
        spinnerVehicle = findViewById(R.id.spinnerVehicle)

        tvRecordInfo = findViewById(R.id.tvRecordInfo)
        etRecordName = findViewById(R.id.etRecordName)
        etRecordLimit = findViewById(R.id.etRecordLimit)
        btnRecordPoint = findViewById(R.id.btnRecordPoint)
        btnCancelRecord = findViewById(R.id.btnCancelRecord)

        etManualDistance = findViewById(R.id.etManualDistance)
        etManualLimit = findViewById(R.id.etManualLimit)
        btnManualStart = findViewById(R.id.btnManualStart)
        btnToggleService = findViewById(R.id.btnToggleService)
    }

    private fun setupVehicleSpinner() {
        val adapter = object : ArrayAdapter<String>(
            this,
            android.R.layout.simple_spinner_item,
            vehicleLabels
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent) as TextView
                view.setTextColor(Color.WHITE)
                view.setPadding(24, 16, 24, 16)
                return view
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getDropDownView(position, convertView, parent) as TextView
                view.setBackgroundColor(Color.parseColor("#1E232D"))
                view.setTextColor(Color.WHITE)
                view.setPadding(28, 24, 28, 24)
                return view
            }
        }
        spinnerVehicle.adapter = adapter

        val savedIndex = vehicleKeys.indexOf(TrackingService.currentVehicleType).coerceAtLeast(0)
        spinnerVehicle.setSelection(savedIndex)

        spinnerVehicle.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedKey = vehicleKeys[position]
                TrackingService.currentVehicleType = selectedKey
                val intent = Intent(this@MainActivity, TrackingService::class.java).apply {
                    action = TrackingService.ACTION_SET_VEHICLE
                    putExtra("vehicleType", selectedKey)
                }
                startService(intent)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupClickListeners() {
        btnToggleService.setOnClickListener {
            if (TrackingService.isRunning) {
                val stopIntent = Intent(this, TrackingService::class.java).apply {
                    action = TrackingService.ACTION_STOP
                }
                startService(stopIntent)
                btnToggleService.postDelayed({ updateToggleButtonUI() }, 300)
            } else {
                checkPermissionsAndStart()
            }
        }

        btnManualStart.setOnClickListener {
            val dist = etManualDistance.text.toString().replace(",", ".").toDoubleOrNull()
            val limit = etManualLimit.text.toString().toIntOrNull()
            if (dist == null || dist <= 0.05 || limit == null || limit < 20) {
                Toast.makeText(this, "Geçerli mesafe (km) ve hız limiti girin.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!hasFineLocation()) {
                checkPermissionsAndStart()
                return@setOnClickListener
            }
            val intent = Intent(this, TrackingService::class.java).apply {
                action = TrackingService.ACTION_START_MANUAL
                putExtra("distanceKm", dist)
                putExtra("limitKmh", limit)
            }
            ContextCompat.startForegroundService(this, intent)
            btnToggleService.postDelayed({ updateToggleButtonUI() }, 300)
            Toast.makeText(this, "Manuel koridor başlatıldı!", Toast.LENGTH_SHORT).show()
        }

        btnRecordPoint.setOnClickListener {
            handleRecordPointClick()
        }

        btnCancelRecord.setOnClickListener {
            resetRecorderUI()
            Toast.makeText(this, "Koridor kaydı iptal edildi.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleRecordPointClick() {
        if (!hasFineLocation()) {
            checkPermissionsAndStart()
            return
        }
        btnRecordPoint.isEnabled = false
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { freshLoc ->
                btnRecordPoint.isEnabled = true
                val loc = freshLoc ?: TrackingService.lastLocation
                if (loc == null) {
                    Toast.makeText(this, "GPS konumu alınamadı, açık alanda tekrar deneyin.", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }

                if (recordStartLocation == null) {
                    recordStartLocation = loc
                    recordLastLocation = loc
                    recordAccumulatedMeters = 0f
                    startRecordingDistanceTracker()

                    btnRecordPoint.text = "2. ÇIKIŞ NOKTASI KOY VE KAYDET"
                    btnRecordPoint.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#D97706"))
                    btnCancelRecord.visibility = View.VISIBLE
                    tvRecordInfo.text = String.format(
                        Locale.US,
                        "Giriş işaretlendi (%.5f, %.5f). Çıkışta tekrar basın.",
                        loc.latitude,
                        loc.longitude
                    )
                    Toast.makeText(this, "Giriş noktası alındı! Koridor sonunda tekrar basın.", Toast.LENGTH_SHORT).show()
                } else {
                    val startLoc = recordStartLocation!!
                    val straightMeters = startLoc.distanceTo(loc)
                    val totalMeters = maxOf(recordAccumulatedMeters, straightMeters)
                    if (totalMeters < 100f) {
                        Toast.makeText(this, "Giriş ve çıkış arası en az 100 metre olmalı.", Toast.LENGTH_SHORT).show()
                        return@addOnSuccessListener
                    }
                    val distanceKm = String.format(Locale.US, "%.2f", totalMeters / 1000.0).toDouble()
                    val baseName = etRecordName.text.toString().trim().ifEmpty { "Özel EDS Koridoru" }
                    val autoLimit = etRecordLimit.text.toString().toIntOrNull()?.coerceIn(20, 160) ?: 82

                    saveCustomTwoWayCorridor(baseName, startLoc, loc, distanceKm, autoLimit)
                    resetRecorderUI()
                }
            }
            .addOnFailureListener {
                btnRecordPoint.isEnabled = true
                Toast.makeText(this, "Konum alınırken hata oluştu.", Toast.LENGTH_SHORT).show()
            }
    }

    private fun startRecordingDistanceTracker() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) return

        stopRecordingDistanceTracker()
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L).build()
        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                recordLastLocation?.let { prev ->
                    val d = prev.distanceTo(loc)
                    if (d in 1f..200f) {
                        recordAccumulatedMeters += d
                    }
                }
                recordLastLocation = loc
            }
        }
        recordCallback = cb
        fusedLocationClient.requestLocationUpdates(req, cb, Looper.getMainLooper())
    }

    private fun stopRecordingDistanceTracker() {
        recordCallback?.let { fusedLocationClient.removeLocationUpdates(it) }
        recordCallback = null
    }

    private fun saveCustomTwoWayCorridor(
        baseName: String,
        startLoc: Location,
        endLoc: Location,
        distanceKm: Double,
        autoLimit: Int
    ) {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val existingStr = prefs.getString(TrackingService.KEY_CUSTOM_CORRIDORS, "[]") ?: "[]"
        val array = try {
            JSONArray(existingStr)
        } catch (_: Exception) {
            JSONArray()
        }

        val limitsObj = JSONObject().apply {
            put("otomobil", autoLimit)
            put("kamyonet", (autoLimit - 12).coerceAtLeast(50))
            put("otobus", (autoLimit - 12).coerceAtLeast(50))
            put("kamyon", (autoLimit - 22).coerceAtLeast(40))
            put("motosiklet", autoLimit)
        }

        val nowId = System.currentTimeMillis()
        val forwardObj = JSONObject().apply {
            put("id", "custom_${nowId}_1")
            put("name", "$baseName (Gidiş)")
            put("startLat", startLoc.latitude)
            put("startLon", startLoc.longitude)
            put("endLat", endLoc.latitude)
            put("endLon", endLoc.longitude)
            put("distanceKm", distanceKm)
            put("limits", limitsObj)
        }

        val reverseObj = JSONObject().apply {
            put("id", "custom_${nowId}_2")
            put("name", "$baseName (Dönüş)")
            put("startLat", endLoc.latitude)
            put("startLon", endLoc.longitude)
            put("endLat", startLoc.latitude)
            put("endLon", startLoc.longitude)
            put("distanceKm", distanceKm)
            put("limits", limitsObj)
        }

        array.put(forwardObj)
        array.put(reverseObj)
        prefs.edit().putString(TrackingService.KEY_CUSTOM_CORRIDORS, array.toString()).apply()

        val reloadIntent = Intent(this, TrackingService::class.java).apply {
            action = TrackingService.ACTION_RELOAD_CORRIDORS
        }
        startService(reloadIntent)

        Toast.makeText(
            this,
            "Kaydedildi: $baseName ($distanceKm km, Limit: $autoLimit km/s - Çift Yön)",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun resetRecorderUI() {
        stopRecordingDistanceTracker()
        recordStartLocation = null
        recordLastLocation = null
        recordAccumulatedMeters = 0f
        btnRecordPoint.text = "1. GİRİŞ NOKTASI KOY"
        btnRecordPoint.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#0284C7"))
        btnCancelRecord.visibility = View.GONE
        tvRecordInfo.text = "Koridor girişinde 1. butona basın, çıkışta kaydedin."
    }

    private fun hasFineLocation(): Boolean {
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun checkPermissionsAndStart() {
        val needed = mutableListOf<String>()
        if (!hasFineLocation()) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            requestBackgroundLocationIfNeeded()
            startTrackingService()
        }
    }

    private fun requestBackgroundLocationIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                    1002
                )
            }
        }
    }

    private fun startTrackingService() {
        val intent = Intent(this, TrackingService::class.java).apply {
            action = TrackingService.ACTION_START
        }
        ContextCompat.startForegroundService(this, intent)
        btnToggleService.postDelayed({ updateToggleButtonUI() }, 300)
    }

    private fun updateToggleButtonUI() {
        if (TrackingService.isRunning) {
            btnToggleService.text = "SÜRÜŞ TAKİBİNİ DURDUR"
            btnToggleService.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#EF4444"))
            btnToggleService.setTextColor(Color.WHITE)
        } else {
            btnToggleService.text = "SÜRÜŞ TAKİBİNİ BAŞLAT"
            btnToggleService.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#00C853"))
            btnToggleService.setTextColor(Color.BLACK)
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(TrackingService.ACTION_UI_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(uiReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(uiReceiver, filter)
        }
        updateToggleButtonUI()
    }

    override fun onStop() {
        unregisterReceiver(uiReceiver)
        super.onStop()
    }

    override fun onDestroy() {
        stopRecordingDistanceTracker()
        super.onDestroy()
    }
}
