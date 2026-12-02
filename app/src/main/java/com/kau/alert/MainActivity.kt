package com.kaupilot.eds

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
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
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
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

data class NavStep(
    val point: GeoPoint,
    val shortInstruction: String,
    var announced: Boolean = false
)

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var mapView: MapView
    private lateinit var fusedClient: FusedLocationProviderClient
    private var uiLocationCallback: LocationCallback? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var lastKnownPoint: GeoPoint? = null
    private var myCarMarker: Marker? = null
    private var isFollowingCar = true

    // Navigasyon durumu
    private var isNavigatingActive = false
    private var activeRoutePoints: MutableList<GeoPoint> = mutableListOf()
    private var activeNavSteps: MutableList<NavStep> = mutableListOf()
    private var activeRouteLine: Polyline? = null
    private var destinationMarker: Marker? = null
    private var lastOffRouteWarnMillis: Long = 0L

    // Harita katmanları
    private val corridorOverlays = mutableListOf<Polyline>()
    private val cameraMarkers = mutableListOf<Marker>()
    private val fuelMarkers = mutableListOf<Marker>()
    private var lastOverlayCenter: GeoPoint? = null

    // Canlı EDS / Kamera ekleme geçici noktaları
    private var pendingCorridorStart: GeoPoint? = null

    // Çevrimdışı harita önbellek indirme kontrolü
    private val isDownloadingCache = AtomicBoolean(false)

    // UI Elemanları (XML'de mevcut id'ler + dinamik profil çubuğu)
    private var tvCorridorName: TextView? = null
    private var tvCurrentSpeed: TextView? = null
    private var tvAvgSpeed: TextView? = null
    private var tvSpeedLimit: TextView? = null
    private var tvRemainingKm: TextView? = null
    private var tvNavBanner: TextView? = null
    private var tvActiveProfileBadge: TextView? = null
    private var btnToggleTracking: Button? = null

    private val startupPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val fineGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fineGranted) {
            startUiLocationUpdates()
            fetchLastKnownLocationOnce()
        } else {
            Toast.makeText(this, "Konum izni olmadan EDS takibi çalışmaz.", Toast.LENGTH_LONG).show()
        }
    }

    private val serviceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != TrackingService.ACTION_UPDATE) return
            val cName = intent.getStringExtra("corridor_name") ?: "Aktif EDS Yok"
            val inCor = intent.getBooleanExtra("in_corridor", false)
            val curSpd = intent.getDoubleExtra("current_speed", 0.0)
            val avgSpd = intent.getDoubleExtra("avg_speed", 0.0)
            val limit = intent.getIntExtra("effective_limit", 82)
            val remKm = intent.getDoubleExtra("remaining_km", 0.0)

            tvCorridorName?.text = cName
            tvCurrentSpeed?.text = "${curSpd.toInt()} km/s"
            tvAvgSpeed?.text = if (inCor) "${avgSpd.toInt()} km/s" else "--"
            tvSpeedLimit?.text = "$limit km/s"
            tvRemainingKm?.text = if (inCor) String.format(Locale.US, "%.2f km", remKm) else "--"
            updateTrackingButtonVisual()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val ctx = applicationContext
        Configuration.getInstance().load(ctx, getSharedPreferences("osmdroid_prefs", Context.MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = "KAUpilot-Android/2.0"

        setContentView(R.layout.activity_main)

        ensureDefaultProfileExists()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        tts = TextToSpeech(this, this)

        bindViews()
        setupMap()
        setupButtons()
        refreshProfileBadge()

        // Uygulama açılır açılmaz konum ve bildirim izinlerini iste
        requestStartupPermissions()
    }

    private fun bindViews() {
        mapView = findViewById(R.id.mapView)
        tvCorridorName = findViewById(R.id.tvCorridorName)
        tvCurrentSpeed = findViewById(R.id.tvCurrentSpeed)
        tvAvgSpeed = findViewById(R.id.tvAvgSpeed)
        tvSpeedLimit = findViewById(R.id.tvSpeedLimit)
        tvRemainingKm = findViewById(R.id.tvRemainingKm)
        tvNavBanner = findViewById(R.id.tvNavBanner)
        btnToggleTracking = findViewById(R.id.btnToggleTracking)

        // XML'de varsa al, yoksa üstte profil rozeti oluştur
        tvActiveProfileBadge = findViewById(R.id.tvActiveProfileBadge)
        if (tvActiveProfileBadge == null) {
            val root = mapView.parent as? android.view.ViewGroup
            val badge = TextView(this).apply {
                textSize = 13f
                setTextColor(Color.parseColor("#FFD54F"))
                setBackgroundColor(Color.parseColor("#CC0D1B2A"))
                setPadding(24, 14, 24, 14)
                setOnClickListener { showProfileManagerDialog() }
            }
            root?.addView(badge)
            tvActiveProfileBadge = badge
        } else {
            tvActiveProfileBadge?.setOnClickListener { showProfileManagerDialog() }
        }
    }

    private fun requestStartupPermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (needed.isNotEmpty()) {
            startupPermissionLauncher.launch(needed.toTypedArray())
        } else {
            startUiLocationUpdates()
            fetchLastKnownLocationOnce()
        }
    }

    private fun setupMap() {
        val osmStandard = object : OnlineTileSourceBase(
            "OSM_Standard",
            1, 18, 256, ".png",
            arrayOf(
                "https://a.tile.openstreetmap.org/",
                "https://b.tile.openstreetmap.org/",
                "https://c.tile.openstreetmap.org/"
            )
        ) {
            override fun getTileURLString(pMapTileIndex: Long): String {
                return baseUrl +
                    MapTileIndex.getZoom(pMapTileIndex) + "/" +
                    MapTileIndex.getX(pMapTileIndex) + "/" +
                    MapTileIndex.getY(pMapTileIndex) + mImageFilenameEnding
            }
        }

        mapView.setTileSource(osmStandard)
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(14.5)

        val defaultKonya = GeoPoint(37.8746, 32.4932)
        mapView.controller.setCenter(defaultKonya)
        refreshMapOverlaysAround(defaultKonya, force = true)

        val mapEventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                isFollowingCar = false
                return false
            }

            override fun longPressHelper(p: GeoPoint?): Boolean {
                if (p != null) {
                    showMapLongPressMenu(p)
                }
                return true
            }
        })
        mapView.overlays.add(0, mapEventsOverlay)
    }

    private fun setupButtons() {
        btnToggleTracking?.setOnClickListener {
            if (TrackingService.isRunning) {
                val stopIntent = Intent(this, TrackingService::class.java).apply {
                    action = TrackingService.ACTION_STOP
                }
                startService(stopIntent)
                TrackingService.isRunning = false
                updateTrackingButtonVisual()
                Toast.makeText(this, "Sürüş takibi durduruldu.", Toast.LENGTH_SHORT).show()
            } else {
                ensureLocationAndStartTracking()
            }
        }

        findViewById<View?>(R.id.btnCenterCar)?.setOnClickListener {
            isFollowingCar = true
            lastKnownPoint?.let {
                mapView.controller.animateTo(it)
                refreshMapOverlaysAround(it, force = true)
            }
        }

        findViewById<View?>(R.id.btnSearchRoute)?.setOnClickListener {
            showRouteSearchDialog()
        }

        findViewById<View?>(R.id.btnCancelRoute)?.setOnClickListener {
            clearNavigationRoute(announce = false)
            Toast.makeText(this, "Rota iptal edildi.", Toast.LENGTH_SHORT).show()
        }

        findViewById<View?>(R.id.btnNearbyFuel)?.setOnClickListener {
            searchNearbyFuelStations()
        }

        findViewById<View?>(R.id.btnOfflineMap)?.setOnClickListener {
            downloadOfflineMapRegion()
        }

        findViewById<View?>(R.id.btnTripHistory)?.setOnClickListener {
            showTripHistoryDialog()
        }

        findViewById<View?>(R.id.btnLpgCalculator)?.setOnClickListener {
            showLpgCalculatorDialog()
        }

        findViewById<View?>(R.id.btnSettings)?.setOnClickListener {
            showProfileSettingsDialog()
        }

        findViewById<View?>(R.id.btnProfile)?.setOnClickListener {
            showProfileManagerDialog()
        }
    }

    private fun ensureLocationAndStartTracking() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestStartupPermissions()
            return
        }
        val intent = Intent(this, TrackingService::class.java).apply {
            action = TrackingService.ACTION_START
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        TrackingService.isRunning = true
        updateTrackingButtonVisual()
        startUiLocationUpdates()
    }

    private fun updateTrackingButtonVisual() {
        btnToggleTracking?.text = if (TrackingService.isRunning) "SÜRÜŞÜ BİTİR" else "SÜRÜŞÜ BAŞLAT"
    }

    private fun fetchLastKnownLocationOnce() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        fusedClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                onUiLocationChanged(loc)
            }
        }
    }

    private fun startUiLocationUpdates() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        if (uiLocationCallback != null) return

        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1200L)
            .setMinUpdateIntervalMillis(900L)
            .build()

        uiLocationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                onUiLocationChanged(loc)
            }
        }
        fusedClient.requestLocationUpdates(req, uiLocationCallback!!, Looper.getMainLooper())
    }

    private fun onUiLocationChanged(loc: Location) {
        if (loc.hasAccuracy() && loc.accuracy > 40f) return

        val pt = GeoPoint(loc.latitude, loc.longitude)
        lastKnownPoint = pt

        if (myCarMarker == null) {
            myCarMarker = Marker(mapView).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = getActiveProfileName()
            }
            mapView.overlays.add(myCarMarker)
        }
        myCarMarker?.position = pt
        if (loc.hasBearing() && loc.speed >= 2f) {
            myCarMarker?.rotation = -loc.bearing
        }

        if (isFollowingCar) {
            mapView.controller.animateTo(pt)
        }

        refreshMapOverlaysAround(pt, force = false)

        if (isNavigatingActive && activeRoutePoints.isNotEmpty()) {
            evaluateNavigationProgress(pt)
        }

        mapView.invalidate()
    }

    // 50 km yarıçap filtresi ile EDS koridorları ve kameraları haritaya çiz
    private fun refreshMapOverlaysAround(center: GeoPoint, force: Boolean) {
        val prev = lastOverlayCenter
        if (!force && prev != null) {
            val moved = TrackingService.haversineMeters(prev.latitude, prev.longitude, center.latitude, center.longitude)
            if (moved < 3500f) return
        }
        lastOverlayCenter = center

        for (line in corridorOverlays) mapView.overlays.remove(line)
        corridorOverlays.clear()
        for (m in cameraMarkers) mapView.overlays.remove(m)
        cameraMarkers.clear()

        val radiusMeters = 50_000f
        val corridors = TrackingService.loadAllCorridors(this)
        for (c in corridors) {
            val dStart = TrackingService.haversineMeters(center.latitude, center.longitude, c.startLat, c.startLon)
            val dEnd = TrackingService.haversineMeters(center.latitude, center.longitude, c.endLat, c.endLon)
            if (min(dStart, dEnd) <= radiusMeters) {
                val poly = Polyline().apply {
                    addPoint(GeoPoint(c.startLat, c.startLon))
                    if (c.overpassExitLat != null && c.overpassExitLon != null) {
                        addPoint(GeoPoint(c.overpassExitLat, c.overpassExitLon))
                    }
                    addPoint(GeoPoint(c.endLat, c.endLon))
                    outlinePaint.color = Color.parseColor("#FFB300")
                    outlinePaint.strokeWidth = 9f
                    title = c.name
                }
                mapView.overlays.add(poly)
                corridorOverlays.add(poly)
            }
        }

        val cameras = TrackingService.loadAllSpotCameras(this)
        for (cam in cameras) {
            val d = TrackingService.haversineMeters(center.latitude, center.longitude, cam.lat, cam.lon)
            if (d <= radiusMeters) {
                val m = Marker(mapView).apply {
                    position = GeoPoint(cam.lat, cam.lon)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    title = cam.name
                    snippet = if (cam.type == "RED_LIGHT") "Kırmızı Işık Kamerası" else "Hız Limiti: ${cam.speedLimit} km/s"
                }
                mapView.overlays.add(m)
                cameraMarkers.add(m)
            }
        }

        mapView.invalidate()
    }

    // Aktif rotadayken gereksiz "rotaya girin / sürüşe başlayın" uyarılarını tamamen susturur
    private fun evaluateNavigationProgress(currentPos: GeoPoint) {
        if (!isNavigatingActive || activeRoutePoints.isEmpty()) return

        var minDistToRoute = Float.MAX_VALUE
        for (rp in activeRoutePoints) {
            val d = TrackingService.haversineMeters(currentPos.latitude, currentPos.longitude, rp.latitude, rp.longitude)
            if (d < minDistToRoute) minDistToRoute = d
        }

        val dest = activeRoutePoints.last()
        val distToDest = TrackingService.haversineMeters(currentPos.latitude, currentPos.longitude, dest.latitude, dest.longitude)
        if (distToDest <= 45f) {
            tvNavBanner?.text = "Hedefe ulaşıldı."
            speakShortNav("Hedefe ulaşıldı.")
            clearNavigationRoute(announce = false)
            return
        }

        // Araç rota üzerindeyse (<= 95m) asla "rotaya girin / sürüşe başlayın" uyarısı verme!
        if (minDistToRoute <= 95f) {
            var nextStepText = "Rotada ilerleyin."
            for (step in activeNavSteps) {
                if (step.announced) continue
                val dStep = TrackingService.haversineMeters(
                    currentPos.latitude, currentPos.longitude,
                    step.point.latitude, step.point.longitude
                )
                if (dStep <= 180f) {
                    step.announced = true
                    nextStepText = step.shortInstruction
                    speakShortNav(step.shortInstruction)
                    break
                } else {
                    nextStepText = "${dStep.toInt()} m: ${step.shortInstruction}"
                    break
                }
            }
            tvNavBanner?.text = nextStepText
        } else {
            // Gerçekten rotadan çıkıldıysa 25 sn'de bir tek kısa cümle söyle
            val now = System.currentTimeMillis()
            tvNavBanner?.text = "Rota dışındasınız (${minDistToRoute.toInt()} m)"
            if (now - lastOffRouteWarnMillis > 25_000L) {
                lastOffRouteWarnMillis = now
                speakShortNav("Rotadan çıkıldı.")
            }
        }
    }

    private fun clearNavigationRoute(announce: Boolean) {
        isNavigatingActive = false
        activeRoutePoints.clear()
        activeNavSteps.clear()
        activeRouteLine?.let { mapView.overlays.remove(it) }
        activeRouteLine = null
        destinationMarker?.let { mapView.overlays.remove(it) }
        destinationMarker = null
        tvNavBanner?.text = "Rota seçilmedi"
        if (announce) speakShortNav("Rota iptal edildi.")
        mapView.invalidate()
    }

    private fun speakShortNav(text: String) {
        val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
        val pid = TrackingService.getActiveProfileId(this)
        val voiceEnabled = prefs.getBoolean("voice_enabled_$pid", prefs.getBoolean("voice_enabled", true))
        if (!voiceEnabled || !ttsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "kaupilot_nav_tts")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("tr", "TR"))
            ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            tts?.setSpeechRate(1.06f)
        }
    }

    // Haritaya uzun basınca: Rota çiz veya canlı EDS/Kamera ekle
    private fun showMapLongPressMenu(point: GeoPoint) {
        val options = arrayOf(
            "Buraya Rota Çiz",
            "EDS Başlangıç Noktası İşaretle",
            "EDS Bitiş Noktası İşaretle ve Kaydet",
            "Sabit Radar / Kamera Ekle"
        )
        AlertDialog.Builder(this)
            .setTitle("Konum İşlemleri")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> calculateOsrmRouteTo(point)
                    1 -> {
                        pendingCorridorStart = point
                        Toast.makeText(this, "EDS başlangıcı işaretlendi. Şimdi bitişe uzun basın.", Toast.LENGTH_SHORT).show()
                    }
                    2 -> saveCustomCorridorWithEnd(point)
                    3 -> saveCustomCameraAt(point)
                }
            }
            .show()
    }

    private fun saveCustomCorridorWithEnd(endPt: GeoPoint) {
        val startPt = pendingCorridorStart
        if (startPt == null) {
            Toast.makeText(this, "Önce EDS başlangıç noktasını işaretleyin.", Toast.LENGTH_SHORT).show()
            return
        }
        val input = EditText(this).apply { hint = "Koridor adı (Örn: Konya Çevre Yolu)" }
        AlertDialog.Builder(this)
            .setTitle("Yeni EDS Koridoru Kaydet")
            .setView(input)
            .setPositiveButton("Kaydet") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { "Özel EDS Koridoru" }
                val distKm = max(0.2, TrackingService.haversineMeters(
                    startPt.latitude, startPt.longitude, endPt.latitude, endPt.longitude
                ) / 1000.0)

                val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
                val pid = TrackingService.getActiveProfileId(this)
                val key = "custom_corridors_$pid"
                val arr = JSONArray(prefs.getString(key, "[]") ?: "[]")

                val obj = JSONObject().apply {
                    put("id", "usr_cor_${System.currentTimeMillis()}")
                    put("name", name)
                    put("startLat", startPt.latitude)
                    put("startLon", startPt.longitude)
                    put("endLat", endPt.latitude)
                    put("endLon", endPt.longitude)
                    put("distanceKm", String.format(Locale.US, "%.2f", distKm).toDouble())
                }
                arr.put(obj)
                prefs.edit().putString(key, arr.toString()).apply()
                pendingCorridorStart = null
                lastKnownPoint?.let { refreshMapOverlaysAround(it, force = true) }
                Toast.makeText(this, "EDS koridoru aktif profile kaydedildi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun saveCustomCameraAt(pt: GeoPoint) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 10)
        }
        val etName = EditText(this).apply { hint = "Kamera adı (Örn: Otogar Kavşağı Radar)" }
        val etLimit = EditText(this).apply {
            hint = "Hız limiti (Örn: 70)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("70")
        }
        layout.addView(etName)
        layout.addView(etLimit)

        AlertDialog.Builder(this)
            .setTitle("Sabit Radar / Kamera Ekle")
            .setView(layout)
            .setPositiveButton("Kaydet") { _, _ ->
                val name = etName.text.toString().trim().ifEmpty { "Özel Sabit Radar" }
                val limit = etLimit.text.toString().toIntOrNull() ?: 70
                val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
                val pid = TrackingService.getActiveProfileId(this)
                val key = "custom_cameras_$pid"
                val arr = JSONArray(prefs.getString(key, "[]") ?: "[]")

                val obj = JSONObject().apply {
                    put("id", "usr_cam_${System.currentTimeMillis()}")
                    put("name", name)
                    put("type", "RADAR")
                    put("lat", pt.latitude)
                    put("lon", pt.longitude)
                    put("speedLimit", limit)
                }
                arr.put(obj)
                prefs.edit().putString(key, arr.toString()).apply()
                lastKnownPoint?.let { refreshMapOverlaysAround(it, force = true) }
                Toast.makeText(this, "Kamera aktif profile kaydedildi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showRouteSearchDialog() {
        val input = EditText(this).apply {
            hint = "Hedef yazın (Örn: Selçuk Üniversitesi, Otogar, Mevlana)"
        }
        AlertDialog.Builder(this)
            .setTitle("Hedef Ara ve Rota Çiz")
            .setView(input)
            .setPositiveButton("Rota Oluştur") { _, _ ->
                val query = input.text.toString().trim()
                if (query.isNotEmpty()) {
                    geocodeAndRoute(query)
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun geocodeAndRoute(query: String) {
        Toast.makeText(this, "Hedef aranıyor...", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val encoded = URLEncoder.encode("$query, Türkiye", "UTF-8")
                val url = URL("https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=1")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", "KAUpilot-Android/2.0")
                    connectTimeout = 10_000
                    readTimeout = 10_000
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(text)
                if (arr.length() == 0) {
                    runOnUiThread { Toast.makeText(this, "Hedef bulunamadı.", Toast.LENGTH_SHORT).show() }
                    return@Thread
                }
                val first = arr.getJSONObject(0)
                val dest = GeoPoint(first.getDouble("lat"), first.getDouble("lon"))
                runOnUiThread { calculateOsrmRouteTo(dest) }
            } catch (_: Exception) {
                runOnUiThread { Toast.makeText(this, "Adres arama başarısız.", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    private fun calculateOsrmRouteTo(dest: GeoPoint) {
        val start = lastKnownPoint ?: GeoPoint(37.8746, 32.4932)
        Thread {
            try {
                val urlStr = "https://router.project-osrm.org/route/v1/driving/" +
                    "${start.longitude},${start.latitude};${dest.longitude},${dest.latitude}" +
                    "?overview=full&geometries=geojson&steps=true"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", "KAUpilot-Android/2.0")
                    connectTimeout = 12_000
                    readTimeout = 12_000
                }
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val routes = json.getJSONArray("routes")
                if (routes.length() == 0) return@Thread

                val route0 = routes.getJSONObject(0)
                val coords = route0.getJSONObject("geometry").getJSONArray("coordinates")
                val pts = mutableListOf<GeoPoint>()
                for (i in 0 until coords.length()) {
                    val c = coords.getJSONArray(i)
                    pts.add(GeoPoint(c.getDouble(1), c.getDouble(0)))
                }

                val stepsList = mutableListOf<NavStep>()
                val legs = route0.optJSONArray("legs")
                if (legs != null && legs.length() > 0) {
                    val steps = legs.getJSONObject(0).optJSONArray("steps")
                    if (steps != null) {
                        for (s in 0 until steps.length()) {
                            val st = steps.getJSONObject(s)
                            val maneuver = st.optJSONObject("maneuver") ?: continue
                            val locArr = maneuver.optJSONArray("location") ?: continue
                            val mPt = GeoPoint(locArr.getDouble(1), locArr.getDouble(0))
                            val mod = maneuver.optString("modifier", "")
                            val type = maneuver.optString("type", "")
                            val shortTr = when {
                                type == "arrive" -> "Hedefe ulaşıldı."
                                mod.contains("left") -> "Sola dönün."
                                mod.contains("right") -> "Sağa dönün."
                                type == "roundabout" -> "Kavşaktan çıkın."
                                else -> "Düz devam edin."
                            }
                            stepsList.add(NavStep(mPt, shortTr))
                        }
                    }
                }

                runOnUiThread {
                    clearNavigationRoute(announce = false)
                    activeRoutePoints = pts
                    activeNavSteps = stepsList
                    isNavigatingActive = true
                    lastOffRouteWarnMillis = System.currentTimeMillis()

                    activeRouteLine = Polyline().apply {
                        setPoints(pts)
                        outlinePaint.color = Color.parseColor("#2979FF")
                        outlinePaint.strokeWidth = 12f
                    }
                    mapView.overlays.add(activeRouteLine)

                    destinationMarker = Marker(mapView).apply {
                        position = dest
                        title = "Hedef"
                    }
                    mapView.overlays.add(destinationMarker)
                    tvNavBanner?.text = "Rota aktif (${String.format(Locale.US, "%.1f", route0.optDouble("distance", 0.0) / 1000.0)} km)"
                    speakShortNav("Rota hazır.")
                    mapView.invalidate()

                    // Sürüş servisi henüz başlamadıysa otomatik başlat ki "sürüşe başlayın" uyarısı çıkmasın
                    if (!TrackingService.isRunning) {
                        ensureLocationAndStartTracking()
                    }
                }
            } catch (_: Exception) {
                runOnUiThread { Toast.makeText(this, "Rota hesaplanamadı.", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    private fun searchNearbyFuelStations() {
        val center = lastKnownPoint ?: mapView.mapCenter as? GeoPoint ?: GeoPoint(37.8746, 32.4932)
        Toast.makeText(this, "Yakındaki akaryakıt istasyonları aranıyor...", Toast.LENGTH_SHORT).show()

        val servers = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
            "https://maps.mail.ru/osm/tools/overpass/api/interpreter"
        )
        val ql = "[out:json][timeout:12];node[\"amenity\"=\"fuel\"](around:6000,${center.latitude},${center.longitude});out 12;"

        Thread {
            var successJson: JSONObject? = null
            for (srv in servers) {
                try {
                    val conn = (URL("$srv?data=${URLEncoder.encode(ql, "UTF-8")}").openConnection() as HttpURLConnection).apply {
                        setRequestProperty("User-Agent", "KAUpilot-Android/2.0")
                        connectTimeout = 9_000
                        readTimeout = 9_000
                    }
                    if (conn.responseCode == 200) {
                        successJson = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                        break
                    }
                } catch (_: Exception) {
                }
            }

            runOnUiThread {
                for (m in fuelMarkers) mapView.overlays.remove(m)
                fuelMarkers.clear()

                val elements = successJson?.optJSONArray("elements")
                if (elements == null || elements.length() == 0) {
                    Toast.makeText(this, "Yakında istasyon bulunamadı.", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }

                for (i in 0 until elements.length()) {
                    val el = elements.optJSONObject(i) ?: continue
                    val lat = el.optDouble("lat", Double.NaN)
                    val lon = el.optDouble("lon", Double.NaN)
                    if (lat.isNaN() || lon.isNaN()) continue
                    val tags = el.optJSONObject("tags")
                    val name = tags?.optString("name", "")?.ifBlank { null }
                        ?: tags?.optString("brand", "Akaryakıt İstasyonu")
                        ?: "Akaryakıt İstasyonu"

                    val fm = Marker(mapView).apply {
                        position = GeoPoint(lat, lon)
                        title = name
                        snippet = "Rota çizmek için uzun basın"
                    }
                    mapView.overlays.add(fm)
                    fuelMarkers.add(fm)
                }
                mapView.invalidate()
                Toast.makeText(this, "${fuelMarkers.size} akaryakıt istasyonu işaretlendi.", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    // Çevrimdışı harita önbelleğini yarıda çökmeden güvenli şekilde indirir
    private fun downloadOfflineMapRegion() {
        if (isDownloadingCache.get()) {
            Toast.makeText(this, "Harita önbellek indirmesi zaten sürüyor.", Toast.LENGTH_SHORT).show()
            return
        }

        val center = lastKnownPoint ?: mapView.mapCenter as? GeoPoint ?: GeoPoint(37.8746, 32.4932)
        isDownloadingCache.set(true)
        Toast.makeText(this, "Çevrimdışı harita önbelleğe alınıyor...", Toast.LENGTH_SHORT).show()

        Thread {
            var writer: SqlTileWriter? = null
            var downloaded = 0
            try {
                writer = SqlTileWriter()
                val tileSource = mapView.tileProvider.tileSource
                val delta = 0.08 // Yaklaşık 16x16 km bölge (çökmeyi ve kotayı korur)
                val minLat = center.latitude - delta
                val maxLat = center.latitude + delta
                val minLon = center.longitude - delta
                val maxLon = center.longitude + delta

                val tileList = mutableListOf<Long>()
                for (zoom in 11..13) {
                    val xMin = lonToTileX(minLon, zoom)
                    val xMax = lonToTileX(maxLon, zoom)
                    val yMin = latToTileY(maxLat, zoom)
                    val yMax = latToTileY(minLat, zoom)
                    for (x in min(xMin, xMax)..max(xMin, xMax)) {
                        for (y in min(yMin, yMax)..max(yMin, yMax)) {
                            tileList.add(MapTileIndex.getTileIndex(zoom, x, y))
                        }
                    }
                }

                for (idx in tileList) {
                    if (isFinishing || isDestroyed) break
                    try {
                        val urlStr = tileSource.getTileURLString(idx)
                        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                            setRequestProperty("User-Agent", "KAUpilot-OfflineCache/2.0")
                            connectTimeout = 6_000
                            readTimeout = 6_000
                        }
                        if (conn.responseCode == 200) {
                            val bytes = conn.inputStream.use { it.readBytes() }
                            if (bytes.isNotEmpty()) {
                                writer.saveFile(tileSource, idx, ByteArrayInputStream(bytes), null)
                                downloaded++
                            }
                        }
                        Thread.sleep(65L) // Sunucu engelini ve bellek şişmesini önler
                    } catch (_: Exception) {
                        // Tekil kare hatasında uygulamayı atma, sıradakine geç
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    writer?.onDetach()
                } catch (_: Exception) {
                }
                isDownloadingCache.set(false)
                if (!isFinishing && !isDestroyed) {
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            "Çevrimdışı harita tamamlandı ($downloaded kare önbellekte).",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }.start()
    }

    private fun lonToTileX(lon: Double, zoom: Int): Int {
        val n = 1 shl zoom
        return (((lon + 180.0) / 360.0) * n).toInt().coerceIn(0, n - 1)
    }

    private fun latToTileY(lat: Double, zoom: Int): Int {
        val n = 1 shl zoom
        val rad = Math.toRadians(lat)
        val y = (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n
        return y.toInt().coerceIn(0, n - 1)
    }

    // ==================== YEREL SÜRÜCÜ / ARAÇ PROFİLİ SİSTEMİ ====================

    private fun ensureDefaultProfileExists() {
        val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
        val listStr = prefs.getString("profiles_list", null)
        if (listStr.isNullOrBlank()) {
            val arr = JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "default_driver")
                    put("name", "Ana Sürücü")
                    put("car", "Araç 1")
                })
            }
            prefs.edit()
                .putString("profiles_list", arr.toString())
                .putString("active_profile_id", "default_driver")
                .apply()
        }
    }

    private fun getActiveProfileName(): String {
        val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
        val activeId = TrackingService.getActiveProfileId(this)
        val arr = JSONArray(prefs.getString("profiles_list", "[]") ?: "[]")
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("id") == activeId) {
                val pName = obj.optString("name", "Ana Sürücü")
                val car = obj.optString("car", "")
                return if (car.isNotBlank()) "$pName ($car)" else pName
            }
        }
        return "Ana Sürücü"
    }

    private fun refreshProfileBadge() {
        tvActiveProfileBadge?.text = "Profil: ${getActiveProfileName()}  ▾"
        myCarMarker?.title = getActiveProfileName()
    }

    private fun showProfileManagerDialog() {
        val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString("profiles_list", "[]") ?: "[]")
        val activeId = TrackingService.getActiveProfileId(this)

        val labels = mutableListOf<String>()
        val ids = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id")
            val name = obj.optString("name", "Sürücü")
            val car = obj.optString("car", "")
            val prefix = if (id == activeId) "✓ " else "   "
            labels.add("$prefix$name${if (car.isNotBlank()) " - $car" else ""}")
            ids.add(id)
        }

        AlertDialog.Builder(this)
            .setTitle("Yerel Sürücü / Araç Profilleri")
            .setItems(labels.toTypedArray()) { _, which ->
                val selectedId = ids[which]
                prefs.edit().putString("active_profile_id", selectedId).apply()
                refreshProfileBadge()
                lastKnownPoint?.let { refreshMapOverlaysAround(it, force = true) }
                Toast.makeText(this, "Aktif profil: ${getActiveProfileName()}", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Yeni Profil Ekle") { _, _ ->
                showCreateProfileDialog()
            }
            .setNeutralButton("Profil Ayarları") { _, _ ->
                showProfileSettingsDialog()
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun showCreateProfileDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 10)
        }
        val etDriver = EditText(this).apply { hint = "Sürücü adı (Örn: Sadık)" }
        val etCar = EditText(this).apply { hint = "Araç adı/plaka (Örn: Tempra 1.6 SX)" }
        layout.addView(etDriver)
        layout.addView(etCar)

        AlertDialog.Builder(this)
            .setTitle("Yeni Yerel Profil Oluştur")
            .setView(layout)
            .setPositiveButton("Oluştur ve Seç") { _, _ ->
                val dName = etDriver.text.toString().trim().ifEmpty { "Sürücü" }
                val cName = etCar.text.toString().trim()
                val newId = "prof_${UUID.randomUUID().toString().take(8)}"

                val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
                val arr = JSONArray(prefs.getString("profiles_list", "[]") ?: "[]")
                arr.put(JSONObject().apply {
                    put("id", newId)
                    put("name", dName)
                    put("car", cName)
                })
                prefs.edit()
                    .putString("profiles_list", arr.toString())
                    .putString("active_profile_id", newId)
                    .apply()

                refreshProfileBadge()
                lastKnownPoint?.let { refreshMapOverlaysAround(it, force = true) }
                Toast.makeText(this, "Profil oluşturuldu: ${getActiveProfileName()}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showProfileSettingsDialog() {
        val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
        val pid = TrackingService.getActiveProfileId(this)

        val vehicleKeys = arrayOf("otomobil", "kamyonet", "otobus", "kamyon", "motosiklet")
        val vehicleLabels = arrayOf("Otomobil", "Kamyonet", "Otobüs", "Kamyon", "Motosiklet")
        val currentVehicle = prefs.getString("vehicle_type_$pid", "otomobil") ?: "otomobil"
        val currentTol = prefs.getInt("tolerance_pct_$pid", 10)
        val currentVoice = prefs.getBoolean("voice_enabled_$pid", true)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 10)
        }
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, vehicleLabels)
            setSelection(max(0, vehicleKeys.indexOf(currentVehicle)))
        }
        val etTol = EditText(this).apply {
            hint = "Hız toleransı % (Örn: 10)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(currentTol.toString())
        }
        val cbVoice = CheckBox(this).apply {
            text = "Sesli uyarılar aktif (kısa mod)"
            isChecked = currentVoice
        }
        layout.addView(TextView(this).apply { text = "Araç Sınıfı (${getActiveProfileName()}):" })
        layout.addView(spinner)
        layout.addView(TextView(this).apply { text = "Yasal Tolerans (%):" })
        layout.addView(etTol)
        layout.addView(cbVoice)

        AlertDialog.Builder(this)
            .setTitle("Profil Sürüş Ayarları")
            .setView(layout)
            .setPositiveButton("Kaydet") { _, _ ->
                val selKey = vehicleKeys[spinner.selectedItemPosition]
                val tol = (etTol.text.toString().toIntOrNull() ?: 10).coerceIn(0, 20)
                prefs.edit()
                    .putString("vehicle_type_$pid", selKey)
                    .putInt("tolerance_pct_$pid", tol)
                    .putBoolean("voice_enabled_$pid", cbVoice.isChecked)
                    .apply()
                Toast.makeText(this, "Profil ayarları kaydedildi.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showTripHistoryDialog() {
        val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
        val pid = TrackingService.getActiveProfileId(this)
        val arr = JSONArray(prefs.getString("trip_history_$pid", "[]") ?: "[]")

        val sb = StringBuilder()
        if (arr.length() == 0) {
            sb.append("Bu profil için henüz EDS geçiş kaydı yok.")
        } else {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                sb.append("• ${o.optString("date")}\n")
                sb.append("  ${o.optString("corridor")}\n")
                sb.append("  Ort: ${o.optInt("avgSpeed")} km/s | Limit: ${o.optInt("limit")} | ${o.optString("status")}\n\n")
            }
        }

        val tv = TextView(this).apply {
            text = sb.toString()
            setPadding(40, 24, 40, 24)
            textSize = 14f
        }
        val scroll = ScrollView(this).apply { addView(tv) }

        AlertDialog.Builder(this)
            .setTitle("Geçmiş (${getActiveProfileName()})")
            .setView(scroll)
            .setPositiveButton("Tamam", null)
            .show()
    }

    private fun showLpgCalculatorDialog() {
        val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
        val pid = TrackingService.getActiveProfileId(this)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 10)
        }
        val etTank = EditText(this).apply {
            hint = "Alınan LPG (Litre)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(prefs.getString("lpg_liters_$pid", "32"))
        }
        val etCons = EditText(this).apply {
            hint = "100 km tüketim (Litre)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(prefs.getString("lpg_cons_$pid", "9.5"))
        }
        val tvResult = TextView(this).apply {
            textSize = 15f
            setPadding(0, 16, 0, 8)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        layout.addView(etTank)
        layout.addView(etCons)
        layout.addView(tvResult)

        AlertDialog.Builder(this)
            .setTitle("LPG Menzil (${getActiveProfileName()})")
            .setView(layout)
            .setPositiveButton("Hesapla") { _, _ ->
                val liters = etTank.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
                val cons = etCons.text.toString().replace(",", ".").toDoubleOrNull() ?: 9.5
                prefs.edit()
                    .putString("lpg_liters_$pid", liters.toString())
                    .putString("lpg_cons_$pid", cons.toString())
                    .apply()
                val rangeKm = if (cons > 0) (liters / cons) * 100.0 else 0.0
                Toast.makeText(
                    this,
                    "Tahmini LPG Menzili: ${String.format(Locale.US, "%.0f km", rangeKm)}",
                    Toast.LENGTH_LONG
                ).show()
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        val filter = IntentFilter(TrackingService.ACTION_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(serviceReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(serviceReceiver, filter)
        }
        updateTrackingButtonVisual()
        refreshProfileBadge()
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
        try {
            unregisterReceiver(serviceReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        try {
            uiLocationCallback?.let { fusedClient.removeLocationUpdates(it) }
        } catch (_: Exception) {
        }
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
