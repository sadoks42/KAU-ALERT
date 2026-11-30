package com.kau.alert

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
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
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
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
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

class MainActivity : AppCompatActivity() {

    data class NavStep(
        val lat: Double,
        val lon: Double,
        val instructionTr: String,
        val roadName: String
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
    }

    // 3 Ana Ekran Katmanı
    private lateinit var viewDashboard: ScrollView
    private lateinit var viewExpertMenu: ScrollView
    private lateinit var viewMapCockpit: LinearLayout

    // 1. Dashboard Bileşenleri
    private lateinit var ivAppBadge: ImageView
    private lateinit var tvDashTitle: TextView
    private lateinit var tvDashSubtitle: TextView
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

    // 2. Kokpit Menü Bileşenleri
    private lateinit var btnExpertBack: TextView
    private lateinit var cardPlanRoute: LinearLayout
    private lateinit var cardFindStation: LinearLayout
    private lateinit var itemFreeDrive: LinearLayout
    private lateinit var itemRoutines: LinearLayout
    private lateinit var tvRoutinesSub: TextView
    private lateinit var itemSavedPlans: LinearLayout
    private lateinit var itemPreferences: LinearLayout

    // 3. Harita & Sağ Dikey Telemetri Bileşenleri
    private lateinit var mapView: MapView
    private lateinit var etSearchDestination: EditText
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

    // Doğrudan Arayüz Ses Motoru
    private var localTts: TextToSpeech? = null
    private var localTtsReady = false
    private var localTtsLangMissing = false

    private var vehicleMarker: Marker? = null
    private var destinationMarker: Marker? = null
    private var waypointMarker: Marker? = null
    private var routePolyline: Polyline? = null
    private val corridorOverlays = mutableListOf<Polyline>()
    private val corridorMarkers = mutableListOf<Marker>()
    private val stationMarkers = mutableListOf<Marker>()

    private var autoFollowCamera = true
    private var isNightMapMode = true
    private var lastRenderedCorridorStateKey = ""
    private var lastGaugeRenderKey = ""
    private var currentVehicleLocation: Location? = null

    // Akıcı Kamera, Yön ve Dinamik Zoom Durumu
    private var smoothedBearing = 0f
    private var hasInitialBearing = false
    private var lastAppliedMapOrientation = 0f
    private var lastDynamicZoomMillis = 0L
    private var lastMapLocationTime = 0L

    // Aktif Navigasyon, Rota Takibi ve Ara Durak Durumu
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

    // Rotadan Çıkma ve Otomatik Yeniden Hesaplama Koruması
    private var offRouteStrikeCount = 0
    private var lastRerouteMillis = 0L
    @Volatile
    private var isRecalculatingRoute = false

