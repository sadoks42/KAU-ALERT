package com.kau.alert

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.location.Geocoder
import android.location.Location
import android.media.AudioAttributes
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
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
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.infowindow.InfoWindow
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : AppCompatActivity() {

    data class NavStep(
        val lat: Double,
        val lon: Double,
        val instructionTr: String,
        val roadName: String,
        val maneuverType: String = ""
    )

    data class FuelStation(
        val name: String,
        val lat: Double,
        val lon: Double,
        val distanceKm: Double,
        val hasLpg: Boolean
    )

    companion object {
        private const val KEY_SAVED_PLANS = "saved_route_plans"
        private const val KEY_CORRIDOR_GEOM_CACHE = "corridor_road_geom_cache_v2"
        private const val KEY_LAST_CRASH = "last_crash_trace"
        private const val KEY_PROFILE_DRIVER = "local_profile_driver"
        private const val KEY_PROFILE_PLATE = "local_profile_plate"
        private const val KEY_PROFILE_CAR = "local_profile_car"
        private const val MAP_DRAW_RADIUS_KM = 50.0
        private const val WEATHER_REFRESH_MS = 15 * 60 * 1000L
    }

    private lateinit var viewDashboard: ScrollView
    private lateinit var viewExpertMenu: ScrollView
    private lateinit var viewMapCockpit: LinearLayout
    private lateinit var layoutSplashOverlay: LinearLayout
    private lateinit var pbSplashProgress: ProgressBar
    private lateinit var tvSplashPercent: TextView

    private lateinit var ivAppBadge: ImageView
    private lateinit var tvDashTitle: TextView
    private lateinit var tvDashSubtitle: TextView
    private lateinit var tvDashWeather: TextView
    private lateinit var btnDashStatusPill: TextView
    private lateinit var rowVehicleSelector: LinearLayout
    private lateinit var tvDashVehicleName: TextView
    private lateinit var btnThemeToggle: LinearLayout
    private lateinit var tvThemeIcon: TextView
    private lateinit var tvThemeLabel: TextView
    private lateinit var btnAutoStartToggle: LinearLayout
    private lateinit var tvAutoStartLabel: TextView
    private lateinit var ivSpeedGaugeRing: ImageView
    private lateinit var tvGaugeAvgSpeed: TextView
    private lateinit var tvLimitStatusBadge: TextView
    private lateinit var btnOpenExpertHub: LinearLayout
    private lateinit var tvExpertHubTitle: TextView
    private lateinit var tvDashCurrentSpeed: TextView
    private lateinit var tvDashMaxSpeed: TextView
    private lateinit var tvDashTotalDist: TextView
    private lateinit var tvDashDuration: TextView
    private lateinit var tvDashViolations: TextView
    private lateinit var tvDashCityDist: TextView
    private lateinit var tvDashHighwayDist: TextView
    private lateinit var tvDashMovingStopped: TextView
    private lateinit var btnDashToggleTracking: Button
    private lateinit var btnDashPause: Button

    private lateinit var btnExpertBack: TextView
    private lateinit var cardPlanRoute: LinearLayout
    private lateinit var cardFindStation: LinearLayout
    private lateinit var itemFreeDrive: LinearLayout
    private lateinit var itemTripHistory: LinearLayout
    private lateinit var tvTripHistorySub: TextView
    private lateinit var itemLpgTracker: LinearLayout
    private lateinit var tvLpgTrackerSub: TextView
    private lateinit var itemRoutines: LinearLayout
    private lateinit var tvRoutinesSub: TextView
    private lateinit var itemSavedPlans: LinearLayout
    private lateinit var itemBackupRestore: LinearLayout
    private lateinit var itemPreferences: LinearLayout

    private lateinit var mapView: MapView
    private lateinit var etSearchDestination: EditText
    private lateinit var btnSearchHistory: TextView
    private lateinit var btnSearchRoute: Button
    private lateinit var btnClearRoute: Button
    private lateinit var layoutNavBanner: LinearLayout
    private lateinit var tvNavInstruction: TextView
    private lateinit var tvNavSummary: TextView
    private lateinit var btnStartNavigation: Button
    private lateinit var btnSkipWaypoint: Button
    private lateinit var btnMapBack: TextView
    private lateinit var btnMapVoiceToggle: TextView
    private lateinit var btnMapThemeToggle: TextView
    private lateinit var btnMapRecenter: TextView
    private lateinit var btnMapFuelPopup: TextView
    private lateinit var tvMapWeather: TextView
    private lateinit var tvRoadLimitBadge: TextView

    private lateinit var tvSideCorridorStatus: TextView
    private lateinit var tvSideCorridorHeader: TextView
    private lateinit var tvSideCorridorName: TextView
    private lateinit var tvSideCorridorDist: TextView
    private lateinit var tvSideCurrentSpeed: TextView
    private lateinit var tvSideAvgLabel: TextView
    private lateinit var tvSideAvgSpeed: TextView
    private lateinit var tvSideTargetHint: TextView
    private lateinit var tvSideTripDist: TextView
    private lateinit var tvSideTripTime: TextView
    private lateinit var tvSideStopTime: TextView
    private lateinit var btnSidePause: Button
    private lateinit var btnSideStop: Button

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var previewLocationCallback: LocationCallback? = null

    private var localTts: TextToSpeech? = null
    private var localTtsReady = false
    private var localTtsLangMissing = false

    private var vehicleMarker: Marker? = null
    private var destinationMarker: Marker? = null
    private var waypointMarker: Marker? = null
    private var routePolyline: Polyline? = null
    private var historyPolyline: Polyline? = null
    private val historyMarkers = mutableListOf<Marker>()
    private val corridorOverlays = mutableListOf<Polyline>()
    private val corridorMarkers = mutableListOf<Marker>()
    private val spotCameraMarkers = mutableListOf<Marker>()
    private val stationMarkers = mutableListOf<Marker>()

    private val corridorRoadCache = mutableMapOf<String, List<GeoPoint>>()
    @Volatile
    private var isFetchingCorridorGeoms = false

    private var autoFollowCamera = true
    private var isNightMapMode = true
    private var lastRenderedCorridorStateKey = ""
    private var lastDrawnFilterCenter: GeoPoint? = null
    private var lastGaugeRenderKey = ""
    private var currentVehicleLocation: Location? = null

    @Volatile
    private var isFetchingWeather = false
    private var lastWeatherFetchTime = 0L
    private var lastWeatherLat = 0.0
    private var lastWeatherLon = 0.0
    private var icingAlertSpokenThisSession = false
    private var lastWeatherSummaryText = "Hava durumu güncelleniyor..."

    private var smoothedBearing = 0f
    private var hasInitialBearing = false
    private var lastAppliedMapOrientation = 0f
    private var lastDynamicZoomMillis = 0L
    private var lastMapLocationTime = 0L

    private var isNavigatingActive = false
    private var activeDestinationPoint: GeoPoint? = null
    private var activeDestinationTitle: String = ""
    private var activeWaypointPoint: GeoPoint? = null
    private var activeWaypointTitle: String = ""
    private var activeRoutePoints: List<GeoPoint> = emptyList()
    private var navSteps: List<NavStep> = emptyList()
    private var currentStepIndex = 0
    private var minDistToCurrentStep = Float.MAX_VALUE
    private var spokenStep400mIndex = -1
    private var spokenStep300mIndex = -1
    private var spokenStepNowIndex = -1

    private var offRouteStrikeCount = 0
    private var lastRerouteMillis = 0L
    @Volatile
    private var isRecalculatingRoute = false
    private var startServiceAfterPermission = false

    private val mainHandler = Handler(Looper.getMainLooper())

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

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val jsonStr = buildBackupJsonString()
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(jsonStr.toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(this, "Yedek dosyası kaydedildi!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Yedekleme hatası: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val jsonStr = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            if (jsonStr.isNullOrBlank()) {
                Toast.makeText(this, "Seçilen dosya boş.", Toast.LENGTH_LONG).show()
                return@registerForActivityResult
            }
            restoreBackupFromJsonString(jsonStr)
            Toast.makeText(this, "Tüm veriler ve ayarlar geri yüklendi!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Geçersiz yedek dosyası: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val fineGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true || hasFineLocation()
        if (fineGranted) {
            startPreviewLocationUpdates()
            requestBackgroundLocationIfNeeded()
            if (startServiceAfterPermission) {
                startServiceAfterPermission = false
                startTrackingService()
            }
        } else {
            startServiceAfterPermission = false
            Toast.makeText(this, "Harita ve GPS hız ölçümü için konum izni gerekli.", Toast.LENGTH_LONG).show()
        }
    }

    private val uiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (isFinishing || isDestroyed) return
            try {
                when (intent?.action) {
                    TrackingService.ACTION_TRIP_FINISHED -> {
                        val json = TrackingService.pendingFinishedTripJson
                        TrackingService.pendingFinishedTripJson = null
                        if (!json.isNullOrBlank()) {
                            showSaveTripPromptDialog(json)
                        }
                        return
                    }
                    TrackingService.ACTION_LOW_FUEL_ALERT -> {
                        val remL = intent.getDoubleExtra("remainingLiters", 0.0)
                        val cityKm = intent.getIntExtra("cityKm", 0)
                        val highwayKm = intent.getIntExtra("highwayKm", 0)
                        showLowFuelWarningPopup(remL, cityKm, highwayKm)
                        return
                    }
                    TrackingService.ACTION_UI_UPDATE -> handleUiUpdateIntent(intent)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun handleUiUpdateIntent(intent: Intent) {
        if (isFinishing || isDestroyed) return
        val running = intent.getBooleanExtra("isRunning", false)
        val paused = intent.getBooleanExtra("isPaused", false)
        val insideCorridor = intent.getBooleanExtra("isInsideCorridor", false)
        val status = intent.getStringExtra("status") ?: "BEKLEMEDE"
        val corridorName = intent.getStringExtra("corridorName") ?: "Koridor dışı"
        val currentSpeed = intent.getIntExtra("currentSpeed", 0)
        val displayAvg = intent.getIntExtra("displayAvgSpeed", 0)
        val overallAvg = intent.getIntExtra("overallAvgSpeed", 0)
        val maxSpeed = intent.getIntExtra("maxSpeed", 0)
        val targetSpeed = intent.getIntExtra("targetSpeed", 78)
        val officialLimit = intent.getIntExtra("officialLimit", 82)
        val isDanger = intent.getBooleanExtra("isDanger", false)

        val totalDistKm = intent.getDoubleExtra("totalDistanceKm", 0.0)
        val cityDistKm = intent.getDoubleExtra("cityDistanceKm", 0.0)
        val highwayDistKm = intent.getDoubleExtra("highwayDistanceKm", 0.0)
        val violations = intent.getIntExtra("violationCount", 0)

        val nearestName = intent.getStringExtra("nearestCorridorName") ?: "Yeni İstanbul Cad."
        val nearestDistKm = intent.getDoubleExtra("nearestCorridorDistKm", 0.0)

        val totalTimeText = intent.getStringExtra("totalTimeText") ?: "0 dk 0 sn"
        val movingTimeText = intent.getStringExtra("movingTimeText") ?: "00:00:00"
        val stoppedTimeText = intent.getStringExtra("stoppedTimeText") ?: "00:00:00"

        val lpgRemL = intent.getDoubleExtra("lpgRemainingLiters", -1.0)
        if (lpgRemL >= 0.0) {
            val lpgCityKm = intent.getIntExtra("lpgCityKm", 0)
            val lpgHighKm = intent.getIntExtra("lpgHighwayKm", 0)
            tvLpgTrackerSub.text = String.format(
                Locale.US,
                "Ş.İçi: ~%d km • Ş.Dışı: ~%d km (%.1f Lt)",
                lpgCityKm,
                lpgHighKm,
                lpgRemL
            )
        }

        btnDashStatusPill.text = status
        when {
            paused -> {
                btnDashStatusPill.setTextColor(Color.parseColor("#FACC15"))
                btnDashStatusPill.setBackgroundColor(Color.parseColor("#2A220A"))
            }
            isDanger -> {
                btnDashStatusPill.setTextColor(Color.parseColor("#EF4444"))
                btnDashStatusPill.setBackgroundColor(Color.parseColor("#2B1218"))
            }
            running -> {
                btnDashStatusPill.setTextColor(Color.parseColor("#10B981"))
                btnDashStatusPill.setBackgroundColor(Color.parseColor("#0D2822"))
            }
            else -> {
                btnDashStatusPill.setTextColor(Color.parseColor("#FACC15"))
                btnDashStatusPill.setBackgroundColor(Color.parseColor("#261E0A"))
            }
        }

        tvGaugeAvgSpeed.text = displayAvg.toString()
        renderSpeedGauge(displayAvg, officialLimit, isDanger, paused)

        if (isDanger) {
            tvLimitStatusBadge.text = "⚠ Limit aşılıyor • Hedef: $targetSpeed km/s"
            tvLimitStatusBadge.setTextColor(Color.parseColor("#EF4444"))
        } else if (insideCorridor) {
            tvLimitStatusBadge.text = "✓ Koridorda limit dahilinde (Hedef: $targetSpeed km/s)"
            tvLimitStatusBadge.setTextColor(Color.parseColor("#10B981"))
        } else {
            tvLimitStatusBadge.text = "✓ Limit dahilinde"
            tvLimitStatusBadge.setTextColor(Color.parseColor("#10B981"))
        }

        tvDashCurrentSpeed.text = currentSpeed.toString()
        tvDashMaxSpeed.text = maxSpeed.toString()
        tvDashTotalDist.text = String.format(Locale.US, "%.1f km", totalDistKm)
        tvDashDuration.text = totalTimeText
        tvDashViolations.text = violations.toString()
        tvDashCityDist.text = String.format(Locale.US, "%.1f km", cityDistKm)
        tvDashHighwayDist.text = String.format(Locale.US, "%.1f km", highwayDistKm)
        tvDashMovingStopped.text = "Aktif Sürüş: $movingTimeText  •  Duraklama: $stoppedTimeText"

        tvRoadLimitBadge.text = "EDS $officialLimit"
        if (insideCorridor) {
            tvSideCorridorStatus.text = if (isDanger) "LİMİT AŞILDI" else "KORİDORDA"
            tvSideCorridorStatus.setBackgroundColor(
                if (isDanger) Color.parseColor("#7F1D1D") else Color.parseColor("#065F46")
            )
            tvSideCorridorStatus.setTextColor(Color.WHITE)
            tvSideCorridorHeader.text = "AKTİF KORİDOR"
            tvSideCorridorName.text = corridorName
            tvSideCorridorDist.text = intent.getStringExtra("remainingDistText")?.replace("Kalan: ", "") ?: "-- km"
            tvSideAvgLabel.text = "KORİDOR ORT."
            tvSideAvgSpeed.text = displayAvg.toString()
            tvSideAvgSpeed.setTextColor(if (isDanger) Color.parseColor("#EF4444") else Color.parseColor("#10B981"))
            tvSideTargetHint.text = "Hedef: $targetSpeed km/s"
            tvSideTargetHint.setTextColor(if (isDanger) Color.parseColor("#EF4444") else Color.parseColor("#10B981"))
        } else {
            tvSideCorridorStatus.text = if (paused) "Molada" else "Koridor dışı"
            tvSideCorridorStatus.setBackgroundColor(Color.parseColor("#16223B"))
            tvSideCorridorStatus.setTextColor(Color.parseColor("#FACC15"))
            tvSideCorridorHeader.text = "YAKINDAKİ KORİDOR"
            tvSideCorridorName.text = nearestName
            tvSideCorridorDist.text = String.format(Locale.US, "%.1f km", nearestDistKm)
            tvSideAvgLabel.text = "GENEL ORT."
            tvSideAvgSpeed.text = overallAvg.toString()
            tvSideAvgSpeed.setTextColor(Color.WHITE)
            tvSideTargetHint.text = "Sınır: $officialLimit km/s"
            tvSideTargetHint.setTextColor(Color.parseColor("#94A3B8"))
        }

        tvSideCurrentSpeed.text = currentSpeed.toString()
        tvSideTripDist.text = String.format(Locale.US, "%.1f km", totalDistKm)
        tvSideTripTime.text = totalTimeText
        tvSideStopTime.text = "Mola: ${stoppedTimeText.takeLast(5)}"

        TrackingService.lastLocation?.let { loc ->
            fetchWeatherIfNeeded(loc.latitude, loc.longitude)
            if (loc.time != lastMapLocationTime) {
                lastMapLocationTime = loc.time
                if (viewMapCockpit.visibility == View.VISIBLE) {
                    updateVehicleOnMap(loc)
                } else {
                    currentVehicleLocation = loc
                }
                updateActiveNavigationProgress(loc)
            }
        }
        if (viewMapCockpit.visibility == View.VISIBLE) {
            refreshCorridorOverlaysIfNeeded()
        }
        syncActionButtonsUI()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_CRASH, sw.toString().take(1200))
                    .apply()
            } catch (_: Exception) {
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }

        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val osmConfig = Configuration.getInstance()
        osmConfig.load(
            applicationContext,
            getSharedPreferences("osmdroid_prefs", Context.MODE_PRIVATE)
        )
        val osmBase = File(cacheDir, "osmdroid")
        if (!osmBase.exists()) osmBase.mkdirs()
        val osmTiles = File(osmBase, "tiles")
        if (!osmTiles.exists()) osmTiles.mkdirs()
        osmConfig.osmdroidBasePath = osmBase
        osmConfig.osmdroidTileCache = osmTiles
        osmConfig.userAgentValue = "KAUpilot-Turkey-Nav/7.0"

        setContentView(R.layout.activity_main)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        initLocalTts(tryGoogleFirst = true)

        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        isNightMapMode = prefs.getBoolean(TrackingService.KEY_NIGHT_MODE, true)
        TrackingService.autoStartEnabled = prefs.getBoolean(TrackingService.KEY_AUTO_START, true)
        TrackingService.currentVehicleType = prefs.getString(TrackingService.KEY_VEHICLE_TYPE, "otomobil") ?: "otomobil"

        bindViews()
        applySafeScaledLogos()
        loadCorridorRoadCache()

        if (savedInstanceState == null) {
            runSplashSequence()
        } else {
            layoutSplashOverlay.visibility = View.GONE
        }

        renderSpeedGauge(0, 82, isDanger = false, isPaused = false)
        setupMap()
        lockOverlayTouchPassThrough()
        setupClickListeners()
        setupBackNavigation()
        updateThemeUI()
        updateAutoStartUI()
        updateVehicleLabelUI()
        updateLpgSubtitleUI()
        updateTripHistorySubtitleUI()
        updateCorridorMenuSubtitle()
        syncActionButtonsUI()

        requestInitialPermissionsIfNeeded()
        fetchWeatherIfNeeded(37.962944, 32.514722)
    }

    private fun requestInitialPermissionsIfNeeded() {
        val missing = mutableListOf<String>()
        if (!hasFineLocation()) {
            missing.add(Manifest.permission.ACCESS_FINE_LOCATION)
            missing.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (missing.isNotEmpty()) {
            startServiceAfterPermission = false
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            startPreviewLocationUpdates()
        }
    }

    private fun applySafeScaledLogos() {
        try {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = 4
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bmp = BitmapFactory.decodeResource(resources, R.drawable.ic_kaupilot_logo, opts)
            if (bmp != null) {
                ivAppBadge.setImageBitmap(bmp)
                findViewById<ImageView?>(R.id.ivSplashLogo)?.setImageBitmap(bmp)
            }
        } catch (_: Throwable) {
        }
    }

    private fun lockOverlayTouchPassThrough() {
        val blocker = View.OnTouchListener { _, _ -> true }
        (etSearchDestination.parent as? View)?.setOnTouchListener(blocker)
        ((etSearchDestination.parent as? View)?.parent as? View)?.setOnTouchListener(blocker)
        layoutNavBanner.setOnTouchListener(blocker)
        (btnMapBack.parent as? View)?.setOnTouchListener(blocker)
    }

    private fun runSplashSequence() {
        layoutSplashOverlay.visibility = View.VISIBLE
        layoutSplashOverlay.alpha = 1f
        val startTime = System.currentTimeMillis()
        val durationMs = 2600L

        val ticker = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) return
                val elapsed = System.currentTimeMillis() - startTime
                val pct = ((elapsed * 100L) / durationMs).toInt().coerceIn(0, 100)
                pbSplashProgress.progress = pct
                tvSplashPercent.text = "%$pct"
                if (elapsed < durationMs) {
                    mainHandler.postDelayed(this, 30L)
                } else {
                    pbSplashProgress.progress = 100
                    tvSplashPercent.text = "%100"
                    layoutSplashOverlay.animate()
                        .alpha(0f)
                        .setDuration(280L)
                        .withEndAction {
                            if (!isFinishing && !isDestroyed) {
                                layoutSplashOverlay.visibility = View.GONE
                            }
                        }
                        .start()
                }
            }
        }
        mainHandler.post(ticker)
    }

    private fun initLocalTts(tryGoogleFirst: Boolean) {
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                localTts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                val res = localTts?.setLanguage(Locale("tr", "TR"))
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    localTtsLangMissing = true
                    localTts?.setLanguage(Locale.getDefault())
                } else {
                    localTtsLangMissing = false
                }
                localTtsReady = true
            } else if (tryGoogleFirst) {
                initLocalTts(tryGoogleFirst = false)
            }
        }
        localTts = if (tryGoogleFirst) {
            TextToSpeech(this, listener, "com.google.android.tts")
        } else {
            TextToSpeech(this, listener)
        }
    }

    private fun bindViews() {
        viewDashboard = findViewById(R.id.viewDashboard)
        viewExpertMenu = findViewById(R.id.viewExpertMenu)
        viewMapCockpit = findViewById(R.id.viewMapCockpit)
        layoutSplashOverlay = findViewById(R.id.layoutSplashOverlay)
        pbSplashProgress = findViewById(R.id.pbSplashProgress)
        tvSplashPercent = findViewById(R.id.tvSplashPercent)

        ivAppBadge = findViewById(R.id.ivAppBadge)
        tvDashTitle = findViewById(R.id.tvDashTitle)
        tvDashSubtitle = findViewById(R.id.tvDashSubtitle)
        tvDashWeather = findViewById(R.id.tvDashWeather)
        btnDashStatusPill = findViewById(R.id.btnDashStatusPill)
        rowVehicleSelector = findViewById(R.id.rowVehicleSelector)
        tvDashVehicleName = findViewById(R.id.tvDashVehicleName)
        btnThemeToggle = findViewById(R.id.btnThemeToggle)
        tvThemeIcon = findViewById(R.id.tvThemeIcon)
        tvThemeLabel = findViewById(R.id.tvThemeLabel)
        btnAutoStartToggle = findViewById(R.id.btnAutoStartToggle)
        tvAutoStartLabel = findViewById(R.id.tvAutoStartLabel)
        ivSpeedGaugeRing = findViewById(R.id.ivSpeedGaugeRing)
        tvGaugeAvgSpeed = findViewById(R.id.tvGaugeAvgSpeed)
        tvLimitStatusBadge = findViewById(R.id.tvLimitStatusBadge)
        btnOpenExpertHub = findViewById(R.id.btnOpenExpertHub)
        tvExpertHubTitle = findViewById(R.id.tvExpertHubTitle)
        tvDashCurrentSpeed = findViewById(R.id.tvDashCurrentSpeed)
        tvDashMaxSpeed = findViewById(R.id.tvDashMaxSpeed)
        tvDashTotalDist = findViewById(R.id.tvDashTotalDist)
        tvDashDuration = findViewById(R.id.tvDashDuration)
        tvDashViolations = findViewById(R.id.tvDashViolations)
        tvDashCityDist = findViewById(R.id.tvDashCityDist)
        tvDashHighwayDist = findViewById(R.id.tvDashHighwayDist)
        tvDashMovingStopped = findViewById(R.id.tvDashMovingStopped)
        btnDashToggleTracking = findViewById(R.id.btnDashToggleTracking)
        btnDashPause = findViewById(R.id.btnDashPause)

        btnExpertBack = findViewById(R.id.btnExpertBack)
        cardPlanRoute = findViewById(R.id.cardPlanRoute)
        cardFindStation = findViewById(R.id.cardFindStation)
        itemFreeDrive = findViewById(R.id.itemFreeDrive)
        itemTripHistory = findViewById(R.id.itemTripHistory)
        tvTripHistorySub = findViewById(R.id.tvTripHistorySub)
        itemLpgTracker = findViewById(R.id.itemLpgTracker)
        tvLpgTrackerSub = findViewById(R.id.tvLpgTrackerSub)
        itemRoutines = findViewById(R.id.itemRoutines)
        tvRoutinesSub = findViewById(R.id.tvRoutinesSub)
        itemSavedPlans = findViewById(R.id.itemSavedPlans)
        itemBackupRestore = findViewById(R.id.itemBackupRestore)
        itemPreferences = findViewById(R.id.itemPreferences)

        mapView = findViewById(R.id.mapView)
        etSearchDestination = findViewById(R.id.etSearchDestination)
        btnSearchHistory = findViewById(R.id.btnSearchHistory)
        btnSearchRoute = findViewById(R.id.btnSearchRoute)
        btnClearRoute = findViewById(R.id.btnClearRoute)
        layoutNavBanner = findViewById(R.id.layoutNavBanner)
        tvNavInstruction = findViewById(R.id.tvNavInstruction)
        tvNavSummary = findViewById(R.id.tvNavSummary)
        btnStartNavigation = findViewById(R.id.btnStartNavigation)
        btnSkipWaypoint = findViewById(R.id.btnSkipWaypoint)
        btnMapBack = findViewById(R.id.btnMapBack)
        btnMapVoiceToggle = findViewById(R.id.btnMapVoiceToggle)
        btnMapThemeToggle = findViewById(R.id.btnMapThemeToggle)
        btnMapRecenter = findViewById(R.id.btnMapRecenter)
        btnMapFuelPopup = findViewById(R.id.btnMapFuelPopup)
        tvMapWeather = findViewById(R.id.tvMapWeather)
        tvRoadLimitBadge = findViewById(R.id.tvRoadLimitBadge)

        tvSideCorridorStatus = findViewById(R.id.tvSideCorridorStatus)
        tvSideCorridorHeader = findViewById(R.id.tvSideCorridorHeader)
        tvSideCorridorName = findViewById(R.id.tvSideCorridorName)
        tvSideCorridorDist = findViewById(R.id.tvSideCorridorDist)
        tvSideCurrentSpeed = findViewById(R.id.tvSideCurrentSpeed)
        tvSideAvgLabel = findViewById(R.id.tvSideAvgLabel)
        tvSideAvgSpeed = findViewById(R.id.tvSideAvgSpeed)
        tvSideTargetHint = findViewById(R.id.tvSideTargetHint)
        tvSideTripDist = findViewById(R.id.tvSideTripDist)
        tvSideTripTime = findViewById(R.id.tvSideTripTime)
        tvSideStopTime = findViewById(R.id.tvSideStopTime)
        btnSidePause = findViewById(R.id.btnSidePause)
        btnSideStop = findViewById(R.id.btnSideStop)
    }

    private fun fetchWeatherIfNeeded(lat: Double, lon: Double, force: Boolean = false) {
        if (isFetchingWeather || !isNetworkAvailable()) return
        val now = System.currentTimeMillis()
        val movedFar = lastWeatherLat == 0.0 || !isWithinRadiusKm(lastWeatherLat, lastWeatherLon, lat, lon, 15.0)
        if (!force && now - lastWeatherFetchTime < WEATHER_REFRESH_MS && !movedFar) return

        isFetchingWeather = true
        Thread {
            try {
                val urlStr = String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.5f&longitude=%.5f&current_weather=true",
                    lat,
                    lon
                )
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "KAUpilot-Turkey-Nav/7.0")
                    connectTimeout = 7000
                    readTimeout = 7000
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val cw = JSONObject(body).optJSONObject("current_weather")
                    if (cw != null) {
                        val temp = cw.optDouble("temperature", Double.NaN)
                        val code = cw.optInt("weathercode", 0)
                        if (!temp.isNaN()) {
                            val tempInt = temp.roundToInt()
                            val icon = mapWeatherCodeToIcon(code)
                            val desc = mapWeatherCodeToDesc(code)
                            val badgeText = "$icon ${tempInt}°C"
                            val isColdRisk = temp <= 3.0

                            lastWeatherFetchTime = System.currentTimeMillis()
                            lastWeatherLat = lat
                            lastWeatherLon = lon
                            lastWeatherSummaryText = if (isColdRisk) {
                                "$icon ${tempInt}°C ($desc) • ⚠ Gizli buzlanma riski!"
                            } else {
                                "$icon ${tempInt}°C ($desc)"
                            }

                            runOnUiThread {
                                if (isFinishing || isDestroyed) return@runOnUiThread
                                tvDashWeather.text = badgeText
                                tvMapWeather.text = badgeText
                                if (isColdRisk) {
                                    tvDashWeather.setTextColor(Color.parseColor("#38BDF8"))
                                    tvMapWeather.setTextColor(Color.parseColor("#38BDF8"))
                                    if (!icingAlertSpokenThisSession) {
                                        icingAlertSpokenThisSession = true
                                        speakTurkish("Dikkat, hava sıcaklığı $tempInt derece. Yolda gizli buzlanma riski olabilir.")
                                    }
                                } else {
                                    tvDashWeather.setTextColor(Color.parseColor("#F8FAFC"))
                                    tvMapWeather.setTextColor(Color.parseColor("#F8FAFC"))
                                }
                                if (force) {
                                    Toast.makeText(this, lastWeatherSummaryText, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                isFetchingWeather = false
            }
        }.start()
    }

    private fun mapWeatherCodeToIcon(code: Int): String {
        return when (code) {
            0 -> "☀️"
            1, 2, 3 -> "⛅"
            45, 48 -> "🌫️"
            51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
            71, 73, 75, 77, 85, 86 -> "❄️"
            95, 96, 99 -> "⛈️"
            else -> "🌡️"
        }
    }

    private fun mapWeatherCodeToDesc(code: Int): String {
        return when (code) {
            0 -> "Açık"
            1, 2, 3 -> "Parçalı Bulutlu"
            45, 48 -> "Sisli"
            51, 53, 55, 61, 63, 65, 80, 81, 82 -> "Yağmurlu"
            56, 57, 66, 67 -> "Dondurucu Yağmur"
            71, 73, 75, 77, 85, 86 -> "Karlı"
            95, 96, 99 -> "Fırtınalı"
            else -> "Normal"
        }
    }

    private fun safelyPauseMapBeforeLeaving() {
        try {
            hideKeyboard()
            etSearchDestination.clearFocus()
            InfoWindow.closeAllInfoWindowsOn(mapView)
            mapView.controller.stopAnimation(false)
            mapView.onPause()
        } catch (_: Throwable) {
        }
    }

    private fun switchScreen(target: View, onMapReady: (() -> Unit)? = null) {
        if (isFinishing || isDestroyed) return
        try {
            if (viewMapCockpit.visibility == View.VISIBLE && target != viewMapCockpit) {
                safelyPauseMapBeforeLeaving()
            }
            viewDashboard.visibility = if (target == viewDashboard) View.VISIBLE else View.GONE
            viewExpertMenu.visibility = if (target == viewExpertMenu) View.VISIBLE else View.GONE
            viewMapCockpit.visibility = if (target == viewMapCockpit) View.VISIBLE else View.GONE

            if (target == viewExpertMenu) {
                updateLpgSubtitleUI()
                updateTripHistorySubtitleUI()
                updateCorridorMenuSubtitle()
            } else if (target == viewMapCockpit) {
                mapView.onResume()
                mainHandler.postDelayed({
                    if (isFinishing || isDestroyed || viewMapCockpit.visibility != View.VISIBLE) return@postDelayed
                    try {
                        drawCorridorsOnMap()
                        drawSpotCamerasOnMap()
                        (TrackingService.lastLocation ?: currentVehicleLocation)?.let { updateVehicleOnMap(it) }
                        onMapReady?.invoke()
                        mapView.invalidate()
                    } catch (_: Throwable) {
                    }
                }, 120L)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Ekran geçiş uyarısı: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    viewMapCockpit.visibility == View.VISIBLE -> switchScreen(viewExpertMenu)
                    viewExpertMenu.visibility == View.VISIBLE -> switchScreen(viewDashboard)
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    private fun renderSpeedGauge(speed: Int, limit: Int, isDanger: Boolean, isPaused: Boolean) {
        val key = "${speed}_${limit}_${isDanger}_${isPaused}"
        if (key == lastGaugeRenderKey) return
        lastGaugeRenderKey = key

        val size = 360
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val stroke = 14f
        val pad = 22f
        val rect = RectF(pad, pad, size - pad, size - pad)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#16223B")
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawArc(rect, 135f, 270f, false, trackPaint)

        val activeColor = when {
            isPaused -> Color.parseColor("#F59E0B")
            isDanger -> Color.parseColor("#EF4444")
            else -> Color.parseColor("#FACC15")
        }
        val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = activeColor
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        val maxScale = (limit + 30).coerceAtLeast(100).toFloat()
        val ratio = (speed.toFloat() / maxScale).coerceIn(0.03f, 1.0f)
        canvas.drawArc(rect, 135f, 270f * ratio, false, progressPaint)

        ivSpeedGaugeRing.setImageBitmap(bmp)
    }

    private fun setupMap() {
        val freeOsmSource = XYTileSource(
            "KAUpilotOSM",
            0,
            19,
            256,
            ".png",
            arrayOf(
                "https://tile.openstreetmap.org/"
            )
        )
        mapView.setTileSource(freeOsmSource)
        mapView.setUseDataConnection(true)
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(16.5)
        mapView.controller.setCenter(GeoPoint(37.962944, 32.514722))
        applyMapThemeFilter()

        mapView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_MOVE) {
                autoFollowCamera = false
            } else if (event.action == MotionEvent.ACTION_UP) {
                refreshCorridorOverlaysIfNeeded()
            }
            false
        }

        val eventsReceiver = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                hideKeyboard()
                clearHistoryOverlayOnly()
                clearFuelWaypointOnly()
                startNavigationToPoint(p, "Seçilen Konum")
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean {
                hideKeyboard()
                clearHistoryOverlayOnly()
                clearFuelWaypointOnly()
                startNavigationToPoint(p, "İşaretlenen Hedef")
                return true
            }
        }
        mapView.overlays.add(MapEventsOverlay(eventsReceiver))
    }

    private fun applyMapThemeFilter() {
        if (isNightMapMode) {
            val nightMatrix = ColorMatrix(
                floatArrayOf(
                    -1.15f, 0f, 0f, 0f, 305f,
                    0f, -1.15f, 0f, 0f, 312f,
                    0f, 0f, -1.15f, 0f, 328f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            mapView.overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(nightMatrix))
        } else {
            mapView.overlayManager.tilesOverlay.setColorFilter(null)
        }
        mapView.invalidate()
    }

    private fun updateThemeUI() {
        if (isNightMapMode) {
            tvThemeIcon.text = "🌙"
            tvThemeLabel.text = "Gece Harita"
            btnMapThemeToggle.text = "☀"
        } else {
            tvThemeIcon.text = "☀"
            tvThemeLabel.text = "Gündüz Harita"
            btnMapThemeToggle.text = "🌙"
        }
        applyMapThemeFilter()
    }

    private fun updateAutoStartUI() {
        if (TrackingService.autoStartEnabled) {
            tvAutoStartLabel.text = "Oto.Açık"
            tvAutoStartLabel.setTextColor(Color.parseColor("#FACC15"))
        } else {
            tvAutoStartLabel.text = "Oto.Kapalı"
            tvAutoStartLabel.setTextColor(Color.parseColor("#94A3B8"))
        }
    }

    private fun updateVehicleLabelUI() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val plate = prefs.getString(KEY_PROFILE_PLATE, "") ?: ""
        val idx = vehicleKeys.indexOf(TrackingService.currentVehicleType).coerceAtLeast(0)
        tvDashVehicleName.text = if (plate.isNotBlank()) "• ${vehicleLabels[idx]} ($plate)" else "• ${vehicleLabels[idx]}"
    }

    private fun updateCorridorMenuSubtitle() {
        val count = getAllCorridorsForMap().size
        val camCount = getSpotCamerasList().size
        tvRoutinesSub.text = "Kayıtlı $count EDS yönü • $camCount sabit kamera • Canlı kayıt"
    }

    private fun updateLpgSubtitleUI() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val remL = prefs.getFloat(TrackingService.KEY_LPG_REMAINING_LITERS, 26.0f).toDouble().coerceAtLeast(0.0)
        val cityKm = (remL * TrackingService.LPG_CITY_KM_PER_LITER).toInt()
        val highKm = (remL * TrackingService.LPG_HIGHWAY_KM_PER_LITER).toInt()
        tvLpgTrackerSub.text = String.format(
            Locale.US,
            "Ş.İçi: ~%d km • Ş.Dışı: ~%d km (%.1f Lt)",
            cityKm,
            highKm,
            remL
        )
    }

    private fun updateTripHistorySubtitleUI() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString(TrackingService.KEY_TRIP_HISTORY, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        tvTripHistorySub.text = if (arr.length() == 0) {
            "Henüz kayıtlı gezi yok • 300 m üstü sürüşler sorulur"
        } else {
            "${arr.length()} kayıtlı sürüş • Süre, hız ve harita izleri"
        }
    }

    private fun updateVoiceIconUI() {
        val enabled = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(TrackingService.KEY_VOICE_ENABLED, true)
        btnMapVoiceToggle.text = if (enabled) "🔊" else "🔇"
        btnMapVoiceToggle.setTextColor(if (enabled) Color.parseColor("#FACC15") else Color.parseColor("#EF4444"))
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun createNavigationArrowDrawable(): BitmapDrawable {
        val size = 128
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = size / 2f
        val cy = size / 2f

        val diskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D4ED8")
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FACC15")
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        canvas.drawCircle(cx, cy, 42f, diskPaint)
        canvas.drawCircle(cx, cy, 42f, borderPaint)

        val arrowPath = Path().apply {
            moveTo(cx, cy - 26f)
            lineTo(cx + 22f, cy + 20f)
            lineTo(cx, cy + 10f)
            lineTo(cx - 22f, cy + 20f)
            close()
        }
        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FACC15")
            style = Paint.Style.FILL
        }
        canvas.drawPath(arrowPath, arrowPaint)
        return BitmapDrawable(resources, bitmap)
    }

    private fun createFuelStationDrawable(): BitmapDrawable {
        val size = 104
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = size / 2f
        val cy = size / 2f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B1221")
            style = Paint.Style.FILL
        }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FACC15")
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        canvas.drawCircle(cx, cy, 38f, bgPaint)
        canvas.drawCircle(cx, cy, 38f, ringPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FACC15")
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("LPG", cx, cy + 9f, textPaint)
        return BitmapDrawable(resources, bitmap)
    }

    private fun createSpotCameraDrawable(isRedLight: Boolean): BitmapDrawable {
        val size = 104
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = size / 2f
        val cy = size / 2f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isRedLight) Color.parseColor("#991B1B") else Color.parseColor("#C2410C")
            style = Paint.Style.FILL
        }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        canvas.drawCircle(cx, cy, 36f, bgPaint)
        canvas.drawCircle(cx, cy, 36f, ringPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(if (isRedLight) "IŞIK" else "RADAR", cx, cy + 8f, textPaint)
        return BitmapDrawable(resources, bitmap)
    }

    private fun createEdsTriangleDrawable(isEntry: Boolean): BitmapDrawable {
        val size = 116
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = size / 2f

        val topY = 14f
        val bottomY = size - 16f
        val leftX = 14f
        val rightX = size - 14f

        val triPath = Path().apply {
            moveTo(cx, topY)
            lineTo(rightX, bottomY)
            lineTo(leftX, bottomY)
            close()
        }

        val outerHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 15f
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(triPath, outerHaloPaint)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawPath(triPath, fillPaint)

        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isEntry) Color.parseColor("#DC2626") else Color.parseColor("#10B981")
            style = Paint.Style.STROKE
            strokeWidth = 10f
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(triPath, framePaint)

        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            style = Paint.Style.FILL
        }

        if (isEntry) {
            canvas.drawRoundRect(RectF(cx - 16f, 58f, cx + 6f, 74f), 3f, 3f, iconPaint)
            canvas.drawCircle(cx + 9f, 66f, 5f, iconPaint)
            canvas.drawRect(cx - 8f, 74f, cx - 3f, 84f, iconPaint)

            val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#DC2626")
                style = Paint.Style.STROKE
                strokeWidth = 3.2f
            }
            canvas.drawArc(RectF(cx + 8f, 56f, cx + 22f, 76f), -50f, 100f, false, wavePaint)
            canvas.drawArc(RectF(cx + 12f, 52f, cx + 28f, 80f), -50f, 100f, false, wavePaint)
        } else {
            val exitArrow = Path().apply {
                moveTo(cx, 50f)
                lineTo(cx + 12f, 64f)
                lineTo(cx + 4f, 64f)
                lineTo(cx + 4f, 82f)
                lineTo(cx - 4f, 82f)
                lineTo(cx - 4f, 64f)
                lineTo(cx - 12f, 64f)
                close()
            }
            iconPaint.color = Color.parseColor("#065F46")
            canvas.drawPath(exitArrow, iconPaint)
        }

        return BitmapDrawable(resources, bitmap)
    }

    private fun smoothBearing(current: Float, target: Float, alpha: Float = 0.35f): Float {
        var diff = (target - current) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return (current + diff * alpha + 360f) % 360f
    }

    private fun angleDifference(a: Float, b: Float): Float {
        var diff = abs((a - b) % 360f)
        if (diff > 180f) diff = 360f - diff
        return diff
    }

    private fun getMapFilterCenter(): GeoPoint {
        if (!autoFollowCamera) {
            val c = mapView.mapCenter
            if (c != null && (c.latitude != 0.0 || c.longitude != 0.0)) {
                return GeoPoint(c.latitude, c.longitude)
            }
        }
        val loc = TrackingService.lastLocation ?: currentVehicleLocation
        if (loc != null) {
            return GeoPoint(loc.latitude, loc.longitude)
        }
        val c = mapView.mapCenter
        return if (c != null && (c.latitude != 0.0 || c.longitude != 0.0)) {
            GeoPoint(c.latitude, c.longitude)
        } else {
            GeoPoint(37.962944, 32.514722)
        }
    }

    private fun isWithinRadiusKm(
        centerLat: Double,
        centerLon: Double,
        targetLat: Double,
        targetLon: Double,
        radiusKm: Double = MAP_DRAW_RADIUS_KM
    ): Boolean {
        val results = FloatArray(1)
        Location.distanceBetween(centerLat, centerLon, targetLat, targetLon, results)
        return results[0] <= (radiusKm * 1000.0).toFloat()
    }

    private fun updateVehicleOnMap(location: Location) {
        if (isFinishing || isDestroyed) return
        currentVehicleLocation = location
        val point = GeoPoint(location.latitude, location.longitude)

        if (vehicleMarker == null) {
            vehicleMarker = Marker(mapView).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                isFlat = false
                icon = createNavigationArrowDrawable()
                title = "Aracım"
            }
            mapView.overlays.add(vehicleMarker)
        }

        vehicleMarker?.position = point

        val speedKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f

        if (location.hasBearing() && speedKmh >= 8.0f) {
            smoothedBearing = if (!hasInitialBearing) {
                location.bearing
            } else {
                smoothBearing(smoothedBearing, location.bearing, 0.35f)
            }
            hasInitialBearing = true
        }

        if (autoFollowCamera) {
            vehicleMarker?.rotation = 0f

            if (hasInitialBearing) {
                val targetOrientation = -smoothedBearing
                if (angleDifference(targetOrientation, lastAppliedMapOrientation) >= 2.0f) {
                    lastAppliedMapOrientation = targetOrientation
                    mapView.mapOrientation = targetOrientation
                }
            }

            val now = System.currentTimeMillis()
            if (now - lastDynamicZoomMillis >= 1500L) {
                val targetZoom = when {
                    speedKmh < 25f -> 18.2
                    speedKmh < 50f -> 17.4
                    speedKmh < 80f -> 16.6
                    speedKmh < 110f -> 15.8
                    else -> 15.0
                }
                val currentZoom = mapView.zoomLevelDouble
                if (abs(targetZoom - currentZoom) >= 0.2) {
                    val stepZoom = currentZoom + (targetZoom - currentZoom) * 0.45
                    mapView.controller.setZoom(stepZoom)
                    lastDynamicZoomMillis = now
                }
            }

            mapView.controller.setCenter(point)
        } else {
            vehicleMarker?.rotation = if (hasInitialBearing) {
                -(smoothedBearing + mapView.mapOrientation)
            } else {
                0f
            }
            mapView.invalidate()
        }
    }

    private fun loadCorridorRoadCache() {
        try {
            val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_CORRIDOR_GEOM_CACHE, "{}") ?: "{}"
            val root = JSONObject(raw)
            root.keys().forEach { id ->
                val arr = root.optJSONArray(id) ?: return@forEach
                val pts = mutableListOf<GeoPoint>()
                for (i in 0 until arr.length()) {
                    val pair = arr.optJSONArray(i) ?: continue
                    if (pair.length() >= 2) {
                        pts.add(GeoPoint(pair.getDouble(0), pair.getDouble(1)))
                    }
                }
                if (pts.size >= 2) {
                    corridorRoadCache[id] = pts
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun saveCorridorRoadCache() {
        try {
            val root = JSONObject()
            for ((id, pts) in corridorRoadCache) {
                val arr = JSONArray()
                for (p in pts) {
                    arr.put(JSONArray().apply {
                        put(p.latitude)
                        put(p.longitude)
                    })
                }
                root.put(id, arr)
            }
            getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CORRIDOR_GEOM_CACHE, root.toString())
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun fetchMissingCorridorRoadGeometries(corridors: List<TrackingService.Corridor>) {
        if (isFetchingCorridorGeoms || !isNetworkAvailable()) return
        val missing = corridors.filter { !it.isManual && !corridorRoadCache.containsKey(it.id) }
        if (missing.isEmpty()) return

        isFetchingCorridorGeoms = true
        Thread {
            var anyFetched = false
            try {
                for (c in missing) {
                    try {
                        val coords = "${c.startLon},${c.startLat};${c.endLon},${c.endLat}"
                        val url = URL("https://router.project-osrm.org/route/v1/driving/$coords?overview=full&geometries=geojson")
                        val conn = (url.openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            setRequestProperty("User-Agent", "KAUpilot-Turkey-Nav/7.0")
                            connectTimeout = 8000
                            readTimeout = 8000
                        }
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        val routes = JSONObject(body).optJSONArray("routes")
                        if (routes != null && routes.length() > 0) {
                            val geom = routes.getJSONObject(0)
                                .getJSONObject("geometry")
                                .getJSONArray("coordinates")
                            val pts = mutableListOf<GeoPoint>()
                            for (i in 0 until geom.length()) {
                                val pair = geom.getJSONArray(i)
                                pts.add(GeoPoint(pair.getDouble(1), pair.getDouble(0)))
                            }
                            if (pts.size >= 2) {
                                corridorRoadCache[c.id] = pts
                                anyFetched = true
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
                if (anyFetched) {
                    saveCorridorRoadCache()
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && viewMapCockpit.visibility == View.VISIBLE) {
                            drawCorridorsOnMap()
                        }
                    }
                }
            } finally {
                isFetchingCorridorGeoms = false
            }
        }.start()
    }

    private fun getAllCorridorsForMap(): List<TrackingService.Corridor> {
        if (TrackingService.loadedCorridors.isNotEmpty()) {
            return TrackingService.loadedCorridors
        }
        val list = mutableListOf<TrackingService.Corridor>()
        val seenIds = mutableSetOf<String>()
        fun addUnique(items: List<TrackingService.Corridor>) {
            for (c in items) {
                if (seenIds.add(c.id)) list.add(c)
            }
        }
        fun parse(jsonStr: String): List<TrackingService.Corridor> {
            val res = mutableListOf<TrackingService.Corridor>()
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val limitsObj = obj.optJSONObject("limits") ?: JSONObject()
                val limitsMap = mutableMapOf<String, Int>()
                limitsObj.keys().forEach { k -> limitsMap[k] = limitsObj.getInt(k) }
                res.add(
                    TrackingService.Corridor(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        startLat = obj.getDouble("startLat"),
                        startLon = obj.getDouble("startLon"),
                        endLat = obj.getDouble("endLat"),
                        endLon = obj.getDouble("endLon"),
                        distanceKm = obj.getDouble("distanceKm"),
                        limits = limitsMap,
                        overpassExitLat = obj.optDouble("overpassExitLat", 0.0),
                        overpassExitLon = obj.optDouble("overpassExitLon", 0.0),
                        overpassExitDistKm = obj.optDouble("overpassExitDistKm", 0.0),
                        isOverpassBranch = obj.optBoolean("isOverpassBranch", false)
                    )
                )
            }
            return res
        }
        try {
            addUnique(parse(assets.open("corridors.json").bufferedReader().use { it.readText() }))
        } catch (_: Exception) {
        }
        addUnique(TrackingService.getBuiltInCorridors())
        try {
            val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
            addUnique(parse(prefs.getString(TrackingService.KEY_CUSTOM_CORRIDORS, "[]") ?: "[]"))
        } catch (_: Exception) {
        }
        return list
    }

    private fun getSpotCamerasList(): List<TrackingService.SpotCamera> {
        if (TrackingService.loadedSpotCameras.isNotEmpty()) {
            return TrackingService.loadedSpotCameras
        }
        val list = mutableListOf<TrackingService.SpotCamera>()
        val seenIds = mutableSetOf<String>()
        fun addUniqueCams(camJsonStr: String) {
            try {
                val arr = JSONArray(camJsonStr)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.getString("id")
                    if (seenIds.add(id)) {
                        list.add(
                            TrackingService.SpotCamera(
                                id = id,
                                name = o.getString("name"),
                                type = o.optString("type", "RADAR"),
                                lat = o.getDouble("lat"),
                                lon = o.getDouble("lon"),
                                speedLimit = o.optInt("speedLimit", 70)
                            )
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }
        try {
            addUniqueCams(assets.open("spot_cameras_tr.json").bufferedReader().use { it.readText() })
        } catch (_: Exception) {
        }
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        addUniqueCams(prefs.getString(TrackingService.KEY_SPOT_CAMERAS, "[]") ?: "[]")
        return list
    }

    private fun offsetLateralFromCorridor(
        base: GeoPoint,
        otherEnd: GeoPoint,
        sideSign: Double
    ): GeoPoint {
        val dLat = otherEnd.latitude - base.latitude
        val dLon = otherEnd.longitude - base.longitude
        val roadAngle = atan2(dLat, dLon)
        val perpAngle = roadAngle + (Math.PI / 2.0) * sideSign
        val offsetDeg = 0.00022
        return GeoPoint(
            base.latitude + sin(perpAngle) * offsetDeg,
            base.longitude + cos(perpAngle) * offsetDeg
        )
    }

    private fun refreshCorridorOverlaysIfNeeded() {
        val center = getMapFilterCenter()
        val prevCenter = lastDrawnFilterCenter
        val movedFar = prevCenter == null || !isWithinRadiusKm(
            prevCenter.latitude,
            prevCenter.longitude,
            center.latitude,
            center.longitude,
            15.0
        )
        val key = "${TrackingService.currentActiveCorridorId}_${TrackingService.isCurrentDanger}_${TrackingService.loadedCorridors.size}_${corridorRoadCache.size}"
        if (key != lastRenderedCorridorStateKey || movedFar) {
            lastRenderedCorridorStateKey = key
            drawCorridorsOnMap()
            drawSpotCamerasOnMap()
        }
    }

    private fun drawSpotCamerasOnMap() {
        if (isFinishing || isDestroyed) return
        spotCameraMarkers.forEach { mapView.overlays.remove(it) }
        spotCameraMarkers.clear()

        val cams = getSpotCamerasList()
        if (cams.isEmpty()) return

        val center = getMapFilterCenter()
        val nearbyCams = cams.filter {
            isWithinRadiusKm(center.latitude, center.longitude, it.lat, it.lon, MAP_DRAW_RADIUS_KM)
        }
        if (nearbyCams.isEmpty()) return

        val radarIcon = createSpotCameraDrawable(isRedLight = false)
        val lightIcon = createSpotCameraDrawable(isRedLight = true)

        for (cam in nearbyCams) {
            val m = Marker(mapView).apply {
                position = GeoPoint(cam.lat, cam.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = if (cam.type == "RED_LIGHT") lightIcon else radarIcon
                title = cam.name
                snippet = if (cam.type == "RED_LIGHT") "Kırmızı Işık Kamerası" else "Sabit Radar • Limit: ${cam.speedLimit} km/s"
            }
            mapView.overlays.add(m)
            spotCameraMarkers.add(m)
        }
    }

    private fun drawCorridorsOnMap() {
        if (isFinishing || isDestroyed) return
        try {
            InfoWindow.closeAllInfoWindowsOn(mapView)
            corridorOverlays.forEach { mapView.overlays.remove(it) }
            corridorOverlays.clear()
            corridorMarkers.forEach { mapView.overlays.remove(it) }
            corridorMarkers.clear()

            val activeId = TrackingService.currentActiveCorridorId
            val isDanger = TrackingService.isCurrentDanger
            val allCorridors = getAllCorridorsForMap()

            updateCorridorMenuSubtitle()

            val center = getMapFilterCenter()
            lastDrawnFilterCenter = center

            val nearbyCorridors = allCorridors.filter {
                !it.isManual && (
                    it.id == activeId ||
                    isWithinRadiusKm(center.latitude, center.longitude, it.startLat, it.startLon, MAP_DRAW_RADIUS_KM) ||
                    isWithinRadiusKm(center.latitude, center.longitude, it.endLat, it.endLon, MAP_DRAW_RADIUS_KM)
                )
            }

            val entryIcon = createEdsTriangleDrawable(isEntry = true)
            val exitIcon = createEdsTriangleDrawable(isEntry = false)

            for (c in nearbyCorridors) {
                val startPt = GeoPoint(c.startLat, c.startLon)
                val endPt = GeoPoint(c.endLat, c.endLon)
                val roadPoints = corridorRoadCache[c.id] ?: listOf(startPt, endPt)

                val isThisActive = (c.id == activeId)
                val lineColor = when {
                    isThisActive && isDanger -> Color.parseColor("#EF4444")
                    isThisActive -> Color.parseColor("#10B981")
                    else -> Color.argb(230, 250, 204, 21)
                }

                val line = Polyline(mapView).apply {
                    setPoints(roadPoints)
                    outlinePaint.color = lineColor
                    outlinePaint.strokeWidth = if (isThisActive) 16f else 11f
                    title = "${c.name} (${c.distanceKm} km)"
                }
                mapView.overlays.add(0, line)
                corridorOverlays.add(line)

                val limitKmh = c.limits[TrackingService.currentVehicleType] ?: 82

                val visualStartPt = offsetLateralFromCorridor(startPt, endPt, 1.0)
                val visualEndPt = offsetLateralFromCorridor(endPt, startPt, -1.0)

                val startMarker = Marker(mapView).apply {
                    position = visualStartPt
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    icon = entryIcon
                    title = "EDS GİRİŞ: ${c.name}"
                    snippet = "Limit: $limitKmh km/s • Mesafe: ${c.distanceKm} km"
                }
                mapView.overlays.add(startMarker)
                corridorMarkers.add(startMarker)

                val endMarker = Marker(mapView).apply {
                    position = visualEndPt
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    icon = exitIcon
                    title = "EDS ÇIKIŞ: ${c.name}"
                    snippet = "Koridor Bitiş Noktası (${c.distanceKm} km)"
                }
                mapView.overlays.add(endMarker)
                corridorMarkers.add(endMarker)
            }
            mapView.invalidate()
            fetchMissingCorridorRoadGeometries(nearbyCorridors)
        } catch (_: Throwable) {
        }
    }

    private fun startPreviewLocationUpdates() {
        if (!hasFineLocation()) return
        stopPreviewLocationUpdates()

        fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null && !isFinishing && !isDestroyed) {
                fetchWeatherIfNeeded(loc.latitude, loc.longitude)
                updateVehicleOnMap(loc)
            }
        }

        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
            .setMinUpdateIntervalMillis(1000L)
            .build()
        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                if (isFinishing || isDestroyed) return
                val loc = result.lastLocation ?: return
                fetchWeatherIfNeeded(loc.latitude, loc.longitude)
                if (!TrackingService.isRunning) {
                    val spd = if (loc.hasSpeed()) (loc.speed * 3.6f).toInt() else 0
                    tvDashCurrentSpeed.text = spd.toString()
                    tvSideCurrentSpeed.text = spd.toString()
                    if (viewMapCockpit.visibility == View.VISIBLE) {
                        updateVehicleOnMap(loc)
                    } else {
                        currentVehicleLocation = loc
                    }
                    updateActiveNavigationProgress(loc)
                }
            }
        }
        previewLocationCallback = cb
        fusedLocationClient.requestLocationUpdates(req, cb, Looper.getMainLooper())
    }

    private fun stopPreviewLocationUpdates() {
        previewLocationCallback?.let { fusedLocationClient.removeLocationUpdates(it) }
        previewLocationCallback = null
    }

    private fun formatTripDurationReadable(ms: Long): String {
        val totalSec = ms / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return when {
            h > 0 -> "${h} sa ${m} dk"
            m > 0 -> "${m} dk ${s} sn"
            else -> "${s} sn"
        }
    }

    private fun showSaveTripPromptDialog(tripJsonStr: String) {
        if (isFinishing || isDestroyed) return
        val obj = try {
            JSONObject(tripJsonStr)
        } catch (_: Exception) {
            return
        }
        val distKm = obj.optDouble("distanceKm", 0.0)
        val durMs = obj.optLong("durationMs", 0L)
        val avgSpd = obj.optInt("avgSpeed", 0)
        val maxSpd = obj.optInt("maxSpeed", 0)
        val ts = obj.optLong("timestamp", System.currentTimeMillis())

        val dateLabel = SimpleDateFormat("dd MMM HH:mm", Locale("tr", "TR")).format(Date(ts))
        val defaultTarget = activeDestinationTitle.ifBlank { "Serbest Sürüş" }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val tvSummary = TextView(this).apply {
            text = String.format(
                Locale.US,
                "Mesafe: %.2f km  •  Süre: %s\nOrt. Hız: %d km/s  •  Max Hız: %d km/s\n\nGezi başlığı:",
                distKm,
                formatTripDurationReadable(durMs),
                avgSpd,
                maxSpd
            )
            setPadding(0, 0, 0, 10)
        }
        val etTitle = EditText(this).apply {
            setText("$dateLabel • $defaultTarget")
            setSelection(text.length)
        }
        container.addView(tvSummary)
        container.addView(etTitle)

        AlertDialog.Builder(this)
            .setTitle("Gezi Kaydedilsin mi?")
            .setView(container)
            .setPositiveButton("KAYDET") { _, _ ->
                val title = etTitle.text.toString().trim().ifEmpty { "$dateLabel • Sürüş" }
                obj.put("title", title)
                saveTripToHistory(obj)
                Toast.makeText(this, "Gezi kaydedildi: $title", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Kaydetme", null)
            .show()
    }

    private fun saveTripToHistory(tripObj: JSONObject) {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val existing = try {
            JSONArray(prefs.getString(TrackingService.KEY_TRIP_HISTORY, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        val updated = JSONArray()
        updated.put(tripObj)
        val maxKeep = 50
        for (i in 0 until minOf(existing.length(), maxKeep - 1)) {
            updated.put(existing.getJSONObject(i))
        }
        prefs.edit().putString(TrackingService.KEY_TRIP_HISTORY, updated.toString()).apply()
        updateTripHistorySubtitleUI()
    }

    private fun showTripHistoryDialog() {
        if (isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString(TrackingService.KEY_TRIP_HISTORY, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }

        if (arr.length() == 0) {
            AlertDialog.Builder(this)
                .setTitle("Sürüş Geçmişim")
                .setMessage("Henüz kayıtlı bir geziniz yok. 300 metreden uzun bir sürüşü bitirdiğinizde 'Gezi kaydedilsin mi?' penceresi otomatik açılır.")
                .setPositiveButton("Tamam", null)
                .show()
            return
        }

        val labels = Array(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val title = o.optString("title", "Sürüş")
            val km = o.optDouble("distanceKm", 0.0)
            val dur = formatTripDurationReadable(o.optLong("durationMs", 0L))
            String.format(Locale.US, "🚗 %s\n     %.1f km  •  %s", title, km, dur)
        }

        AlertDialog.Builder(this)
            .setTitle("Sürüş Geçmişim (${arr.length()})")
            .setItems(labels) { _, which ->
                val selected = arr.getJSONObject(which)
                showTripDetailDialog(selected, which)
            }
            .setNeutralButton("Tümünü Sil") { _, _ ->
                prefs.edit().putString(TrackingService.KEY_TRIP_HISTORY, "[]").apply()
                clearHistoryOverlayOnly()
                updateTripHistorySubtitleUI()
                Toast.makeText(this, "Sürüş geçmişi temizlendi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun showTripDetailDialog(tripObj: JSONObject, index: Int) {
        if (isFinishing || isDestroyed) return
        val title = tripObj.optString("title", "Sürüş")
        val km = tripObj.optDouble("distanceKm", 0.0)
        val dur = formatTripDurationReadable(tripObj.optLong("durationMs", 0L))
        val avgSpd = tripObj.optInt("avgSpeed", 0)
        val maxSpd = tripObj.optInt("maxSpeed", 0)
        val violations = tripObj.optInt("violations", 0)

        val msg = String.format(
            Locale.US,
            "Mesafe: %.2f km\nSüre: %s\nOrtalama Hız: %d km/s\nMaksimum Hız: %d km/s\nEDS İhlal Sayısı: %d",
            km, dur, avgSpd, maxSpd, violations
        )

        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(msg)
            .setPositiveButton("Haritada İzini Göster") { _, _ ->
                drawTripTraceOnMap(tripObj)
            }
            .setNeutralButton("Kaydı Sil") { _, _ ->
                val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                val arr = try {
                    JSONArray(prefs.getString(TrackingService.KEY_TRIP_HISTORY, "[]") ?: "[]")
                } catch (_: Exception) {
                    JSONArray()
                }
                val updated = JSONArray()
                for (i in 0 until arr.length()) {
                    if (i != index) updated.put(arr.getJSONObject(i))
                }
                prefs.edit().putString(TrackingService.KEY_TRIP_HISTORY, updated.toString()).apply()
                updateTripHistorySubtitleUI()
                Toast.makeText(this, "Kayıt silindi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun drawTripTraceOnMap(tripObj: JSONObject) {
        clearHistoryOverlayOnly()
        val ptsArr = tripObj.optJSONArray("points")
        if (ptsArr == null || ptsArr.length() < 2) {
            Toast.makeText(this, "Bu sürüş için kayıtlı GPS izi bulunamadı.", Toast.LENGTH_SHORT).show()
            return
        }
        val geoPoints = mutableListOf<GeoPoint>()
        for (i in 0 until ptsArr.length()) {
            val pt = ptsArr.optJSONArray(i) ?: continue
            if (pt.length() >= 2) {
                geoPoints.add(GeoPoint(pt.getDouble(0), pt.getDouble(1)))
            }
        }
        if (geoPoints.size < 2) return

        switchScreen(viewMapCockpit) {
            autoFollowCamera = false
            historyPolyline = Polyline(mapView).apply {
                setPoints(geoPoints)
                outlinePaint.color = Color.parseColor("#38BDF8")
                outlinePaint.strokeWidth = 12f
                title = tripObj.optString("title", "Geçmiş Sürüş")
            }
            mapView.overlays.add(historyPolyline)

            val startM = Marker(mapView).apply {
                position = geoPoints.first()
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "Başlangıç"
            }
            val endM = Marker(mapView).apply {
                position = geoPoints.last()
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "Bitiş"
            }
            mapView.overlays.add(startM)
            mapView.overlays.add(endM)
            historyMarkers.add(startM)
            historyMarkers.add(endM)

            try {
                mapView.zoomToBoundingBox(BoundingBox.fromGeoPoints(geoPoints), true, 100)
            } catch (_: Exception) {
                mapView.controller.setCenter(geoPoints.first())
            }
            drawCorridorsOnMap()
            drawSpotCamerasOnMap()
            mapView.invalidate()
        }
    }

    private fun clearHistoryOverlayOnly() {
        historyPolyline?.let { mapView.overlays.remove(it) }
        historyPolyline = null
        historyMarkers.forEach { mapView.overlays.remove(it) }
        historyMarkers.clear()
        mapView.invalidate()
    }

    private fun clearFuelWaypointOnly() {
        activeWaypointPoint = null
        activeWaypointTitle = ""
        waypointMarker?.let { mapView.overlays.remove(it) }
        waypointMarker = null
        btnSkipWaypoint.visibility = View.GONE
        mapView.invalidate()
    }

    private fun setupClickListeners() {
        val refreshWeatherClick = View.OnClickListener {
            val loc = TrackingService.lastLocation ?: currentVehicleLocation
            val lat = loc?.latitude ?: 37.962944
            val lon = loc?.longitude ?: 32.514722
            Toast.makeText(this, "Hava durumu güncelleniyor...", Toast.LENGTH_SHORT).show()
            fetchWeatherIfNeeded(lat, lon, force = true)
        }
        tvDashWeather.setOnClickListener(refreshWeatherClick)
        tvMapWeather.setOnClickListener(refreshWeatherClick)

        rowVehicleSelector.setOnClickListener {
            if (isFinishing || isDestroyed) return@setOnClickListener
            val currentIdx = vehicleKeys.indexOf(TrackingService.currentVehicleType).coerceAtLeast(0)
            AlertDialog.Builder(this)
                .setTitle("Araç Sınıfı Seçin")
                .setSingleChoiceItems(vehicleLabels.toTypedArray(), currentIdx) { dialog, which ->
                    val chosenKey = vehicleKeys[which]
                    TrackingService.currentVehicleType = chosenKey
                    getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(TrackingService.KEY_VEHICLE_TYPE, chosenKey)
                        .apply()
                    updateVehicleLabelUI()
                    drawCorridorsOnMap()
                    dialog.dismiss()
                }
                .setNegativeButton("İptal", null)
                .show()
        }

        val toggleThemeAction = View.OnClickListener {
            isNightMapMode = !isNightMapMode
            getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(TrackingService.KEY_NIGHT_MODE, isNightMapMode)
                .apply()
            updateThemeUI()
        }
        btnThemeToggle.setOnClickListener(toggleThemeAction)
        btnMapThemeToggle.setOnClickListener(toggleThemeAction)

        btnAutoStartToggle.setOnClickListener {
            TrackingService.autoStartEnabled = !TrackingService.autoStartEnabled
            getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(TrackingService.KEY_AUTO_START, TrackingService.autoStartEnabled)
                .apply()
            updateAutoStartUI()
            Toast.makeText(
                this,
                if (TrackingService.autoStartEnabled) "Otomatik başlatma açık" else "Otomatik başlatma kapalı",
                Toast.LENGTH_SHORT
            ).show()
        }

        btnOpenExpertHub.setOnClickListener { switchScreen(viewExpertMenu) }
        btnExpertBack.setOnClickListener { switchScreen(viewDashboard) }
        btnMapBack.setOnClickListener { switchScreen(viewExpertMenu) }

        val toggleTrackingAction = View.OnClickListener {
            if (TrackingService.isRunning) {
                stopTrackingService()
            } else {
                ensureLocationAndStartTracking()
            }
        }
        btnDashToggleTracking.setOnClickListener(toggleTrackingAction)
        btnSideStop.setOnClickListener {
            if (TrackingService.isRunning) {
                stopTrackingService()
            } else {
                switchScreen(viewExpertMenu)
            }
        }

        val togglePauseAction = View.OnClickListener {
            if (!TrackingService.isRunning) {
                ensureLocationAndStartTracking()
            } else {
                sendServiceCommand(TrackingService.ACTION_TOGGLE_PAUSE)
            }
        }
        btnDashPause.setOnClickListener(togglePauseAction)
        btnSidePause.setOnClickListener(togglePauseAction)

        cardPlanRoute.setOnClickListener {
            switchScreen(viewMapCockpit) {
                etSearchDestination.requestFocus()
            }
        }

        cardFindStation.setOnClickListener {
            switchScreen(viewMapCockpit) {
                searchNearbyFuelStations()
            }
        }

        btnMapFuelPopup.setOnClickListener {
            searchNearbyFuelStations()
        }

        itemFreeDrive.setOnClickListener {
            switchScreen(viewMapCockpit) {
                autoFollowCamera = true
                (TrackingService.lastLocation ?: currentVehicleLocation)?.let { updateVehicleOnMap(it) }
            }
        }

        itemTripHistory.setOnClickListener { showTripHistoryDialog() }
        itemLpgTracker.setOnClickListener { showLpgTrackerDialog() }
        itemRoutines.setOnClickListener { showCorridorManagerDialog() }
        itemSavedPlans.setOnClickListener { showSavedPlansDialog() }
        itemBackupRestore.setOnClickListener { showBackupRestoreDialog() }
        itemPreferences.setOnClickListener { showPreferencesDialog() }

        btnSearchRoute.setOnClickListener {
            val query = etSearchDestination.text.toString().trim()
            if (query.isEmpty()) {
                Toast.makeText(this, "Lütfen gidilecek adres veya yer adı yazın.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            hideKeyboard()
            saveSearchHistoryQuery(query)
            searchAddressAndRoute(query)
        }

        etSearchDestination.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                btnSearchRoute.performClick()
                true
            } else {
                false
            }
        }

        btnSearchHistory.setOnClickListener { showSearchHistoryDialog() }

        btnClearRoute.setOnClickListener {
            clearNavigationRoute()
            Toast.makeText(this, "Rota temizlendi.", Toast.LENGTH_SHORT).show()
        }

        btnStartNavigation.setOnClickListener {
            if (activeDestinationPoint == null) return@setOnClickListener
            isNavigatingActive = !isNavigatingActive
            if (isNavigatingActive) {
                autoFollowCamera = true
                btnStartNavigation.text = "NAVİGASYONU DURDUR"
                btnStartNavigation.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#DC2626"))
                btnStartNavigation.setTextColor(Color.WHITE)
                val firstSpoken = navSteps.firstOrNull { it.maneuverType != "depart" }?.instructionTr
                if (!firstSpoken.isNullOrBlank()) {
                    speakTurkish("Navigasyon başladı. $firstSpoken")
                } else {
                    speakTurkish("Navigasyon başladı.")
                }
                if (!TrackingService.isRunning) {
                    ensureLocationAndStartTracking()
                }
            } else {
                btnStartNavigation.text = "NAVİGASYONU BAŞLAT"
                btnStartNavigation.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FACC15"))
                btnStartNavigation.setTextColor(Color.parseColor("#080D1A"))
            }
        }

        btnSkipWaypoint.setOnClickListener {
            val dest = activeDestinationPoint ?: return@setOnClickListener
            clearFuelWaypointOnly()
            startNavigationToPoint(dest, activeDestinationTitle.ifBlank { "Hedef" })
            Toast.makeText(this, "Yakıt durağı iptal edildi, doğrudan hedefe gidiliyor.", Toast.LENGTH_SHORT).show()
        }

        btnMapVoiceToggle.setOnClickListener {
            val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
            val current = prefs.getBoolean(TrackingService.KEY_VOICE_ENABLED, true)
            prefs.edit().putBoolean(TrackingService.KEY_VOICE_ENABLED, !current).apply()
            updateVoiceIconUI()
            Toast.makeText(
                this,
                if (!current) "Sesli uyarılar açıldı (Uzun basarak test edebilirsiniz)" else "Sesli uyarılar kapatıldı",
                Toast.LENGTH_SHORT
            ).show()
        }

        btnMapVoiceToggle.setOnLongClickListener {
            runVoiceTest()
            true
        }

        btnMapRecenter.setOnClickListener {
            autoFollowCamera = true
            val loc = TrackingService.lastLocation ?: currentVehicleLocation
            if (loc != null) {
                updateVehicleOnMap(loc)
                refreshCorridorOverlaysIfNeeded()
            } else {
                Toast.makeText(this, "GPS konumu bekleniyor...", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val view = currentFocus ?: etSearchDestination
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun saveSearchHistoryQuery(query: String) {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString(TrackingService.KEY_SEARCH_HISTORY, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        val updated = JSONArray()
        updated.put(query)
        for (i in 0 until arr.length()) {
            val item = arr.optString(i, "")
            if (item.isNotBlank() && !item.equals(query, ignoreCase = true) && updated.length() < 15) {
                updated.put(item)
            }
        }
        prefs.edit().putString(TrackingService.KEY_SEARCH_HISTORY, updated.toString()).apply()
    }

    private fun showSearchHistoryDialog() {
        if (isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString(TrackingService.KEY_SEARCH_HISTORY, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        if (arr.length() == 0) {
            Toast.makeText(this, "Henüz arama geçmişi yok.", Toast.LENGTH_SHORT).show()
            return
        }
        val items = Array(arr.length()) { i -> "🕒 ${arr.getString(i)}" }
        AlertDialog.Builder(this)
            .setTitle("Son Aramalar")
            .setItems(items) { _, which ->
                val q = arr.getString(which)
                etSearchDestination.setText(q)
                hideKeyboard()
                searchAddressAndRoute(q)
            }
            .setNeutralButton("Temizle") { _, _ ->
                prefs.edit().putString(TrackingService.KEY_SEARCH_HISTORY, "[]").apply()
                Toast.makeText(this, "Arama geçmişi temizlendi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun searchAddressAndRoute(query: String) {
        if (!isNetworkAvailable()) {
            Toast.makeText(this, "İnternet bağlantısı yok.", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "Rota aranıyor: $query...", Toast.LENGTH_SHORT).show()
        Thread {
            var foundPoint: GeoPoint? = null
            var foundTitle = query

            try {
                val encoded = URLEncoder.encode("$query, Türkiye", "UTF-8")
                val url = URL("https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=1")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "KAUpilot-Turkey-Nav/7.0 (Android)")
                    setRequestProperty("Accept-Language", "tr-TR,tr;q=0.9")
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(body)
                if (arr.length() > 0) {
                    val item = arr.getJSONObject(0)
                    foundPoint = GeoPoint(item.getDouble("lat"), item.getDouble("lon"))
                    foundTitle = item.optString("display_name", query).substringBefore(",")
                }
            } catch (_: Exception) {
            }

            if (foundPoint == null) {
                try {
                    @Suppress("DEPRECATION")
                    val results = Geocoder(this, Locale("tr", "TR")).getFromLocationName("$query, Türkiye", 1)
                    if (!results.isNullOrEmpty()) {
                        foundPoint = GeoPoint(results[0].latitude, results[0].longitude)
                        foundTitle = results[0].featureName ?: query
                    }
                } catch (_: Exception) {
                }
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val pt = foundPoint
                if (pt == null) {
                    Toast.makeText(this, "Konum bulunamadı: $query", Toast.LENGTH_LONG).show()
                } else {
                    clearHistoryOverlayOnly()
                    clearFuelWaypointOnly()
                    startNavigationToPoint(pt, foundTitle)
                }
            }
        }.start()
    }

    private fun startNavigationToPoint(dest: GeoPoint, title: String) {
        activeDestinationPoint = dest
        activeDestinationTitle = title

        destinationMarker?.let { mapView.overlays.remove(it) }
        destinationMarker = Marker(mapView).apply {
            position = dest
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            this.title = "Hedef: $title"
        }
        mapView.overlays.add(destinationMarker)

        val originLoc = TrackingService.lastLocation ?: currentVehicleLocation
        val origin = if (originLoc != null) {
            GeoPoint(originLoc.latitude, originLoc.longitude)
        } else {
            mapView.mapCenter as GeoPoint
        }

        fetchAndDrawRoute(origin, activeWaypointPoint, dest, title)
    }

    private fun fetchAndDrawRoute(
        origin: GeoPoint,
        waypoint: GeoPoint?,
        dest: GeoPoint,
        destTitle: String
    ) {
        if (!isNetworkAvailable()) {
            drawFallbackStraightLine(origin, dest, destTitle)
            return
        }
        isRecalculatingRoute = true
        Thread {
            try {
                val coords = if (waypoint != null) {
                    "${origin.longitude},${origin.latitude};${waypoint.longitude},${waypoint.latitude};${dest.longitude},${dest.latitude}"
                } else {
                    "${origin.longitude},${origin.latitude};${dest.longitude},${dest.latitude}"
                }
                val url = URL("https://router.project-osrm.org/route/v1/driving/$coords?overview=full&geometries=geojson&steps=true")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "KAUpilot-Turkey-Nav/7.0")
                    connectTimeout = 9000
                    readTimeout = 9000
                }
                val response = conn.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(response)
                val routes = root.optJSONArray("routes")
                if (routes == null || routes.length() == 0) {
                    runOnUiThread {
                        isRecalculatingRoute = false
                        if (!isFinishing && !isDestroyed) drawFallbackStraightLine(origin, dest, destTitle)
                    }
                    return@Thread
                }

                val route0 = routes.getJSONObject(0)
                val distMeters = route0.optDouble("distance", 0.0)
                val durSeconds = route0.optDouble("duration", 0.0)
                val geom = route0.getJSONObject("geometry").getJSONArray("coordinates")

                val points = mutableListOf<GeoPoint>()
                for (i in 0 until geom.length()) {
                    val c = geom.getJSONArray(i)
                    points.add(GeoPoint(c.getDouble(1), c.getDouble(0)))
                }

                val parsedSteps = mutableListOf<NavStep>()
                val legs = route0.optJSONArray("legs")
                if (legs != null) {
                    for (l in 0 until legs.length()) {
                        val steps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                        for (s in 0 until steps.length()) {
                            val stepObj = steps.getJSONObject(s)
                            val maneuver = stepObj.optJSONObject("maneuver") ?: continue
                            val locArr = maneuver.optJSONArray("location") ?: continue
                            val type = maneuver.optString("type", "")
                            val mod = maneuver.optString("modifier", "")
                            val road = stepObj.optString("name", "")
                            parsedSteps.add(
                                NavStep(
                                    lat = locArr.getDouble(1),
                                    lon = locArr.getDouble(0),
                                    instructionTr = translateManeuverToTurkish(type, mod, road),
                                    roadName = road,
                                    maneuverType = type
                                )
                            )
                        }
                    }
                }

                runOnUiThread {
                    isRecalculatingRoute = false
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    activeRoutePoints = points
                    navSteps = parsedSteps
                    currentStepIndex = if (parsedSteps.firstOrNull()?.maneuverType == "depart" && parsedSteps.size > 1) 1 else 0
                    minDistToCurrentStep = Float.MAX_VALUE
                    spokenStep400mIndex = -1
                    spokenStep300mIndex = -1
                    spokenStepNowIndex = -1

                    routePolyline?.let { mapView.overlays.remove(it) }
                    routePolyline = Polyline(mapView).apply {
                        setPoints(points)
                        outlinePaint.color = Color.parseColor("#3B82F6")
                        outlinePaint.strokeWidth = 14f
                        title = destTitle
                    }
                    mapView.overlays.add(0, routePolyline)

                    val km = distMeters / 1000.0
                    val mins = (durSeconds / 60.0).toInt().coerceAtLeast(1)
                    val firstInstruction = parsedSteps.getOrNull(currentStepIndex)?.instructionTr
                        ?: parsedSteps.firstOrNull()?.instructionTr
                        ?: "$destTitle yönüne ilerleyin"

                    layoutNavBanner.visibility = View.VISIBLE
                    btnClearRoute.visibility = View.VISIBLE
                    btnStartNavigation.visibility = View.VISIBLE
                    btnSkipWaypoint.visibility = if (waypoint != null) View.VISIBLE else View.GONE
                    tvNavInstruction.text = firstInstruction
                    tvNavSummary.text = String.format(Locale.US, "%.1f km • ~%d dk • Hedef: %s", km, mins, destTitle)
                    btnStartNavigation.text = if (isNavigatingActive) "NAVİGASYONU DURDUR" else "NAVİGASYONU BAŞLAT"

                    if (!isNavigatingActive && points.size >= 2) {
                        autoFollowCamera = false
                        try {
                            mapView.zoomToBoundingBox(BoundingBox.fromGeoPoints(points), true, 110)
                        } catch (_: Exception) {
                        }
                    }
                    mapView.invalidate()
                }
            } catch (_: Exception) {
                runOnUiThread {
                    isRecalculatingRoute = false
                    if (!isFinishing && !isDestroyed) drawFallbackStraightLine(origin, dest, destTitle)
                }
            }
        }.start()
    }

    private fun drawFallbackStraightLine(origin: GeoPoint, dest: GeoPoint, title: String) {
        val pts = listOf(origin, dest)
        activeRoutePoints = pts
        routePolyline?.let { mapView.overlays.remove(it) }
        routePolyline = Polyline(mapView).apply {
            setPoints(pts)
            outlinePaint.color = Color.parseColor("#3B82F6")
            outlinePaint.strokeWidth = 12f
        }
        mapView.overlays.add(0, routePolyline)
        layoutNavBanner.visibility = View.VISIBLE
        btnClearRoute.visibility = View.VISIBLE
        btnStartNavigation.visibility = View.VISIBLE
        tvNavInstruction.text = "$title yönüne ilerleyin"
        tvNavSummary.text = "Hedef: $title"
        mapView.invalidate()
    }

    private fun translateManeuverToTurkish(type: String, modifier: String, roadName: String): String {
        val roadSuffix = if (roadName.isNotBlank()) " ($roadName)" else ""
        return when (type) {
            "arrive" -> "Hedefe ulaşıldı$roadSuffix"
            "depart" -> "Düz devam edin$roadSuffix"
            "roundabout", "rotary" -> "Kavşaktan uygun çıkışa yönelin$roadSuffix"
            else -> when {
                modifier.contains("left") -> "Sola dönün$roadSuffix"
                modifier.contains("right") -> "Sağa dönün$roadSuffix"
                modifier.contains("uturn") -> "U dönüşü yapın$roadSuffix"
                else -> "Düz devam edin$roadSuffix"
            }
        }
    }

    private fun updateActiveNavigationProgress(loc: Location) {
        if (!isNavigatingActive || activeDestinationPoint == null) return

        val dest = activeDestinationPoint!!
        val distToDest = FloatArray(1)
        Location.distanceBetween(loc.latitude, loc.longitude, dest.latitude, dest.longitude, distToDest)
        if (distToDest[0] <= 35f) {
            speakTurkish("Hedefe ulaşıldı.")
            clearNavigationRoute()
            return
        }

        if (navSteps.isNotEmpty() && currentStepIndex < navSteps.size) {
            val step = navSteps[currentStepIndex]
            if (step.maneuverType == "depart") {
                if (currentStepIndex + 1 < navSteps.size) currentStepIndex++
                return
            }
            val res = FloatArray(1)
            Location.distanceBetween(loc.latitude, loc.longitude, step.lat, step.lon, res)
            val d = res[0]
            tvNavInstruction.text = "${d.toInt()} m sonra: ${step.instructionTr}"

            if (d in 320f..430f && spokenStep400mIndex != currentStepIndex) {
                spokenStep400mIndex = currentStepIndex
                speakTurkish("400 metre sonra ${step.instructionTr}")
            } else if (d in 180f..319f && spokenStep300mIndex != currentStepIndex) {
                spokenStep300mIndex = currentStepIndex
                speakTurkish("250 metre sonra ${step.instructionTr}")
            } else if (d <= 55f && spokenStepNowIndex != currentStepIndex) {
                spokenStepNowIndex = currentStepIndex
                speakTurkish(step.instructionTr)
                if (currentStepIndex + 1 < navSteps.size) {
                    currentStepIndex++
                    minDistToCurrentStep = Float.MAX_VALUE
                }
            }
        }

        if (activeRoutePoints.size >= 2 && !isRecalculatingRoute) {
            var minRouteDist = Float.MAX_VALUE
            val tmp = FloatArray(1)
            for (i in 0 until activeRoutePoints.size step 2) {
                val p = activeRoutePoints[i]
                Location.distanceBetween(loc.latitude, loc.longitude, p.latitude, p.longitude, tmp)
                if (tmp[0] < minRouteDist) minRouteDist = tmp[0]
            }
            if (minRouteDist > 75f) {
                offRouteStrikeCount++
                val now = System.currentTimeMillis()
                if (offRouteStrikeCount >= 3 && now - lastRerouteMillis > 10000L) {
                    offRouteStrikeCount = 0
                    lastRerouteMillis = now
                    speakTurkish("Rota yeniden hesaplanıyor.")
                    fetchAndDrawRoute(
                        GeoPoint(loc.latitude, loc.longitude),
                        activeWaypointPoint,
                        dest,
                        activeDestinationTitle
                    )
                }
            } else {
                offRouteStrikeCount = 0
            }
        }
    }

    private fun clearNavigationRoute() {
        isNavigatingActive = false
        activeDestinationPoint = null
        activeDestinationTitle = ""
        activeRoutePoints = emptyList()
        navSteps = emptyList()
        clearFuelWaypointOnly()
        routePolyline?.let { mapView.overlays.remove(it) }
        routePolyline = null
        destinationMarker?.let { mapView.overlays.remove(it) }
        destinationMarker = null
        layoutNavBanner.visibility = View.GONE
        btnClearRoute.visibility = View.GONE
        btnStartNavigation.visibility = View.GONE
        btnStartNavigation.text = "NAVİGASYONU BAŞLAT"
        btnStartNavigation.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FACC15"))
        btnStartNavigation.setTextColor(Color.parseColor("#080D1A"))
        mapView.invalidate()
    }

    private fun searchNearbyFuelStations() {
        if (!isNetworkAvailable()) {
            Toast.makeText(this, "İstasyon aramak için internet gerekli.", Toast.LENGTH_SHORT).show()
            return
        }
        val loc = TrackingService.lastLocation ?: currentVehicleLocation
        val lat = loc?.latitude ?: 37.962944
        val lon = loc?.longitude ?: 32.514722

        Toast.makeText(this, "Yakındaki LPG / Akaryakıt istasyonları aranıyor...", Toast.LENGTH_SHORT).show()
        Thread {
            val stations = mutableListOf<FuelStation>()
            val distRes = FloatArray(1)

            val overpassServers = listOf(
                "https://overpass-api.de/api/interpreter",
                "https://overpass.kumi.systems/api/interpreter",
                "https://maps.mail.ru/osm/tools/overpass/api/interpreter"
            )
            val q = "[out:json][timeout:12];node[\"amenity\"=\"fuel\"](around:10000,$lat,$lon);out body 15;"
            val encodedQ = URLEncoder.encode(q, "UTF-8")

            for (server in overpassServers) {
                try {
                    val url = URL("$server?data=$encodedQ")
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", "KAUpilot-Turkey-Nav/7.0 (Android)")
                        connectTimeout = 7000
                        readTimeout = 8000
                    }
                    if (conn.responseCode == 200) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        val elements = JSONObject(body).optJSONArray("elements") ?: JSONArray()
                        for (i in 0 until elements.length()) {
                            val el = elements.getJSONObject(i)
                            val sLat = el.getDouble("lat")
                            val sLon = el.getDouble("lon")
                            val tags = el.optJSONObject("tags")
                            val name = tags?.optString("name")?.takeIf { it.isNotBlank() }
                                ?: tags?.optString("brand")?.takeIf { it.isNotBlank() }
                                ?: "Akaryakıt İstasyonu"
                            val hasLpg = tags?.optString("fuel:lpg") == "yes"
                            Location.distanceBetween(lat, lon, sLat, sLon, distRes)
                            stations.add(FuelStation(name, sLat, sLon, distRes[0] / 1000.0, hasLpg))
                        }
                        if (stations.isNotEmpty()) break
                    }
                } catch (_: Exception) {
                }
            }

            if (stations.isEmpty()) {
                try {
                    val dLat = 0.09
                    val dLon = 0.11
                    val viewbox = "${lon - dLon},${lat + dLat},${lon + dLon},${lat - dLat}"
                    val nomUrl = URL("https://nominatim.openstreetmap.org/search?q=akaryakit&format=json&limit=12&bounded=1&viewbox=$viewbox")
                    val conn = (nomUrl.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", "KAUpilot-Turkey-Nav/7.0 (Android)")
                        setRequestProperty("Accept-Language", "tr-TR,tr;q=0.9")
                        connectTimeout = 7000
                        readTimeout = 8000
                    }
                    if (conn.responseCode == 200) {
                        val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val sLat = o.getDouble("lat")
                            val sLon = o.getDouble("lon")
                            val name = o.optString("display_name", "Akaryakıt İstasyonu").substringBefore(",")
                            Location.distanceBetween(lat, lon, sLat, sLon, distRes)
                            if (distRes[0] <= 12000f) {
                                stations.add(FuelStation(name, sLat, sLon, distRes[0] / 1000.0, false))
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }

            stations.sortBy { it.distanceKm }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (stations.isEmpty()) {
                    Toast.makeText(this, "10 km çevrede istasyon bulunamadı veya harita sunucusu meşgul.", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                stationMarkers.forEach { mapView.overlays.remove(it) }
                stationMarkers.clear()
                val fuelIcon = createFuelStationDrawable()

                stations.forEach { st ->
                    val m = Marker(mapView).apply {
                        position = GeoPoint(st.lat, st.lon)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = fuelIcon
                        title = st.name
                        snippet = String.format(Locale.US, "Mesafe: %.1f km", st.distanceKm)
                    }
                    mapView.overlays.add(m)
                    stationMarkers.add(m)
                }
                mapView.invalidate()

                val items = stations.map {
                    String.format(Locale.US, "⛽ %s (%.1f km)", it.name, it.distanceKm)
                }.toTypedArray()

                AlertDialog.Builder(this)
                    .setTitle("Yakındaki İstasyonlar")
                    .setItems(items) { _, which ->
                        val chosen = stations[which]
                        val pt = GeoPoint(chosen.lat, chosen.lon)
                        if (activeDestinationPoint != null) {
                            activeWaypointPoint = pt
                            activeWaypointTitle = chosen.name
                            waypointMarker?.let { mapView.overlays.remove(it) }
                            waypointMarker = Marker(mapView).apply {
                                position = pt
                                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                                title = "Ara Durak: ${chosen.name}"
                            }
                            mapView.overlays.add(waypointMarker)
                            val origin = GeoPoint(lat, lon)
                            fetchAndDrawRoute(origin, pt, activeDestinationPoint!!, activeDestinationTitle)
                            Toast.makeText(this, "${chosen.name} ara durak eklendi.", Toast.LENGTH_SHORT).show()
                        } else {
                            startNavigationToPoint(pt, chosen.name)
                        }
                    }
                    .setNegativeButton("Kapat", null)
                    .show()
            }
        }.start()
    }

    private fun speakTurkish(text: String, forceTest: Boolean = false) {
        val enabled = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(TrackingService.KEY_VOICE_ENABLED, true)
        if (!forceTest && !enabled) return
        if (!localTtsReady) {
            Toast.makeText(this, "Ses motoru hazırlanıyor, birkaç saniye sonra tekrar deneyin.", Toast.LENGTH_SHORT).show()
            return
        }
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        localTts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "kaupilot_nav_${System.currentTimeMillis()}")
    }

    private fun showLpgTrackerDialog() {
        if (isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val currentL = prefs.getFloat(TrackingService.KEY_LPG_REMAINING_LITERS, 26.0f).toDouble()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val tvInfo = TextView(this).apply {
            text = String.format(Locale.US, "Mevcut Kalan Yakıt: %.1f Litre\nYeni Litre Değerini Girin veya Dolum Ekleyin:", currentL)
            setPadding(0, 0, 0, 12)
        }
        val etLiters = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(String.format(Locale.US, "%.1f", currentL))
        }
        container.addView(tvInfo)
        container.addView(etLiters)

        AlertDialog.Builder(this)
            .setTitle("LPG Menzil & Depo Takibi")
            .setView(container)
            .setPositiveButton("Kaydet") { _, _ ->
                val newVal = etLiters.text.toString().replace(",", ".").toFloatOrNull() ?: currentL.toFloat()
                prefs.edit()
                    .putFloat(TrackingService.KEY_LPG_REMAINING_LITERS, newVal.coerceAtLeast(0f))
                    .putBoolean(TrackingService.KEY_LPG_LOW_WARNED, false)
                    .apply()
                sendServiceCommand(TrackingService.ACTION_RELOAD_LPG)
                updateLpgSubtitleUI()
                Toast.makeText(this, "LPG miktarı güncellendi.", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Depoyu Fulledim (26 Lt)") { _, _ ->
                prefs.edit()
                    .putFloat(TrackingService.KEY_LPG_REMAINING_LITERS, 26.0f)
                    .putBoolean(TrackingService.KEY_LPG_LOW_WARNED, false)
                    .apply()
                sendServiceCommand(TrackingService.ACTION_RELOAD_LPG)
                updateLpgSubtitleUI()
                Toast.makeText(this, "Depo 26.0 Lt olarak ayarlandı.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showLowFuelWarningPopup(remL: Double, cityKm: Int, highwayKm: Int) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle("⛽ Düşük LPG Uyarısı")
            .setMessage(
                String.format(
                    Locale.US,
                    "Depoda yaklaşık %.1f Lt LPG kaldı.\nTahmini menzil: Şehir içi ~%d km / Şehir dışı ~%d km.\n\nYakındaki istasyonları haritada görmek ister misiniz?",
                    remL, cityKm, highwayKm
                )
            )
            .setPositiveButton("İstasyon Bul") { _, _ ->
                switchScreen(viewMapCockpit) {
                    searchNearbyFuelStations()
                }
            }
            .setNegativeButton("Tamam", null)
            .show()
    }

    private fun showCorridorManagerDialog() {
        if (isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val hasPendingStart = prefs.getFloat(TrackingService.KEY_LIVE_REC_START_LAT, 0f) != 0f

        val corridors = getAllCorridorsForMap()
        val items = mutableListOf<String>()
        if (hasPendingStart) {
            items.add("🏁 CANLI KAYDI BİTİR (Çıkış Noktasını İşaretle)")
        } else {
            items.add("📍 YOLDA YENİ EDS BAŞLAT (Bulunduğum Yer Giriş)")
        }
        items.add("📸 Sabit Radar / Kırmızı Işık Kamerası Ekle")

        for (c in corridors) {
            items.add("🛣 ${c.name} (${c.distanceKm} km)")
        }

        AlertDialog.Builder(this)
            .setTitle("EDS Koridorları & Canlı Kayıt (${corridors.size})")
            .setItems(items.toTypedArray()) { dialog, which ->
                dialog.dismiss()
                when (which) {
                    0 -> {
                        if (hasPendingStart) {
                            finishLiveCorridorRecording()
                        } else {
                            startLiveCorridorRecording()
                        }
                    }
                    1 -> showAddSpotCameraDialog()
                    else -> {
                        val cIdx = which - 2
                        if (cIdx in corridors.indices) {
                            val c = corridors[cIdx]
                            mainHandler.postDelayed({
                                if (isFinishing || isDestroyed) return@postDelayed
                                switchScreen(viewMapCockpit) {
                                    autoFollowCamera = false
                                    mapView.controller.setZoom(14.5)
                                    mapView.controller.setCenter(GeoPoint(c.startLat, c.startLon))
                                    drawCorridorsOnMap()
                                    drawSpotCamerasOnMap()
                                }
                            }, 150L)
                        }
                    }
                }
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun startLiveCorridorRecording() {
        val loc = TrackingService.lastLocation ?: currentVehicleLocation
        if (loc == null) {
            Toast.makeText(this, "GPS konumu henüz alınmadı, birkaç saniye bekleyin.", Toast.LENGTH_LONG).show()
            return
        }
        getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putFloat(TrackingService.KEY_LIVE_REC_START_LAT, loc.latitude.toFloat())
            .putFloat(TrackingService.KEY_LIVE_REC_START_LON, loc.longitude.toFloat())
            .putLong(TrackingService.KEY_LIVE_REC_START_TIME, System.currentTimeMillis())
            .apply()
        speakTurkish("Yeni EDS giriş noktası kaydedildi.")
        Toast.makeText(this, "Giriş noktası kaydedildi! Çıkış direğinde menüden 'CANLI KAYDI BİTİR' seçin.", Toast.LENGTH_LONG).show()
    }

    private fun finishLiveCorridorRecording() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val startLat = prefs.getFloat(TrackingService.KEY_LIVE_REC_START_LAT, 0f).toDouble()
        val startLon = prefs.getFloat(TrackingService.KEY_LIVE_REC_START_LON, 0f).toDouble()
        val loc = TrackingService.lastLocation ?: currentVehicleLocation
        if (startLat == 0.0 || loc == null) {
            Toast.makeText(this, "Başlangıç veya mevcut GPS konumu eksik.", Toast.LENGTH_SHORT).show()
            return
        }

        val endLat = loc.latitude
        val endLon = loc.longitude
        val res = FloatArray(1)
        Location.distanceBetween(startLat, startLon, endLat, endLon, res)
        val distKm = String.format(Locale.US, "%.2f", (res[0] / 1000.0).coerceAtLeast(0.10)).toDouble()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val tvInfo = TextView(this).apply {
            text = "Ölçülen Mesafe: $distKm km (Çift yönlü kaydedilecek)\nKoridor Adı ve Otomobil Hız Limiti:"
            setPadding(0, 0, 0, 12)
        }
        val etName = EditText(this).apply {
            hint = "Örn: Karaman Yolu EDS"
            setText("Yeni Yol EDS")
        }
        val etLimit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Hız Limiti (km/s)"
            setText("82")
        }
        container.addView(tvInfo)
        container.addView(etName)
        container.addView(etLimit)

        AlertDialog.Builder(this)
            .setTitle("Yeni Çift Yönlü EDS Kaydet")
            .setView(container)
            .setPositiveButton("KAYDET") { _, _ ->
                val baseName = etName.text.toString().trim().ifEmpty { "Yeni Yol EDS" }
                val limit = etLimit.text.toString().toIntOrNull()?.coerceIn(30, 140) ?: 82
                val stamp = System.currentTimeMillis()
                val limitsObj = JSONObject().apply {
                    put("otomobil", limit)
                    put("kamyonet", (limit - 10).coerceAtLeast(40))
                    put("otobus", (limit - 10).coerceAtLeast(40))
                    put("kamyon", (limit - 15).coerceAtLeast(40))
                    put("motosiklet", limit)
                }

                val c1 = JSONObject().apply {
                    put("id", "custom_${stamp}_1")
                    put("name", "$baseName (Gidiş Yönü)")
                    put("startLat", startLat)
                    put("startLon", startLon)
                    put("endLat", endLat)
                    put("endLon", endLon)
                    put("distanceKm", distKm)
                    put("limits", limitsObj)
                }
                val c2 = JSONObject().apply {
                    put("id", "custom_${stamp}_2")
                    put("name", "$baseName (Dönüş Yönü)")
                    put("startLat", endLat)
                    put("startLon", endLon)
                    put("endLat", startLat)
                    put("endLon", startLon)
                    put("distanceKm", distKm)
                    put("limits", limitsObj)
                }

                val arr = try {
                    JSONArray(prefs.getString(TrackingService.KEY_CUSTOM_CORRIDORS, "[]") ?: "[]")
                } catch (_: Exception) {
                    JSONArray()
                }
                arr.put(c1)
                arr.put(c2)

                prefs.edit()
                    .putString(TrackingService.KEY_CUSTOM_CORRIDORS, arr.toString())
                    .remove(TrackingService.KEY_LIVE_REC_START_LAT)
                    .remove(TrackingService.KEY_LIVE_REC_START_LON)
                    .remove(TrackingService.KEY_LIVE_REC_START_TIME)
                    .apply()

                sendServiceCommand(TrackingService.ACTION_RELOAD_CORRIDORS)
                updateCorridorMenuSubtitle()
                if (viewMapCockpit.visibility == View.VISIBLE) {
                    drawCorridorsOnMap()
                }
                Toast.makeText(this, "$baseName çift yönlü olarak kaydedildi!", Toast.LENGTH_LONG).show()
            }
            .setNeutralButton("Kaydı İptal Et") { _, _ ->
                prefs.edit()
                    .remove(TrackingService.KEY_LIVE_REC_START_LAT)
                    .remove(TrackingService.KEY_LIVE_REC_START_LON)
                    .remove(TrackingService.KEY_LIVE_REC_START_TIME)
                    .apply()
            }
            .setNegativeButton("Geri", null)
            .show()
    }

    private fun showAddSpotCameraDialog() {
        val loc = TrackingService.lastLocation ?: currentVehicleLocation
        if (loc == null) {
            Toast.makeText(this, "GPS konumu bekleniyor...", Toast.LENGTH_SHORT).show()
            return
        }
        val types = arrayOf("📸 Sabit Hız Radarı", "🚦 Kırmızı Işık Kamerası")
        var selectedType = "RADAR"

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etName = EditText(this).apply {
            hint = "Konum Adı (Örn: Otogar Kavşağı)"
            setText("Sabit Kamera")
        }
        val etLimit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Hız Limiti (km/s)"
            setText("70")
        }
        container.addView(etName)
        container.addView(etLimit)

        AlertDialog.Builder(this)
            .setTitle("Bulunduğum Yere Kamera Ekle")
            .setSingleChoiceItems(types, 0) { _, which ->
                selectedType = if (which == 1) "RED_LIGHT" else "RADAR"
            }
            .setView(container)
            .setPositiveButton("KAYDET") { _, _ ->
                val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                val arr = try {
                    JSONArray(prefs.getString(TrackingService.KEY_SPOT_CAMERAS, "[]") ?: "[]")
                } catch (_: Exception) {
                    JSONArray()
                }
                val camObj = JSONObject().apply {
                    put("id", "cam_${System.currentTimeMillis()}")
                    put("name", etName.text.toString().trim().ifEmpty { "Sabit Kamera" })
                    put("type", selectedType)
                    put("lat", loc.latitude)
                    put("lon", loc.longitude)
                    put("speedLimit", etLimit.text.toString().toIntOrNull() ?: 70)
                    if (loc.hasBearing()) put("bearing", loc.bearing.toDouble())
                }
                arr.put(camObj)
                prefs.edit().putString(TrackingService.KEY_SPOT_CAMERAS, arr.toString()).apply()
                sendServiceCommand(TrackingService.ACTION_RELOAD_CORRIDORS)
                updateCorridorMenuSubtitle()
                if (viewMapCockpit.visibility == View.VISIBLE) {
                    drawSpotCamerasOnMap()
                    mapView.invalidate()
                }
                Toast.makeText(this, "Kamera noktası haritaya eklendi!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showSavedPlansDialog() {
        if (isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString(KEY_SAVED_PLANS, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }

        val items = mutableListOf<String>()
        if (activeDestinationPoint != null) {
            items.add("➕ Mevcut Hedefi Kaydet: $activeDestinationTitle")
        }
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            items.add("📍 ${o.optString("title", "Kayıtlı Hedef")}")
        }

        if (items.isEmpty()) {
            Toast.makeText(this, "Kayıtlı rota planı yok. Önce haritadan bir hedef seçin.", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Kayıtlı Rotalarım")
            .setItems(items.toTypedArray()) { _, which ->
                if (activeDestinationPoint != null && which == 0) {
                    val dest = activeDestinationPoint!!
                    val obj = JSONObject().apply {
                        put("title", activeDestinationTitle.ifBlank { "Hedef" })
                        put("lat", dest.latitude)
                        put("lon", dest.longitude)
                    }
                    arr.put(obj)
                    prefs.edit().putString(KEY_SAVED_PLANS, arr.toString()).apply()
                    Toast.makeText(this, "Hedef kaydedildi!", Toast.LENGTH_SHORT).show()
                } else {
                    val idx = if (activeDestinationPoint != null) which - 1 else which
                    val o = arr.getJSONObject(idx)
                    switchScreen(viewMapCockpit) {
                        startNavigationToPoint(GeoPoint(o.getDouble("lat"), o.getDouble("lon")), o.optString("title", "Hedef"))
                    }
                }
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun showBackupRestoreDialog() {
        if (isFinishing || isDestroyed) return
        val options = arrayOf(
            "📤 Yedeği Dışa Aktar (JSON Kaydet)",
            "📥 Yedekten Geri Yükle (JSON Seç)"
        )
        AlertDialog.Builder(this)
            .setTitle("Yedekleme ve Geri Yükleme")
            .setItems(options) { _, which ->
                if (which == 0) {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                    exportBackupLauncher.launch("KAUpilot_yedek_$stamp.json")
                } else {
                    importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showLocalProfileDialog() {
        if (isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val curDriver = prefs.getString(KEY_PROFILE_DRIVER, "") ?: ""
        val curPlate = prefs.getString(KEY_PROFILE_PLATE, "") ?: ""
        val curCar = prefs.getString(KEY_PROFILE_CAR, "") ?: ""

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etDriver = EditText(this).apply {
            hint = "Sürücü Adı"
            setText(curDriver)
        }
        val etPlate = EditText(this).apply {
            hint = "Araç Plakası (Örn: 42 ABC 123)"
            setText(curPlate)
        }
        val etCar = EditText(this).apply {
            hint = "Araç Modeli (Örn: 1991 Fiat Tempra 1.6 SX)"
            setText(curCar)
        }
        container.addView(etDriver)
        container.addView(etPlate)
        container.addView(etCar)

        AlertDialog.Builder(this)
            .setTitle("Yerel Sürücü & Araç Profili")
            .setView(container)
            .setPositiveButton("Kaydet") { _, _ ->
                prefs.edit()
                    .putString(KEY_PROFILE_DRIVER, etDriver.text.toString().trim())
                    .putString(KEY_PROFILE_PLATE, etPlate.text.toString().trim().uppercase(Locale("tr", "TR")))
                    .putString(KEY_PROFILE_CAR, etCar.text.toString().trim())
                    .apply()
                updateVehicleLabelUI()
                Toast.makeText(this, "Profil kaydedildi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showPreferencesDialog() {
        if (isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val voiceOn = prefs.getBoolean(TrackingService.KEY_VOICE_ENABLED, true)
        val margin = prefs.getInt(TrackingService.KEY_SAFETY_MARGIN, 4)
        val btEnabled = prefs.getBoolean(TrackingService.KEY_BT_AUTO_ENABLED, false)
        val btName = prefs.getString(TrackingService.KEY_BT_AUTO_DEVICE, "") ?: ""
        val profileDriver = prefs.getString(KEY_PROFILE_DRIVER, "") ?: ""
        val profilePlate = prefs.getString(KEY_PROFILE_PLATE, "") ?: ""

        val btSubtitle = if (btEnabled && btName.isNotBlank()) "AÇIK ($btName)" else "KAPALI"
        val profileSub = when {
            profileDriver.isNotBlank() && profilePlate.isNotBlank() -> "$profileDriver • $profilePlate"
            profileDriver.isNotBlank() -> profileDriver
            profilePlate.isNotBlank() -> profilePlate
            else -> "Ayarla"
        }

        val options = arrayOf(
            "👤 Sürücü & Araç Profili ($profileSub)",
            "🗣️ Sesi Test Et (Türkçe Sesli Uyarı)",
            if (voiceOn) "🔊 Sesli Uyarılar: AÇIK" else "🔇 Sesli Uyarılar: KAPALI",
            "🛡 Emniyet Payı: -$margin km/s (Değiştir)",
            "📻 Oto Teyp Bluetooth Otomatik Takip: $btSubtitle",
            "🗺 Çevrimdışı Harita Önbelleği İndir (Konya Çevresi)",
            if (TrackingService.autoStartEnabled) "🚀 Koridor Oto. Başlatma: AÇIK" else "⏸ Koridor Oto. Başlatma: KAPALI",
            if (isNightMapMode) "🌙 Harita Teması: GECE" else "☀ Harita Teması: GÜNDÜZ",
            "🛠 Son Hata Kaydını Gör (Crash Log)"
        )
        AlertDialog.Builder(this)
            .setTitle("Tercihler & Gelişmiş Özellikler")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showLocalProfileDialog()
                    1 -> runVoiceTest()
                    2 -> btnMapVoiceToggle.performClick()
                    3 -> showSafetyMarginDialog()
                    4 -> showBluetoothAutoDialog()
                    5 -> downloadOfflineMapRegion()
                    6 -> btnAutoStartToggle.performClick()
                    7 -> btnThemeToggle.performClick()
                    8 -> showLastCrashLogDialog()
                }
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun showBluetoothAutoDialog() {
        if (isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter

        if (adapter == null) {
            Toast.makeText(this, "Bu cihazda Bluetooth desteği yok.", Toast.LENGTH_SHORT).show()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1005)
            Toast.makeText(this, "Bluetooth cihazlarını görmek için izin verip tekrar tıklayın.", Toast.LENGTH_LONG).show()
            return
        }

        val pairedNames = try {
            adapter.bondedDevices?.mapNotNull { it.name }?.distinct()?.sorted() ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }

        val items = mutableListOf("❌ Otomatik Bluetooth Takibini Kapat")
        items.addAll(pairedNames.map { "📻 $it" })

        AlertDialog.Builder(this)
            .setTitle("Oto Teyp Bluetooth Seçin")
            .setItems(items.toTypedArray()) { _, which ->
                if (which == 0) {
                    prefs.edit()
                        .putBoolean(TrackingService.KEY_BT_AUTO_ENABLED, false)
                        .apply()
                    Toast.makeText(this, "Bluetooth otomatik başlatma kapatıldı.", Toast.LENGTH_SHORT).show()
                } else {
                    val chosen = pairedNames[which - 1]
                    prefs.edit()
                        .putBoolean(TrackingService.KEY_BT_AUTO_ENABLED, true)
                        .putString(TrackingService.KEY_BT_AUTO_DEVICE, chosen)
                        .apply()
                    Toast.makeText(this, "$chosen bağlanınca sürüş otomatik başlayacak!", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun downloadOfflineMapRegion() {
        if (!isNetworkAvailable()) {
            Toast.makeText(this, "Harita karelerini indirmek için internet bağlantısı gerekli.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            val osmBase = File(cacheDir, "osmdroid")
            if (!osmBase.exists()) osmBase.mkdirs()
            val osmTiles = File(osmBase, "tiles")
            if (!osmTiles.exists()) osmTiles.mkdirs()

            val cacheManager = CacheManager(mapView)
            val bbox = BoundingBox(38.36, 33.98, 37.84, 31.92)
            Toast.makeText(this, "Konya & EDS güzergah haritası önbelleğe indiriliyor...", Toast.LENGTH_LONG).show()
            cacheManager.downloadAreaAsync(this, bbox, 11, 13, object : CacheManager.CacheManagerCallback {
                override fun onTaskComplete() {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            Toast.makeText(this@MainActivity, "Çevrimdışı harita önbelleği tamamlandı!", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                override fun onTaskFailed(errors: Int) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            Toast.makeText(this@MainActivity, "Harita önbelleği tamamlandı ($errors kare atlandı).", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                override fun updateProgress(progress: Int, currentZoomLevel: Int, zoomMin: Int, zoomMax: Int) {}
                override fun downloadStarted() {}
                override fun setPossibleTilesInArea(total: Int) {}
            })
        } catch (t: Throwable) {
            Toast.makeText(this, "Önbellek indirme hatası: ${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showLastCrashLogDialog() {
        if (isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val trace = prefs.getString(KEY_LAST_CRASH, "") ?: ""
        val msg = if (trace.isBlank()) {
            "Kayıtlı herhangi bir beklenmedik çökme yok. Uygulama temiz çalışıyor."
        } else {
            trace
        }
        AlertDialog.Builder(this)
            .setTitle("Son Sistem Hata Kaydı")
            .setMessage(msg)
            .setNeutralButton("Kaydı Temizle") { _, _ ->
                prefs.edit().remove(KEY_LAST_CRASH).apply()
            }
            .setPositiveButton("Tamam", null)
            .show()
    }

    private fun runVoiceTest() {
        val testMsg = "K A U pilot ses testi başarılı. E D S hız koridoru ve navigasyon uyarıları aktif."
        speakTurkish(testMsg, forceTest = true)
        if (TrackingService.isRunning) {
            val intent = Intent(this, TrackingService::class.java).apply {
                action = TrackingService.ACTION_SPEAK
                putExtra("text", testMsg)
            }
            ContextCompat.startForegroundService(this, intent)
        }
        val statusNote = if (localTtsLangMissing) {
            "Ses çalındı (Cihazda Türkçe ses paketi eksikse varsayılan dil okur)."
        } else {
            "Ses testi gönderildi! Telefonun medya sesinin açık olduğundan emin olun."
        }
        Toast.makeText(this, statusNote, Toast.LENGTH_LONG).show()
    }

    private fun showSafetyMarginDialog() {
        if (isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getInt(TrackingService.KEY_SAFETY_MARGIN, 4)
        val choices = arrayOf("0 km/s (Tam limit)", "2 km/s", "4 km/s (Önerilen)", "6 km/s", "8 km/s")
        val values = intArrayOf(0, 2, 4, 6, 8)
        val checked = values.indexOf(current).let { if (it >= 0) it else 2 }

        AlertDialog.Builder(this)
            .setTitle("EDS Emniyet Payı Seçin")
            .setSingleChoiceItems(choices, checked) { dialog, which ->
                prefs.edit().putInt(TrackingService.KEY_SAFETY_MARGIN, values[which]).apply()
                Toast.makeText(this, "Emniyet payı -${values[which]} km/s olarak ayarlandı.", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun buildBackupJsonString(): String {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        return JSONObject().apply {
            put("profileDriver", prefs.getString(KEY_PROFILE_DRIVER, ""))
            put("profilePlate", prefs.getString(KEY_PROFILE_PLATE, ""))
            put("profileCar", prefs.getString(KEY_PROFILE_CAR, ""))
            put("vehicleType", TrackingService.currentVehicleType)
            put("nightMode", isNightMapMode)
            put("autoStart", TrackingService.autoStartEnabled)
            put("voiceEnabled", prefs.getBoolean(TrackingService.KEY_VOICE_ENABLED, true))
            put("safetyMargin", prefs.getInt(TrackingService.KEY_SAFETY_MARGIN, 4))
            put("lpgRemaining", prefs.getFloat(TrackingService.KEY_LPG_REMAINING_LITERS, 26.0f).toDouble())
            put("tripHistory", prefs.getString(TrackingService.KEY_TRIP_HISTORY, "[]"))
            put("customCorridors", prefs.getString(TrackingService.KEY_CUSTOM_CORRIDORS, "[]"))
            put("spotCameras", prefs.getString(TrackingService.KEY_SPOT_CAMERAS, "[]"))
            put("savedPlans", prefs.getString(KEY_SAVED_PLANS, "[]"))
        }.toString(2)
    }

    private fun restoreBackupFromJsonString(jsonStr: String) {
        val obj = JSONObject(jsonStr)
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        if (obj.has("profileDriver")) editor.putString(KEY_PROFILE_DRIVER, obj.getString("profileDriver"))
        if (obj.has("profilePlate")) editor.putString(KEY_PROFILE_PLATE, obj.getString("profilePlate"))
        if (obj.has("profileCar")) editor.putString(KEY_PROFILE_CAR, obj.getString("profileCar"))
        if (obj.has("vehicleType")) {
            TrackingService.currentVehicleType = obj.getString("vehicleType")
            editor.putString(TrackingService.KEY_VEHICLE_TYPE, TrackingService.currentVehicleType)
        }
        if (obj.has("nightMode")) {
            isNightMapMode = obj.getBoolean("nightMode")
            editor.putBoolean(TrackingService.KEY_NIGHT_MODE, isNightMapMode)
        }
        if (obj.has("autoStart")) {
            TrackingService.autoStartEnabled = obj.getBoolean("autoStart")
            editor.putBoolean(TrackingService.KEY_AUTO_START, TrackingService.autoStartEnabled)
        }
        if (obj.has("voiceEnabled")) {
            editor.putBoolean(TrackingService.KEY_VOICE_ENABLED, obj.getBoolean("voiceEnabled"))
        }
        if (obj.has("safetyMargin")) {
            editor.putInt(TrackingService.KEY_SAFETY_MARGIN, obj.getInt("safetyMargin"))
        }
        if (obj.has("lpgRemaining")) {
            editor.putFloat(TrackingService.KEY_LPG_REMAINING_LITERS, obj.getDouble("lpgRemaining").toFloat())
        }
        if (obj.has("tripHistory")) {
            editor.putString(TrackingService.KEY_TRIP_HISTORY, obj.getString("tripHistory"))
        }
        if (obj.has("customCorridors")) {
            editor.putString(TrackingService.KEY_CUSTOM_CORRIDORS, obj.getString("customCorridors"))
        }
        if (obj.has("spotCameras")) {
            editor.putString(TrackingService.KEY_SPOT_CAMERAS, obj.getString("spotCameras"))
        }
        if (obj.has("savedPlans")) {
            editor.putString(KEY_SAVED_PLANS, obj.getString("savedPlans"))
        }
        editor.apply()

        sendServiceCommand(TrackingService.ACTION_RELOAD_CORRIDORS)
        updateThemeUI()
        updateAutoStartUI()
        updateVehicleLabelUI()
        updateVoiceIconUI()
        updateLpgSubtitleUI()
        updateTripHistorySubtitleUI()
        updateCorridorMenuSubtitle()
        if (viewMapCockpit.visibility == View.VISIBLE) {
            drawCorridorsOnMap()
            drawSpotCamerasOnMap()
        }
    }

    private fun hasFineLocation(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestBackgroundLocationIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                    1002
                )
            }
        }
    }

    private fun ensureLocationAndStartTracking() {
        if (hasFineLocation()) {
            requestBackgroundLocationIfNeeded()
            startTrackingService()
        } else {
            val perms = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            startServiceAfterPermission = true
            permissionLauncher.launch(perms.toTypedArray())
        }
    }

    private fun startTrackingService() {
        try {
            val intent = Intent(this, TrackingService::class.java).apply {
                action = TrackingService.ACTION_START
            }
            ContextCompat.startForegroundService(this, intent)
            syncActionButtonsUI()
        } catch (e: Exception) {
            Toast.makeText(this, "Servis başlatma uyarısı: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopTrackingService() {
        try {
            val intent = Intent(this, TrackingService::class.java).apply {
                action = TrackingService.ACTION_STOP
            }
            startService(intent)
        } catch (_: Exception) {
            try {
                stopService(Intent(this, TrackingService::class.java))
            } catch (_: Exception) {
            }
        }
        TrackingService.isRunning = false
        TrackingService.isPaused = false
        btnDashStatusPill.text = "BEKLEMEDE"
        btnDashStatusPill.setTextColor(Color.parseColor("#FACC15"))
        btnDashStatusPill.setBackgroundColor(Color.parseColor("#261E0A"))
        syncActionButtonsUI()
    }

    private fun sendServiceCommand(actionName: String) {
        try {
            val intent = Intent(this, TrackingService::class.java).apply {
                action = actionName
            }
            ContextCompat.startForegroundService(this, intent)
        } catch (_: Exception) {
        }
    }

    private fun syncActionButtonsUI() {
        val running = TrackingService.isRunning
        if (running) {
            btnDashToggleTracking.text = "SÜRÜŞÜ BİTİR"
            btnDashToggleTracking.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#DC2626"))
            btnDashToggleTracking.setTextColor(Color.WHITE)
            btnDashPause.visibility = View.VISIBLE
            btnSideStop.text = "BİTİR"
        } else {
            btnDashToggleTracking.text = "SÜRÜŞÜ BAŞLAT"
            btnDashToggleTracking.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FACC15"))
            btnDashToggleTracking.setTextColor(Color.parseColor("#080D1A"))
            btnDashPause.visibility = View.GONE
            btnSideStop.text = "MENÜ"
        }
        updateVoiceIconUI()
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val filter = IntentFilter().apply {
            addAction(TrackingService.ACTION_UI_UPDATE)
            addAction(TrackingService.ACTION_TRIP_FINISHED)
            addAction(TrackingService.ACTION_LOW_FUEL_ALERT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(uiReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(uiReceiver, filter)
        }
        if (viewMapCockpit.visibility == View.VISIBLE) {
            mapView.onResume()
        }
        syncActionButtonsUI()
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(uiReceiver)
        } catch (_: Exception) {
        }
        try {
            InfoWindow.closeAllInfoWindowsOn(mapView)
            mapView.onPause()
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        stopPreviewLocationUpdates()
        localTts?.stop()
        localTts?.shutdown()
        super.onDestroy()
    }
}
