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
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.location.Geocoder
import android.location.Location
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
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
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var mapView: MapView
    private lateinit var tvStatus: TextView
    private lateinit var btnRecenter: Button

    private lateinit var etSearchDestination: EditText
    private lateinit var btnSearchRoute: Button
    private lateinit var btnClearRoute: Button
    private lateinit var layoutNavBanner: LinearLayout
    private lateinit var tvNavInstruction: TextView
    private lateinit var tvNavSummary: TextView

    private lateinit var tvCorridorName: TextView
    private lateinit var tvLimitInfo: TextView
    private lateinit var tvRemainingDistance: TextView
    private lateinit var tvRemainingTime: TextView

    private lateinit var tvTotalTime: TextView
    private lateinit var tvMovingTime: TextView
    private lateinit var tvStoppedTime: TextView

    private lateinit var tvCurrentSpeed: TextView
    private lateinit var tvAverageSpeed: TextView
    private lateinit var tvTargetSpeed: TextView

    private lateinit var btnToggleService: Button
    private lateinit var btnToggleDrawer: Button
    private lateinit var layoutDrawer: ScrollView
    private lateinit var spinnerVehicle: Spinner

    private lateinit var tvRecordInfo: TextView
    private lateinit var etRecordName: EditText
    private lateinit var etRecordLimit: EditText
    private lateinit var btnRecordPoint: Button
    private lateinit var btnCancelRecord: Button

    private lateinit var etManualDistance: EditText
    private lateinit var etManualLimit: EditText
    private lateinit var btnManualStart: Button

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var previewLocationCallback: LocationCallback? = null

    private var vehicleMarker: Marker? = null
    private var destinationMarker: Marker? = null
    private var routePolyline: Polyline? = null
    private val corridorOverlays = mutableListOf<Polyline>()
    private val corridorMarkers = mutableListOf<Marker>()

    private var autoFollowCamera = true
    private var lastRenderedCorridorStateKey = ""
    private var currentVehicleLocation: Location? = null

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
            hasFineLocation()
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
            val status = intent.getStringExtra("status") ?: "BEKLEMEDE"
            val corridorName = intent.getStringExtra("corridorName") ?: "Aktif EDS Koridoru Yok"
            val limitInfo = intent.getStringExtra("limitInfo") ?: ""
            val remDist = intent.getStringExtra("remainingDistText") ?: "Kalan: -- km"
            val remTime = intent.getStringExtra("remainingTimeText") ?: "Güvenli Süre: --:--"
            val currentSpeed = intent.getIntExtra("currentSpeed", 0)
            val avgSpeed = intent.getIntExtra("avgSpeed", 0)
            val targetSpeed = intent.getStringExtra("targetSpeedText") ?: "--"
            val isDanger = intent.getBooleanExtra("isDanger", false)

            val totalTime = intent.getStringExtra("totalTimeText") ?: "00:00:00"
            val movingTime = intent.getStringExtra("movingTimeText") ?: "00:00:00"
            val stoppedTime = intent.getStringExtra("stoppedTimeText") ?: "00:00:00"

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

            tvTotalTime.text = totalTime
            tvMovingTime.text = movingTime
            tvStoppedTime.text = stoppedTime

            TrackingService.lastLocation?.let { loc ->
                updateVehicleOnMap(loc)
            }
            refreshCorridorOverlaysIfNeeded()
            updateToggleButtonUI()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Android 11+ uyumlu önbellek klasörünü harita yüklenmeden önce ayarla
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
        osmConfig.userAgentValue = "KAUAlertApp/2.0 (Android)"

        setContentView(R.layout.activity_main)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        bindViews()
        setupMap()
        setupVehicleSpinner()
        setupClickListeners()
        drawCorridorsOnMap()
        updateToggleButtonUI()

        if (checkSelfPermission(Manifest.permission.INTERNET) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Manifest dosyasında INTERNET izni eksik!", Toast.LENGTH_LONG).show()
        }

        if (hasFineLocation()) {
            startPreviewLocationUpdates()
        }
    }

    private fun bindViews() {
        mapView = findViewById(R.id.mapView)
        tvStatus = findViewById(R.id.tvStatus)
        btnRecenter = findViewById(R.id.btnRecenter)

        etSearchDestination = findViewById(R.id.etSearchDestination)
        btnSearchRoute = findViewById(R.id.btnSearchRoute)
        btnClearRoute = findViewById(R.id.btnClearRoute)
        layoutNavBanner = findViewById(R.id.layoutNavBanner)
        tvNavInstruction = findViewById(R.id.tvNavInstruction)
        tvNavSummary = findViewById(R.id.tvNavSummary)

        tvCorridorName = findViewById(R.id.tvCorridorName)
        tvLimitInfo = findViewById(R.id.tvLimitInfo)
        tvRemainingDistance = findViewById(R.id.tvRemainingDistance)
        tvRemainingTime = findViewById(R.id.tvRemainingTime)

        tvTotalTime = findViewById(R.id.tvTotalTime)
        tvMovingTime = findViewById(R.id.tvMovingTime)
        tvStoppedTime = findViewById(R.id.tvStoppedTime)

        tvCurrentSpeed = findViewById(R.id.tvCurrentSpeed)
        tvAverageSpeed = findViewById(R.id.tvAverageSpeed)
        tvTargetSpeed = findViewById(R.id.tvTargetSpeed)

        btnToggleService = findViewById(R.id.btnToggleService)
        btnToggleDrawer = findViewById(R.id.btnToggleDrawer)
        layoutDrawer = findViewById(R.id.layoutDrawer)
        spinnerVehicle = findViewById(R.id.spinnerVehicle)

        tvRecordInfo = findViewById(R.id.tvRecordInfo)
        etRecordName = findViewById(R.id.etRecordName)
        etRecordLimit = findViewById(R.id.etRecordLimit)
        btnRecordPoint = findViewById(R.id.btnRecordPoint)
        btnCancelRecord = findViewById(R.id.btnCancelRecord)

        etManualDistance = findViewById(R.id.etManualDistance)
        etManualLimit = findViewById(R.id.etManualLimit)
        btnManualStart = findViewById(R.id.btnManualStart)
    }

    private fun setupMap() {
        // Hızlı ve mobil engel koymayan CartoDB Voyager yol haritası kaynağı
        val cartoVoyager = object : OnlineTileSourceBase(
            "CartoVoyager",
            0,
            19,
            256,
            ".png",
            arrayOf(
                "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
                "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
                "https://c.basemaps.cartocdn.com/rastertiles/voyager/"
            )
        ) {
            override fun getTileURLString(pMapTileIndex: Long): String {
                val z = MapTileIndex.getZoom(pMapTileIndex)
                val x = MapTileIndex.getX(pMapTileIndex)
                val y = MapTileIndex.getY(pMapTileIndex)
                return "${getBaseUrl()}$z/$x/$y${imageFilenameEnding()}"
            }
        }

        mapView.setTileSource(cartoVoyager)
        mapView.setUseDataConnection(true)
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(15.5)
        mapView.controller.setCenter(GeoPoint(37.962944, 32.514722))

        mapView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_MOVE) {
                autoFollowCamera = false
            }
            false
        }

        val eventsReceiver = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                hideKeyboard()
                startNavigationToPoint(p, "Seçilen Konum")
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean {
                hideKeyboard()
                startNavigationToPoint(p, "İşaretlenen Hedef")
                return true
            }
        }
        mapView.overlays.add(MapEventsOverlay(eventsReceiver))
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun createNavigationArrowDrawable(): BitmapDrawable {
        val size = 112
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = size / 2f
        val cy = size / 2f

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(80, 2, 132, 199)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, 46f, haloPaint)

        val arrowPath = Path().apply {
            moveTo(cx, 16f)
            lineTo(cx + 30f, size - 22f)
            lineTo(cx, size - 36f)
            lineTo(cx - 30f, size - 22f)
            close()
        }

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0284C7")
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }

        canvas.drawPath(arrowPath, fillPaint)
        canvas.drawPath(arrowPath, strokePaint)
        return BitmapDrawable(resources, bitmap)
    }

    private fun updateVehicleOnMap(location: Location) {
        currentVehicleLocation = location
        val point = GeoPoint(location.latitude, location.longitude)

        if (vehicleMarker == null) {
            vehicleMarker = Marker(mapView).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = createNavigationArrowDrawable()
                title = "Aracım"
            }
            mapView.overlays.add(vehicleMarker)
        }

        vehicleMarker?.position = point
        if (location.hasBearing() && location.speed > 1.0f) {
            vehicleMarker?.rotation = -location.bearing
            if (autoFollowCamera) {
                mapView.mapOrientation = -location.bearing
            }
        }

        if (autoFollowCamera) {
            mapView.controller.animateTo(point)
        }
        mapView.invalidate()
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

        for (c in corridors) {
            if (c.isManual) continue
            val startPt = GeoPoint(c.startLat, c.startLon)
            val endPt = GeoPoint(c.endLat, c.endLon)

            val isThisActive = (c.id == activeId)
            val lineColor = when {
                isThisActive && isDanger -> Color.parseColor("#FF1744")
                isThisActive -> Color.parseColor("#00C853")
                else -> Color.argb(200, 245, 158, 11)
            }

            val line = Polyline(mapView).apply {
                setPoints(listOf(startPt, endPt))
                outlinePaint.color = lineColor
                outlinePaint.strokeWidth = if (isThisActive) 16f else 11f
                title = "${c.name} (${c.distanceKm} km)"
            }
            mapView.overlays.add(0, line)
            corridorOverlays.add(line)

            val marker = Marker(mapView).apply {
                position = startPt
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "EDS: ${c.name}"
                snippet = "Limit: ${c.limits[TrackingService.currentVehicleType] ?: 82} km/s • ${c.distanceKm} km"
            }
            mapView.overlays.add(marker)
            corridorMarkers.add(marker)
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
                    tvCurrentSpeed.text = if (loc.hasSpeed()) (loc.speed * 3.6f).toInt().toString() else "0"
                    updateVehicleOnMap(loc)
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
        tvNavInstruction.text = "Hedef aranıyor: $query..."
        tvNavSummary.text = "Lütfen bekleyin..."

        Thread {
            var foundPoint: GeoPoint? = null
            var foundLabel = query
            var lastErr = ""

            // 1. Öncelik: Hızlı Photon OpenStreetMap Arama API'si
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val url = URL("https://photon.komoot.io/api/?q=$encoded&limit=1")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", "KAUAlertApp/2.0")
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
                    lastErr = "Photon HTTP ${conn.responseCode}"
                }
            } catch (e: Exception) {
                lastErr = e.message ?: "Arama sunucusu hatası"
            }

            // 2. Yedek: Telefonun yerleşik Google Geocoder servisi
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
        val originLoc = TrackingService.lastLocation ?: currentVehicleLocation
        val startLat = originLoc?.latitude ?: mapView.mapCenter.latitude
        val startLon = originLoc?.longitude ?: mapView.mapCenter.longitude
        val startPt = GeoPoint(startLat, startLon)

        layoutNavBanner.visibility = View.VISIBLE
        btnClearRoute.visibility = View.VISIBLE
        tvNavInstruction.text = "Rota hesaplanıyor: $destTitle"
        tvNavSummary.text = "Yol tarifi alınıyor..."

        destinationMarker?.let { mapView.overlays.remove(it) }
        destinationMarker = Marker(mapView).apply {
            position = destPoint
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = "Hedef: $destTitle"
        }
        mapView.overlays.add(destinationMarker)

        // Rota cevabı gelene kadar hemen geçici bir yön çizgisi göster
        routePolyline?.let { mapView.overlays.remove(it) }
        routePolyline = Polyline(mapView).apply {
            setPoints(listOf(startPt, destPoint))
            outlinePaint.color = Color.argb(140, 41, 121, 255)
            outlinePaint.strokeWidth = 10f
        }
        mapView.overlays.add(0, routePolyline)
        mapView.invalidate()

        Thread {
            val servers = listOf(
                "https://router.project-osrm.org/route/v1/driving",
                "https://routing.openstreetmap.de/routed-car/route/v1/driving"
            )
            var lastErrorMsg = "Rota sunucusu yanıt vermedi"
            var success = false

            for (baseUrl in servers) {
                try {
                    val urlStr = String.format(
                        Locale.US,
                        "%s/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson&steps=true",
                        baseUrl,
                        startLon,
                        startLat,
                        destPoint.longitude,
                        destPoint.latitude
                    )
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        setRequestProperty("User-Agent", "KAUAlertApp/2.0")
                        connectTimeout = 7000
                        readTimeout = 7000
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

                    var nextTurnText = "Rotayı takip edin → $destTitle"
                    val legs = route.optJSONArray("legs")
                    if (legs != null && legs.length() > 0) {
                        val steps = legs.getJSONObject(0).optJSONArray("steps")
                        if (steps != null && steps.length() > 1) {
                            val nextStep = steps.getJSONObject(1)
                            val roadName = nextStep.optString("name", "").ifEmpty { destTitle }
                            val stepDist = nextStep.optDouble("distance", 0.0).toInt()
                            val modifier = nextStep.optJSONObject("maneuver")?.optString("modifier", "") ?: ""
                            val turnTr = when {
                                modifier.contains("left") -> "Sola dön"
                                modifier.contains("right") -> "Sağa dön"
                                modifier.contains("uturn") -> "U dönüşü yap"
                                else -> "Düz devam et"
                            }
                            nextTurnText = "$stepDist m sonra: $turnTr ($roadName)"
                        }
                    }

                    runOnUiThread {
                        routePolyline?.let { mapView.overlays.remove(it) }
                        routePolyline = Polyline(mapView).apply {
                            setPoints(points)
                            outlinePaint.color = Color.parseColor("#2979FF")
                            outlinePaint.strokeWidth = 14f
                        }
                        mapView.overlays.add(0, routePolyline)

                        tvNavInstruction.text = nextTurnText
                        tvNavSummary.text = String.format(
                            Locale.US,
                            "Kalan Mesafe: %.1f km • Tahmini Süre: %d dk",
                            distKm,
                            durationMin
                        )
                        mapView.invalidate()
                    }
                    success = true
                    break
                } catch (e: Exception) {
                    lastErrorMsg = e.message ?: "Bağlantı hatası"
                }
            }

            if (!success) {
                runOnUiThread {
                    tvNavInstruction.text = "Yol tarifi alınamadı ($lastErrorMsg)"
                    tvNavSummary.text = "Kuş uçuşu hedef işaretlendi"
                }
            }
        }.start()
    }

    private fun clearNavigationRoute() {
        routePolyline?.let { mapView.overlays.remove(it) }
        routePolyline = null
        destinationMarker?.let { mapView.overlays.remove(it) }
        destinationMarker = null
        layoutNavBanner.visibility = View.GONE
        btnClearRoute.visibility = View.GONE
        etSearchDestination.setText("")
        mapView.invalidate()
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
                view.setPadding(20, 12, 20, 12)
                return view
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getDropDownView(position, convertView, parent) as TextView
                view.setBackgroundColor(Color.parseColor("#1E232D"))
                view.setTextColor(Color.WHITE)
                view.setPadding(24, 20, 24, 20)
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
                drawCorridorsOnMap()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupClickListeners() {
        btnRecenter.setOnClickListener {
            autoFollowCamera = true
            val loc = TrackingService.lastLocation ?: currentVehicleLocation
            if (loc != null) {
                updateVehicleOnMap(loc)
                mapView.controller.setZoom(16.5)
            } else {
                Toast.makeText(this, "GPS konumu bekleniyor...", Toast.LENGTH_SHORT).show()
            }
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

        btnClearRoute.setOnClickListener {
            clearNavigationRoute()
        }

        btnToggleDrawer.setOnClickListener {
            if (layoutDrawer.visibility == View.VISIBLE) {
                layoutDrawer.visibility = View.GONE
                btnToggleDrawer.text = "ARAÇLAR ▲"
            } else {
                layoutDrawer.visibility = View.VISIBLE
                btnToggleDrawer.text = "KAPAT ▼"
            }
        }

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
            layoutDrawer.visibility = View.GONE
            btnToggleDrawer.text = "ARAÇLAR ▲"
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
                val loc = freshLoc ?: TrackingService.lastLocation ?: currentVehicleLocation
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
                    btnRecordPoint.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#D97706"))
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

        btnToggleDrawer.postDelayed({ drawCorridorsOnMap() }, 350)

        Toast.makeText(
            this,
            "Kaydedildi ve haritaya eklendi: $baseName ($distanceKm km - Çift Yön)",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun resetRecorderUI() {
        stopRecordingDistanceTracker()
        recordStartLocation = null
        recordLastLocation = null
        recordAccumulatedMeters = 0f
        btnRecordPoint.text = "1. GİRİŞ NOKTASI KOY"
        btnRecordPoint.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#0284C7"))
        btnCancelRecord.visibility = View.GONE
        tvRecordInfo.text = "Koridor girişinde 1. butona basın, çıkışta kaydedin."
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
        btnToggleService.postDelayed({ updateToggleButtonUI() }, 300)
    }

    private fun updateToggleButtonUI() {
        if (TrackingService.isRunning) {
            btnToggleService.text = "SÜRÜŞÜ DURDUR"
            btnToggleService.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#EF4444"))
            btnToggleService.setTextColor(Color.WHITE)
        } else {
            btnToggleService.text = "SÜRÜŞÜ BAŞLAT"
            btnToggleService.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#00C853"))
            btnToggleService.setTextColor(Color.BLACK)
        }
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
        updateToggleButtonUI()
    }

    override fun onStop() {
        unregisterReceiver(uiReceiver)
        super.onStop()
    }

    override fun onDestroy() {
        stopPreviewLocationUpdates()
        stopRecordingDistanceTracker()
        super.onDestroy()
    }
}
