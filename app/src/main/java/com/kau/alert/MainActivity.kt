package com.kau.alert

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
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
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MainActivity : AppCompatActivity() {

    enum class ScreenState {
        DASHBOARD,
        EXPERT_MENU,
        HISTORY,
        MAP_COCKPIT
    }

    data class RouteStep(
        val instruction: String,
        val streetName: String,
        val arrowSymbol: String,
        val distanceMeters: Double,
        val maneuverLat: Double,
        val maneuverLon: Double
    )

    private var currentScreen = ScreenState.DASHBOARD
    private var isNightTheme = true
    private var isVoiceMuted = false
    private var isMapFollowingUser = true
    private var lastVoiceHintText = ""
    private var lastAutoZoomUpdateMillis = 0L

    private var historyFilterMode = "ALL"
    private var isHistorySelectMode = false
    private val selectedTripIds = mutableSetOf<String>()

    private lateinit var previewLocationClient: FusedLocationProviderClient
    private var previewLocationCallback: LocationCallback? = null
    private var hasCenteredInitialFix = false

    private lateinit var viewDashboard: ScrollView
    private lateinit var viewExpertMenu: ScrollView
    private lateinit var viewHistoryScreen: LinearLayout
    private lateinit var viewMapCockpit: FrameLayout
    private lateinit var layoutSplashOverlay: LinearLayout
    private lateinit var pbSplashProgress: ProgressBar
    private lateinit var tvSplashPercent: TextView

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
    private lateinit var btnDashOpenHistory: LinearLayout
    private lateinit var tvExpertHubTitle: TextView
    private lateinit var tvDashCurrentSpeed: TextView
    private lateinit var tvDashTotalDist: TextView
    private lateinit var tvDashDuration: TextView
    private lateinit var tvDashMaxSpeed: TextView
    private lateinit var tvDashCityDist: TextView
    private lateinit var tvDashHighwayDist: TextView
    private lateinit var tvDashViolations: TextView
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

    private lateinit var tvHistoryDriverName: TextView
    private lateinit var btnHistorySettings: TextView
    private lateinit var btnHistoryProfile: TextView
    private lateinit var btnHistoryExit: TextView
    private lateinit var btnHistoryFilterDate: LinearLayout
    private lateinit var tvHistoryFilterLabel: TextView
    private lateinit var btnHistorySelectMode: LinearLayout
    private lateinit var tvHistorySelectLabel: TextView
    private lateinit var layoutHistoryBatchBar: LinearLayout
    private lateinit var btnHistoryDeleteSelected: TextView
    private lateinit var btnHistoryCancelSelect: TextView
    private lateinit var tvHistoryEmptyState: TextView
    private lateinit var layoutHistoryCardsContainer: LinearLayout
    private lateinit var navHistDashboard: LinearLayout
    private lateinit var navHistShare: LinearLayout
    private lateinit var navHistGuide: LinearLayout
    private lateinit var navHistDrive: LinearLayout

    private lateinit var mapView: MapView
    private lateinit var layoutSearchHeader: LinearLayout
    private lateinit var etSearchDestination: EditText
    private lateinit var btnSearchHistory: TextView
    private lateinit var btnSearchRoute: Button
    private lateinit var btnClearRoute: Button

    private lateinit var layoutNavBanner: LinearLayout
    private lateinit var cardPrimaryTurnBox: LinearLayout
    private lateinit var tvNavTurnArrow: TextView
    private lateinit var tvNavTurnDistance: TextView
    private lateinit var tvNavInstruction: TextView
    private lateinit var tvNavSummary: TextView
    private lateinit var layoutNextStepPill: LinearLayout
    private lateinit var tvNavNextArrow: TextView
    private lateinit var tvNavNextStreet: TextView

    private lateinit var btnMapBack: TextView
    private lateinit var btnMapVoiceToggle: TextView
    private lateinit var btnMapThemeToggle: TextView
    private lateinit var btnMapRecenter: TextView
    private lateinit var btnMapFuelPopup: TextView
    private lateinit var btnMapQuickReport: TextView

    private lateinit var layoutFloatingBottomBar: LinearLayout
    private lateinit var badgeCircularSpeed: LinearLayout
    private lateinit var badgeEdsCapsule: LinearLayout
    private lateinit var tvMapWeather: TextView
    private lateinit var tvRoadLimitBadge: TextView

    private lateinit var layoutRoutePreviewSheet: LinearLayout
    private lateinit var tvPreviewTitle: TextView
    private lateinit var tvPreviewDurationDist: TextView
    private lateinit var tvPreviewEtaAndFuel: TextView
    private lateinit var btnPreviewClose: TextView
    private lateinit var btnStartNavigation: Button
    private lateinit var btnAddWaypoint: Button
    private lateinit var btnSavePreviewRoute: Button

    private lateinit var layoutActiveNavBottomBar: LinearLayout
    private lateinit var btnCancelActiveNav: TextView
    private lateinit var tvNavRemainingMin: TextView
    private lateinit var tvNavRemainingKmEta: TextView
    private lateinit var btnSkipWaypoint: Button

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

    private var userMarker: Marker? = null
    private var destinationMarker: Marker? = null
    private var routeLine: Polyline? = null
    private val corridorOverlays = mutableListOf<Polyline>()
    private val corridorMarkers = mutableListOf<Marker>()
    private val spotCameraMarkers = mutableListOf<Marker>()
    private val poiMarkers = mutableListOf<Marker>()
    private val waypointMarkers = mutableListOf<Marker>()
    private val waypointPoints = mutableListOf<Pair<String, GeoPoint>>()

    private val corridorSnapInFlight = mutableSetOf<String>()
    private val corridorSnapExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var isUserRoutePriorityActive = false

    private var currentDestination: GeoPoint? = null
    private var currentDestinationName: String = ""
    private var activeRoutePoints: List<GeoPoint> = emptyList()
    private val routeSteps = mutableListOf<RouteStep>()
    private var currentStepIndex = 0
    private var isNavigating = false
    private var lastRerouteMillis = 0L
    private var totalPlannedDistanceKm = 0.0
    private var totalPlannedDurationMin = 0

    private var isLiveRecordingCorridor = false
    private var liveRecordStartLat = 0.0
    private var liveRecordStartLon = 0.0
    private var liveRecordStartTime = 0L

    private var lastWeatherFetchMillis = 0L
    private var lastWeatherText = "🌡️ --°C"
    private var currentTemperatureCelsius: Double? = null

    private val exportBackupFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(buildBackupJsonString().toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(this, "Yedek dosyası başarıyla kaydedildi!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Dosya yazma hatası: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val importBackupFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        try {
            val content = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            restoreFromRawJsonText(content)
        } catch (e: Exception) {
            Toast.makeText(this, "Dosya okuma hatası: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (fineGranted) {
            startScreenLocationUpdates()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestBackgroundLocationDialog()
            } else {
                startTrackingService()
            }
        } else {
            Toast.makeText(this, "Konum izni olmadan EDS takibi çalışamaz.", Toast.LENGTH_LONG).show()
        }
    }

    private val uiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == TrackingService.ACTION_UI_UPDATE) {
                updateFromBroadcast(intent)
            } else if (intent?.action == TrackingService.ACTION_TRIP_FINISHED) {
                savePendingTripAndNotify()
            } else if (intent?.action == TrackingService.ACTION_LOW_FUEL_ALERT) {
                val cityKm = intent.getIntExtra("cityKm", 0)
                val highwayKm = intent.getIntExtra("highwayKm", 0)
                val remLiters = intent.getDoubleExtra("remainingLiters", 0.0)
                showLowFuelWarningDialog(remLiters, cityKm, highwayKm)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Configuration.getInstance().load(
            applicationContext,
            getSharedPreferences("osmdroid_prefs", Context.MODE_PRIVATE)
        )
        Configuration.getInstance().userAgentValue = packageName
        previewLocationClient = LocationServices.getFusedLocationProviderClient(this)

        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        isNightTheme = prefs.getBoolean(TrackingService.KEY_NIGHT_MODE, true)
        isVoiceMuted = !prefs.getBoolean(TrackingService.KEY_VOICE_ENABLED, true)
        TrackingService.autoStartEnabled = prefs.getBoolean(TrackingService.KEY_AUTO_START, true)
        TrackingService.currentVehicleType = prefs.getString(TrackingService.KEY_VEHICLE_TYPE, "otomobil") ?: "otomobil"

        restoreLiveRecordingState()
        bindViews()
        styleCockpitWidgets()
        setupMap()
        setupListeners()
        applyTheme()
        refreshVehicleDisplay()
        refreshAutoStartDisplay()
        refreshLpgSubtitle()
        refreshHistoryScreen()
        drawGaugeBitmap(0, 82, false)
        startSplashAnimation()
        startScreenLocationUpdates()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (currentScreen) {
                    ScreenState.MAP_COCKPIT -> {
                        if (isNavigating) {
                            confirmExitActiveNavigation()
                        } else if (currentDestination != null) {
                            clearNavigationRoute()
                        } else {
                            switchScreen(ScreenState.EXPERT_MENU)
                        }
                    }
                    ScreenState.EXPERT_MENU -> switchScreen(ScreenState.DASHBOARD)
                    ScreenState.HISTORY -> {
                        if (isHistorySelectMode) {
                            exitHistorySelectMode()
                        } else {
                            switchScreen(ScreenState.DASHBOARD)
                        }
                    }
                    ScreenState.DASHBOARD -> finish()
                }
            }
        })
    }

    private fun startScreenLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        // İlk açılışta son bilinen konumu anında çekip haritayı hazırla
        previewLocationClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                onPreviewLocationReceived(loc)
            }
        }

        if (previewLocationCallback != null) return

        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
            .setMinUpdateIntervalMillis(1000L)
            .build()

        previewLocationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                onPreviewLocationReceived(loc)
            }
        }
        previewLocationClient.requestLocationUpdates(req, previewLocationCallback!!, Looper.getMainLooper())
    }

    private fun stopScreenLocationUpdates() {
        previewLocationCallback?.let { cb ->
            previewLocationClient.removeLocationUpdates(cb)
        }
        previewLocationCallback = null
    }

    private fun onPreviewLocationReceived(loc: Location) {
        TrackingService.lastLocation = loc
        val gp = GeoPoint(loc.latitude, loc.longitude)
        fetchWeatherIfNeeded(loc.latitude, loc.longitude)
        updateUserMarker(gp, if (loc.hasBearing()) loc.bearing else 0f)

        if (!hasCenteredInitialFix && ::mapView.isInitialized) {
            hasCenteredInitialFix = true
            mapView.controller.setCenter(gp)
            mapView.controller.setZoom(16.0)
        } else if (currentScreen == ScreenState.MAP_COCKPIT && isMapFollowingUser && !TrackingService.isRunning) {
            mapView.controller.animateTo(gp)
        }

        if (!TrackingService.isRunning) {
            val speedKmh = if (loc.hasSpeed()) (loc.speed * 3.6f).toInt() else 0
            tvSideCurrentSpeed.text = "$speedKmh"
            tvDashCurrentSpeed.text = "$speedKmh"
            if (isNavigating) {
                evaluateActiveNavigation(loc)
            }
        }
    }

    private fun startSplashAnimation() {
        layoutSplashOverlay.visibility = View.VISIBLE
        val handler = Handler(Looper.getMainLooper())
        var progress = 0
        val runnable = object : Runnable {
            override fun run() {
                progress += 5
                pbSplashProgress.progress = progress.coerceAtMost(100)
                tvSplashPercent.text = "%${progress.coerceAtMost(100)}"
                if (progress < 100) {
                    handler.postDelayed(this, 40L)
                } else {
                    layoutSplashOverlay.animate()
                        .alpha(0f)
                        .setDuration(220L)
                        .withEndAction {
                            layoutSplashOverlay.visibility = View.GONE
                            layoutSplashOverlay.alpha = 1f
                        }
                        .start()
                }
            }
        }
        handler.postDelayed(runnable, 40L)
    }

    private fun bindViews() {
        viewDashboard = findViewById(R.id.viewDashboard)
        viewExpertMenu = findViewById(R.id.viewExpertMenu)
        viewHistoryScreen = findViewById(R.id.viewHistoryScreen)
        viewMapCockpit = findViewById(R.id.viewMapCockpit)
        layoutSplashOverlay = findViewById(R.id.layoutSplashOverlay)
        pbSplashProgress = findViewById(R.id.pbSplashProgress)
        tvSplashPercent = findViewById(R.id.tvSplashPercent)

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
        btnDashOpenHistory = findViewById(R.id.btnDashOpenHistory)
        tvExpertHubTitle = findViewById(R.id.tvExpertHubTitle)
        tvDashCurrentSpeed = findViewById(R.id.tvDashCurrentSpeed)
        tvDashTotalDist = findViewById(R.id.tvDashTotalDist)
        tvDashDuration = findViewById(R.id.tvDashDuration)
        tvDashMaxSpeed = findViewById(R.id.tvDashMaxSpeed)
        tvDashCityDist = findViewById(R.id.tvDashCityDist)
        tvDashHighwayDist = findViewById(R.id.tvDashHighwayDist)
        tvDashViolations = findViewById(R.id.tvDashViolations)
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

        tvHistoryDriverName = findViewById(R.id.tvHistoryDriverName)
        btnHistorySettings = findViewById(R.id.btnHistorySettings)
        btnHistoryProfile = findViewById(R.id.btnHistoryProfile)
        btnHistoryExit = findViewById(R.id.btnHistoryExit)
        btnHistoryFilterDate = findViewById(R.id.btnHistoryFilterDate)
        tvHistoryFilterLabel = findViewById(R.id.tvHistoryFilterLabel)
        btnHistorySelectMode = findViewById(R.id.btnHistorySelectMode)
        tvHistorySelectLabel = findViewById(R.id.tvHistorySelectLabel)
        layoutHistoryBatchBar = findViewById(R.id.layoutHistoryBatchBar)
        btnHistoryDeleteSelected = findViewById(R.id.btnHistoryDeleteSelected)
        btnHistoryCancelSelect = findViewById(R.id.btnHistoryCancelSelect)
        tvHistoryEmptyState = findViewById(R.id.tvHistoryEmptyState)
        layoutHistoryCardsContainer = findViewById(R.id.layoutHistoryCardsContainer)
        navHistDashboard = findViewById(R.id.navHistDashboard)
        navHistShare = findViewById(R.id.navHistShare)
        navHistGuide = findViewById(R.id.navHistGuide)
        navHistDrive = findViewById(R.id.navHistDrive)

        mapView = findViewById(R.id.mapView)
        layoutSearchHeader = findViewById(R.id.layoutSearchHeader)
        etSearchDestination = findViewById(R.id.etSearchDestination)
        btnSearchHistory = findViewById(R.id.btnSearchHistory)
        btnSearchRoute = findViewById(R.id.btnSearchRoute)
        btnClearRoute = findViewById(R.id.btnClearRoute)

        layoutNavBanner = findViewById(R.id.layoutNavBanner)
        cardPrimaryTurnBox = findViewById(R.id.cardPrimaryTurnBox)
        tvNavTurnArrow = findViewById(R.id.tvNavTurnArrow)
        tvNavTurnDistance = findViewById(R.id.tvNavTurnDistance)
        tvNavInstruction = findViewById(R.id.tvNavInstruction)
        tvNavSummary = findViewById(R.id.tvNavSummary)
        layoutNextStepPill = findViewById(R.id.layoutNextStepPill)
        tvNavNextArrow = findViewById(R.id.tvNavNextArrow)
        tvNavNextStreet = findViewById(R.id.tvNavNextStreet)

        btnMapBack = findViewById(R.id.btnMapBack)
        btnMapVoiceToggle = findViewById(R.id.btnMapVoiceToggle)
        btnMapThemeToggle = findViewById(R.id.btnMapThemeToggle)
        btnMapRecenter = findViewById(R.id.btnMapRecenter)
        btnMapFuelPopup = findViewById(R.id.btnMapFuelPopup)
        btnMapQuickReport = findViewById(R.id.btnMapQuickReport)

        layoutFloatingBottomBar = findViewById(R.id.layoutFloatingBottomBar)
        badgeCircularSpeed = findViewById(R.id.badgeCircularSpeed)
        badgeEdsCapsule = findViewById(R.id.badgeEdsCapsule)
        tvMapWeather = findViewById(R.id.tvMapWeather)
        tvRoadLimitBadge = findViewById(R.id.tvRoadLimitBadge)

        layoutRoutePreviewSheet = findViewById(R.id.layoutRoutePreviewSheet)
        tvPreviewTitle = findViewById(R.id.tvPreviewTitle)
        tvPreviewDurationDist = findViewById(R.id.tvPreviewDurationDist)
        tvPreviewEtaAndFuel = findViewById(R.id.tvPreviewEtaAndFuel)
        btnPreviewClose = findViewById(R.id.btnPreviewClose)
        btnStartNavigation = findViewById(R.id.btnStartNavigation)
        btnAddWaypoint = findViewById(R.id.btnAddWaypoint)
        btnSavePreviewRoute = findViewById(R.id.btnSavePreviewRoute)

        layoutActiveNavBottomBar = findViewById(R.id.layoutActiveNavBottomBar)
        btnCancelActiveNav = findViewById(R.id.btnCancelActiveNav)
        tvNavRemainingMin = findViewById(R.id.tvNavRemainingMin)
        tvNavRemainingKmEta = findViewById(R.id.tvNavRemainingKmEta)
        btnSkipWaypoint = findViewById(R.id.btnSkipWaypoint)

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

    private fun makeRoundedBg(fillHex: String, strokeHex: String, radiusDp: Int, strokeDp: Int = 1): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(fillHex))
            if (strokeDp > 0) {
                setStroke(dp(strokeDp), Color.parseColor(strokeHex))
            }
        }
    }

    private fun styleCockpitWidgets() {
        // KAUpilot imza Kehribar / Altın sarısı yönlendirme kartı
        cardPrimaryTurnBox.background = makeRoundedBg("#9A5B13", "#FBBF24", 18, 2)
        layoutNextStepPill.background = makeRoundedBg("#5C3409", "#D97706", 12, 1)

        badgeCircularSpeed.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#F50F172A"))
            setStroke(dp(2), Color.parseColor("#D99B26"))
        }
        badgeEdsCapsule.background = makeRoundedBg("#F20F172A", "#263348", 16)
        layoutRoutePreviewSheet.background = makeRoundedBg("#0F172A", "#D99B26", 20, 2)
        layoutActiveNavBottomBar.background = makeRoundedBg("#0F172A", "#263348", 0, 1)
        btnCancelActiveNav.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#2D1519"))
            setStroke(dp(1), Color.parseColor("#EF4444"))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupMap() {
        mapView.setTileSource(TileSourceFactory.MAPNIK)
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(15.5)

        val initialLoc = TrackingService.lastLocation
        val startPoint = if (initialLoc != null) {
            hasCenteredInitialFix = true
            GeoPoint(initialLoc.latitude, initialLoc.longitude)
        } else {
            GeoPoint(37.9810, 32.5170)
        }
        mapView.controller.setCenter(startPoint)

        fetchWeatherIfNeeded(startPoint.latitude, startPoint.longitude)

        mapView.setOnTouchListener { _, _ ->
            isMapFollowingUser = false
            false
        }

        val mapEventsReceiver = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                p ?: return false
                showMapTapOptionsDialog(p)
                return true
            }

            override fun longPressHelper(p: GeoPoint?): Boolean {
                p ?: return false
                showMapTapOptionsDialog(p)
                return true
            }
        }
        mapView.overlays.add(MapEventsOverlay(mapEventsReceiver))

        drawCorridorsOnMap()
        drawSpotCamerasOnMap()
        updateUserMarker(startPoint, initialLoc?.let { if (it.hasBearing()) it.bearing else 0f } ?: 0f)
    }

    private fun fetchWeatherIfNeeded(lat: Double, lon: Double) {
        val now = System.currentTimeMillis()
        if (now - lastWeatherFetchMillis < 15 * 60 * 1000L && lastWeatherText != "🌡️ --°C") {
            tvDashWeather.text = lastWeatherText
            tvMapWeather.text = lastWeatherText
            return
        }
        lastWeatherFetchMillis = now
        Thread {
            try {
                val urlStr = String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current_weather=true",
                    lat, lon
                )
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", "KAUpilot-Navigation/2.5 (Android)")
                    connectTimeout = 6000
                    readTimeout = 6000
                }
                val resp = conn.inputStream.bufferedReader().use { it.readText() }
                val cw = JSONObject(resp).getJSONObject("current_weather")
                val rawTemp = cw.getDouble("temperature")
                val temp = Math.round(rawTemp).toInt()
                val code = cw.optInt("weathercode", 0)
                val icon = when (code) {
                    0 -> "☀️"
                    1, 2, 3 -> "⛅"
                    45, 48 -> "🌫️"
                    51, 53, 55, 61, 63, 65, 80, 81, 82 -> "🌧️"
                    71, 73, 75, 77, 85, 86 -> "❄️"
                    95, 96, 99 -> "⛈️"
                    else -> "🌤️"
                }
                val formatted = "$icon ${temp}°C"
                runOnUiThread {
                    currentTemperatureCelsius = rawTemp
                    lastWeatherText = formatted
                    tvDashWeather.text = formatted
                    tvMapWeather.text = formatted
                }
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun showMapTapOptionsDialog(p: GeoPoint) {
        val options = arrayOf(
            "🎯 Hedef Olarak Ayarla ve Rota Çiz",
            "➕ Mevcut Rotaya Ara Durak Ekle",
            "📌 Favori Rotalara Kaydet"
        )
        AlertDialog.Builder(this)
            .setTitle("Harita Noktası")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        clearWaypoints()
                        setDestinationAndFetchRoute(p, "Seçilen Nokta")
                    }
                    1 -> addWaypointAndRecalculate("Ara Durak ${waypointPoints.size + 1}", p)
                    2 -> promptSavePlanWithPoint("Harita Noktası", p)
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun setupListeners() {
        btnDashStatusPill.setOnClickListener {
            if (!TrackingService.isRunning) {
                checkPermissionsAndStart()
            } else {
                sendServiceAction(TrackingService.ACTION_STOP)
            }
        }

        btnDashToggleTracking.setOnClickListener {
            if (!TrackingService.isRunning) {
                checkPermissionsAndStart()
            } else {
                sendServiceAction(TrackingService.ACTION_STOP)
            }
        }

        btnDashPause.setOnClickListener {
            sendServiceAction(TrackingService.ACTION_TOGGLE_PAUSE)
        }

        rowVehicleSelector.setOnClickListener { showVehiclePickerDialog() }

        btnThemeToggle.setOnClickListener {
            isNightTheme = !isNightTheme
            getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(TrackingService.KEY_NIGHT_MODE, isNightTheme).apply()
            applyTheme()
        }

        btnAutoStartToggle.setOnClickListener {
            val next = !TrackingService.autoStartEnabled
            TrackingService.autoStartEnabled = next
            getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(TrackingService.KEY_AUTO_START, next).apply()
            refreshAutoStartDisplay()
            val intent = Intent(this, TrackingService::class.java).apply {
                action = TrackingService.ACTION_SET_AUTO_START
                putExtra("autoStart", next)
            }
            startService(intent)
        }

        btnOpenExpertHub.setOnClickListener {
            refreshLpgSubtitle()
            switchScreen(ScreenState.EXPERT_MENU)
        }

        btnDashOpenHistory.setOnClickListener {
            refreshHistoryScreen()
            switchScreen(ScreenState.HISTORY)
        }

        btnExpertBack.setOnClickListener { switchScreen(ScreenState.DASHBOARD) }

        cardPlanRoute.setOnClickListener {
            switchScreen(ScreenState.MAP_COCKPIT)
            recenterOnUser()
            etSearchDestination.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(etSearchDestination, InputMethodManager.SHOW_IMPLICIT)
        }

        cardFindStation.setOnClickListener {
            switchScreen(ScreenState.MAP_COCKPIT)
            recenterOnUser()
            searchNearbyStations()
        }

        itemFreeDrive.setOnClickListener {
            if (!TrackingService.isRunning) {
                checkPermissionsAndStart()
            }
            switchScreen(ScreenState.MAP_COCKPIT)
            recenterOnUser()
        }

        itemTripHistory.setOnClickListener {
            refreshHistoryScreen()
            switchScreen(ScreenState.HISTORY)
        }

        itemLpgTracker.setOnClickListener { showLpgManagerDialog() }
        itemRoutines.setOnClickListener { showRoutinesDialog() }
        itemSavedPlans.setOnClickListener { showSavedPlansDialog() }
        itemBackupRestore.setOnClickListener { showBackupRestoreDialog() }
        itemPreferences.setOnClickListener { showPreferencesDialog() }

        btnHistorySettings.setOnClickListener { showPreferencesDialog() }
        btnHistoryProfile.setOnClickListener { showDriverProfileDialog() }
        btnHistoryExit.setOnClickListener {
            exitHistorySelectMode()
            switchScreen(ScreenState.DASHBOARD)
        }
        btnHistoryFilterDate.setOnClickListener { showHistoryFilterDialog() }
        btnHistorySelectMode.setOnClickListener { toggleHistorySelectMode() }
        btnHistoryCancelSelect.setOnClickListener { exitHistorySelectMode() }
        btnHistoryDeleteSelected.setOnClickListener { deleteSelectedHistoryTrips() }

        navHistDashboard.setOnClickListener { switchScreen(ScreenState.DASHBOARD) }
        navHistShare.setOnClickListener { shareHistorySummaryReport() }
        navHistGuide.setOnClickListener { showUsageGuideDialog() }
        navHistDrive.setOnClickListener {
            if (!TrackingService.isRunning) {
                checkPermissionsAndStart()
            }
            switchScreen(ScreenState.MAP_COCKPIT)
            recenterOnUser()
        }

        layoutFloatingBottomBar.setOnClickListener { }

        btnMapBack.setOnClickListener { switchScreen(ScreenState.EXPERT_MENU) }

        btnMapVoiceToggle.setOnClickListener {
            isVoiceMuted = !isVoiceMuted
            getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(TrackingService.KEY_VOICE_ENABLED, !isVoiceMuted).apply()
            btnMapVoiceToggle.text = if (isVoiceMuted) "🔇" else "🔊"
            Toast.makeText(
                this,
                if (isVoiceMuted) "Sesli uyarılar kapatıldı (Uzun basarak test edebilirsiniz)" else "Sesli uyarılar açıldı",
                Toast.LENGTH_SHORT
            ).show()
        }

        btnMapVoiceToggle.setOnLongClickListener {
            triggerVoiceTest()
            true
        }

        btnMapThemeToggle.setOnClickListener {
            isNightTheme = !isNightTheme
            getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(TrackingService.KEY_NIGHT_MODE, isNightTheme).apply()
            applyTheme()
        }

        btnMapRecenter.setOnClickListener { recenterOnUser() }
        btnMapFuelPopup.setOnClickListener { showQuickFuelStopDialog() }
        btnMapQuickReport.setOnClickListener { showAddCustomEntryDialog() }

        btnSearchHistory.setOnClickListener { showSearchHistoryDialog() }

        btnSearchRoute.setOnClickListener { performDestinationSearch() }
        etSearchDestination.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                performDestinationSearch()
                true
            } else {
                false
            }
        }

        btnClearRoute.setOnClickListener { clearNavigationRoute() }
        btnPreviewClose.setOnClickListener { clearNavigationRoute() }

        btnStartNavigation.setOnClickListener {
            if (activeRoutePoints.isNotEmpty()) {
                isNavigating = true
                currentStepIndex = 0
                isMapFollowingUser = true
                layoutRoutePreviewSheet.visibility = View.GONE
                layoutActiveNavBottomBar.visibility = View.VISIBLE
                layoutSearchHeader.visibility = View.GONE
                layoutNavBanner.visibility = View.VISIBLE

                if (!TrackingService.isRunning) {
                    checkPermissionsAndStart()
                }
                val firstStep = routeSteps.firstOrNull()
                val firstInstr = firstStep?.instruction ?: "Rota başlatıldı"
                updateTurnCardUi(
                    step = firstStep,
                    nextStep = routeSteps.getOrNull(1),
                    distMeters = firstStep?.distanceMeters?.toInt() ?: 0
                )

                val temp = currentTemperatureCelsius
                val spokenMessage = if (temp != null && temp <= 3.0) {
                    val tempInt = Math.round(temp).toInt()
                    Toast.makeText(
                        this,
                        "❄️ Dikkat: Hava ${tempInt}°C — Gizli buzlanma riski!",
                        Toast.LENGTH_LONG
                    ).show()
                    "Dikkat, hava sıcaklığı $tempInt derece. Yolda gizli buzlanma olabilir, lütfen dikkatli sürün. $firstInstr"
                } else {
                    firstInstr
                }

                speakGuidance(spokenMessage)
                recenterOnUser()
            }
        }

        btnAddWaypoint.setOnClickListener {
            Toast.makeText(this, "Harita üzerinde durak eklemek istediğiniz noktaya dokunun veya arama yapın.", Toast.LENGTH_LONG).show()
            etSearchDestination.setText("")
            etSearchDestination.hint = "Ara durak adını yazın..."
            etSearchDestination.requestFocus()
        }

        btnSavePreviewRoute.setOnClickListener {
            val dest = currentDestination
            if (dest != null) {
                promptSavePlanWithPoint(currentDestinationName, dest)
            }
        }

        btnCancelActiveNav.setOnClickListener {
            if (isNavigating) {
                confirmExitActiveNavigation()
            } else if (currentDestination != null) {
                clearNavigationRoute()
            } else {
                switchScreen(ScreenState.EXPERT_MENU)
            }
        }

        btnSkipWaypoint.setOnClickListener {
            if (waypointPoints.isNotEmpty()) {
                val skipped = waypointPoints.removeAt(0)
                Toast.makeText(this, "${skipped.first} atlandı, rota güncelleniyor...", Toast.LENGTH_SHORT).show()
                recalculateRouteWithWaypoints()
            }
        }

        btnSidePause.setOnClickListener {
            sendServiceAction(TrackingService.ACTION_TOGGLE_PAUSE)
        }

        btnSideStop.setOnClickListener {
            switchScreen(ScreenState.EXPERT_MENU)
        }
    }

    private fun confirmExitActiveNavigation() {
        AlertDialog.Builder(this)
            .setTitle("Navigasyonu Bitir")
            .setMessage("Aktif rota yönlendirmesi sonlandırılsın mı? (EDS koridor takibi arka planda devam eder)")
            .setPositiveButton("Rotayı Bitir") { _, _ ->
                clearNavigationRoute()
            }
            .setNegativeButton("Devam Et", null)
            .show()
    }

    private fun triggerVoiceTest() {
        val sampleText = "KAUpilot sesli uyarı testi başarılı. EDS koridoruna giriş yapıldı, hedef ortalama hız 78 kilometre."
        val intent = Intent(this, TrackingService::class.java).apply {
            action = TrackingService.ACTION_SPEAK
            putExtra("text", sampleText)
        }
        startService(intent)
        Toast.makeText(this, "🔊 Ses testi gönderildi...", Toast.LENGTH_SHORT).show()
    }

    private fun switchScreen(target: ScreenState) {
        currentScreen = target
        viewDashboard.visibility = if (target == ScreenState.DASHBOARD) View.VISIBLE else View.GONE
        viewExpertMenu.visibility = if (target == ScreenState.EXPERT_MENU) View.VISIBLE else View.GONE
        viewHistoryScreen.visibility = if (target == ScreenState.HISTORY) View.VISIBLE else View.GONE
        viewMapCockpit.visibility = if (target == ScreenState.MAP_COCKPIT) View.VISIBLE else View.GONE

        if (target == ScreenState.MAP_COCKPIT) {
            mapView.onResume()
            drawCorridorsOnMap()
            drawSpotCamerasOnMap()
        } else {
            mapView.onPause()
        }
    }

    private fun applyTheme() {
        val bgMain = if (isNightTheme) Color.parseColor("#0B0F17") else Color.parseColor("#F1F5F9")
        val cardFill = if (isNightTheme) "#151C28" else "#FFFFFF"
        val cardAccentFill = if (isNightTheme) "#192234" else "#FFFBEB"
        val cardStroke = if (isNightTheme) "#232D3F" else "#CBD5E1"
        val cardAccentStroke = if (isNightTheme) "#D99B26" else "#D97706"
        val textPrimary = if (isNightTheme) Color.parseColor("#F8FAFC") else Color.parseColor("#0F172A")
        val textSecondary = if (isNightTheme) Color.parseColor("#CBD5E1") else Color.parseColor("#334155")
        val amberTitleColor = if (isNightTheme) Color.parseColor("#D99B26") else Color.parseColor("#B45309")

        viewDashboard.setBackgroundColor(bgMain)
        viewExpertMenu.setBackgroundColor(bgMain)
        viewHistoryScreen.setBackgroundColor(bgMain)

        tvDashTitle.setTextColor(textPrimary)
        tvGaugeAvgSpeed.setTextColor(textPrimary)
        tvDashWeather.background = makeRoundedBg(cardFill, cardStroke, 10)
        tvDashWeather.setTextColor(textSecondary)

        rowVehicleSelector.background = makeRoundedBg(cardFill, cardStroke, 12)
        tvDashVehicleName.setTextColor(textPrimary)
        btnThemeToggle.background = makeRoundedBg(cardFill, cardStroke, 12)
        tvThemeLabel.setTextColor(textSecondary)
        btnAutoStartToggle.background = makeRoundedBg(cardFill, cardStroke, 12)
        tvAutoStartLabel.setTextColor(amberTitleColor)

        btnOpenExpertHub.background = makeRoundedBg(cardAccentFill, cardAccentStroke, 14)
        tvExpertHubTitle.setTextColor(amberTitleColor)
        btnDashOpenHistory.background = makeRoundedBg(cardFill, cardStroke, 14)

        (tvDashCurrentSpeed.parent?.parent?.parent as? View)?.background = makeRoundedBg(cardFill, cardStroke, 16)
        tvDashCurrentSpeed.setTextColor(textPrimary)
        tvDashTotalDist.setTextColor(textPrimary)
        tvDashDuration.setTextColor(textPrimary)
        tvDashMaxSpeed.setTextColor(textSecondary)
        tvDashCityDist.setTextColor(textSecondary)
        tvDashHighwayDist.setTextColor(textSecondary)

        btnExpertBack.background = makeRoundedBg(cardFill, cardStroke, 12)
        btnExpertBack.setTextColor(amberTitleColor)
        cardPlanRoute.background = makeRoundedBg(cardAccentFill, cardAccentStroke, 16)
        cardFindStation.background = makeRoundedBg(cardFill, cardStroke, 16)
        itemFreeDrive.background = makeRoundedBg(cardFill, cardStroke, 14)
        itemTripHistory.background = makeRoundedBg(cardFill, cardStroke, 14)
        itemLpgTracker.background = makeRoundedBg(cardFill, cardStroke, 14)
        itemRoutines.background = makeRoundedBg(cardFill, cardStroke, 14)
        itemSavedPlans.background = makeRoundedBg(cardFill, cardStroke, 14)
        itemBackupRestore.background = makeRoundedBg(cardFill, cardStroke, 14)
        itemPreferences.background = makeRoundedBg(cardFill, cardStroke, 14)

        btnHistorySettings.background = makeRoundedBg(cardFill, cardStroke, 10)
        btnHistoryProfile.background = makeRoundedBg(cardFill, cardStroke, 10)
        btnHistoryExit.background = makeRoundedBg(cardFill, cardStroke, 10)
        btnHistoryExit.setTextColor(textPrimary)
        btnHistoryFilterDate.background = makeRoundedBg(cardFill, cardStroke, 12)
        tvHistoryFilterLabel.setTextColor(textSecondary)
        btnHistorySelectMode.background = makeRoundedBg(cardFill, cardStroke, 12)
        tvHistorySelectLabel.setTextColor(amberTitleColor)

        val searchBgFill = if (isNightTheme) "#F00F172A" else "#F5FFFFFF"
        val searchInputFill = if (isNightTheme) "#1E293B" else "#F1F5F9"
        layoutSearchHeader.background = makeRoundedBg(searchBgFill, cardStroke, 16)
        etSearchDestination.background = makeRoundedBg(searchInputFill, cardStroke, 10)
        etSearchDestination.setTextColor(textPrimary)
        btnMapBack.setTextColor(textPrimary)

        val circleToolBg = {
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(searchBgFill))
                setStroke(dp(1), Color.parseColor(cardStroke))
            }
        }
        btnMapRecenter.background = circleToolBg()
        btnMapVoiceToggle.background = circleToolBg()
        btnMapThemeToggle.background = circleToolBg()
        btnMapFuelPopup.background = circleToolBg()
        btnMapQuickReport.background = circleToolBg()

        tvThemeIcon.text = if (isNightTheme) "🌙" else "☀️"
        tvThemeLabel.text = if (isNightTheme) "Gece" else "Gündüz"
        btnMapThemeToggle.text = if (isNightTheme) "☀" else "🌙"
        btnMapVoiceToggle.text = if (isVoiceMuted) "🔇" else "🔊"

        drawGaugeBitmap(
            tvGaugeAvgSpeed.text.toString().toIntOrNull() ?: 0,
            82,
            false
        )

        if (::mapView.isInitialized) {
            mapView.setTileSource(TileSourceFactory.MAPNIK)
            if (isNightTheme) {
                mapView.overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
            } else {
                mapView.overlayManager.tilesOverlay.setColorFilter(null)
            }
            mapView.invalidate()
        }
        refreshHistoryScreen()
    }

    private fun getVehicleDisplayName(type: String): String {
        return when (type) {
            "otomobil" -> "Otomobil"
            "kamyonet" -> "Kamyonet / Panelvan"
            "otobus" -> "Otobüs / Minibüs"
            "kamyon" -> "Kamyon / Çekici"
            "motosiklet" -> "Motosiklet"
            else -> "Otomobil"
        }
    }

    private fun refreshVehicleDisplay() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val customCarLabel = prefs.getString("driver_vehicle_label", "") ?: ""
        val label = if (customCarLabel.isNotBlank()) customCarLabel else getVehicleDisplayName(TrackingService.currentVehicleType)
        tvDashVehicleName.text = "• $label"
    }

    private fun refreshAutoStartDisplay() {
        tvAutoStartLabel.text = if (TrackingService.autoStartEnabled) "Oto.Açık" else "Oto.Kapalı"
        val amber = if (isNightTheme) Color.parseColor("#D99B26") else Color.parseColor("#B45309")
        val muted = if (isNightTheme) Color.parseColor("#94A3B8") else Color.parseColor("#64748B")
        tvAutoStartLabel.setTextColor(if (TrackingService.autoStartEnabled) amber else muted)
    }

    private fun refreshLpgSubtitle() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val remLiters = prefs.getFloat(TrackingService.KEY_LPG_REMAINING_LITERS, 26.0f).toDouble()
        val cityKm = (remLiters * TrackingService.LPG_CITY_KM_PER_LITER).toInt()
        val highwayKm = (remLiters * TrackingService.LPG_HIGHWAY_KM_PER_LITER).toInt()
        tvLpgTrackerSub.text = String.format(
            Locale.US,
            "Kalan: %.1f Lt • Ş.İçi: ~%d km • Ş.Dışı: ~%d km",
            remLiters, cityKm, highwayKm
        )
    }

    private fun parseFlexibleTimestamp(obj: JSONObject): Long {
        val rawTs = obj.optLong("timestamp", obj.optLong("time", obj.optLong("ts", 0L)))
        if (rawTs > 1_000_000_000_000L) return rawTs
        if (rawTs in 1_000_000_000L..9_999_999_999L) return rawTs * 1000L

        val dateText = obj.optString("date", obj.optString("tarih", obj.optString("createdAt", obj.optString("startTime", "")))).trim()
        if (dateText.isNotBlank()) {
            val patterns = listOf(
                "dd.MM.yyyy HH:mm:ss",
                "dd.MM.yyyy HH:mm",
                "dd.MM.yyyy",
                "dd/MM/yyyy HH:mm",
                "dd/MM/yyyy",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd"
            )
            for (pat in patterns) {
                try {
                    val parsed = SimpleDateFormat(pat, Locale("tr", "TR")).parse(dateText)
                    if (parsed != null) return parsed.time
                } catch (_: Exception) {
                }
            }
        }
        return System.currentTimeMillis()
    }

    private fun normalizeTripObject(src: JSONObject, index: Int): JSONObject {
        val ts = parseFlexibleTimestamp(src)
        val distKm = when {
            src.has("distanceKm") -> src.optDouble("distanceKm", 0.0)
            src.has("distance_km") -> src.optDouble("distance_km", 0.0)
            src.has("totalDistanceKm") -> src.optDouble("totalDistanceKm", 0.0)
            src.has("distance") -> src.optDouble("distance", 0.0)
            src.has("km") -> src.optDouble("km", 0.0)
            else -> 0.0
        }
        val avgSpeed = when {
            src.has("avgSpeed") -> src.optInt("avgSpeed", 0)
            src.has("avg_speed") -> src.optInt("avg_speed", 0)
            src.has("averageSpeed") -> src.optInt("averageSpeed", 0)
            src.has("overallAvgSpeed") -> src.optInt("overallAvgSpeed", 0)
            else -> 0
        }
        val maxSpeed = when {
            src.has("maxSpeed") -> src.optInt("maxSpeed", avgSpeed)
            src.has("max_speed") -> src.optInt("max_speed", avgSpeed)
            else -> avgSpeed
        }
        val violations = when {
            src.has("violations") -> src.optInt("violations", 0)
            src.has("violationCount") -> src.optInt("violationCount", 0)
            src.has("violation_count") -> src.optInt("violation_count", 0)
            else -> 0
        }
        val lpgUsed = when {
            src.has("lpgUsedLiters") -> src.optDouble("lpgUsedLiters", distKm / 10.8)
            src.has("lpg_used") -> src.optDouble("lpg_used", distKm / 10.8)
            src.has("fuelUsed") -> src.optDouble("fuelUsed", distKm / 10.8)
            else -> distKm / 10.8
        }

        return JSONObject().apply {
            put("id", src.optString("id", "trip_${ts}_$index"))
            put("timestamp", ts)
            put("distanceKm", distKm)
            put("cityKm", src.optDouble("cityKm", src.optDouble("city_km", 0.0)))
            put("highwayKm", src.optDouble("highwayKm", src.optDouble("highway_km", 0.0)))
            put("avgSpeed", avgSpeed)
            put("maxSpeed", maxSpeed)
            put("violations", violations)
            put("lpgUsedLiters", lpgUsed)
            put("durationMs", src.optLong("durationMs", src.optLong("duration_ms", 0L)))
            put("movingMs", src.optLong("movingMs", src.optLong("moving_ms", 0L)))
            put("stoppedMs", src.optLong("stoppedMs", src.optLong("stopped_ms", 0L)))
            put("vehicleType", src.optString("vehicleType", TrackingService.currentVehicleType))
            if (src.has("routeLabel")) put("routeLabel", src.optString("routeLabel"))
            else if (src.has("corridorName")) put("routeLabel", src.optString("corridorName"))
            if (src.has("points")) put("points", src.optJSONArray("points"))
        }
    }

    private fun refreshHistoryScreen() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val driverName = prefs.getString("driver_name", "Sadık Uyanık") ?: "Sadık Uyanık"
        val customCarLabel = prefs.getString("driver_vehicle_label", "Fiat Tempra 1.6 SX") ?: "Fiat Tempra 1.6 SX"
        tvHistoryDriverName.text = driverName

        val raw = prefs.getString(TrackingService.KEY_TRIP_HISTORY, "[]") ?: "[]"
        val arr = try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
        tvTripHistorySub.text = "Toplam ${arr.length()} kayıtlı sürüş raporu"

        layoutHistoryCardsContainer.removeAllViews()

        val now = System.currentTimeMillis()
        val calStartToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val filteredList = mutableListOf<JSONObject>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val obj = normalizeTripObject(item, i)
            val ts = obj.optLong("timestamp", now)
            val matches = when (historyFilterMode) {
                "TODAY" -> ts >= calStartToday
                "WEEK" -> (now - ts) <= 7L * 24 * 3600 * 1000L
                "MONTH" -> (now - ts) <= 30L * 24 * 3600 * 1000L
                else -> true
            }
            if (matches) {
                filteredList.add(obj)
            }
        }

        tvHistoryEmptyState.visibility = if (filteredList.isEmpty()) View.VISIBLE else View.GONE

        val dateFmt = SimpleDateFormat("dd.MM.yyyy", Locale("tr", "TR"))
        val timeFmt = SimpleDateFormat("HH:mm", Locale("tr", "TR"))

        val cardBgNormal = if (isNightTheme) "#151C28" else "#FFFFFF"
        val cardBgSel = if (isNightTheme) "#262015" else "#FEF3C7"
        val borderNormal = if (isNightTheme) "#232D3F" else "#CBD5E1"
        val dividerHex = if (isNightTheme) "#222938" else "#E2E8F0"
        val textMain = if (isNightTheme) Color.parseColor("#F8FAFC") else Color.parseColor("#0F172A")
        val textSub = if (isNightTheme) Color.parseColor("#94A3B8") else Color.parseColor("#475569")

        for (obj in filteredList) {
            val tripId = obj.optString("id", "trip_${obj.optLong("timestamp")}")
            val ts = obj.optLong("timestamp", now)
            val dateStr = dateFmt.format(Date(ts))
            val timeStr = timeFmt.format(Date(ts))
            val distKm = obj.optDouble("distanceKm", 0.0)
            val avgSpeed = obj.optInt("avgSpeed", 0)
            val maxSpeed = obj.optInt("maxSpeed", 0)
            val violations = obj.optInt("violations", 0)
            val lpgUsed = obj.optDouble("lpgUsedLiters", distKm / 10.8)
            val vehicleRaw = obj.optString("vehicleType", TrackingService.currentVehicleType)
            val vehicleDisplay = if (customCarLabel.isNotBlank()) customCarLabel else getVehicleDisplayName(vehicleRaw)
            val routeLabel = obj.optString("routeLabel", "Konya Sürüşü • $timeStr (Maks $maxSpeed km/s)")

            val isSelected = selectedTripIds.contains(tripId)

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = makeRoundedBg(
                    fillHex = if (isSelected) cardBgSel else cardBgNormal,
                    strokeHex = if (isSelected) "#D99B26" else borderNormal,
                    radiusDp = 16,
                    strokeDp = if (isSelected) 2 else 1
                )
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(12)
                }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val leftTop = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvDate = TextView(this).apply {
                text = if (isHistorySelectMode) {
                    (if (isSelected) "☑ " else "☐ ") + dateStr
                } else {
                    dateStr
                }
                setTextColor(textMain)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            }

            val tvRoute = TextView(this).apply {
                text = routeLabel
                setTextColor(Color.parseColor("#64748B"))
                textSize = 11.5f
                setPadding(0, dp(3), 0, 0)
            }

            leftTop.addView(tvDate)
            leftTop.addView(tvRoute)

            val rightSpeedBox = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvBigAvg = TextView(this).apply {
                text = "$avgSpeed"
                setTextColor(if (violations > 0) Color.parseColor("#EF4444") else textMain)
                textSize = 26f
                setTypeface(null, Typeface.BOLD)
            }

            val speedUnitCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(5), 0, 0, 0)
            }

            val tvUnit = TextView(this).apply {
                text = "km/sa"
                setTextColor(textSub)
                textSize = 10f
                setTypeface(null, Typeface.BOLD)
            }

            val tvAvgTag = TextView(this).apply {
                text = "ORTALAMA"
                setTextColor(Color.parseColor("#64748B"))
                textSize = 8.5f
            }

            speedUnitCol.addView(tvUnit)
            speedUnitCol.addView(tvAvgTag)
            rightSpeedBox.addView(tvBigAvg)
            rightSpeedBox.addView(speedUnitCol)

            topRow.addView(leftTop)
            topRow.addView(rightSpeedBox)
            card.addView(topRow)

            val divider = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                    topMargin = dp(12)
                    bottomMargin = dp(12)
                }
                setBackgroundColor(Color.parseColor(dividerHex))
            }
            card.addView(divider)

            val metricsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            metricsRow.addView(
                buildMetricColumn(
                    label = "Mesafe",
                    value = String.format(Locale.US, "%.1f km", distKm),
                    valueColor = textMain
                )
            )

            metricsRow.addView(
                buildMetricColumn(
                    label = "İhlal",
                    value = "$violations",
                    valueColor = if (violations > 0) Color.parseColor("#EF4444") else textMain
                )
            )

            metricsRow.addView(
                buildMetricColumn(
                    label = "Tüketim",
                    value = String.format(Locale.US, "%.2f Lt", lpgUsed),
                    valueColor = Color.parseColor("#D97706")
                )
            )

            card.addView(metricsRow)

            val bottomRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, 0)
            }

            val tvVehicleFooter = TextView(this).apply {
                text = "🚘 Aracım  $vehicleDisplay"
                setTextColor(textSub)
                textSize = 11.5f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvReportAction = TextView(this).apply {
                text = "Rapor ›"
                setTextColor(Color.parseColor("#D97706"))
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
            }

            bottomRow.addView(tvVehicleFooter)
            bottomRow.addView(tvReportAction)
            card.addView(bottomRow)

            card.setOnClickListener {
                if (isHistorySelectMode) {
                    if (selectedTripIds.contains(tripId)) {
                        selectedTripIds.remove(tripId)
                    } else {
                        selectedTripIds.add(tripId)
                    }
                    updateBatchBarCount()
                    refreshHistoryScreen()
                } else {
                    showSingleTripDetailDialog(obj)
                }
            }

            layoutHistoryCardsContainer.addView(card)
        }
    }

    private fun buildMetricColumn(label: String, value: String, valueColor: Int): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

            val tvLbl = TextView(this@MainActivity).apply {
                text = label
                setTextColor(Color.parseColor("#64748B"))
                textSize = 11f
            }

            val tvVal = TextView(this@MainActivity).apply {
                text = value
                setTextColor(valueColor)
                textSize = 15.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(2), 0, 0)
            }

            addView(tvLbl)
            addView(tvVal)
        }
    }

    private fun showHistoryFilterDialog() {
        val labels = arrayOf("Tüm Sürüşler", "Bugün", "Son 7 Gün", "Son 30 Gün")
        val codes = arrayOf("ALL", "TODAY", "WEEK", "MONTH")
        val currentIdx = codes.indexOf(historyFilterMode).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("Tarih Filtrele")
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                historyFilterMode = codes[which]
                tvHistoryFilterLabel.text = if (which == 0) "Tarih filtrele" else labels[which]
                refreshHistoryScreen()
                dialog.dismiss()
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun toggleHistorySelectMode() {
        isHistorySelectMode = !isHistorySelectMode
        selectedTripIds.clear()
        layoutHistoryBatchBar.visibility = if (isHistorySelectMode) View.VISIBLE else View.GONE
        tvHistorySelectLabel.text = if (isHistorySelectMode) "Seçiliyor" else "Seç"
        updateBatchBarCount()
        refreshHistoryScreen()
    }

    private fun exitHistorySelectMode() {
        isHistorySelectMode = false
        selectedTripIds.clear()
        layoutHistoryBatchBar.visibility = View.GONE
        tvHistorySelectLabel.text = "Seç"
        refreshHistoryScreen()
    }

    private fun updateBatchBarCount() {
        btnHistoryDeleteSelected.text = "🗑 Seçilenleri Sil (${selectedTripIds.size})"
    }

    private fun deleteSelectedHistoryTrips() {
        if (selectedTripIds.isEmpty()) {
            Toast.makeText(this, "Silmek için en az bir kayıt seçin.", Toast.LENGTH_SHORT).show()
            return
        }
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(TrackingService.KEY_TRIP_HISTORY, "[]") ?: "[]")
        val newArr = JSONArray()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val obj = normalizeTripObject(item, i)
            val id = obj.optString("id", "")
            if (!selectedTripIds.contains(id)) {
                newArr.put(obj)
            }
        }
        prefs.edit().putString(TrackingService.KEY_TRIP_HISTORY, newArr.toString()).apply()
        Toast.makeText(this, "${selectedTripIds.size} sürüş kaydı silindi.", Toast.LENGTH_SHORT).show()
        exitHistorySelectMode()
    }

    private fun showDriverProfileDialog() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etName = EditText(this).apply {
            hint = "Sürücü Adı Soyadı"
            setText(prefs.getString("driver_name", "Sadık Uyanık"))
        }
        val etCar = EditText(this).apply {
            hint = "Araç Modeli (örn: Fiat Tempra 1.6 SX)"
            setText(prefs.getString("driver_vehicle_label", "Fiat Tempra 1.6 SX"))
        }
        layout.addView(etName)
        layout.addView(etCar)

        AlertDialog.Builder(this)
            .setTitle("Sürücü & Araç Profili")
            .setView(layout)
            .setPositiveButton("Kaydet") { _, _ ->
                prefs.edit()
                    .putString("driver_name", etName.text.toString().trim().ifBlank { "Sadık Uyanık" })
                    .putString("driver_vehicle_label", etCar.text.toString().trim().ifBlank { "Fiat Tempra 1.6 SX" })
                    .apply()
                refreshVehicleDisplay()
                refreshHistoryScreen()
                Toast.makeText(this, "Profil güncellendi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun shareHistorySummaryReport() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(TrackingService.KEY_TRIP_HISTORY, "[]") ?: "[]")
        if (arr.length() == 0) {
            Toast.makeText(this, "Paylaşılacak kayıtlı sürüş yok.", Toast.LENGTH_SHORT).show()
            return
        }
        var totalKm = 0.0
        var totalLpg = 0.0
        var totalViol = 0
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val o = normalizeTripObject(item, i)
            val d = o.optDouble("distanceKm", 0.0)
            totalKm += d
            totalLpg += o.optDouble("lpgUsedLiters", d / 10.8)
            totalViol += o.optInt("violations", 0)
        }
        val summary = String.format(
            Locale.US,
            "KAUpilot Sürüş Raporu\nToplam Kayıt: %d sürüş\nToplam Mesafe: %.1f km\nToplam LPG Tüketimi: %.2f Lt\nToplam EDS İhlali: %d",
            arr.length(), totalKm, totalLpg, totalViol
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "KAUpilot Sürüş Raporu")
            putExtra(Intent.EXTRA_TEXT, summary)
        }
        startActivity(Intent.createChooser(shareIntent, "Sürüş Raporunu Paylaş"))
    }

    private fun showUsageGuideDialog() {
        val msg = """
            • Otomatik Koridor Takibi: Kayıtlı EDS koridorlarına giriş yönünüzle girdiğinizde sayaç otomatik başlar ve ortalama hızınızı hesaplar.
            • Emniyet Payı: Resmi hız sınırından belirlediğiniz payı (varsayılan 4 km/s) düşerek ceza riskini sıfırlar.
            • Oto Teyp Bluetooth: Tercihler menüsünden aracınızın teybini seçerseniz kontağı açtığınızda takip kendiliğinden başlar.
            • LPG Menzil Takibi: Şehir içi (10 km/Lt) ve şehir dışı (12 km/Lt) tüketime göre kalan gazınızı ve menzilinizi anlık günceller.
        """.trimIndent()
        AlertDialog.Builder(this)
            .setTitle("KAUpilot Kullanım Rehberi")
            .setMessage(msg)
            .setPositiveButton("Anladım", null)
            .show()
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun drawGaugeBitmap(avgSpeed: Int, limitSpeed: Int, isDanger: Boolean) {
        val size = 380
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val strokeW = 18f
        val pad = strokeW + 14f
        val rect = RectF(pad, pad, size - pad, size - pad)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            color = if (isNightTheme) Color.parseColor("#1E2636") else Color.parseColor("#CBD5E1")
        }
        canvas.drawArc(rect, 135f, 270f, false, bgPaint)

        val ratio = (avgSpeed.toFloat() / max(limitSpeed, 40).toFloat()).coerceIn(0f, 1.15f)
        val sweep = (270f * ratio).coerceIn(0f, 270f)

        val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            color = when {
                isDanger -> Color.parseColor("#EF4444")
                avgSpeed > 0 -> Color.parseColor("#D99B26")
                else -> Color.parseColor("#38BDF8")
            }
        }
        if (sweep > 0f) {
            canvas.drawArc(rect, 135f, sweep, false, progressPaint)
        }

        ivSpeedGaugeRing.setImageBitmap(bmp)
    }

    private fun updateFromBroadcast(intent: Intent) {
        val isRunning = intent.getBooleanExtra("isRunning", false)
        val isPaused = intent.getBooleanExtra("isPaused", false)
        val isInsideCorridor = intent.getBooleanExtra("isInsideCorridor", false)
        val status = intent.getStringExtra("status") ?: "BEKLEMEDE"
        val corridorName = intent.getStringExtra("corridorName") ?: "Koridor dışı"
        val currentSpeed = intent.getIntExtra("currentSpeed", 0)
        val displayAvg = intent.getIntExtra("displayAvgSpeed", 0)
        val overallAvg = intent.getIntExtra("overallAvgSpeed", 0)
        val maxSpeed = intent.getIntExtra("maxSpeed", 0)
        val targetSpeed = intent.getIntExtra("targetSpeed", 78)
        val officialLimit = intent.getIntExtra("officialLimit", 82)
        val isDanger = intent.getBooleanExtra("isDanger", false)

        val totalDist = intent.getDoubleExtra("totalDistanceKm", 0.0)
        val cityDist = intent.getDoubleExtra("cityDistanceKm", 0.0)
        val highwayDist = intent.getDoubleExtra("highwayDistanceKm", 0.0)
        val violations = intent.getIntExtra("violationCount", 0)
        val nearestName = intent.getStringExtra("nearestCorridorName") ?: "Yeni İstanbul Cad."
        val nearestDist = intent.getDoubleExtra("nearestCorridorDistKm", 0.0)

        val totalTimeText = intent.getStringExtra("totalTimeText") ?: "0 dk 0 sn"
        val movingTimeText = intent.getStringExtra("movingTimeText") ?: "00:00:00"
        val stoppedTimeText = intent.getStringExtra("stoppedTimeText") ?: "00:00:00"

        btnDashStatusPill.text = status
        when {
            !isRunning -> {
                btnDashStatusPill.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1A202C"))
                btnDashStatusPill.setTextColor(Color.parseColor("#D99B26"))
                btnDashToggleTracking.text = "SÜRÜŞÜ BAŞLAT"
                btnDashToggleTracking.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#D99B26"))
                btnDashToggleTracking.setTextColor(Color.parseColor("#0B0F17"))
                btnDashPause.visibility = View.GONE
            }
            isPaused -> {
                btnDashStatusPill.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#2B2112"))
                btnDashStatusPill.setTextColor(Color.parseColor("#F59E0B"))
                btnDashToggleTracking.text = "SÜRÜŞÜ BİTİR"
                btnDashToggleTracking.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#DC2626"))
                btnDashToggleTracking.setTextColor(Color.WHITE)
                btnDashPause.visibility = View.VISIBLE
                btnDashPause.text = "DEVAM ET"
                btnSidePause.text = "DEVAM"
            }
            else -> {
                btnDashStatusPill.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#102A22"))
                btnDashStatusPill.setTextColor(Color.parseColor("#10B981"))
                btnDashToggleTracking.text = "SÜRÜŞÜ BİTİR"
                btnDashToggleTracking.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#DC2626"))
                btnDashToggleTracking.setTextColor(Color.WHITE)
                btnDashPause.visibility = View.VISIBLE
                btnDashPause.text = "MOLA"
                btnSidePause.text = "MOLA"
            }
        }

        val shownAvg = if (isInsideCorridor) displayAvg else overallAvg
        tvGaugeAvgSpeed.text = "$shownAvg"
        drawGaugeBitmap(shownAvg, officialLimit, isDanger)

        if (isDanger) {
            tvLimitStatusBadge.text = "⚠ Hedef Hız: $targetSpeed km/s"
            tvLimitStatusBadge.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#2D1519"))
            tvLimitStatusBadge.setTextColor(Color.parseColor("#F87171"))
        } else if (isInsideCorridor) {
            tvLimitStatusBadge.text = "✓ Koridorda • Sınır: $officialLimit km/s"
            tvLimitStatusBadge.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#102A22"))
            tvLimitStatusBadge.setTextColor(Color.parseColor("#10B981"))
        } else {
            tvLimitStatusBadge.text = "✓ Limit dahilinde"
            tvLimitStatusBadge.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1A202C"))
            tvLimitStatusBadge.setTextColor(Color.parseColor("#10B981"))
        }

        tvDashCurrentSpeed.text = "$currentSpeed"
        tvDashTotalDist.text = String.format(Locale.US, "%.1f km", totalDist)
        tvDashDuration.text = totalTimeText
        tvDashMaxSpeed.text = "$maxSpeed"
        tvDashCityDist.text = String.format(Locale.US, "%.1f km", cityDist)
        tvDashHighwayDist.text = String.format(Locale.US, "%.1f km", highwayDist)
        tvDashViolations.text = "$violations"
        tvDashMovingStopped.text = "Aktif Sürüş: $movingTimeText  •  Duraklama: $stoppedTimeText"

        tvRoadLimitBadge.text = "EDS $officialLimit"
        if (isInsideCorridor) {
            tvSideCorridorStatus.text = if (isDanger) "LİMİT AŞILDI" else "KORİDORDA"
            tvSideCorridorStatus.setTextColor(
                if (isDanger) Color.parseColor("#F87171") else Color.parseColor("#10B981")
            )
            tvSideCorridorName.text = corridorName
            tvSideCorridorDist.text = "Hedef: $targetSpeed km/s"
            tvSideAvgLabel.text = "KORİDOR ORT: "
            tvSideAvgSpeed.text = "$displayAvg"
            tvSideAvgSpeed.setTextColor(
                if (isDanger) Color.parseColor("#F87171") else Color.parseColor("#10B981")
            )
            tvSideTargetHint.text = "Sınır: $officialLimit • Hedef: $targetSpeed"
        } else {
            tvSideCorridorStatus.text = "Koridor dışı"
            tvSideCorridorStatus.setTextColor(Color.parseColor("#D99B26"))
            tvSideCorridorName.text = nearestName
            tvSideCorridorDist.text = String.format(Locale.US, "%.1f km", nearestDist)
            tvSideAvgLabel.text = "GENEL ORT: "
            tvSideAvgSpeed.text = "$overallAvg"
            tvSideAvgSpeed.setTextColor(Color.parseColor("#10B981"))
            tvSideTargetHint.text = "Sınır: $officialLimit km/s"
        }

        tvSideCurrentSpeed.text = "$currentSpeed"
        tvSideTripDist.text = String.format(Locale.US, "%.1f km", totalDist)
        tvSideTripTime.text = totalTimeText
        tvSideStopTime.text = "Mola: $stoppedTimeText"

        if (!isNavigating) {
            tvNavRemainingMin.text = "Serbest Sürüş"
            tvNavRemainingKmEta.text = String.format(Locale.US, "%.1f km • %s", totalDist, totalTimeText)
        }

        TrackingService.lastLocation?.let { loc ->
            val gp = GeoPoint(loc.latitude, loc.longitude)
            fetchWeatherIfNeeded(loc.latitude, loc.longitude)
            updateUserMarker(gp, if (loc.hasBearing()) loc.bearing else 0f)
            if (currentScreen == ScreenState.MAP_COCKPIT && isMapFollowingUser) {
                mapView.controller.animateTo(gp)
                applyDynamicSpeedZoom(currentSpeed)
            }
            if (isNavigating) {
                evaluateActiveNavigation(loc)
            }
        }
    }

    private fun applyDynamicSpeedZoom(speedKmh: Int) {
        val now = System.currentTimeMillis()
        if (now - lastAutoZoomUpdateMillis < 3000L) return
        lastAutoZoomUpdateMillis = now

        val targetZoom = when {
            speedKmh >= 95 -> 14.3
            speedKmh >= 65 -> 15.3
            speedKmh >= 30 -> 16.3
            else -> 17.0
        }
        val currentZoom = mapView.zoomLevelDouble
        if (abs(currentZoom - targetZoom) >= 0.45) {
            mapView.controller.setZoom(targetZoom)
        }
    }

    private fun savePendingTripAndNotify() {
        val jsonStr = TrackingService.pendingFinishedTripJson ?: return
        TrackingService.pendingFinishedTripJson = null
        try {
            val tripObj = JSONObject(jsonStr)
            val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(TrackingService.KEY_TRIP_HISTORY, "[]") ?: "[]"
            val arr = JSONArray(existing)
            val newArr = JSONArray()
            newArr.put(tripObj)
            val maxKeep = min(arr.length(), 49)
            for (i in 0 until maxKeep) {
                newArr.put(arr.getJSONObject(i))
            }
            prefs.edit().putString(TrackingService.KEY_TRIP_HISTORY, newArr.toString()).apply()
            refreshHistoryScreen()
            Toast.makeText(this, "Sürüş raporu Geçmiş menüsüne kaydedildi.", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }

    private fun showLowFuelWarningDialog(remLiters: Double, cityKm: Int, highwayKm: Int) {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle("⛽ LPG Yakıtı Azaldı")
            .setMessage(
                String.format(
                    Locale.US,
                    "Depoda yaklaşık %.1f Litre LPG kaldı.\n\nTahmini Kalan Menzil:\n• Şehir İçi: ~%d km\n• Şehir Dışı: ~%d km\n\nGüzergah üzerindeki en yakın istasyonları haritada görmek ister misiniz?",
                    remLiters, cityKm, highwayKm
                )
            )
            .setPositiveButton("İstasyonları Göster") { _, _ ->
                switchScreen(ScreenState.MAP_COCKPIT)
                searchNearbyStations()
            }
            .setNegativeButton("Tamam", null)
            .show()
    }

    private fun createArrowDrawable(bearingDeg: Float): BitmapDrawable {
        val size = 84
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4438BDF8")
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, 34f, haloPaint)

        canvas.save()
        canvas.rotate(bearingDeg, cx, cy)

        val path = android.graphics.Path().apply {
            moveTo(cx, cy - 26f)
            lineTo(cx + 18f, cy + 20f)
            lineTo(cx, cy + 10f)
            lineTo(cx - 18f, cy + 20f)
            close()
        }
        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D99B26")
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        canvas.drawPath(path, arrowPaint)
        canvas.drawPath(path, borderPaint)
        canvas.restore()

        return BitmapDrawable(resources, bmp)
    }

    private fun createPinDrawable(colorHex: String, label: String): BitmapDrawable {
        val w = 72
        val h = 72
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(colorHex)
            style = Paint.Style.FILL
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        canvas.drawCircle(w / 2f, h / 2f, 26f, paint)
        canvas.drawCircle(w / 2f, h / 2f, 26f, stroke)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 20f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        canvas.drawText(label, w / 2f, h / 2f + 7f, textPaint)
        return BitmapDrawable(resources, bmp)
    }

    private fun updateUserMarker(point: GeoPoint, bearing: Float) {
        if (!::mapView.isInitialized) return
        if (userMarker == null) {
            userMarker = Marker(mapView).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = "Konumunuz"
            }
            mapView.overlays.add(userMarker)
        }
        userMarker?.position = point
        userMarker?.icon = createArrowDrawable(bearing)
        mapView.invalidate()
    }

    private fun fetchOsrmJsonWithFallback(routeQueryPath: String, isUserPriority: Boolean): String? {
        val endpoints = if (isUserPriority) {
            listOf(
                "https://router.project-osrm.org/route/v1/driving/$routeQueryPath",
                "https://routing.openstreetmap.de/routed-car/route/v1/driving/$routeQueryPath"
            )
        } else {
            listOf(
                "https://routing.openstreetmap.de/routed-car/route/v1/driving/$routeQueryPath",
                "https://router.project-osrm.org/route/v1/driving/$routeQueryPath"
            )
        }
        for (urlStr in endpoints) {
            try {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", "KAUpilot-Navigation/2.5 (Android)")
                    setRequestProperty("Accept", "application/json")
                    connectTimeout = 10000
                    readTimeout = 10000
                }
                if (conn.responseCode in 200..299) {
                    return conn.inputStream.bufferedReader().use { it.readText() }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun getCachedCorridorRoadPoints(c: TrackingService.Corridor): List<GeoPoint>? {
        val prefs = getSharedPreferences("corridor_road_shapes_v3", Context.MODE_PRIVATE)
        val key = String.format(
            Locale.US,
            "%s_%.5f_%.5f_%.5f_%.5f",
            c.id, c.startLat, c.startLon, c.endLat, c.endLon
        )
        val raw = prefs.getString(key, null) ?: return null
        return try {
            val arr = JSONArray(raw)
            val pts = mutableListOf<GeoPoint>()
            for (i in 0 until arr.length()) {
                val p = arr.getJSONArray(i)
                pts.add(GeoPoint(p.getDouble(0), p.getDouble(1)))
            }
            if (pts.size >= 2) pts else null
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchAndCacheCorridorRoadShape(c: TrackingService.Corridor) {
        val cacheKey = String.format(
            Locale.US,
            "%s_%.5f_%.5f_%.5f_%.5f",
            c.id, c.startLat, c.startLon, c.endLat, c.endLon
        )
        synchronized(corridorSnapInFlight) {
            if (corridorSnapInFlight.contains(cacheKey)) return
            corridorSnapInFlight.add(cacheKey)
        }

        corridorSnapExecutor.execute {
            try {
                while (isUserRoutePriorityActive) {
                    Thread.sleep(500L)
                }
                Thread.sleep(750L)
                if (getCachedCorridorRoadPoints(c) != null) return@execute

                val coordsPart = String.format(
                    Locale.US,
                    "%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson",
                    c.startLon, c.startLat, c.endLon, c.endLat
                )
                val resp = fetchOsrmJsonWithFallback(coordsPart, isUserPriority = false) ?: return@execute
                val routes = JSONObject(resp).optJSONArray("routes")
                if (routes != null && routes.length() > 0) {
                    val coords = routes.getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
                    val saveArr = JSONArray()
                    for (i in 0 until coords.length()) {
                        val pt = coords.getJSONArray(i)
                        val pair = JSONArray().apply {
                            put(pt.getDouble(1))
                            put(pt.getDouble(0))
                        }
                        saveArr.put(pair)
                    }
                    if (saveArr.length() >= 2) {
                        getSharedPreferences("corridor_road_shapes_v3", Context.MODE_PRIVATE)
                            .edit()
                            .putString(cacheKey, saveArr.toString())
                            .apply()
                        runOnUiThread {
                            if (currentScreen == ScreenState.MAP_COCKPIT && ::mapView.isInitialized) {
                                drawCorridorsOnMap()
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                synchronized(corridorSnapInFlight) {
                    corridorSnapInFlight.remove(cacheKey)
                }
            }
        }
    }

    private fun drawCorridorsOnMap() {
        if (!::mapView.isInitialized) return
        corridorOverlays.forEach { mapView.overlays.remove(it) }
        corridorMarkers.forEach { mapView.overlays.remove(it) }
        corridorOverlays.clear()
        corridorMarkers.clear()

        val list = if (TrackingService.loadedCorridors.isNotEmpty()) {
            TrackingService.loadedCorridors
        } else {
            TrackingService.getBuiltInCorridors()
        }

        for (c in list) {
            if (c.isManual || c.isOverpassBranch) continue
            val isThisActive = c.id == TrackingService.currentActiveCorridorId
            val roadPoints = getCachedCorridorRoadPoints(c)
            if (roadPoints == null) {
                fetchAndCacheCorridorRoadShape(c)
            }
            val displayPoints = roadPoints ?: listOf(
                GeoPoint(c.startLat, c.startLon),
                GeoPoint(c.endLat, c.endLon)
            )

            val line = Polyline(mapView).apply {
                setPoints(displayPoints)
                outlinePaint.color = when {
                    isThisActive && TrackingService.isCurrentDanger -> Color.parseColor("#EF4444")
                    isThisActive -> Color.parseColor("#10B981")
                    else -> Color.parseColor("#D99B26")
                }
                outlinePaint.strokeWidth = if (isThisActive) 13f else 8f
                if (!isThisActive) {
                    outlinePaint.pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
                }
                title = c.name
            }
            mapView.overlays.add(line)
            corridorOverlays.add(line)

            val startMark = Marker(mapView).apply {
                position = GeoPoint(c.startLat, c.startLon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = createPinDrawable("#0284C7", "EDS")
                title = "Giriş: ${c.name}"
            }
            mapView.overlays.add(startMark)
            corridorMarkers.add(startMark)
        }
        mapView.invalidate()
    }

    private fun drawSpotCamerasOnMap() {
        if (!::mapView.isInitialized) return
        spotCameraMarkers.forEach { mapView.overlays.remove(it) }
        spotCameraMarkers.clear()

        for (cam in TrackingService.loadedSpotCameras) {
            val isRedLight = cam.type == "RED_LIGHT"
            val m = Marker(mapView).apply {
                position = GeoPoint(cam.lat, cam.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = createPinDrawable(
                    if (isRedLight) "#DC2626" else "#D97706",
                    if (isRedLight) "IŞIK" else "${cam.speedLimit}"
                )
                title = cam.name
                snippet = if (isRedLight) "Kırmızı Işık Kamerası" else "Sabit Radar • Limit: ${cam.speedLimit} km/s"
            }
            mapView.overlays.add(m)
            spotCameraMarkers.add(m)
        }
        mapView.invalidate()
    }

    private fun recenterOnUser() {
        isMapFollowingUser = true
        val loc = TrackingService.lastLocation
        if (loc != null) {
            val gp = GeoPoint(loc.latitude, loc.longitude)
            mapView.controller.animateTo(gp)
            mapView.controller.setZoom(16.2)
        } else {
            startScreenLocationUpdates()
            Toast.makeText(this, "GPS konumu alınıyor...", Toast.LENGTH_SHORT).show()
        }
    }

    private fun performDestinationSearch() {
        val query = etSearchDestination.text.toString().trim()
        if (query.isEmpty()) {
            Toast.makeText(this, "Lütfen gidilecek adresi veya yeri yazın.", Toast.LENGTH_SHORT).show()
            return
        }
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etSearchDestination.windowToken, 0)

        saveToSearchHistory(query)
        btnSearchRoute.isEnabled = false
        btnSearchRoute.text = "..."

        Thread {
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val urlStr = "https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=5&countrycodes=tr"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", "KAUpilot-Navigation/2.5 (Android)")
                    connectTimeout = 9000
                    readTimeout = 9000
                }
                val response = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(response)
                runOnUiThread {
                    btnSearchRoute.isEnabled = true
                    btnSearchRoute.text = "GİT"
                    if (arr.length() == 0) {
                        Toast.makeText(this, "Konum bulunamadı: $query", Toast.LENGTH_SHORT).show()
                    } else if (arr.length() == 1) {
                        val item = arr.getJSONObject(0)
                        val gp = GeoPoint(item.getDouble("lat"), item.getDouble("lon"))
                        val name = item.getString("display_name").substringBefore(",")
                        if (etSearchDestination.hint.toString().contains("Ara durak", ignoreCase = true) && currentDestination != null) {
                            etSearchDestination.hint = "Nereye gitmek istiyorsunuz?"
                            addWaypointAndRecalculate(name, gp)
                        } else {
                            clearWaypoints()
                            setDestinationAndFetchRoute(gp, name)
                        }
                    } else {
                        val names = Array(arr.length()) { idx ->
                            arr.getJSONObject(idx).getString("display_name")
                        }
                        AlertDialog.Builder(this)
                            .setTitle("Konum Seçin")
                            .setItems(names) { _, which ->
                                val item = arr.getJSONObject(which)
                                val gp = GeoPoint(item.getDouble("lat"), item.getDouble("lon"))
                                val name = item.getString("display_name").substringBefore(",")
                                if (etSearchDestination.hint.toString().contains("Ara durak", ignoreCase = true) && currentDestination != null) {
                                    etSearchDestination.hint = "Nereye gitmek istiyorsunuz?"
                                    addWaypointAndRecalculate(name, gp)
                                } else {
                                    clearWaypoints()
                                    setDestinationAndFetchRoute(gp, name)
                                }
                            }
                            .show()
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    btnSearchRoute.isEnabled = true
                    btnSearchRoute.text = "GİT"
                    Toast.makeText(this, "Arama sırasında internet bağlantısı hatası.", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun saveToSearchHistory(query: String) {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(TrackingService.KEY_SEARCH_HISTORY, "[]") ?: "[]")
        val newArr = JSONArray()
        newArr.put(query)
        for (i in 0 until arr.length()) {
            val item = arr.getString(i)
            if (!item.equals(query, ignoreCase = true) && newArr.length() < 15) {
                newArr.put(item)
            }
        }
        prefs.edit().putString(TrackingService.KEY_SEARCH_HISTORY, newArr.toString()).apply()
    }

    private fun showSearchHistoryDialog() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(TrackingService.KEY_SEARCH_HISTORY, "[]") ?: "[]")
        if (arr.length() == 0) {
            Toast.makeText(this, "Henüz arama geçmişi yok.", Toast.LENGTH_SHORT).show()
            return
        }
        val items = Array(arr.length()) { arr.getString(it) }
        AlertDialog.Builder(this)
            .setTitle("Son Aramalar")
            .setItems(items) { _, which ->
                etSearchDestination.setText(items[which])
                performDestinationSearch()
            }
            .setNeutralButton("Geçmişi Temizle") { _, _ ->
                prefs.edit().putString(TrackingService.KEY_SEARCH_HISTORY, "[]").apply()
                Toast.makeText(this, "Arama geçmişi temizlendi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun setDestinationAndFetchRoute(dest: GeoPoint, name: String) {
        currentDestination = dest
        currentDestinationName = name
        etSearchDestination.setText(name)
        btnClearRoute.visibility = View.VISIBLE

        destinationMarker?.let { mapView.overlays.remove(it) }
        destinationMarker = Marker(mapView).apply {
            position = dest
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = createPinDrawable("#EF4444", "HEDEF")
            title = name
        }
        mapView.overlays.add(destinationMarker)
        mapView.invalidate()

        recalculateRouteWithWaypoints()
    }

    private fun clearWaypoints() {
        waypointPoints.clear()
        waypointMarkers.forEach { mapView.overlays.remove(it) }
        waypointMarkers.clear()
        btnSkipWaypoint.visibility = View.GONE
    }

    private fun addWaypointAndRecalculate(name: String, point: GeoPoint) {
        if (currentDestination == null) {
            setDestinationAndFetchRoute(point, name)
            return
        }
        waypointPoints.add(name to point)
        val wpMarker = Marker(mapView).apply {
            position = point
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = createPinDrawable("#0EA5E9", "DURAK")
            title = name
        }
        mapView.overlays.add(wpMarker)
        waypointMarkers.add(wpMarker)
        btnSkipWaypoint.visibility = View.VISIBLE
        recalculateRouteWithWaypoints()
    }

    private fun recalculateRouteWithWaypoints() {
        val dest = currentDestination ?: return
        val start = TrackingService.lastLocation?.let { GeoPoint(it.latitude, it.longitude) }
            ?: GeoPoint(37.9810, 32.5170)
        fetchOsrmRouteMultiPoint(start, waypointPoints.map { it.second }, dest)
    }

    private fun formatEtaClock(durationMinutes: Int): String {
        val cal = Calendar.getInstance().apply {
            add(Calendar.MINUTE, durationMinutes.coerceAtLeast(1))
        }
        return SimpleDateFormat("HH:mm", Locale.US).format(cal.time)
    }

    private fun formatStepDistance(meters: Int): String {
        return if (meters >= 1000) {
            String.format(Locale("tr", "TR"), "%.1f km", meters / 1000.0)
        } else {
            val rounded = ((meters + 5) / 10) * 10
            "${rounded.coerceAtLeast(10)} m"
        }
    }

    private fun updateTurnCardUi(step: RouteStep?, nextStep: RouteStep?, distMeters: Int) {
        if (step == null) {
            tvNavTurnArrow.text = "⬆"
            tvNavTurnDistance.text = ""
            tvNavInstruction.text = "Düz devam edin"
            layoutNextStepPill.visibility = View.GONE
            return
        }
        tvNavTurnArrow.text = step.arrowSymbol
        tvNavTurnDistance.text = formatStepDistance(distMeters)
        tvNavInstruction.text = if (step.streetName.isNotBlank()) {
            "${step.streetName} (${step.instruction})"
        } else {
            step.instruction
        }

        if (nextStep != null) {
            layoutNextStepPill.visibility = View.VISIBLE
            tvNavNextArrow.text = nextStep.arrowSymbol
            tvNavNextStreet.text = nextStep.streetName.ifBlank { nextStep.instruction }
        } else {
            layoutNextStepPill.visibility = View.GONE
        }
    }

    private fun fetchOsrmRouteMultiPoint(start: GeoPoint, waypoints: List<GeoPoint>, end: GeoPoint) {
        layoutNavBanner.visibility = View.VISIBLE
        tvNavTurnArrow.text = "⏳"
        tvNavTurnDistance.text = "..."
        tvNavInstruction.text = "Rota hesaplanıyor..."
        tvNavSummary.text = currentDestinationName
        layoutNextStepPill.visibility = View.GONE

        val allPts = mutableListOf<GeoPoint>().apply {
            add(start)
            addAll(waypoints)
            add(end)
        }
        val coordStr = allPts.joinToString(";") {
            String.format(Locale.US, "%.6f,%.6f", it.longitude, it.latitude)
        }

        Thread {
            isUserRoutePriorityActive = true
            try {
                val resp = fetchOsrmJsonWithFallback(
                    "$coordStr?overview=full&geometries=geojson&steps=true",
                    isUserPriority = true
                )
                if (resp == null) {
                    runOnUiThread {
                        tvNavTurnArrow.text = "⚠️"
                        tvNavTurnDistance.text = "Hata"
                        tvNavInstruction.text = "Rota sunucusu yanıt vermedi"
                        tvNavSummary.text = "Lütfen tekrar GİT tuşuna basın"
                    }
                    return@Thread
                }
                val root = JSONObject(resp)
                val routes = root.getJSONArray("routes")
                if (routes.length() == 0) return@Thread

                val route0 = routes.getJSONObject(0)
                val distKm = route0.getDouble("distance") / 1000.0
                val durMin = (route0.getDouble("duration") / 60.0).toInt().coerceAtLeast(1)

                val coords = route0.getJSONObject("geometry").getJSONArray("coordinates")
                val points = mutableListOf<GeoPoint>()
                for (i in 0 until coords.length()) {
                    val c = coords.getJSONArray(i)
                    points.add(GeoPoint(c.getDouble(1), c.getDouble(0)))
                }

                val parsedSteps = mutableListOf<RouteStep>()
                val legs = route0.getJSONArray("legs")
                for (l in 0 until legs.length()) {
                    val stepsArr = legs.getJSONObject(l).getJSONArray("steps")
                    for (i in 0 until stepsArr.length()) {
                        val s = stepsArr.getJSONObject(i)
                        val maneuver = s.getJSONObject("maneuver")
                        val mLoc = maneuver.getJSONArray("location")
                        val type = maneuver.optString("type", "")
                        val modifier = maneuver.optString("modifier", "")
                        val roadName = s.optString("name", "")
                        val stepDist = s.optDouble("distance", 0.0)
                        val (instr, arrow) = translateManeuverWithArrow(type, modifier, roadName)
                        parsedSteps.add(
                            RouteStep(
                                instruction = instr,
                                streetName = roadName,
                                arrowSymbol = arrow,
                                distanceMeters = stepDist,
                                maneuverLat = mLoc.getDouble(1),
                                maneuverLon = mLoc.getDouble(0)
                            )
                        )
                    }
                }

                runOnUiThread {
                    activeRoutePoints = points
                    routeSteps.clear()
                    routeSteps.addAll(parsedSteps)
                    currentStepIndex = 0
                    totalPlannedDistanceKm = distKm
                    totalPlannedDurationMin = durMin

                    routeLine?.let { mapView.overlays.remove(it) }
                    routeLine = Polyline(mapView).apply {
                        setPoints(points)
                        outlinePaint.color = Color.parseColor("#38BDF8")
                        outlinePaint.strokeWidth = 15f
                    }
                    mapView.overlays.add(routeLine)
                    mapView.invalidate()

                    val etaClock = formatEtaClock(durMin)
                    val estLpg = distKm / 11.0
                    val wpSuffix = if (waypointPoints.isNotEmpty()) " (${waypointPoints.size} duraklı)" else ""

                    updateTurnCardUi(
                        step = parsedSteps.firstOrNull(),
                        nextStep = parsedSteps.getOrNull(1),
                        distMeters = parsedSteps.firstOrNull()?.distanceMeters?.toInt() ?: (distKm * 1000).toInt()
                    )
                    tvNavSummary.text = String.format(
                        Locale("tr", "TR"),
                        "%s%s • %.1f km • Varış %s",
                        currentDestinationName, wpSuffix, distKm, etaClock
                    )

                    tvPreviewTitle.text = "$currentDestinationName$wpSuffix"
                    tvPreviewDurationDist.text = String.format(Locale("tr", "TR"), "%d dk. (%.1f km)", durMin, distKm)
                    tvPreviewEtaAndFuel.text = String.format(
                        Locale("tr", "TR"),
                        "Varış: %s • Tahmini LPG: ~%.2f Lt • En hızlı rota",
                        etaClock, estLpg
                    )

                    tvNavRemainingMin.text = "$durMin dk."
                    tvNavRemainingKmEta.text = String.format(Locale("tr", "TR"), "%.1f km • %s", distKm, etaClock)

                    if (!isNavigating) {
                        layoutNavBanner.visibility = View.GONE
                        layoutRoutePreviewSheet.visibility = View.VISIBLE
                        layoutActiveNavBottomBar.visibility = View.GONE
                        isMapFollowingUser = false
                        mapView.controller.animateTo(end)
                    } else {
                        layoutNavBanner.visibility = View.VISIBLE
                        layoutRoutePreviewSheet.visibility = View.GONE
                        layoutActiveNavBottomBar.visibility = View.VISIBLE
                    }
                    btnSkipWaypoint.visibility = if (waypointPoints.isNotEmpty()) View.VISIBLE else View.GONE
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tvNavTurnArrow.text = "⚠️"
                    tvNavTurnDistance.text = "Hata"
                    tvNavInstruction.text = "Rota çizilemedi"
                    tvNavSummary.text = e.message ?: "Bağlantı hatası"
                }
            } finally {
                isUserRoutePriorityActive = false
            }
        }.start()
    }

    private fun translateManeuverWithArrow(type: String, modifier: String, roadName: String): Pair<String, String> {
        val roadPart = if (roadName.isNotBlank()) " - $roadName" else ""
        return when (type) {
            "depart" -> ("Rotaya başlayın$roadPart" to "⬆")
            "arrive" -> ("Hedefe ulaştınız" to "🏁")
            "roundabout", "rotary" -> ("Döner kavşaktan çıkın$roadPart" to "🔄")
            "turn", "new name", "end of road", "fork", "on ramp", "off ramp" -> {
                when (modifier) {
                    "left" -> ("Sola dönün$roadPart" to "↰")
                    "slight left" -> ("Hafif sola yönelin$roadPart" to "↖")
                    "sharp left" -> ("Keskin sola dönün$roadPart" to "↙")
                    "right" -> ("Sağa dönün$roadPart" to "↱")
                    "slight right" -> ("Hafif sağa yönelin$roadPart" to "↗")
                    "sharp right" -> ("Keskin sağa dönün$roadPart" to "↘")
                    "uturn" -> ("U dönüşü yapın$roadPart" to "↩")
                    else -> ("Düz devam edin$roadPart" to "⬆")
                }
            }
            else -> ("Düz devam edin$roadPart" to "⬆")
        }
    }

    private fun evaluateActiveNavigation(loc: Location) {
        val dest = currentDestination ?: return
        val userGp = GeoPoint(loc.latitude, loc.longitude)

        if (waypointPoints.isNotEmpty()) {
            val nextWp = waypointPoints.first()
            val wpLoc = Location("").apply {
                latitude = nextWp.second.latitude
                longitude = nextWp.second.longitude
            }
            if (loc.distanceTo(wpLoc) <= 55f) {
                waypointPoints.removeAt(0)
                if (waypointMarkers.isNotEmpty()) {
                    mapView.overlays.remove(waypointMarkers.removeAt(0))
                }
                speakGuidance("${nextWp.first} durağına ulaşıldı. Ana hedefe devam ediliyor.")
                recalculateRouteWithWaypoints()
                return
            }
        }

        val destLoc = Location("").apply {
            latitude = dest.latitude
            longitude = dest.longitude
        }
        val remainingMetersTotal = loc.distanceTo(destLoc).toDouble()
        if (remainingMetersTotal <= 45.0) {
            speakGuidance("Hedefinize ulaştınız.")
            Toast.makeText(this, "Hedefe ulaşıldı!", Toast.LENGTH_LONG).show()
            clearNavigationRoute()
            return
        }

        val remainingKm = (remainingMetersTotal / 1000.0).coerceAtLeast(0.1)
        val effectiveSpeedKmh = if (loc.hasSpeed() && loc.speed * 3.6 > 15.0) {
            (loc.speed * 3.6).coerceIn(20.0, 110.0)
        } else {
            55.0
        }
        val remainingMinutes = ((remainingKm / effectiveSpeedKmh) * 60.0).toInt().coerceAtLeast(1)
        val etaClock = formatEtaClock(remainingMinutes)

        tvNavRemainingMin.text = "$remainingMinutes dk."
        tvNavRemainingKmEta.text = String.format(Locale("tr", "TR"), "%.1f km • %s", remainingKm, etaClock)
        tvNavSummary.text = String.format(Locale("tr", "TR"), "%s • Kalan %.1f km • Varış %s", currentDestinationName, remainingKm, etaClock)

        if (activeRoutePoints.size >= 2) {
            var minMeters = Float.MAX_VALUE
            for (pt in activeRoutePoints) {
                val pLoc = Location("").apply {
                    latitude = pt.latitude
                    longitude = pt.longitude
                }
                val d = loc.distanceTo(pLoc)
                if (d < minMeters) minMeters = d
            }
            val now = System.currentTimeMillis()
            if (minMeters > 75f && now - lastRerouteMillis > 12_000L) {
                lastRerouteMillis = now
                speakGuidance("Rotadan çıkıldı, yeni rota hesaplanıyor.")
                recalculateRouteWithWaypoints()
                return
            }
        }

        if (currentStepIndex < routeSteps.size) {
            val step = routeSteps[currentStepIndex]
            val stepLoc = Location("").apply {
                latitude = step.maneuverLat
                longitude = step.maneuverLon
            }
            val distToManeuver = loc.distanceTo(stepLoc).toInt()
            if (distToManeuver <= 35 && currentStepIndex + 1 < routeSteps.size) {
                currentStepIndex++
                val next = routeSteps[currentStepIndex]
                updateTurnCardUi(
                    step = next,
                    nextStep = routeSteps.getOrNull(currentStepIndex + 1),
                    distMeters = next.distanceMeters.toInt()
                )
                speakGuidance(next.instruction)
            } else {
                updateTurnCardUi(
                    step = step,
                    nextStep = routeSteps.getOrNull(currentStepIndex + 1),
                    distMeters = distToManeuver
                )
                if (distToManeuver in 120..220) {
                    speakGuidance("$distToManeuver metre sonra ${step.instruction}")
                }
            }
        }
        mapView.controller.animateTo(userGp)
    }

    private fun speakGuidance(text: String) {
        if (isVoiceMuted || text == lastVoiceHintText) return
        lastVoiceHintText = text
        val intent = Intent(this, TrackingService::class.java).apply {
            action = TrackingService.ACTION_SPEAK
            putExtra("text", text)
        }
        startService(intent)
    }

    private fun clearNavigationRoute() {
        isNavigating = false
        currentDestination = null
        currentDestinationName = ""
        activeRoutePoints = emptyList()
        routeSteps.clear()
        clearWaypoints()
        destinationMarker?.let { mapView.overlays.remove(it) }
        routeLine?.let { mapView.overlays.remove(it) }
        poiMarkers.forEach { mapView.overlays.remove(it) }
        poiMarkers.clear()

        layoutNavBanner.visibility = View.GONE
        layoutNextStepPill.visibility = View.GONE
        layoutRoutePreviewSheet.visibility = View.GONE
        layoutActiveNavBottomBar.visibility = View.VISIBLE
        layoutSearchHeader.visibility = View.VISIBLE
        btnClearRoute.visibility = View.GONE

        etSearchDestination.setText("")
        etSearchDestination.hint = "Nereye gitmek istiyorsunuz?"
        tvNavRemainingMin.text = "Serbest Sürüş"
        tvNavRemainingKmEta.text = "0.0 km • Varış --:--"
        mapView.invalidate()
    }

    private fun searchNearbyStations() {
        val center = TrackingService.lastLocation?.let { GeoPoint(it.latitude, it.longitude) }
            ?: (mapView.mapCenter as? GeoPoint)
            ?: GeoPoint(37.9810, 32.5170)

        Toast.makeText(this, "Yakındaki LPG & Akaryakıt istasyonları aranıyor...", Toast.LENGTH_SHORT).show()

        Thread {
            val stationList = mutableListOf<Triple<String, GeoPoint, Float>>()
            val userLoc = Location("").apply {
                latitude = center.latitude
                longitude = center.longitude
            }

            val query = String.format(
                Locale.US,
                "[out:json][timeout:10];(node[\"amenity\"=\"fuel\"](around:10000,%.5f,%.5f);way[\"amenity\"=\"fuel\"](around:10000,%.5f,%.5f););out center;",
                center.latitude, center.longitude, center.latitude, center.longitude
            )
            val encoded = URLEncoder.encode(query, "UTF-8")
            val overpassMirrors = listOf(
                "https://overpass-api.de/api/interpreter?data=$encoded",
                "https://overpass.kumi.systems/api/interpreter?data=$encoded",
                "https://maps.mail.ru/osm/tools/overpass/api/interpreter?data=$encoded"
            )

            var fetchedOverpass = false
            for (mirrorUrl in overpassMirrors) {
                if (fetchedOverpass) break
                try {
                    val conn = (URL(mirrorUrl).openConnection() as HttpURLConnection).apply {
                        setRequestProperty("User-Agent", "KAUpilot-Navigation/2.5 (Android)")
                        setRequestProperty("Accept", "application/json")
                        connectTimeout = 7000
                        readTimeout = 7000
                    }
                    if (conn.responseCode in 200..299) {
                        val resp = conn.inputStream.bufferedReader().use { it.readText() }
                        val elements = JSONObject(resp).optJSONArray("elements") ?: JSONArray()
                        for (i in 0 until elements.length()) {
                            val el = elements.getJSONObject(i)
                            val lat = if (el.has("lat")) el.getDouble("lat") else el.optJSONObject("center")?.optDouble("lat") ?: continue
                            val lon = if (el.has("lon")) el.getDouble("lon") else el.optJSONObject("center")?.optDouble("lon") ?: continue
                            val tags = el.optJSONObject("tags")
                            val brand = tags?.optString("brand", "")
                                ?.ifBlank { tags.optString("name", "Akaryakıt / LPG İstasyonu") }
                                ?: "Akaryakıt / LPG İstasyonu"
                            val hasLpg = tags?.optString("fuel:lpg", "") == "yes"
                            val label = if (hasLpg) "$brand (LPG)" else brand
                            val sLoc = Location("").apply {
                                latitude = lat
                                longitude = lon
                            }
                            stationList.add(Triple(label, GeoPoint(lat, lon), userLoc.distanceTo(sLoc)))
                        }
                        fetchedOverpass = true
                    }
                } catch (_: Exception) {
                }
            }

            if (stationList.isEmpty()) {
                try {
                    val dLat = 0.12
                    val dLon = 0.15
                    val nomUrl = String.format(
                        Locale.US,
                        "https://nominatim.openstreetmap.org/search?q=%s&format=json&limit=12&bounded=1&viewbox=%.4f,%.4f,%.4f,%.4f",
                        URLEncoder.encode("akaryakıt istasyonu", "UTF-8"),
                        center.longitude - dLon,
                        center.latitude + dLat,
                        center.longitude + dLon,
                        center.latitude - dLat
                    )
                    val conn = (URL(nomUrl).openConnection() as HttpURLConnection).apply {
                        setRequestProperty("User-Agent", "KAUpilot-Navigation/2.5 (Android)")
                        connectTimeout = 8000
                        readTimeout = 8000
                    }
                    if (conn.responseCode in 200..299) {
                        val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
                        for (i in 0 until arr.length()) {
                            val item = arr.getJSONObject(i)
                            val lat = item.getDouble("lat")
                            val lon = item.getDouble("lon")
                            val name = item.optString("display_name", "Akaryakıt / LPG İstasyonu").substringBefore(",")
                            val sLoc = Location("").apply {
                                latitude = lat
                                longitude = lon
                            }
                            stationList.add(Triple(name, GeoPoint(lat, lon), userLoc.distanceTo(sLoc)))
                        }
                    }
                } catch (_: Exception) {
                }
            }

            stationList.sortBy { it.third }

            runOnUiThread {
                poiMarkers.forEach { mapView.overlays.remove(it) }
                poiMarkers.clear()

                if (stationList.isEmpty()) {
                    Toast.makeText(this, "Yakın çevrede istasyon bulunamadı veya harita servisi geçici olarak yoğun.", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }

                for (st in stationList.take(15)) {
                    val m = Marker(mapView).apply {
                        position = st.second
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = createPinDrawable("#D99B26", "LPG")
                        title = st.first
                        snippet = String.format(Locale.US, "Mesafe: %.1f km • Rota için dokunun", st.third / 1000f)
                        setOnMarkerClickListener { marker, _ ->
                            showStationActionDialog(marker.title ?: "İstasyon", marker.position)
                            true
                        }
                    }
                    mapView.overlays.add(m)
                    poiMarkers.add(m)
                }
                mapView.invalidate()

                val topItems = stationList.take(10).map {
                    String.format(Locale.US, "%s (%.1f km)", it.first, it.third / 1000f)
                }.toTypedArray()

                AlertDialog.Builder(this)
                    .setTitle("⛽ Yakındaki İstasyonlar (${stationList.size})")
                    .setItems(topItems) { _, which ->
                        val chosen = stationList[which]
                        showStationActionDialog(chosen.first, chosen.second)
                    }
                    .setNegativeButton("Haritada Gör", null)
                    .show()
            }
        }.start()
    }

    private fun showStationActionDialog(stationName: String, point: GeoPoint) {
        if (currentDestination != null) {
            val choices = arrayOf(
                "➕ Mevcut Rotaya Ara Durak Olarak Ekle",
                "🎯 Ana Hedef Olarak Ayarla"
            )
            AlertDialog.Builder(this)
                .setTitle(stationName)
                .setItems(choices) { _, which ->
                    if (which == 0) {
                        addWaypointAndRecalculate(stationName, point)
                    } else {
                        clearWaypoints()
                        setDestinationAndFetchRoute(point, stationName)
                    }
                }
                .setNegativeButton("İptal", null)
                .show()
        } else {
            setDestinationAndFetchRoute(point, stationName)
        }
    }

    private fun showQuickFuelStopDialog() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val tank = prefs.getFloat(TrackingService.KEY_LPG_TANK_LITERS, 32.0f).toDouble()
        val rem = prefs.getFloat(TrackingService.KEY_LPG_REMAINING_LITERS, 26.0f).toDouble()

        val options = arrayOf(
            "⛽ Depoyu Fulledim (${String.format(Locale.US, "%.1f", tank)} Lt)",
            "➕ Aldığım Litreyi Gir",
            "🔍 Yakındaki LPG İstasyonlarını Bul"
        )
        AlertDialog.Builder(this)
            .setTitle(String.format(Locale.US, "LPG Yakıt (Kalan: %.1f Lt)", rem))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        prefs.edit()
                            .putFloat(TrackingService.KEY_LPG_REMAINING_LITERS, tank.toFloat())
                            .putBoolean(TrackingService.KEY_LPG_LOW_WARNED, false)
                            .apply()
                        sendServiceAction(TrackingService.ACTION_RELOAD_LPG)
                        refreshLpgSubtitle()
                        Toast.makeText(this, "Depo fullendi (${tank} Lt).", Toast.LENGTH_SHORT).show()
                    }
                    1 -> showAddLpgLitersDialog()
                    2 -> searchNearbyStations()
                }
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun showAddLpgLitersDialog() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val tank = prefs.getFloat(TrackingService.KEY_LPG_TANK_LITERS, 32.0f).toDouble()
        val rem = prefs.getFloat(TrackingService.KEY_LPG_REMAINING_LITERS, 26.0f).toDouble()

        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "Örn: 15.5"
        }
        AlertDialog.Builder(this)
            .setTitle("Alınan LPG Miktarı (Litre)")
            .setView(input)
            .setPositiveButton("Ekle") { _, _ ->
                val added = input.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
                if (added > 0.0) {
                    val updated = (rem + added).coerceAtMost(tank)
                    prefs.edit()
                        .putFloat(TrackingService.KEY_LPG_REMAINING_LITERS, updated.toFloat())
                        .putBoolean(TrackingService.KEY_LPG_LOW_WARNED, false)
                        .apply()
                    sendServiceAction(TrackingService.ACTION_RELOAD_LPG)
                    refreshLpgSubtitle()
                    Toast.makeText(this, String.format(Locale.US, "Yeni LPG seviyesi: %.1f Lt", updated), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showLpgManagerDialog() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val tank = prefs.getFloat(TrackingService.KEY_LPG_TANK_LITERS, 32.0f).toDouble()
        val rem = prefs.getFloat(TrackingService.KEY_LPG_REMAINING_LITERS, 26.0f).toDouble()
        val warnKm = prefs.getInt(TrackingService.KEY_LPG_WARN_KM, 40)

        val cityKm = (rem * TrackingService.LPG_CITY_KM_PER_LITER).toInt()
        val highwayKm = (rem * TrackingService.LPG_HIGHWAY_KM_PER_LITER).toInt()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }

        val tvInfo = TextView(this).apply {
            text = String.format(
                Locale.US,
                "Mevcut Yakıt: %.1f / %.1f Lt\n• Şehir İçi Menzil (10 km/Lt): ~%d km\n• Şehir Dışı Menzil (12 km/Lt): ~%d km",
                rem, tank, cityKm, highwayKm
            )
            textSize = 14f
        }
        layout.addView(tvInfo)

        val etTank = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "Depo Hacmi (Lt)"
            setText(String.format(Locale.US, "%.1f", tank))
        }
        val etRem = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "Kalan Yakıt (Lt)"
            setText(String.format(Locale.US, "%.1f", rem))
        }
        val etWarn = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Düşük Yakıt Uyarı Eşiği (km)"
            setText("$warnKm")
        }

        layout.addView(TextView(this).apply { text = "\nDepo Hacmi (Litre):" })
        layout.addView(etTank)
        layout.addView(TextView(this).apply { text = "Kalan LPG (Litre):" })
        layout.addView(etRem)
        layout.addView(TextView(this).apply { text = "Uyarı Eşiği (Kalan km):" })
        layout.addView(etWarn)

        AlertDialog.Builder(this)
            .setTitle("🔥 LPG Menzil & Depo Takibi")
            .setView(layout)
            .setPositiveButton("Kaydet") { _, _ ->
                val newTank = (etTank.text.toString().replace(",", ".").toDoubleOrNull() ?: 32.0).coerceIn(10.0, 120.0)
                val newRem = (etRem.text.toString().replace(",", ".").toDoubleOrNull() ?: rem).coerceIn(0.0, newTank)
                val newWarn = (etWarn.text.toString().toIntOrNull() ?: 40).coerceIn(10, 150)
                prefs.edit()
                    .putFloat(TrackingService.KEY_LPG_TANK_LITERS, newTank.toFloat())
                    .putFloat(TrackingService.KEY_LPG_REMAINING_LITERS, newRem.toFloat())
                    .putInt(TrackingService.KEY_LPG_WARN_KM, newWarn)
                    .putBoolean(TrackingService.KEY_LPG_LOW_WARNED, false)
                    .apply()
                sendServiceAction(TrackingService.ACTION_RELOAD_LPG)
                refreshLpgSubtitle()
                Toast.makeText(this, "LPG ayarları kaydedildi.", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Depoyu Fulle") { _, _ ->
                val newTank = (etTank.text.toString().replace(",", ".").toDoubleOrNull() ?: 32.0).coerceIn(10.0, 120.0)
                prefs.edit()
                    .putFloat(TrackingService.KEY_LPG_TANK_LITERS, newTank.toFloat())
                    .putFloat(TrackingService.KEY_LPG_REMAINING_LITERS, newTank.toFloat())
                    .putBoolean(TrackingService.KEY_LPG_LOW_WARNED, false)
                    .apply()
                sendServiceAction(TrackingService.ACTION_RELOAD_LPG)
                refreshLpgSubtitle()
                Toast.makeText(this, "Depo fullendi (${newTank} Lt).", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showVehiclePickerDialog() {
        val types = arrayOf("otomobil", "kamyonet", "otobus", "kamyon", "motosiklet")
        val names = arrayOf(
            "Otomobil (82 / 110 km/s)",
            "Kamyonet / Panelvan (70 / 90 km/s)",
            "Otobüs / Minibüs (70 / 90 km/s)",
            "Kamyon / Çekici (60 / 85 km/s)",
            "Motosiklet (82 / 100 km/s)"
        )
        val currentIdx = types.indexOf(TrackingService.currentVehicleType).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("Araç Sınıfı Seçin")
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                val selected = types[which]
                TrackingService.currentVehicleType = selected
                getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString(TrackingService.KEY_VEHICLE_TYPE, selected).apply()
                refreshVehicleDisplay()
                val intent = Intent(this, TrackingService::class.java).apply {
                    action = TrackingService.ACTION_SET_VEHICLE
                    putExtra("vehicleType", selected)
                }
                startService(intent)
                dialog.dismiss()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showSingleTripDetailDialog(obj: JSONObject) {
        val df = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))
        val dateStr = df.format(Date(obj.optLong("timestamp", 0L)))
        val dist = obj.optDouble("distanceKm", 0.0)
        val city = obj.optDouble("cityKm", 0.0)
        val highway = obj.optDouble("highwayKm", 0.0)
        val avg = obj.optInt("avgSpeed", 0)
        val maxS = obj.optInt("maxSpeed", 0)
        val viol = obj.optInt("violations", 0)
        val lpgUsed = obj.optDouble("lpgUsedLiters", dist / 10.8)
        val durSec = obj.optLong("durationMs", 0L) / 1000L
        val movSec = obj.optLong("movingMs", 0L) / 1000L
        val stopSec = obj.optLong("stoppedMs", 0L) / 1000L

        val summary = String.format(
            Locale.US,
            "Tarih: %s\nToplam Mesafe: %.2f km\n• Şehir İçi: %.2f km\n• Şehir Dışı: %.2f km\n\nOrtalama Hız: %d km/s\nMaksimum Hız: %d km/s\nTahmini LPG Tüketimi: %.2f Lt\nEDS İhlal Sayısı: %d\n\nToplam Süre: %d dk %d sn\nAktif Sürüş: %d dk %d sn\nDuraklama: %d dk %d sn",
            dateStr, dist, city, highway, avg, maxS, lpgUsed, viol,
            durSec / 60, durSec % 60, movSec / 60, movSec % 60, stopSec / 60, stopSec % 60
        )

        AlertDialog.Builder(this)
            .setTitle("Sürüş Raporu Özeti")
            .setMessage(summary)
            .setPositiveButton("Rotayı Haritada Göster") { _, _ ->
                val ptsArr = obj.optJSONArray("points")
                if (ptsArr != null && ptsArr.length() >= 2) {
                    val pts = mutableListOf<GeoPoint>()
                    for (i in 0 until ptsArr.length()) {
                        val p = ptsArr.getJSONArray(i)
                        pts.add(GeoPoint(p.getDouble(0), p.getDouble(1)))
                    }
                    switchScreen(ScreenState.MAP_COCKPIT)
                    isMapFollowingUser = false
                    routeLine?.let { mapView.overlays.remove(it) }
                    routeLine = Polyline(mapView).apply {
                        setPoints(pts)
                        outlinePaint.color = Color.parseColor("#D99B26")
                        outlinePaint.strokeWidth = 12f
                    }
                    mapView.overlays.add(routeLine)
                    mapView.controller.animateTo(pts.first())
                    mapView.controller.setZoom(14.5)
                    mapView.invalidate()
                } else {
                    Toast.makeText(this, "Bu sürüş için yeterli GPS izi bulunamadı.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun restoreLiveRecordingState() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        liveRecordStartTime = prefs.getLong(TrackingService.KEY_LIVE_REC_START_TIME, 0L)
        if (liveRecordStartTime > 0L) {
            isLiveRecordingCorridor = true
            liveRecordStartLat = Double.fromBits(prefs.getLong(TrackingService.KEY_LIVE_REC_START_LAT, 0L))
            liveRecordStartLon = Double.fromBits(prefs.getLong(TrackingService.KEY_LIVE_REC_START_LON, 0L))
        }
    }

    private fun saveLiveRecordingState() {
        getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(TrackingService.KEY_LIVE_REC_START_TIME, liveRecordStartTime)
            .putLong(TrackingService.KEY_LIVE_REC_START_LAT, liveRecordStartLat.toBits())
            .putLong(TrackingService.KEY_LIVE_REC_START_LON, liveRecordStartLon.toBits())
            .apply()
    }

    private fun showRoutinesDialog() {
        val list = if (TrackingService.loadedCorridors.isNotEmpty()) {
            TrackingService.loadedCorridors
        } else {
            TrackingService.getBuiltInCorridors()
        }
        val camCount = TrackingService.loadedSpotCameras.size
        val names = list.map {
            val lim = it.limits[TrackingService.currentVehicleType] ?: it.limits["otomobil"] ?: 82
            "${it.name}\n(${String.format(Locale.US, "%.2f", it.distanceKm)} km • Sınır: $lim km/s)"
        }.toTypedArray()

        val liveRecBtnText = if (isLiveRecordingCorridor) {
            "⏹ EDS Bitişini İşaretle ve Kaydet"
        } else {
            "🔴 Canlı EDS Koridoru Kaydet"
        }

        AlertDialog.Builder(this)
            .setTitle("EDS Koridorları (${list.size}) & Kameralar ($camCount)")
            .setItems(names) { _, which ->
                val chosen = list[which]
                switchScreen(ScreenState.MAP_COCKPIT)
                isMapFollowingUser = false
                mapView.controller.animateTo(GeoPoint(chosen.startLat, chosen.startLon))
                mapView.controller.setZoom(15.5)
            }
            .setPositiveButton(liveRecBtnText) { _, _ ->
                handleLiveCorridorRecording()
            }
            .setNeutralButton("➕ Yeni Ekle") { _, _ ->
                showAddCustomEntryDialog()
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun handleLiveCorridorRecording() {
        val loc = TrackingService.lastLocation
        if (loc == null) {
            Toast.makeText(this, "GPS konumu henüz alınamadı, önce sürüş takibini başlatın.", Toast.LENGTH_LONG).show()
            return
        }
        if (!isLiveRecordingCorridor) {
            isLiveRecordingCorridor = true
            liveRecordStartLat = loc.latitude
            liveRecordStartLon = loc.longitude
            liveRecordStartTime = System.currentTimeMillis()
            saveLiveRecordingState()
            Toast.makeText(
                this,
                "EDS Giriş noktası kaydedildi! Koridor bitiş tabelasına gelince tekrar dokunun.",
                Toast.LENGTH_LONG
            ).show()
        } else {
            val startLoc = Location("").apply {
                latitude = liveRecordStartLat
                longitude = liveRecordStartLon
            }
            val measuredKm = (startLoc.distanceTo(loc) / 1000.0).coerceAtLeast(0.10)
            isLiveRecordingCorridor = false
            liveRecordStartTime = 0L
            saveLiveRecordingState()
            showFinalizeRecordedCorridorDialog(
                startLat = startLoc.latitude,
                startLon = startLoc.longitude,
                endLat = loc.latitude,
                endLon = loc.longitude,
                measuredKm = measuredKm
            )
        }
    }

    private fun showFinalizeRecordedCorridorDialog(
        startLat: Double,
        startLon: Double,
        endLat: Double,
        endLon: Double,
        measuredKm: Double
    ) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etName = EditText(this).apply { hint = "Koridor Adı (Örn: Yeni EDS Yönü)" }
        val etDist = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(String.format(Locale.US, "%.2f", measuredKm))
        }
        val etLimit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("82")
        }
        layout.addView(TextView(this).apply { text = "Koridor Adı:" })
        layout.addView(etName)
        layout.addView(TextView(this).apply { text = "Ölçülen Mesafe (km):" })
        layout.addView(etDist)
        layout.addView(TextView(this).apply { text = "Hız Sınırı (km/s):" })
        layout.addView(etLimit)

        AlertDialog.Builder(this)
            .setTitle("Yeni EDS Koridorunu Kaydet")
            .setView(layout)
            .setPositiveButton("Kaydet") { _, _ ->
                val name = etName.text.toString().trim().ifEmpty { "Canlı Kayıt EDS" }
                val distKm = etDist.text.toString().replace(",", ".").toDoubleOrNull() ?: measuredKm
                val lim = etLimit.text.toString().toIntOrNull() ?: 82

                val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                val arr = JSONArray(prefs.getString(TrackingService.KEY_CUSTOM_CORRIDORS, "[]") ?: "[]")
                val limitsObj = JSONObject().apply {
                    put("otomobil", lim)
                    put("kamyonet", (lim - 12).coerceAtLeast(50))
                    put("otobus", (lim - 12).coerceAtLeast(50))
                    put("kamyon", (lim - 20).coerceAtLeast(50))
                    put("motosiklet", lim)
                }
                val newObj = JSONObject().apply {
                    put("id", "live_corridor_${System.currentTimeMillis()}")
                    put("name", name)
                    put("startLat", startLat)
                    put("startLon", startLon)
                    put("endLat", endLat)
                    put("endLon", endLon)
                    put("distanceKm", distKm)
                    put("limits", limitsObj)
                }
                arr.put(newObj)
                prefs.edit().putString(TrackingService.KEY_CUSTOM_CORRIDORS, arr.toString()).apply()
                sendServiceAction(TrackingService.ACTION_RELOAD_CORRIDORS)
                drawCorridorsOnMap()
                Toast.makeText(this, "$name koridoru kaydedildi!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showAddCustomEntryDialog() {
        val options = arrayOf(
            "📡 Sabit Radar Ekle (Bulunduğum Konuma)",
            "🚦 Kırmızı Işık Kamerası Ekle (Bulunduğum Konuma)",
            "⏱ Manuel EDS Koridoru Başlat (Mesafe & Hız Gir)"
        )
        AlertDialog.Builder(this)
            .setTitle("Yeni Kamera / EDS Ekle")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showAddSpotCameraDialog("RADAR")
                    1 -> showAddSpotCameraDialog("RED_LIGHT")
                    2 -> showManualCorridorDialog()
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showAddSpotCameraDialog(type: String) {
        val loc = TrackingService.lastLocation
        if (loc == null) {
            Toast.makeText(this, "GPS konumu bekleniyor, önce sürüş takibini başlatın.", Toast.LENGTH_LONG).show()
            return
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etName = EditText(this).apply {
            hint = if (type == "RED_LIGHT") "Örn: Otogar Kavşağı Işık Kamerası" else "Örn: Çevre Yolu Sabit Radar"
        }
        val etLimit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Hız Sınırı (km/s)"
            setText(if (type == "RED_LIGHT") "50" else "70")
        }
        layout.addView(TextView(this).apply { text = "Kamera Adı:" })
        layout.addView(etName)
        if (type == "RADAR") {
            layout.addView(TextView(this).apply { text = "Hız Sınırı (km/s):" })
            layout.addView(etLimit)
        }

        AlertDialog.Builder(this)
            .setTitle(if (type == "RED_LIGHT") "🚦 Kırmızı Işık Kamerası" else "📡 Sabit Radar")
            .setView(layout)
            .setPositiveButton("Kaydet") { _, _ ->
                val name = etName.text.toString().trim().ifEmpty {
                    if (type == "RED_LIGHT") "Kırmızı Işık Kamerası" else "Sabit Radar"
                }
                val limit = etLimit.text.toString().toIntOrNull() ?: 70
                val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                val arr = JSONArray(prefs.getString(TrackingService.KEY_SPOT_CAMERAS, "[]") ?: "[]")
                arr.put(JSONObject().apply {
                    put("id", "cam_${System.currentTimeMillis()}")
                    put("name", name)
                    put("type", type)
                    put("lat", loc.latitude)
                    put("lon", loc.longitude)
                    put("speedLimit", limit)
                    put("bearing", if (loc.hasBearing()) loc.bearing.toDouble() else -1.0)
                })
                prefs.edit().putString(TrackingService.KEY_SPOT_CAMERAS, arr.toString()).apply()
                sendServiceAction(TrackingService.ACTION_RELOAD_CORRIDORS)
                drawSpotCamerasOnMap()
                Toast.makeText(this, "$name haritaya eklendi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showManualCorridorDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etDist = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "Koridor Mesafesi (km)"
        }
        val etLimit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Hız Sınırı (km/s)"
            setText("82")
        }
        layout.addView(etDist)
        layout.addView(etLimit)

        AlertDialog.Builder(this)
            .setTitle("Manuel EDS Koridoru Başlat")
            .setView(layout)
            .setPositiveButton("Başlat") { _, _ ->
                val dist = etDist.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
                val limit = etLimit.text.toString().toIntOrNull() ?: 82
                if (dist > 0.05 && limit > 10) {
                    val intent = Intent(this, TrackingService::class.java).apply {
                        action = TrackingService.ACTION_START_MANUAL
                        putExtra("distanceKm", dist)
                        putExtra("limitKmh", limit)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(intent)
                    } else {
                        startService(intent)
                    }
                    switchScreen(ScreenState.DASHBOARD)
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showSavedPlansDialog() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("saved_routes", "[]") ?: "[]"
        val arr = JSONArray(raw)

        val names = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            names.add("📌 " + arr.getJSONObject(i).getString("name"))
        }

        AlertDialog.Builder(this)
            .setTitle("Kayıtlı Rotalarım")
            .setItems(names.toTypedArray()) { _, which ->
                val obj = arr.getJSONObject(which)
                val gp = GeoPoint(obj.getDouble("lat"), obj.getDouble("lon"))
                val name = obj.getString("name")
                switchScreen(ScreenState.MAP_COCKPIT)
                clearWaypoints()
                setDestinationAndFetchRoute(gp, name)
            }
            .setPositiveButton("Mevcut Hedefi Kaydet") { _, _ ->
                val dest = currentDestination
                if (dest == null) {
                    Toast.makeText(this, "Önce haritada bir hedef belirleyin.", Toast.LENGTH_SHORT).show()
                } else {
                    promptSavePlanWithPoint(currentDestinationName, dest)
                }
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun promptSavePlanWithPoint(defaultName: String, point: GeoPoint) {
        val input = EditText(this).apply {
            setText(defaultName)
            hint = "Rota Adı"
        }
        AlertDialog.Builder(this)
            .setTitle("Rotayı Kaydet")
            .setView(input)
            .setPositiveButton("Kaydet") { _, _ ->
                val planName = input.text.toString().trim().ifEmpty { "Favori Konum" }
                val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
                val arr = JSONArray(prefs.getString("saved_routes", "[]") ?: "[]")
                arr.put(JSONObject().apply {
                    put("name", planName)
                    put("lat", point.latitude)
                    put("lon", point.longitude)
                })
                prefs.edit().putString("saved_routes", arr.toString()).apply()
                Toast.makeText(this, "$planName kaydedildi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun buildBackupJsonString(): String {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        return JSONObject().apply {
            put("app", "KAUpilot")
            put("saved_routes", JSONArray(prefs.getString("saved_routes", "[]") ?: "[]"))
            put("trip_history", JSONArray(prefs.getString(TrackingService.KEY_TRIP_HISTORY, "[]") ?: "[]"))
            put("custom_corridors", JSONArray(prefs.getString(TrackingService.KEY_CUSTOM_CORRIDORS, "[]") ?: "[]"))
            put("spot_cameras", JSONArray(prefs.getString(TrackingService.KEY_SPOT_CAMERAS, "[]") ?: "[]"))
            put("safety_margin", prefs.getInt(TrackingService.KEY_SAFETY_MARGIN, 4))
            put("vehicle_type", prefs.getString(TrackingService.KEY_VEHICLE_TYPE, "otomobil"))
            put("lpg_tank", prefs.getFloat(TrackingService.KEY_LPG_TANK_LITERS, 32.0f).toDouble())
            put("lpg_rem", prefs.getFloat(TrackingService.KEY_LPG_REMAINING_LITERS, 26.0f).toDouble())
            put("driver_name", prefs.getString("driver_name", "Sadık Uyanık"))
            put("driver_vehicle_label", prefs.getString("driver_vehicle_label", "Fiat Tempra 1.6 SX"))
        }.toString(2)
    }

    private fun extractFirstMatchingArray(root: JSONObject, keys: List<String>): JSONArray? {
        for (k in keys) {
            val direct = root.optJSONArray(k)
            if (direct != null) return direct
        }
        val nestedKeys = root.keys()
        while (nestedKeys.hasNext()) {
            val childKey = nestedKeys.next()
            val childObj = root.optJSONObject(childKey)
            if (childObj != null) {
                val found = extractFirstMatchingArray(childObj, keys)
                if (found != null) return found
            }
        }
        return null
    }

    private fun restoreFromRawJsonText(rawText: String) {
        try {
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) {
                throw IllegalArgumentException("Boş metin girildi")
            }
            val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
            val ed = prefs.edit()
            var restoredSections = 0
            var restoredTripsCount = 0

            if (trimmed.startsWith("[")) {
                val endArr = trimmed.lastIndexOf(']')
                if (endArr <= 0) throw IllegalArgumentException("Geçersiz JSON dizisi")
                val arr = JSONArray(trimmed.substring(0, endArr + 1))
                if (arr.length() > 0) {
                    val first = arr.getJSONObject(0)
                    when {
                        first.has("startLat") -> {
                            ed.putString(TrackingService.KEY_CUSTOM_CORRIDORS, arr.toString())
                            restoredSections++
                        }
                        first.has("distanceKm") || first.has("distance") || first.has("avgSpeed") -> {
                            val normalized = JSONArray()
                            for (i in 0 until arr.length()) {
                                val item = arr.optJSONObject(i) ?: continue
                                normalized.put(normalizeTripObject(item, i))
                            }
                            ed.putString(TrackingService.KEY_TRIP_HISTORY, normalized.toString())
                            restoredTripsCount = normalized.length()
                            restoredSections++
                        }
                        first.has("lat") && first.has("speedLimit") -> {
                            ed.putString(TrackingService.KEY_SPOT_CAMERAS, arr.toString())
                            restoredSections++
                        }
                        first.has("lat") -> {
                            ed.putString("saved_routes", arr.toString())
                            restoredSections++
                        }
                    }
                }
            } else {
                val startIdx = trimmed.indexOf('{')
                val endIdx = trimmed.lastIndexOf('}')
                if (startIdx == -1 || endIdx == -1 || endIdx <= startIdx) {
                    throw IllegalArgumentException("JSON süslü parantezleri bulunamadı")
                }
                val obj = JSONObject(trimmed.substring(startIdx, endIdx + 1))

                val routesArr = extractFirstMatchingArray(obj, listOf("saved_routes", "routes", "favorites"))
                if (routesArr != null) {
                    ed.putString("saved_routes", routesArr.toString())
                    restoredSections++
                }

                val historyArr = extractFirstMatchingArray(
                    obj,
                    listOf("trip_history", "history", "trips", "saved_trips", "surus_gecmisi", "tripHistory", "logs")
                )
                if (historyArr != null) {
                    val normalized = JSONArray()
                    for (i in 0 until historyArr.length()) {
                        val item = historyArr.optJSONObject(i) ?: continue
                        normalized.put(normalizeTripObject(item, i))
                    }
                    ed.putString(TrackingService.KEY_TRIP_HISTORY, normalized.toString())
                    restoredTripsCount = normalized.length()
                    restoredSections++
                }

                val corridorsArr = extractFirstMatchingArray(
                    obj,
                    listOf("custom_corridors", "corridors", "customCorridors", "eds_corridors")
                )
                if (corridorsArr != null) {
                    ed.putString(TrackingService.KEY_CUSTOM_CORRIDORS, corridorsArr.toString())
                    restoredSections++
                }

                val camerasArr = extractFirstMatchingArray(
                    obj,
                    listOf("spot_cameras", "cameras", "spotCameras")
                )
                if (camerasArr != null) {
                    ed.putString(TrackingService.KEY_SPOT_CAMERAS, camerasArr.toString())
                    restoredSections++
                }

                if (obj.has("safety_margin") || obj.has("safetyMargin")) {
                    val m = obj.optInt("safety_margin", obj.optInt("safetyMargin", 4))
                    ed.putInt(TrackingService.KEY_SAFETY_MARGIN, m)
                    restoredSections++
                }

                val vt = obj.optString("vehicle_type", obj.optString("vehicleType", ""))
                if (vt.isNotBlank()) {
                    ed.putString(TrackingService.KEY_VEHICLE_TYPE, vt)
                    TrackingService.currentVehicleType = vt
                    restoredSections++
                }

                if (obj.has("lpg_tank") || obj.has("lpgTank")) {
                    val t = obj.optDouble("lpg_tank", obj.optDouble("lpgTank", 32.0)).toFloat()
                    ed.putFloat(TrackingService.KEY_LPG_TANK_LITERS, t)
                    restoredSections++
                }

                if (obj.has("lpg_rem") || obj.has("lpgRemaining")) {
                    val r = obj.optDouble("lpg_rem", obj.optDouble("lpgRemaining", 26.0)).toFloat()
                    ed.putFloat(TrackingService.KEY_LPG_REMAINING_LITERS, r)
                    restoredSections++
                }

                if (obj.has("driver_name")) {
                    ed.putString("driver_name", obj.optString("driver_name", "Sadık Uyanık"))
                }
                if (obj.has("driver_vehicle_label")) {
                    ed.putString("driver_vehicle_label", obj.optString("driver_vehicle_label", "Fiat Tempra 1.6 SX"))
                }
            }

            if (restoredSections == 0) {
                throw IllegalArgumentException("Yedek dosyasında tanınan veri bulunamadı")
            }

            historyFilterMode = "ALL"
            tvHistoryFilterLabel.text = "Tarih filtrele"

            ed.apply()
            sendServiceAction(TrackingService.ACTION_RELOAD_CORRIDORS)
            sendServiceAction(TrackingService.ACTION_RELOAD_LPG)
            refreshVehicleDisplay()
            refreshLpgSubtitle()
            refreshHistoryScreen()
            drawCorridorsOnMap()
            drawSpotCamerasOnMap()
            Toast.makeText(
                this,
                "Yedek yüklendi ($restoredSections bölüm • $restoredTripsCount sürüş kaydı)!",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Geri yükleme hatası: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showBackupRestoreDialog() {
        val options = arrayOf(
            "💾 .json Dosyası Olarak Kaydet",
            "📂 .json Dosyasından Geri Yükle",
            "📋 Yedek JSON'u Panoya Kopyala",
            "📤 Yedek Oluştur ve Paylaş (WhatsApp / Drive)",
            "📝 Yedek Metnini Yapıştır ve Geri Yükle"
        )
        AlertDialog.Builder(this)
            .setTitle("Yedekleme ve Geri Yükleme")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                        exportBackupFileLauncher.launch("KAUpilot_yedek_$stamp.json")
                    }
                    1 -> {
                        importBackupFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                    2 -> {
                        val backup = buildBackupJsonString()
                        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("KAUpilot Backup", backup))
                        Toast.makeText(this, "Yedek JSON panoya kopyalandı (${backup.length} karakter).", Toast.LENGTH_LONG).show()
                    }
                    3 -> {
                        val backup = buildBackupJsonString()
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "KAUpilot Yedek Dosyası")
                            putExtra(Intent.EXTRA_TEXT, backup)
                        }
                        startActivity(Intent.createChooser(shareIntent, "KAUpilot Yedeğini Paylaş"))
                    }
                    4 -> {
                        val container = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(40, 20, 40, 10)
                        }
                        val input = EditText(this).apply {
                            hint = "Yedek JSON metnini buraya yapıştırın..."
                            isSingleLine = false
                            minLines = 6
                            maxLines = 12
                            gravity = Gravity.TOP or Gravity.START
                            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        }
                        val btnPaste = TextView(this).apply {
                            text = "📋 Panodan Otomatik Yapıştır"
                            setTextColor(Color.parseColor("#D99B26"))
                            textSize = 13f
                            setTypeface(null, Typeface.BOLD)
                            setPadding(0, 12, 0, 16)
                            setOnClickListener {
                                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val pasted = cb.primaryClip?.getItemAt(0)?.coerceToText(this@MainActivity)?.toString() ?: ""
                                if (pasted.isNotBlank()) {
                                    input.setText(pasted)
                                    Toast.makeText(this@MainActivity, "Panodan yapıştırıldı.", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(this@MainActivity, "Panoda metin bulunamadı.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        container.addView(btnPaste)
                        container.addView(input)

                        AlertDialog.Builder(this)
                            .setTitle("Yedeği Geri Yükle")
                            .setView(container)
                            .setPositiveButton("Yükle") { _, _ ->
                                restoreFromRawJsonText(input.text.toString())
                            }
                            .setNegativeButton("İptal", null)
                            .show()
                    }
                }
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun showPreferencesDialog() {
        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val currentMargin = prefs.getInt(TrackingService.KEY_SAFETY_MARGIN, 4)
        val btEnabled = prefs.getBoolean(TrackingService.KEY_BT_AUTO_ENABLED, false)
        val btDevice = prefs.getString(TrackingService.KEY_BT_AUTO_DEVICE, "") ?: ""

        val btStatus = if (btEnabled && btDevice.isNotBlank()) "Açık ($btDevice)" else "Kapalı"
        val items = arrayOf(
            "👤 Sürücü & Araç Profili Düzenle",
            "🛡️ Hız Emniyet Payı: $currentMargin km/s",
            "🔊 Sesli Uyarılar: ${if (isVoiceMuted) "Kapalı" else "Açık"}",
            "🗣️ Sesli Uyarıyı Test Et (Deneme)",
            "📻 Oto Teyp Bluetooth Otomatik Başlat: $btStatus",
            "🚘 Araç Sınıfını Değiştir (${getVehicleDisplayName(TrackingService.currentVehicleType)})"
        )

        AlertDialog.Builder(this)
            .setTitle("Tercihler & Ayarlar")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showDriverProfileDialog()
                    1 -> {
                        val margins = arrayOf("0 km/s (Tam Limit)", "2 km/s", "4 km/s (Önerilen)", "6 km/s", "8 km/s", "10 km/s")
                        val values = intArrayOf(0, 2, 4, 6, 8, 10)
                        AlertDialog.Builder(this)
                            .setTitle("Emniyet Payı Seçin")
                            .setItems(margins) { _, mIdx ->
                                prefs.edit().putInt(TrackingService.KEY_SAFETY_MARGIN, values[mIdx]).apply()
                                Toast.makeText(this, "Emniyet payı ${values[mIdx]} km/s olarak ayarlandı.", Toast.LENGTH_SHORT).show()
                            }
                            .show()
                    }
                    2 -> {
                        isVoiceMuted = !isVoiceMuted
                        prefs.edit().putBoolean(TrackingService.KEY_VOICE_ENABLED, !isVoiceMuted).apply()
                        btnMapVoiceToggle.text = if (isVoiceMuted) "🔇" else "🔊"
                        Toast.makeText(this, if (isVoiceMuted) "Ses kapatıldı" else "Ses açıldı", Toast.LENGTH_SHORT).show()
                    }
                    3 -> triggerVoiceTest()
                    4 -> showBluetoothAutoStartDialog()
                    5 -> showVehiclePickerDialog()
                }
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun showBluetoothAutoStartDialog() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
            return
        }

        val prefs = getSharedPreferences(TrackingService.PREFS_NAME, Context.MODE_PRIVATE)
        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter
        val pairedNames = try {
            adapter?.bondedDevices?.mapNotNull { it.name }?.distinct()?.toMutableList() ?: mutableListOf()
        } catch (_: SecurityException) {
            mutableListOf()
        }

        pairedNames.add(0, "❌ Otomatik Başlatmayı Kapat")

        AlertDialog.Builder(this)
            .setTitle("📻 Oto Teyp Bluetooth Cihazı Seçin")
            .setItems(pairedNames.toTypedArray()) { _, which ->
                if (which == 0) {
                    prefs.edit()
                        .putBoolean(TrackingService.KEY_BT_AUTO_ENABLED, false)
                        .apply()
                    Toast.makeText(this, "Bluetooth otomatik başlatma kapatıldı.", Toast.LENGTH_SHORT).show()
                } else {
                    val chosenName = pairedNames[which]
                    prefs.edit()
                        .putBoolean(TrackingService.KEY_BT_AUTO_ENABLED, true)
                        .putString(TrackingService.KEY_BT_AUTO_DEVICE, chosenName)
                        .apply()
                    Toast.makeText(
                        this,
                        "$chosenName bağlandığında sürüş takibi otomatik başlayacak.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun checkPermissionsAndStart() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestBackgroundLocationDialog()
        } else {
            startTrackingService()
        }
    }

    private fun requestBackgroundLocationDialog() {
        AlertDialog.Builder(this)
            .setTitle("Arka Plan Konum İzni")
            .setMessage("Ekran kapalıyken veya navigasyon arka plandayken EDS koridorlarını kaçırmamak için konum iznini 'Her zaman izin ver' olarak seçin.")
            .setPositiveButton("İzin Ver") { _, _ ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                }
            }
            .setNegativeButton("Şimdi Değil") { _, _ ->
                startTrackingService()
            }
            .show()
    }

    private fun startTrackingService() {
        val intent = Intent(this, TrackingService::class.java).apply {
            action = TrackingService.ACTION_START
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun sendServiceAction(actionName: String) {
        val intent = Intent(this, TrackingService::class.java).apply {
            action = actionName
        }
        startService(intent)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(TrackingService.ACTION_UI_UPDATE)
            addAction(TrackingService.ACTION_TRIP_FINISHED)
            addAction(TrackingService.ACTION_LOW_FUEL_ALERT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(uiReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(uiReceiver, filter)
        }
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(uiReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        startScreenLocationUpdates()
        if (currentScreen == ScreenState.MAP_COCKPIT && ::mapView.isInitialized) {
            mapView.onResume()
        }
    }

    override fun onPause() {
        super.onPause()
        stopScreenLocationUpdates()
        if (::mapView.isInitialized) {
            mapView.onPause()
        }
    }
}