    // Yolda EDS Kayıt Durumu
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
        val fineGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true || hasFineLocation()
        if (fineGranted) {
            startPreviewLocationUpdates()
            requestBackgroundLocationIfNeeded()
            startTrackingService()
        } else {
            Toast.makeText(this, "Harita ve GPS hız ölçümü için konum izni gerekli.", Toast.LENGTH_LONG).show()
        }
    }

    private val uiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != TrackingService.ACTION_UI_UPDATE) return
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

            // 1. Dashboard Güncelleme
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

            // 2. Harita Sağ Dikey Telemetri Sütunu Güncelleme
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

            // Harita ve navigasyonu sadece yeni GPS verisi geldiğinde güncelle (gereksiz kasmayı önler)
            TrackingService.lastLocation?.let { loc ->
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
            refreshCorridorOverlaysIfNeeded()
            syncActionButtonsUI()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
        osmConfig.userAgentValue = "KAUpilot-Turkey-Nav/5.3"

        setContentView(R.layout.activity_main)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        initLocalTts(tryGoogleFirst = true)

        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        isNightMapMode = prefs.getBoolean(TrackingService.KEY_NIGHT_MODE, true)
        TrackingService.autoStartEnabled = prefs.getBoolean(TrackingService.KEY_AUTO_START, true)

        bindViews()
        renderSpeedGauge(0, 82, isDanger = false, isPaused = false)
        setupMap()
        setupClickListeners()
        setupBackNavigation()
        updateThemeUI()
        updateAutoStartUI()
        updateVehicleLabelUI()
        drawCorridorsOnMap()
        syncActionButtonsUI()

        if (hasFineLocation()) {
            startPreviewLocationUpdates()
        }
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

        ivAppBadge = findViewById(R.id.ivAppBadge)
        tvDashTitle = findViewById(R.id.tvDashTitle)
        tvDashSubtitle = findViewById(R.id.tvDashSubtitle)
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
        itemRoutines = findViewById(R.id.itemRoutines)
        tvRoutinesSub = findViewById(R.id.tvRoutinesSub)
        itemSavedPlans = findViewById(R.id.itemSavedPlans)
        itemPreferences = findViewById(R.id.itemPreferences)

        mapView = findViewById(R.id.mapView)
        etSearchDestination = findViewById(R.id.etSearchDestination)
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

    private fun switchScreen(target: View) {
        viewDashboard.visibility = if (target == viewDashboard) View.VISIBLE else View.GONE
        viewExpertMenu.visibility = if (target == viewExpertMenu) View.VISIBLE else View.GONE
        viewMapCockpit.visibility = if (target == viewMapCockpit) View.VISIBLE else View.GONE
        if (target == viewMapCockpit) {
            mapView.onResume()
            (TrackingService.lastLocation ?: currentVehicleLocation)?.let { updateVehicleOnMap(it) }
            mapView.invalidate()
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

        val size = 420
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val stroke = 16f
        val pad = 26f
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
        mapView.setTileSource(TileSourceFactory.MAPNIK)
        mapView.setUseDataConnection(true)
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(16.5)
        mapView.controller.setCenter(GeoPoint(37.962944, 32.514722))
        applyMapThemeFilter()

        mapView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_MOVE) {
                autoFollowCamera = false
            }
            false
        }

        val eventsReceiver = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                hideKeyboard()
                clearFuelWaypointOnly()
                startNavigationToPoint(p, "Seçilen Konum")
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean {
                hideKeyboard()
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
        val idx = vehicleKeys.indexOf(TrackingService.currentVehicleType).coerceAtLeast(0)
        tvDashVehicleName.text = "• ${vehicleLabels[idx]}"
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

    private fun updateVehicleOnMap(location: Location) {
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

        // 8 km/s üzerinde gerçek gidiş açısını yumuşatarak güncelle (dururken titremeyi önler)
        if (location.hasBearing() && speedKmh >= 8.0f) {
            smoothedBearing = if (!hasInitialBearing) {
                location.bearing
            } else {
                smoothBearing(smoothedBearing, location.bearing, 0.35f)
            }
            hasInitialBearing = true
        }

        if (autoFollowCamera) {
            // Google / Yandex tarzı: Harita gidiş yönüne döner, araç oku her zaman tam yukarı (0°) bakar
            vehicleMarker?.rotation = 0f

            if (hasInitialBearing) {
                val targetOrientation = -smoothedBearing
                if (angleDifference(targetOrientation, lastAppliedMapOrientation) >= 2.0f) {
                    lastAppliedMapOrientation = targetOrientation
                    mapView.mapOrientation = targetOrientation
                }
            }

            // Hıza göre kademeli dinamik zoom (yavaşken yaklaş, hızlıyken uzaklaş)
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

            // animateTo yerine setCenter kullanarak her saniye animasyon kasılmasını önle
            mapView.controller.setCenter(point)
        } else {
            // Harita elle kaydırıldığında ok haritanın güncel açısına göre doğru yöne baksın
            vehicleMarker?.rotation = if (hasInitialBearing) {
                -(smoothedBearing + mapView.mapOrientation)
            } else {
                0f
            }
            mapView.invalidate()
        }
    }

    private fun getAllCorridorsForMap(): List<TrackingService.Corridor> {
        if (TrackingService.loadedCorridors.isNotEmpty()) {
            return TrackingService.loadedCorridors
        }
        val list = mutableListOf<TrackingService.Corridor>()
        fun parse(jsonStr: String) {
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val limitsObj = obj.optJSONObject("limits") ?: JSONObject()
                val limitsMap = mutableMapOf<String, Int>()
                limitsObj.keys().forEach { k -> limitsMap[k] = limitsObj.getInt(k) }
                list.add(
                    TrackingService.Corridor(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        startLat = obj.getDouble("startLat"),
                        startLon = obj.getDouble("startLon"),
                        endLat = obj.getDouble("endLat"),
                        endLon = obj.getDouble("endLon"),
                        distanceKm = obj.getDouble("distanceKm"),
                        limits = limitsMap
                    )
                )
            }
        }
        try {
            parse(assets.open("corridors.json").bufferedReader().use { it.readText() })
        } catch (_: Exception) {
        }
        if (list.isEmpty()) {
            list.addAll(TrackingService.getBuiltInCorridors())
        }
        try {
            val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
            parse(prefs.getString(TrackingService.KEY_CUSTOM_CORRIDORS, "[]") ?: "[]")
        } catch (_: Exception) {
        }
        return list
    }

    private fun refreshCorridorOverlaysIfNeeded() {
        val key = "${TrackingService.currentActiveCorridorId}_${TrackingService.isCurrentDanger}_${TrackingService.loadedCorridors.size}"
        if (key != lastRenderedCorridorStateKey) {
            lastRenderedCorridorStateKey = key
            drawCorridorsOnMap()
        }
    }

    private fun drawCorridorsOnMap() {
        corridorOverlays.forEach { mapView.overlays.remove(it) }
        corridorOverlays.clear()
        corridorMarkers.forEach { mapView.overlays.remove(it) }
        corridorMarkers.clear()

        val activeId = TrackingService.currentActiveCorridorId
        val isDanger = TrackingService.isCurrentDanger
        val corridors = getAllCorridorsForMap()

        tvRoutinesSub.text = "Kayıtlı ${corridors.size} yön • Yolda yeni çift yönlü EDS kaydet"

        val entryIcon = createEdsTriangleDrawable(isEntry = true)
        val exitIcon = createEdsTriangleDrawable(isEntry = false)

        for (c in corridors) {
            if (c.isManual) continue
            val startPt = GeoPoint(c.startLat, c.startLon)
            val endPt = GeoPoint(c.endLat, c.endLon)

            val isThisActive = (c.id == activeId)
            val lineColor = when {
                isThisActive && isDanger -> Color.parseColor("#EF4444")
                isThisActive -> Color.parseColor("#10B981")
                else -> Color.argb(230, 250, 204, 21)
            }

            val line = Polyline(mapView).apply {
                setPoints(listOf(startPt, endPt))
                outlinePaint.color = lineColor
                outlinePaint.strokeWidth = if (isThisActive) 16f else 11f
                title = "${c.name} (${c.distanceKm} km)"
            }
            mapView.overlays.add(0, line)
            corridorOverlays.add(line)

            val limitKmh = c.limits[TrackingService.currentVehicleType] ?: 82

            val startMarker = Marker(mapView).apply {
                position = startPt
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = entryIcon
                title = "EDS GİRİŞ: ${c.name}"
                snippet = "Limit: $limitKmh km/s • Mesafe: ${c.distanceKm} km"
            }
            mapView.overlays.add(startMarker)
            corridorMarkers.add(startMarker)

            val endMarker = Marker(mapView).apply {
                position = endPt
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = exitIcon
                title = "EDS ÇIKIŞ: ${c.name}"
                snippet = "Koridor Bitiş Noktası (${c.distanceKm} km)"
            }
            mapView.overlays.add(endMarker)
            corridorMarkers.add(endMarker)
        }
        mapView.invalidate()
    }

    private fun startPreviewLocationUpdates() {
        if (!hasFineLocation()) return
        stopPreviewLocationUpdates()

        fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) updateVehicleOnMap(loc)
        }

        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
            .setMinUpdateIntervalMillis(1000L)
            .build()
        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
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

    // =========================================================================
    // DİYALOGLAR: ARAÇ SEÇİMİ, RUTİNLER/EDS EKLE, KAYITLI PLANLAR, TERCİHLER
    // =========================================================================

    private fun showVehiclePickerDialog() {
        val currentIdx = vehicleKeys.indexOf(TrackingService.currentVehicleType).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Araç Sınıfı Seçin")
            .setSingleChoiceItems(vehicleLabels.toTypedArray(), currentIdx) { dialog, which ->
                val selectedKey = vehicleKeys[which]
                TrackingService.currentVehicleType = selectedKey
                updateVehicleLabelUI()
                val intent = Intent(this, TrackingService::class.java).apply {
                    action = TrackingService.ACTION_SET_VEHICLE
                    putExtra("vehicleType", selectedKey)
                }
                startService(intent)
                drawCorridorsOnMap()
                dialog.dismiss()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showRoutinesAndEdsDialog() {
        val corridors = getAllCorridorsForMap()
        val summary = buildString {
            append("Aktif Koridorlar (${corridors.size} Yön):\n\n")
            for (c in corridors) {
                val lim = c.limits[TrackingService.currentVehicleType] ?: 82
                append("• ${c.name} — ${c.distanceKm} km ($lim km/s)\n")
            }
            if (recordStartLocation != null) {
                append("\n⚠ Şu an açık bir EDS giriş kaydınız devam ediyor!")
            }
        }

        val recordBtnLabel = if (recordStartLocation == null) {
            "1. Yolda Yeni EDS Giriş Noktası Koy"
        } else {
            "2. EDS Çıkış Noktası Koy ve Kaydet"
        }

        AlertDialog.Builder(this)
            .setTitle("Rutinlerim & EDS Yönetimi")
            .setMessage(summary)
            .setPositiveButton(recordBtnLabel) { _, _ ->
                showRoadEdsRecorderDialog()
            }
            .setNeutralButton("Manuel Gişe / Koridor") { _, _ ->
                showManualCorridorDialog()
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun showRoadEdsRecorderDialog() {
        if (!hasFineLocation()) {
            checkPermissionsAndStart()
            return
        }

        if (recordStartLocation == null) {
            AlertDialog.Builder(this)
                .setTitle("Yeni EDS Koridoru (1/2 Giriş)")
                .setMessage("Bulunduğunuz GPS noktası koridor girişi olarak işaretlenecek ve çıkışa kadar mesafe otomatik ölçülecek.")
                .setPositiveButton("GİRİŞ NOKTASINI KAYDET") { _, _ ->
                    captureEdsEntryPoint()
                }
                .setNegativeButton("Vazgeç", null)
                .show()
        } else {
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(48, 24, 48, 12)
            }
            val etName = EditText(this).apply {
                hint = "Koridor Adı (örn: Çevre Yolu)"
            }
            val etLimit = EditText(this).apply {
                hint = "Otomobil Hız Limiti (örn: 82)"
                inputType = InputType.TYPE_CLASS_NUMBER
                setText("82")
            }
            container.addView(etName)
            container.addView(etLimit)

            AlertDialog.Builder(this)
                .setTitle("Yeni EDS Koridoru (2/2 Çıkış)")
                .setMessage("Koridor adını ve hız limitini girerek çift yönlü olarak kaydedin:")
                .setView(container)
                .setPositiveButton("ÇIKIŞI KAYDET") { _, _ ->
                    val name = etName.text.toString().trim().ifEmpty { "Özel EDS Koridoru" }
                    val limit = etLimit.text.toString().toIntOrNull()?.coerceIn(20, 160) ?: 82
                    captureEdsExitAndSave(name, limit)
                }
                .setNeutralButton("Kaydı İptal Et") { _, _ ->
                    stopRecordingDistanceTracker()
                    recordStartLocation = null
                    recordLastLocation = null
                    recordAccumulatedMeters = 0f
                    Toast.makeText(this, "EDS kaydı iptal edildi.", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Geri", null)
                .show()
        }
    }

    private fun captureEdsEntryPoint() {
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { freshLoc ->
                val loc = freshLoc ?: TrackingService.lastLocation ?: currentVehicleLocation
                if (loc == null) {
                    Toast.makeText(this, "GPS konumu alınamadı, açık alanda tekrar deneyin.", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }
                recordStartLocation = loc
                recordLastLocation = loc
                recordAccumulatedMeters = 0f
                startRecordingDistanceTracker()
                Toast.makeText(
                    this,
                    "Giriş noktası alındı! Koridor sonunda 'Rutinlerim' üzerinden çıkışı kaydedin.",
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    private fun captureEdsExitAndSave(baseName: String, autoLimit: Int) {
        val startLoc = recordStartLocation ?: return
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { freshLoc ->
                val loc = freshLoc ?: TrackingService.lastLocation ?: currentVehicleLocation
                if (loc == null) {
                    Toast.makeText(this, "Çıkış GPS konumu alınamadı.", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }
                val straightMeters = startLoc.distanceTo(loc)
                val totalMeters = maxOf(recordAccumulatedMeters, straightMeters)
                if (totalMeters < 100f) {
                    Toast.makeText(this, "Giriş ve çıkış arası en az 100 metre olmalı.", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }
                val distanceKm = String.format(Locale.US, "%.2f", totalMeters / 1000.0).toDouble()
                saveCustomTwoWayCorridor(baseName, startLoc, loc, distanceKm, autoLimit)

                stopRecordingDistanceTracker()
                recordStartLocation = null
                recordLastLocation = null
                recordAccumulatedMeters = 0f
            }
    }

    private fun showManualCorridorDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etDist = EditText(this).apply {
            hint = "Mesafe (km) örn: 12.5"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        val etLimit = EditText(this).apply {
            hint = "Hız Limiti (km/s) örn: 110"
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        container.addView(etDist)
        container.addView(etLimit)

        AlertDialog.Builder(this)
            .setTitle("Manuel Koridor / Gişe Hesabı")
            .setMessage("Otoyol gişeleri veya geçici EDS bölgeleri için mesafe ve limit girin:")
            .setView(container)
            .setPositiveButton("BAŞLAT") { _, _ ->
                val dist = etDist.text.toString().replace(",", ".").toDoubleOrNull()
                val limit = etLimit.text.toString().toIntOrNull()
                if (dist == null || dist <= 0.05 || limit == null || limit < 20) {
                    Toast.makeText(this, "Geçerli mesafe ve limit girin.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (!hasFineLocation()) {
                    checkPermissionsAndStart()
                    return@setPositiveButton
                }
                val intent = Intent(this, TrackingService::class.java).apply {
                    action = TrackingService.ACTION_START_MANUAL
                    putExtra("distanceKm", dist)
                    putExtra("limitKmh", limit)
                }
                ContextCompat.startForegroundService(this, intent)
                switchScreen(viewMapCockpit)
                Toast.makeText(this, "Manuel koridor başlatıldı!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showSavedPlansDialog() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SAVED_PLANS, "[]") ?: "[]"
        val arr = try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }

        val labels = mutableListOf<String>()
        val points = mutableListOf<Pair<String, GeoPoint>>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val title = obj.getString("title")
            val lat = obj.getDouble("lat")
            val lon = obj.getDouble("lon")
            labels.add("📍 $title")
            points.add(title to GeoPoint(lat, lon))
        }

        val builder = AlertDialog.Builder(this).setTitle("Kayıtlı Rotalar / Planlar")
        if (labels.isEmpty()) {
            builder.setMessage("Henüz kayıtlı bir rotanız yok. Haritada bir hedef seçtikten sonra buradan kaydedebilirsiniz.")
        } else {
            builder.setItems(labels.toTypedArray()) { _, which ->
                val (title, pt) = points[which]
                clearFuelWaypointOnly()
                switchScreen(viewMapCockpit)
                startNavigationToPoint(pt, title)
            }
        }

        if (activeDestinationPoint != null && activeDestinationTitle.isNotBlank()) {
            builder.setPositiveButton("Mevcut Rotayı Kaydet") { _, _ ->
                val pt = activeDestinationPoint!!
                val newObj = JSONObject().apply {
                    put("title", activeDestinationTitle)
                    put("lat", pt.latitude)
                    put("lon", pt.longitude)
                }
                arr.put(newObj)
                prefs.edit().putString(KEY_SAVED_PLANS, arr.toString()).apply()
                Toast.makeText(this, "Rota kaydedildi: $activeDestinationTitle", Toast.LENGTH_SHORT).show()
            }
        }

        builder.setNegativeButton("Kapat", null).show()
    }

    private fun showPreferencesDialog() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val currentMargin = prefs.getInt(TrackingService.KEY_SAFETY_MARGIN, 4)
        val currentVoice = prefs.getBoolean(TrackingService.KEY_VOICE_ENABLED, true)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }

        val tvMarginLabel = TextView(this).apply {
            text = "Ceza Emniyet Payı (km/s düşüşü):"
            setPadding(0, 0, 0, 8)
        }
        val etMargin = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(currentMargin.toString())
        }
        val cbVoice = CheckBox(this).apply {
            text = "Türkçe Sesli Uyarılar ve Dönüş Tarifi"
            isChecked = currentVoice
        }
        val cbAuto = CheckBox(this).apply {
            text = "EDS Koridoruna Girince Otomatik Başlat"
            isChecked = TrackingService.autoStartEnabled
        }
        val cbNight = CheckBox(this).apply {
            text = "Koyu Lacivert Gece Harita Modu"
            isChecked = isNightMapMode
        }

        container.addView(tvMarginLabel)
        container.addView(etMargin)
        container.addView(cbVoice)
        container.addView(cbAuto)
        container.addView(cbNight)

        AlertDialog.Builder(this)
            .setTitle("KAUpilot Tercihler")
            .setView(container)
            .setPositiveButton("KAYDET") { _, _ ->
                val newMargin = etMargin.text.toString().toIntOrNull()?.coerceIn(0, 15) ?: 4
                isNightMapMode = cbNight.isChecked
                TrackingService.autoStartEnabled = cbAuto.isChecked

                prefs.edit()
                    .putInt(TrackingService.KEY_SAFETY_MARGIN, newMargin)
                    .putBoolean(TrackingService.KEY_VOICE_ENABLED, cbVoice.isChecked)
                    .putBoolean(TrackingService.KEY_AUTO_START, cbAuto.isChecked)
                    .putBoolean(TrackingService.KEY_NIGHT_MODE, cbNight.isChecked)
                    .apply()

                updateThemeUI()
                updateAutoStartUI()
                updateVoiceIconUI()

                val intent = Intent(this, TrackingService::class.java).apply {
                    action = TrackingService.ACTION_SET_AUTO_START
                    putExtra("autoStart", cbAuto.isChecked)
                }
                startService(intent)
                Toast.makeText(this, "Tercihler kaydedildi (-$newMargin km/s pay)", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("🔊 Sesi Test Et") { _, _ ->
                prefs.edit().putBoolean(TrackingService.KEY_VOICE_ENABLED, true).apply()
                updateVoiceIconUI()
                testVoiceImmediately()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun testVoiceImmediately() {
        val sampleText = "EDS hız koridoruna girdin gardaşım. Sesli uyarı sistemi sorunsuz çalışıyor."
        if (!localTtsReady || localTts == null) {
            Toast.makeText(this, "Ses motoru başlatılıyor, 2 saniye sonra tekrar basın...", Toast.LENGTH_LONG).show()
            initLocalTts(tryGoogleFirst = true)
            return
        }
        if (localTtsLangMissing) {
            Toast.makeText(
                this,
                "Telefonunuzda Türkçe ses paketi eksik. Ayarlar > Metin Okuma bölümünden Türkçe indirin.",
                Toast.LENGTH_LONG
            ).show()
            try {
                startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
            } catch (_: Exception) {
            }
            return
        }
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        localTts?.speak(sampleText, TextToSpeech.QUEUE_FLUSH, params, "kau_local_test")
        Toast.makeText(this, "Ses testi okunuyor (Medya sesini açık tutun)...", Toast.LENGTH_SHORT).show()
    }

    // =========================================================================
    // AKARYAKIT / LPG POP-UP LİSTESİ VE ROTAYA ARA DURAK EKLEME
    // =========================================================================

    private fun openFuelStationsPopup() {
        switchScreen(viewMapCockpit)
        if (!isNetworkAvailable()) {
            Toast.makeText(this, "İstasyon aramak için internet bağlantısı gerekli.", Toast.LENGTH_SHORT).show()
            return
        }

        val originLoc = TrackingService.lastLocation ?: currentVehicleLocation
        val lat = originLoc?.latitude ?: mapView.mapCenter.latitude
        val lon = originLoc?.longitude ?: mapView.mapCenter.longitude

        btnMapFuelPopup.isEnabled = false
        btnMapFuelPopup.text = "⛽ Taranıyor..."

        Thread {
            val rawList = mutableListOf<FuelStation>()

            val overpassUrls = listOf(
                "https://overpass-api.de/api/interpreter",
                "https://overpass.private.coffee/api/interpreter"
            )
            val overpassQuery = String.format(
                Locale.US,
                "[out:json][timeout:15];(node[\"amenity\"=\"fuel\"](around:8000,%.6f,%.6f);way[\"amenity\"=\"fuel\"](around:8000,%.6f,%.6f););out center;",
                lat, lon, lat, lon
            )

            for (serverUrl in overpassUrls) {
                try {
                    val encoded = URLEncoder.encode(overpassQuery, "UTF-8")
                    val conn = (URL("$serverUrl?data=$encoded").openConnection() as HttpURLConnection).apply {
                        setRequestProperty("User-Agent", "KAUpilot-Turkey-Nav/5.3")
                        connectTimeout = 8000
                        readTimeout = 8000
                    }
                    if (conn.responseCode != 200) continue
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val elements = JSONObject(body).optJSONArray("elements") ?: continue

                    for (i in 0 until elements.length()) {
                        val el = elements.getJSONObject(i)
                        val sLat: Double
                        val sLon: Double
                        if (el.has("lat") && el.has("lon")) {
                            sLat = el.getDouble("lat")
                            sLon = el.getDouble("lon")
                        } else if (el.has("center")) {
                            val center = el.getJSONObject("center")
                            sLat = center.getDouble("lat")
                            sLon = center.getDouble("lon")
                        } else {
                            continue
                        }

                        val tags = el.optJSONObject("tags")
                        val brand = tags?.optString("brand", "") ?: ""
                        val rawName = tags?.optString("name", "") ?: ""
                        val displayName = when {
                            rawName.isNotBlank() -> rawName
                            brand.isNotBlank() -> brand
                            else -> "Akaryakıt İstasyonu"
                        }
                        val hasLpg = tags?.optString("fuel:lpg", "") == "yes"

                        val distArr = FloatArray(1)
                        Location.distanceBetween(lat, lon, sLat, sLon, distArr)
                        val distKm = distArr[0] / 1000.0

                        val isDuplicate = rawList.any { existing ->
                            val dupArr = FloatArray(1)
                            Location.distanceBetween(existing.lat, existing.lon, sLat, sLon, dupArr)
                            dupArr[0] < 70f
                        }
                        if (!isDuplicate) {
                            rawList.add(FuelStation(displayName, sLat, sLon, distKm, hasLpg))
                        }
                    }
                    if (rawList.isNotEmpty()) break
                } catch (_: Exception) {
                }
            }

            if (rawList.isEmpty()) {
                try {
                    val delta = 0.08
                    val nomUrl = String.format(
                        Locale.US,
                        "https://nominatim.openstreetmap.org/search?format=jsonv2&amenity=fuel&viewbox=%.6f,%.6f,%.6f,%.6f&bounded=1&limit=25",
                        lon - delta, lat + delta, lon + delta, lat - delta
                    )
                    val conn = (URL(nomUrl).openConnection() as HttpURLConnection).apply {
                        setRequestProperty("User-Agent", "KAUpilot-Turkey-Nav/5.3")
                        connectTimeout = 8000
                        readTimeout = 8000
                    }
                    if (conn.responseCode == 200) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        val arr = JSONArray(body)
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            val sLat = obj.optString("lat", "").toDoubleOrNull() ?: continue
                            val sLon = obj.optString("lon", "").toDoubleOrNull() ?: continue
                            val namePart = obj.optString("name", "").trim()
                            val fullDisplay = obj.optString("display_name", "")
                            val displayName = namePart.ifEmpty {
                                fullDisplay.substringBefore(",").trim().ifEmpty { "Akaryakıt İstasyonu" }
                            }
                            val lowerText = "$displayName $fullDisplay".lowercase(Locale.ROOT)
                            val hasLpg = lowerText.contains("lpg") || lowerText.contains("otogaz")

                            val distArr = FloatArray(1)
                            Location.distanceBetween(lat, lon, sLat, sLon, distArr)
                            val distKm = distArr[0] / 1000.0

                            val isDuplicate = rawList.any { existing ->
                                val dupArr = FloatArray(1)
                                Location.distanceBetween(existing.lat, existing.lon, sLat, sLon, dupArr)
                                dupArr[0] < 70f
                            }
                            if (!isDuplicate) {
                                rawList.add(FuelStation(displayName, sLat, sLon, distKm, hasLpg))
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }

            val foundStations = rawList.sortedBy { it.distanceKm }.take(15)

            runOnUiThread {
                btnMapFuelPopup.isEnabled = true
                btnMapFuelPopup.text = "⛽ Yakıt"

                if (foundStations.isEmpty()) {
                    Toast.makeText(this, "8 km çevrede kayıtlı istasyon bulunamadı.", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }

                stationMarkers.forEach { mapView.overlays.remove(it) }
                stationMarkers.clear()
                val stationIcon = createFuelStationDrawable()

                for (st in foundStations) {
                    val pt = GeoPoint(st.lat, st.lon)
                    val lpgTag = if (st.hasLpg) " • LPG Mevcut" else ""
                    val m = Marker(mapView).apply {
                        position = pt
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = stationIcon
                        title = "⛽ ${st.name}"
                        snippet = String.format(Locale.US, "%.1f km%s", st.distanceKm, lpgTag)
                        setOnMarkerClickListener { marker, _ ->
                            marker.showInfoWindow()
                            if (activeDestinationPoint != null) {
                                addFuelWaypointToRoute(st)
                            } else {
                                clearFuelWaypointOnly()
                                startNavigationToPoint(pt, st.name)
                            }
                            true
                        }
                    }
                    mapView.overlays.add(m)
                    stationMarkers.add(m)
                }
                mapView.invalidate()

                val items = foundStations.map { st ->
                    val lpgText = if (st.hasLpg) " — LPG Mevcut" else ""
                    String.format(Locale.US, "⛽  %.1f km  •  %s%s", st.distanceKm, st.name, lpgText)
                }.toTypedArray()

                val dialogTitle = if (activeDestinationPoint != null) {
                    "Rotaya Yakıt Durağı Ekle (Hedef: $activeDestinationTitle)"
                } else {
                    "En Yakın Akaryakıt / LPG İstasyonları"
                }

                AlertDialog.Builder(this)
                    .setTitle(dialogTitle)
                    .setItems(items) { _, which ->
                        val chosen = foundStations[which]
                        if (activeDestinationPoint != null) {
                            addFuelWaypointToRoute(chosen)
                        } else {
                            clearFuelWaypointOnly()
                            startNavigationToPoint(GeoPoint(chosen.lat, chosen.lon), chosen.name)
                        }
                    }
                    .setNegativeButton("Kapat", null)
                    .show()
            }
        }.start()
    }

    private fun addFuelWaypointToRoute(station: FuelStation) {
        val mainDest = activeDestinationPoint ?: return
        val wpPoint = GeoPoint(station.lat, station.lon)
        activeWaypointPoint = wpPoint
        activeWaypointTitle = station.name

        waypointMarker?.let { mapView.overlays.remove(it) }
        waypointMarker = Marker(mapView).apply {
            position = wpPoint
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = createFuelStationDrawable()
            title = "⛽ Ara Durak: ${station.name}"
            snippet = "Sonraki Hedef: $activeDestinationTitle"
        }
        mapView.overlays.add(waypointMarker)
        btnSkipWaypoint.visibility = View.VISIBLE

        speakBoth("${station.name} istasyonu ara durak olarak rotaya eklendi.")
        recalculateRouteWithOptionalWaypoint(wpPoint, mainDest, isReroute = false)
    }

    private fun clearFuelWaypointOnly() {
        activeWaypointPoint = null
        activeWaypointTitle = ""
        waypointMarker?.let { mapView.overlays.remove(it) }
        waypointMarker = null
        btnSkipWaypoint.visibility = View.GONE
    }

    // =========================================================================
    // ADRES ARAMA, ROTA ÇİZİMİ, SAPMA KONTROLÜ VE ADIM ADIM SESLİ NAVİGASYON
    // =========================================================================

    @Suppress("DEPRECATION")
    private fun searchDestinationAndRoute(query: String) {
        if (query.isBlank()) {
            Toast.makeText(this, "Lütfen bir şehir, ilçe veya yer adı yazın.", Toast.LENGTH_SHORT).show()
            return
        }
        hideKeyboard()
        if (!isNetworkAvailable()) {
            Toast.makeText(this, "Cihazda aktif internet bağlantısı görünmüyor.", Toast.LENGTH_SHORT).show()
            return
        }

        btnSearchRoute.isEnabled = false
        layoutNavBanner.visibility = View.VISIBLE
        btnStartNavigation.visibility = View.GONE
        btnSkipWaypoint.visibility = View.GONE
        tvNavInstruction.text = "Hedef aranıyor: $query..."
        tvNavSummary.text = "Lütfen bekleyin..."

        Thread {
            var foundPoint: GeoPoint? = null
            var foundLabel = query
            var lastErr = ""

            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val url = URL("https://photon.komoot.io/api/?q=$encoded&limit=1")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", "KAUpilot-Turkey-Nav/5.3")
                    connectTimeout = 7000
                    readTimeout = 7000
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val features = JSONObject(body).getJSONArray("features")
                    if (features.length() > 0) {
                        val first = features.getJSONObject(0)
                        val coords = first.getJSONObject("geometry").getJSONArray("coordinates")
                        val props = first.optJSONObject("properties")
                        val name = props?.optString("name", "") ?: ""
                        val city = props?.optString("city", "") ?: props?.optString("state", "") ?: ""
                        foundLabel = listOf(name, city).filter { it.isNotBlank() }.joinToString(", ").ifEmpty { query }
                        foundPoint = GeoPoint(coords.getDouble(1), coords.getDouble(0))
                    }
                } else {
                    lastErr = "HTTP ${conn.responseCode}"
                }
            } catch (e: Exception) {
                lastErr = e.message ?: "Arama sunucusu hatası"
            }

            if (foundPoint == null && Geocoder.isPresent()) {
                try {
                    val geocoder = Geocoder(this, Locale("tr", "TR"))
                    val results = geocoder.getFromLocationName(query, 1)
                    if (!results.isNullOrEmpty()) {
                        val addr = results[0]
                        foundLabel = addr.featureName ?: addr.locality ?: query
                        foundPoint = GeoPoint(addr.latitude, addr.longitude)
                    }
                } catch (e: Exception) {
                    lastErr = e.message ?: lastErr
                }
            }

            runOnUiThread {
                btnSearchRoute.isEnabled = true
                if (foundPoint != null) {
                    clearFuelWaypointOnly()
                    startNavigationToPoint(foundPoint, foundLabel)
                } else {
                    layoutNavBanner.visibility = View.GONE
                    val detail = if (lastErr.isNotBlank()) " ($lastErr)" else ""
                    Toast.makeText(this, "Hedef bulunamadı$detail", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun startNavigationToPoint(destPoint: GeoPoint, destTitle: String) {
        isNavigatingActive = false
        activeDestinationPoint = destPoint
        activeDestinationTitle = destTitle

        destinationMarker?.let { mapView.overlays.remove(it) }
        destinationMarker = Marker(mapView).apply {
            position = destPoint
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = "Hedef: $destTitle"
        }
        mapView.overlays.add(destinationMarker)

        recalculateRouteWithOptionalWaypoint(activeWaypointPoint, destPoint, isReroute = false)
    }

    private fun recalculateRouteWithOptionalWaypoint(
        waypoint: GeoPoint?,
        destPoint: GeoPoint,
        isReroute: Boolean
    ) {
        if (isRecalculatingRoute) return
        isRecalculatingRoute = true

        val originLoc = TrackingService.lastLocation ?: currentVehicleLocation
        val startLat = originLoc?.latitude ?: mapView.mapCenter.latitude
        val startLon = originLoc?.longitude ?: mapView.mapCenter.longitude
        val startPt = GeoPoint(startLat, startLon)

        offRouteStrikeCount = 0

        layoutNavBanner.visibility = View.VISIBLE
        btnClearRoute.visibility = View.VISIBLE
        if (!isNavigatingActive) {
            btnStartNavigation.visibility = View.GONE
        }

        val routeHeaderTitle = if (waypoint != null) {
            "$activeWaypointTitle → $activeDestinationTitle"
        } else {
            activeDestinationTitle
        }
        tvNavInstruction.text = if (isReroute) {
            "Rota yeniden hesaplanıyor..."
        } else {
            "Rota hesaplanıyor: $routeHeaderTitle"
        }
        tvNavSummary.text = "Yol tarifi alınıyor..."

        if (!isReroute) {
            routePolyline?.let { mapView.overlays.remove(it) }
            val previewPts = if (waypoint != null) listOf(startPt, waypoint, destPoint) else listOf(startPt, destPoint)
            routePolyline = Polyline(mapView).apply {
                setPoints(previewPts)
                outlinePaint.color = Color.argb(150, 250, 204, 21)
                outlinePaint.strokeWidth = 10f
            }
            mapView.overlays.add(0, routePolyline)
            mapView.invalidate()
        }

        Thread {
            val baseUrls = listOf(
                "https://router.project-osrm.org/route/v1/driving",
                "https://routing.openstreetmap.de/routed-car/route/v1/driving"
            )
            var lastErrorMsg = "Rota sunucusu yanıt vermedi"
            var success = false

            val coordPath = if (waypoint != null) {
                String.format(
                    Locale.US,
                    "%.6f,%.6f;%.6f,%.6f;%.6f,%.6f",
                    startLon, startLat,
                    waypoint.longitude, waypoint.latitude,
                    destPoint.longitude, destPoint.latitude
                )
            } else {
                String.format(
                    Locale.US,
                    "%.6f,%.6f;%.6f,%.6f",
                    startLon, startLat,
                    destPoint.longitude, destPoint.latitude
                )
            }

            for (baseUrl in baseUrls) {
                try {
                    val urlStr = "$baseUrl/$coordPath?overview=full&geometries=geojson&steps=true"
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        setRequestProperty("User-Agent", "KAUpilot-Turkey-Nav/5.3")
                        connectTimeout = 8000
                        readTimeout = 8000
                    }
                    if (conn.responseCode != 200) {
                        lastErrorMsg = "HTTP ${conn.responseCode}"
                        continue
                    }
                    val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    val routes = json.getJSONArray("routes")
                    if (routes.length() == 0) {
                        lastErrorMsg = "Kara yolu bulunamadı"
                        continue
                    }
                    val route = routes.getJSONObject(0)
                    val distKm = route.getDouble("distance") / 1000.0
                    val durationMin = (route.getDouble("duration") / 60.0).toInt().coerceAtLeast(1)

                    val coords = route.getJSONObject("geometry").getJSONArray("coordinates")
                    val points = ArrayList<GeoPoint>(coords.length())
                    for (i in 0 until coords.length()) {
                        val c = coords.getJSONArray(i)
                        points.add(GeoPoint(c.getDouble(1), c.getDouble(0)))
                    }

                    val parsedSteps = mutableListOf<NavStep>()
                    val legs = route.optJSONArray("legs")
                    if (legs != null) {
                        for (l in 0 until legs.length()) {
                            val steps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                            for (s in 0 until steps.length()) {
                                val stepObj = steps.getJSONObject(s)
                                val maneuver = stepObj.optJSONObject("maneuver") ?: continue
                                val locArr = maneuver.optJSONArray("location") ?: continue
                                val mType = maneuver.optString("type", "")
                                val modifier = maneuver.optString("modifier", "")
                                // İlk "depart" başlangıç noktasını atla, gerçek dönüş adımlarını al
                                if (mType == "depart" && steps.length() > 1) continue

                                val roadName = stepObj.optString("name", "").ifEmpty { routeHeaderTitle }
                                val turnTr = when {
                                    mType == "arrive" && l < legs.length() - 1 -> "Yakıt durağına ulaştınız"
                                    mType == "arrive" -> "Hedefe ulaştınız"
                                    mType == "roundabout" || mType == "rotary" -> "Kavşaktan çıkın"
                                    modifier.contains("sharp left") -> "Keskin sola dönün"
                                    modifier.contains("slight left") -> "Hafif sola yönelin"
                                    modifier.contains("left") -> "Sola dönün"
                                    modifier.contains("sharp right") -> "Keskin sağa dönün"
                                    modifier.contains("slight right") -> "Hafif sağa yönelin"
                                    modifier.contains("right") -> "Sağa dönün"
                                    modifier.contains("uturn") -> "U dönüşü yapın"
                                    else -> "Düz devam edin"
                                }
                                parsedSteps.add(
                                    NavStep(
                                        lat = locArr.getDouble(1),
                                        lon = locArr.getDouble(0),
                                        instructionTr = turnTr,
                                        roadName = roadName
                                    )
                                )
                            }
                        }
                    }

                    runOnUiThread {
                        activeRoutePoints = points
                        navSteps = parsedSteps
                        currentStepIndex = 0
                        minDistToCurrentStep = Float.MAX_VALUE
                        spokenStep400mIndex = -1
                        spokenStep300mIndex = -1
                        spokenStepNowIndex = -1
                        offRouteStrikeCount = 0

                        routePolyline?.let { mapView.overlays.remove(it) }
                        routePolyline = Polyline(mapView).apply {
                            setPoints(points)
                            outlinePaint.color = Color.parseColor("#38BDF8")
                            outlinePaint.strokeWidth = 14f
                        }
                        mapView.overlays.add(0, routePolyline)

                        tvNavInstruction.text = if (isNavigatingActive) {
                            parsedSteps.firstOrNull()?.let { "${it.instructionTr} (${it.roadName})" }
                                ?: "Rota Güncellendi: $routeHeaderTitle"
                        } else {
                            "Rota Hazır: $routeHeaderTitle"
                        }
                        tvNavSummary.text = String.format(
                            Locale.US,
                            "Toplam: %.1f km • Tahmini: %d dk",
                            distKm,
                            durationMin
                        )

                        if (!isNavigatingActive) {
                            btnStartNavigation.visibility = View.VISIBLE
                            autoFollowCamera = false
                            lastAppliedMapOrientation = 0f
                            mapView.mapOrientation = 0f
                            mapView.post {
                                try {
                                    val box = BoundingBox.fromGeoPointsSafe(points)
                                    mapView.zoomToBoundingBox(box, true, 120)
                                } catch (_: Exception) {
                                }
                            }
                        } else {
                            autoFollowCamera = true
                            val latestLoc = TrackingService.lastLocation ?: currentVehicleLocation
                            if (latestLoc != null) {
                                updateActiveNavigationProgress(latestLoc)
                            }
                        }
                        mapView.invalidate()
                        isRecalculatingRoute = false
                    }
                    success = true
                    break
                } catch (e: Exception) {
                    lastErrorMsg = e.message ?: "Bağlantı hatası"
                }
            }

            if (!success) {
                runOnUiThread {
                    isRecalculatingRoute = false
                    if (!isReroute) {
                        tvNavInstruction.text = "Yol tarifi alınamadı ($lastErrorMsg)"
                        tvNavSummary.text = "Kuş uçuşu hedef işaretlendi"
                        if (!isNavigatingActive) {
                            btnStartNavigation.visibility = View.VISIBLE
                        }
                    }
                }
            }
        }.start()
    }

    private fun activateTurnByTurnNavigation() {
        if (activeDestinationPoint == null) return
        isNavigatingActive = true
        autoFollowCamera = true
        btnStartNavigation.visibility = View.GONE
        offRouteStrikeCount = 0
        minDistToCurrentStep = Float.MAX_VALUE
        spokenStep400mIndex = -1
        spokenStep300mIndex = -1
        spokenStepNowIndex = -1

        if (!TrackingService.isRunning) {
            checkPermissionsAndStart()
        }

        val loc = TrackingService.lastLocation ?: currentVehicleLocation
        if (loc != null) {
            mapView.controller.setZoom(17.6)
            updateVehicleOnMap(loc)
            updateActiveNavigationProgress(loc)
        } else {
            mapView.controller.setZoom(17.6)
        }

        val targetName = if (activeWaypointPoint != null) {
            "$activeWaypointTitle üzerinden $activeDestinationTitle"
        } else {
            activeDestinationTitle
        }
        val firstTurn = navSteps.getOrNull(currentStepIndex)
        val speakText = if (firstTurn != null) {
            "$targetName rotası başlatıldı. İlk yönlendirme: ${firstTurn.instructionTr}."
        } else {
            "$targetName için navigasyon başlatıldı."
        }
        speakBoth(speakText)
        Toast.makeText(this, "Navigasyon başlatıldı!", Toast.LENGTH_SHORT).show()
    }

    private fun distanceToSegmentMeters(
        pLat: Double, pLon: Double,
        aLat: Double, aLon: Double,
        bLat: Double, bLon: Double
    ): Float {
        val latRad = Math.toRadians(pLat)
        val mPerDegLat = 111132.92
        val mPerDegLon = 111412.84 * cos(latRad)

        val ax = (aLon - pLon) * mPerDegLon
        val ay = (aLat - pLat) * mPerDegLat
        val bx = (bLon - pLon) * mPerDegLon
        val by = (bLat - pLat) * mPerDegLat

        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        val t = if (lenSq == 0.0) 0.0 else ((-ax * dx - ay * dy) / lenSq).coerceIn(0.0, 1.0)
        val projX = ax + t * dx
        val projY = ay + t * dy
        return sqrt(projX * projX + projY * projY).toFloat()
    }

    private fun distanceToRouteMeters(loc: Location, route: List<GeoPoint>): Float {
        if (route.size < 2) return 0f
        var minDist = Float.MAX_VALUE
        for (i in 0 until route.size - 1) {
            val a = route[i]
            val b = route[i + 1]
            val d = distanceToSegmentMeters(
                loc.latitude, loc.longitude,
                a.latitude, a.longitude,
                b.latitude, b.longitude
            )
            if (d < minDist) {
                minDist = d
                if (minDist < 18f) return minDist
            }
        }
        return minDist
    }

    private fun updateActiveNavigationProgress(loc: Location) {
        if (!isNavigatingActive) return
        val dest = activeDestinationPoint ?: return

        // 1. Aktif yakıt ara durağı kontrolü
        val wp = activeWaypointPoint
        if (wp != null) {
            val wpArr = FloatArray(1)
            Location.distanceBetween(loc.latitude, loc.longitude, wp.latitude, wp.longitude, wpArr)
            if (wpArr[0] <= 55f) {
                val reachedName = activeWaypointTitle
                clearFuelWaypointOnly()
                speakBoth("$reachedName durağına ulaştınız. Ana hedefiniz $activeDestinationTitle rotasına devam ediliyor.")
                recalculateRouteWithOptionalWaypoint(null, dest, isReroute = false)
                return
            }
        }

        // 2. Ana hedefe varış kontrolü
        val results = FloatArray(1)
        Location.distanceBetween(loc.latitude, loc.longitude, dest.latitude, dest.longitude, results)
        val remainingMetersToDest = results[0]

        if (wp == null && remainingMetersToDest <= 50f) {
            tvNavInstruction.text = "Hedefe Ulaştınız: $activeDestinationTitle"
            tvNavSummary.text = "Varış tamamlandı"
            speakBoth("Hedefinize ulaştınız gardaşım. Geçmiş olsun.")
            isNavigatingActive = false
            return
        }

        // 3. Rotadan çıkma (sapma) algılama ve otomatik yeniden hesaplama
        if (activeRoutePoints.size >= 2 && !isRecalculatingRoute) {
            val distFromRoute = distanceToRouteMeters(loc, activeRoutePoints)
            if (distFromRoute > 45f) {
                offRouteStrikeCount++
                val now = System.currentTimeMillis()
                if (offRouteStrikeCount >= 2 && now - lastRerouteMillis >= 10_000L && isNetworkAvailable()) {
                    lastRerouteMillis = now
                    offRouteStrikeCount = 0
                    speakBoth("Rotadan çıkıldı, rota yeniden hesaplanıyor.")
                    recalculateRouteWithOptionalWaypoint(activeWaypointPoint, dest, isReroute = true)
                    return
                }
            } else {
                offRouteStrikeCount = 0
            }
        }

        // 4. Akıllı dönüş adımı ilerletme, canlı kalan metre ve 400m / 300m / dönüş sesli uyarıları
        if (navSteps.isNotEmpty() && currentStepIndex < navSteps.size) {
            val stepDistArr = FloatArray(1)
            var step = navSteps[currentStepIndex]
            Location.distanceBetween(loc.latitude, loc.longitude, step.lat, step.lon, stepDistArr)
            var distToStep = stepDistArr[0]

            if (distToStep < minDistToCurrentStep) {
                minDistToCurrentStep = distToStep
            }

            // Kavşağı geçtiyse veya bir sonraki adım daha yakınsa otomatik sonraki adıma geç
            val passedCurrentStep = distToStep <= 35f ||
                (minDistToCurrentStep < 65f && distToStep > minDistToCurrentStep + 22f)

            var nextIsCloser = false
            if (currentStepIndex + 1 < navSteps.size) {
                val nextStep = navSteps[currentStepIndex + 1]
                val nextArr = FloatArray(1)
                Location.distanceBetween(loc.latitude, loc.longitude, nextStep.lat, nextStep.lon, nextArr)
                if (nextArr[0] < distToStep && distToStep > minDistToCurrentStep + 15f) {
                    nextIsCloser = true
                }
            }

            if ((passedCurrentStep || nextIsCloser) && currentStepIndex < navSteps.size - 1) {
                currentStepIndex++
                minDistToCurrentStep = Float.MAX_VALUE
                step = navSteps[currentStepIndex]
                Location.distanceBetween(loc.latitude, loc.longitude, step.lat, step.lon, stepDistArr)
                distToStep = stepDistArr[0]
                minDistToCurrentStep = distToStep
            }

            val distMetersInt = distToStep.toInt().coerceAtLeast(0)
            val distDisplay = if (distMetersInt >= 1000) {
                String.format(Locale.US, "%.1f km", distMetersInt / 1000.0)
            } else {
                "$distMetersInt m"
            }
            tvNavInstruction.text = "$distDisplay sonra: ${step.instructionTr} (${step.roadName})"

            // 400 metre kala sesli uyarı
            if (distMetersInt in 345..450 && spokenStep400mIndex != currentStepIndex) {
                spokenStep400mIndex = currentStepIndex
                speakBoth("400 metre sonra ${step.instructionTr}.")
            }
            // 300 metre kala sesli uyarı
            else if (distMetersInt in 230..340 && spokenStep300mIndex != currentStepIndex) {
                spokenStep300mIndex = currentStepIndex
                speakBoth("300 metre sonra ${step.instructionTr}.")
            }
            // Dönüş noktasına gelince sesli uyarı
            else if (distMetersInt <= 70 && spokenStepNowIndex != currentStepIndex) {
                spokenStepNowIndex = currentStepIndex
                speakBoth("Şimdi ${step.instructionTr}.")
            }
        }

        val remKm = remainingMetersToDest / 1000.0
        val speedForEta = if (loc.hasSpeed() && loc.speed > 5f) (loc.speed * 3.6) else 75.0
        val estMinutes = ((remKm / speedForEta) * 60.0).toInt().coerceAtLeast(1)
        tvNavSummary.text = if (wp != null) {
            "⛽ Ara Durak: $activeWaypointTitle • Hedef: $activeDestinationTitle"
        } else {
            String.format(Locale.US, "Kalan: %.1f km • Tahmini: %d dk", remKm, estMinutes)
        }
    }

    private fun speakBoth(text: String) {
        val enabled = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(TrackingService.KEY_VOICE_ENABLED, true)
        if (!enabled) return

        if (TrackingService.isRunning) {
            val intent = Intent(this, TrackingService::class.java).apply {
                action = TrackingService.ACTION_SPEAK
                putExtra("text", text)
            }
            startService(intent)
        } else if (localTtsReady && localTts != null) {
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            localTts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "kau_nav_local")
        }
    }

    private fun clearNavigationRoute() {
        isNavigatingActive = false
        isRecalculatingRoute = false
        activeDestinationPoint = null
        activeDestinationTitle = ""
        activeRoutePoints = emptyList()
        clearFuelWaypointOnly()
        navSteps = emptyList()
        currentStepIndex = 0
        minDistToCurrentStep = Float.MAX_VALUE
        offRouteStrikeCount = 0
        routePolyline?.let { mapView.overlays.remove(it) }
        routePolyline = null
        destinationMarker?.let { mapView.overlays.remove(it) }
        destinationMarker = null
        stationMarkers.forEach { mapView.overlays.remove(it) }
        stationMarkers.clear()
        layoutNavBanner.visibility = View.GONE
        btnStartNavigation.visibility = View.GONE
        btnClearRoute.visibility = View.GONE
        etSearchDestination.setText("")
        lastAppliedMapOrientation = 0f
        mapView.mapOrientation = 0f
        mapView.invalidate()
    }

    // =========================================================================
    // TIKLAMA OLAYLARI VE SERVİS YÖNETİMİ
    // =========================================================================

    private fun setupClickListeners() {
        rowVehicleSelector.setOnClickListener { showVehiclePickerDialog() }

        btnThemeToggle.setOnClickListener {
            isNightMapMode = !isNightMapMode
            getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(TrackingService.KEY_NIGHT_MODE, isNightMapMode).apply()
            updateThemeUI()
        }

        btnAutoStartToggle.setOnClickListener {
            val next = !TrackingService.autoStartEnabled
            TrackingService.autoStartEnabled = next
            updateAutoStartUI()
            val intent = Intent(this, TrackingService::class.java).apply {
                action = TrackingService.ACTION_SET_AUTO_START
                putExtra("autoStart", next)
            }
            startService(intent)
        }

        btnOpenExpertHub.setOnClickListener {
            switchScreen(viewExpertMenu)
        }

        btnDashToggleTracking.setOnClickListener {
            toggleTrackingService()
        }

        btnDashPause.setOnClickListener {
            if (!TrackingService.isRunning) {
                Toast.makeText(this, "Önce sürüş takibini başlatın.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(this, TrackingService::class.java).apply {
                action = TrackingService.ACTION_TOGGLE_PAUSE
            }
            startService(intent)
        }

        btnExpertBack.setOnClickListener {
            switchScreen(viewDashboard)
        }

        cardPlanRoute.setOnClickListener {
            switchScreen(viewMapCockpit)
            etSearchDestination.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(etSearchDestination, InputMethodManager.SHOW_IMPLICIT)
        }

        cardFindStation.setOnClickListener {
            openFuelStationsPopup()
        }

        itemFreeDrive.setOnClickListener {
            clearNavigationRoute()
            switchScreen(viewMapCockpit)
            autoFollowCamera = true
            if (!TrackingService.isRunning) {
                checkPermissionsAndStart()
            }
            val loc = TrackingService.lastLocation ?: currentVehicleLocation
            if (loc != null) {
                mapView.controller.setZoom(17.0)
                updateVehicleOnMap(loc)
            }
        }

        itemRoutines.setOnClickListener {
            showRoutinesAndEdsDialog()
        }

        itemSavedPlans.setOnClickListener {
            showSavedPlansDialog()
        }

        itemPreferences.setOnClickListener {
            showPreferencesDialog()
        }

        btnMapBack.setOnClickListener {
            switchScreen(viewExpertMenu)
        }

        btnMapVoiceToggle.setOnClickListener {
            val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
            val next = !prefs.getBoolean(TrackingService.KEY_VOICE_ENABLED, true)
            prefs.edit().putBoolean(TrackingService.KEY_VOICE_ENABLED, next).apply()
            updateVoiceIconUI()
            if (next) {
                speakBoth("Sesli uyarılar açıldı gardaşım.")
            }
            Toast.makeText(this, if (next) "Sesli uyarılar açıldı" else "Sesli uyarılar kapatıldı", Toast.LENGTH_SHORT).show()
        }

        btnMapThemeToggle.setOnClickListener {
            isNightMapMode = !isNightMapMode
            getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(TrackingService.KEY_NIGHT_MODE, isNightMapMode).apply()
            updateThemeUI()
        }

        btnMapRecenter.setOnClickListener {
            autoFollowCamera = true
            val loc = TrackingService.lastLocation ?: currentVehicleLocation
            if (loc != null) {
                mapView.controller.setZoom(if (isNavigatingActive) 17.6 else 16.8)
                updateVehicleOnMap(loc)
            } else {
                Toast.makeText(this, "GPS konumu bekleniyor...", Toast.LENGTH_SHORT).show()
            }
        }

        btnMapFuelPopup.setOnClickListener {
            openFuelStationsPopup()
        }

        btnSkipWaypoint.setOnClickListener {
            val dest = activeDestinationPoint ?: return@setOnClickListener
            clearFuelWaypointOnly()
            speakBoth("Yakıt durağı atlandı, ana hedefiniz $activeDestinationTitle rotasına devam ediliyor.")
            recalculateRouteWithOptionalWaypoint(null, dest, isReroute = false)
        }

        btnSearchRoute.setOnClickListener {
            searchDestinationAndRoute(etSearchDestination.text.toString().trim())
        }

        etSearchDestination.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                searchDestinationAndRoute(etSearchDestination.text.toString().trim())
                true
            } else {
                false
            }
        }

        btnStartNavigation.setOnClickListener {
            activateTurnByTurnNavigation()
        }

        btnClearRoute.setOnClickListener {
            clearNavigationRoute()
        }

        btnSidePause.setOnClickListener {
            if (!TrackingService.isRunning) {
                Toast.makeText(this, "Önce sürüşü başlatın.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(this, TrackingService::class.java).apply {
                action = TrackingService.ACTION_TOGGLE_PAUSE
            }
            startService(intent)
        }

        btnSideStop.setOnClickListener {
            toggleTrackingService()
        }
    }

    private fun toggleTrackingService() {
        if (TrackingService.isRunning) {
            val stopIntent = Intent(this, TrackingService::class.java).apply {
                action = TrackingService.ACTION_STOP
            }
            startService(stopIntent)
            btnDashToggleTracking.postDelayed({ syncActionButtonsUI() }, 300)
        } else {
            checkPermissionsAndStart()
        }
    }

    private fun syncActionButtonsUI() {
        updateVoiceIconUI()
        if (TrackingService.isRunning) {
            btnDashToggleTracking.text = "SÜRÜŞÜ BİTİR"
            btnDashToggleTracking.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#EF4444"))
            btnDashToggleTracking.setTextColor(Color.WHITE)

            btnSideStop.text = "Bitir"
            btnSideStop.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#7F1D1D"))
            btnSideStop.setTextColor(Color.WHITE)

            if (TrackingService.isPaused) {
                btnDashPause.text = "▶  Devam et"
                btnSidePause.text = "Devam"
            } else {
                btnDashPause.text = "⏸  Mola ver"
                btnSidePause.text = "Mola"
            }
        } else {
            btnDashToggleTracking.text = "SÜRÜŞÜ BAŞLAT"
            btnDashToggleTracking.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FACC15"))
            btnDashToggleTracking.setTextColor(Color.parseColor("#080D1A"))

            btnSideStop.text = "Başlat"
            btnSideStop.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FACC15"))
            btnSideStop.setTextColor(Color.parseColor("#080D1A"))

            btnDashPause.text = "⏸  Mola ver"
            btnSidePause.text = "Mola"
        }
    }

    private fun startRecordingDistanceTracker() {
        if (!hasFineLocation()) return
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

        btnDashToggleTracking.postDelayed({ drawCorridorsOnMap() }, 350)

        Toast.makeText(
            this,
            "Kaydedildi ve haritaya eklendi: $baseName ($distanceKm km - Çift Yön)",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        currentFocus?.let { imm?.hideSoftInputFromWindow(it.windowToken, 0) }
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
        btnDashToggleTracking.postDelayed({ syncActionButtonsUI() }, 300)
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
    }

    override fun onPause() {
        mapView.onPause()
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(TrackingService.ACTION_UI_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(uiReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(uiReceiver, filter)
        }
        syncActionButtonsUI()
    }

    override fun onStop() {
        unregisterReceiver(uiReceiver)
        super.onStop()
    }

    override fun onDestroy() {
        stopPreviewLocationUpdates()
        stopRecordingDistanceTracker()
        localTts?.stop()
        localTts?.shutdown()
        super.onDestroy()
    }
}
