package com.kau.alert

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.media.AudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

class TrackingService : Service() {

    data class Corridor(
        val id: String,
        val name: String,
        val startLat: Double,
        val startLon: Double,
        val endLat: Double,
        val endLon: Double,
        val distanceKm: Double,
        val limits: Map<String, Int>,
        val isManual: Boolean = false,
        val overpassExitLat: Double = 0.0,
        val overpassExitLon: Double = 0.0,
        val overpassExitDistKm: Double = 0.0,
        val isOverpassBranch: Boolean = false
    )

    data class SpotCamera(
        val id: String,
        val name: String,
        val type: String, // "RADAR" veya "RED_LIGHT"
        val lat: Double,
        val lon: Double,
        val speedLimit: Int,
        val bearing: Float = -1f // Opsiyonel kamera yönü (0-360), -1 ise tüm yönler
    )

    companion object {
        const val ACTION_START = "com.kau.alert.ACTION_START"
        const val ACTION_STOP = "com.kau.alert.ACTION_STOP"
        const val ACTION_TOGGLE_PAUSE = "com.kau.alert.ACTION_TOGGLE_PAUSE"
        const val ACTION_START_MANUAL = "com.kau.alert.ACTION_START_MANUAL"
        const val ACTION_SET_VEHICLE = "com.kau.alert.ACTION_SET_VEHICLE"
        const val ACTION_SET_AUTO_START = "com.kau.alert.ACTION_SET_AUTO_START"
        const val ACTION_RELOAD_CORRIDORS = "com.kau.alert.ACTION_RELOAD_CORRIDORS"
        const val ACTION_RELOAD_LPG = "com.kau.alert.ACTION_RELOAD_LPG"
        const val ACTION_SPEAK = "com.kau.alert.ACTION_SPEAK"
        const val ACTION_UI_UPDATE = "com.kau.alert.ACTION_UI_UPDATE"
        const val ACTION_TRIP_FINISHED = "com.kau.alert.ACTION_TRIP_FINISHED"
        const val ACTION_LOW_FUEL_ALERT = "com.kau.alert.ACTION_LOW_FUEL_ALERT"

        const val PREFS_NAME = "kau_alert_prefs"
        const val KEY_CUSTOM_CORRIDORS = "custom_corridors"
        const val KEY_SPOT_CAMERAS = "spot_cameras_v1"
        const val KEY_BT_AUTO_DEVICE = "bt_auto_device_name"
        const val KEY_BT_AUTO_ENABLED = "bt_auto_enabled"
        const val KEY_LIVE_REC_START_LAT = "live_rec_start_lat"
        const val KEY_LIVE_REC_START_LON = "live_rec_start_lon"
        const val KEY_LIVE_REC_START_TIME = "live_rec_start_time"

        const val KEY_SAFETY_MARGIN = "safety_margin"
        const val KEY_VOICE_ENABLED = "voice_enabled"
        const val KEY_NIGHT_MODE = "night_mode"
        const val KEY_AUTO_START = "auto_start"
        const val KEY_VEHICLE_TYPE = "vehicle_type"
        const val KEY_TRIP_HISTORY = "trip_history"
        const val KEY_SEARCH_HISTORY = "search_history"

        const val KEY_LPG_TANK_LITERS = "lpg_tank_liters"
        const val KEY_LPG_REMAINING_LITERS = "lpg_remaining_liters"
        const val KEY_LPG_WARN_KM = "lpg_warn_km"
        const val KEY_LPG_LOW_WARNED = "lpg_low_warned"
        const val LPG_CITY_KM_PER_LITER = 10.0
        const val LPG_HIGHWAY_KM_PER_LITER = 12.0

        private const val CHANNEL_ID = "kau_alert_tracking_channel"
        private const val NOTIFICATION_ID = 4201

        @Volatile
        var isRunning: Boolean = false

        @Volatile
        var isPaused: Boolean = false

        @Volatile
        var lastLocation: Location? = null

        @Volatile
        var currentVehicleType: String = "otomobil"

        @Volatile
        var autoStartEnabled: Boolean = true

        @Volatile
        var loadedCorridors: List<Corridor> = emptyList()

        @Volatile
        var loadedSpotCameras: List<SpotCamera> = emptyList()

        @Volatile
        var currentActiveCorridorId: String? = null

        @Volatile
        var isCurrentDanger: Boolean = false

        @Volatile
        var pendingFinishedTripJson: String? = null

        fun getBuiltInCorridors(): List<Corridor> {
            val limits82 = mapOf(
                "otomobil" to 82,
                "kamyonet" to 70,
                "otobus" to 70,
                "kamyon" to 60,
                "motosiklet" to 82
            )
            val limits70 = mapOf(
                "otomobil" to 70,
                "kamyonet" to 60,
                "otobus" to 60,
                "kamyon" to 50,
                "motosiklet" to 70
            )
            val limits110 = mapOf(
                "otomobil" to 110,
                "kamyonet" to 90,
                "otobus" to 90,
                "kamyon" to 85,
                "motosiklet" to 100
            )
            return listOf(
                Corridor(
                    id = "yeni_istanbul_afyon_yonu",
                    name = "Yeni İstanbul Cad. (Afyon Yönü Ana Hat)",
                    startLat = 37.962944,
                    startLon = 32.514722,
                    endLat = 38.004389,
                    endLon = 32.520139,
                    distanceKm = 4.65,
                    limits = limits82,
                    overpassExitLat = 37.992667,
                    overpassExitLon = 32.518528,
                    overpassExitDistKm = 3.32
                ),
                Corridor(
                    id = "yeni_istanbul_afyon_1_ara_cikis",
                    name = "Yeni İstanbul Cad. (Afyon 1. Ara Çıkış)",
                    startLat = 37.962944,
                    startLon = 32.514722,
                    endLat = 37.992667,
                    endLon = 32.518528,
                    distanceKm = 3.32,
                    limits = limits82,
                    isOverpassBranch = true
                ),
                Corridor(
                    id = "yeni_istanbul_afyon_2_ara_giris",
                    name = "Yeni İstanbul Cad. (Afyon 2. Ara Giriş - Çıkış)",
                    startLat = 37.996528,
                    startLon = 32.519389,
                    endLat = 38.004389,
                    endLon = 32.520139,
                    distanceKm = 0.88,
                    limits = limits82
                ),
                Corridor(
                    id = "yeni_istanbul_adana_yonu",
                    name = "Yeni İstanbul Cad. (Adana Yönü Ana Hat)",
                    startLat = 38.004389,
                    startLon = 32.520139,
                    endLat = 37.962944,
                    endLon = 32.514722,
                    distanceKm = 4.65,
                    limits = limits82,
                    overpassExitLat = 37.996583,
                    overpassExitLon = 32.519028,
                    overpassExitDistKm = 0.88
                ),
                Corridor(
                    id = "yeni_istanbul_adana_2_ara_cikis",
                    name = "Yeni İstanbul Cad. (Adana 2. Ara Çıkış)",
                    startLat = 38.004389,
                    startLon = 32.520139,
                    endLat = 37.996583,
                    endLon = 32.519028,
                    distanceKm = 0.88,
                    limits = limits82,
                    isOverpassBranch = true
                ),
                Corridor(
                    id = "yeni_istanbul_adana_1_ara_giris",
                    name = "Yeni İstanbul Cad. (Adana 1. Ara Giriş - Çıkış)",
                    startLat = 37.992639,
                    startLon = 32.518861,
                    endLat = 37.962944,
                    endLon = 32.514722,
                    distanceKm = 3.32,
                    limits = limits82
                ),
                Corridor(
                    id = "koridor_2_gidis",
                    name = "EDS Koridor 2 (Gidiş Yönü)",
                    startLat = 37.939806,
                    startLon = 32.511583,
                    endLat = 37.922500,
                    endLon = 32.508250,
                    distanceKm = 1.95,
                    limits = limits70
                ),
                Corridor(
                    id = "koridor_2_donus",
                    name = "EDS Koridor 2 (Dönüş Yönü)",
                    startLat = 37.922500,
                    startLon = 32.508250,
                    endLat = 37.939806,
                    endLon = 32.511583,
                    distanceKm = 1.95,
                    limits = limits70
                ),
                Corridor(
                    id = "koridor_3_gidis",
                    name = "EDS Koridor 3 (Gidiş Yönü)",
                    startLat = 37.915139,
                    startLon = 32.505472,
                    endLat = 37.906056,
                    endLon = 32.495778,
                    distanceKm = 1.32,
                    limits = limits70
                ),
                Corridor(
                    id = "koridor_3_donus",
                    name = "EDS Koridor 3 (Dönüş Yönü)",
                    startLat = 37.906056,
                    startLon = 32.495778,
                    endLat = 37.915139,
                    endLon = 32.505472,
                    distanceKm = 1.32,
                    limits = limits70
                ),
                Corridor(
                    id = "ilgin_yolu_1_afyon",
                    name = "Ilgın Yolu 1. Etap (Afyon Yönü)",
                    startLat = 38.050528,
                    startLon = 32.516667,
                    endLat = 38.231389,
                    endLon = 32.252583,
                    distanceKm = 31.20,
                    limits = limits110
                ),
                Corridor(
                    id = "ilgin_yolu_1_konya",
                    name = "Ilgın Yolu 1. Etap (Konya Yönü)",
                    startLat = 38.231250,
                    startLon = 32.252472,
                    endLat = 38.050528,
                    endLon = 32.516667,
                    distanceKm = 31.20,
                    limits = limits110
                ),
                Corridor(
                    id = "ilgin_yolu_2_afyon",
                    name = "Ilgın Yolu 2. Etap (Afyon Yönü)",
                    startLat = 38.243778,
                    startLon = 32.184028,
                    endLat = 38.284000,
                    endLon = 31.955444,
                    distanceKm = 20.80,
                    limits = limits110
                ),
                Corridor(
                    id = "ilgin_yolu_2_konya",
                    name = "Ilgın Yolu 2. Etap (Konya Yönü)",
                    startLat = 38.283889,
                    startLon = 31.955500,
                    endLat = 38.243778,
                    endLon = 32.184028,
                    distanceKm = 20.80,
                    limits = limits110
                ),
                Corridor(
                    id = "konya_sultanhani_aksaray",
                    name = "Konya - Sultanhanı Yolu (Sultanhanı Yönü)",
                    startLat = 37.965639,
                    startLon = 32.657694,
                    endLat = 38.249611,
                    endLon = 33.524722,
                    distanceKm = 83.40,
                    limits = limits110
                ),
                Corridor(
                    id = "konya_sultanhani_konya",
                    name = "Konya - Sultanhanı Yolu (Konya Yönü)",
                    startLat = 38.249833,
                    startLon = 33.524722,
                    endLat = 37.965639,
                    endLon = 32.657694,
                    distanceKm = 83.40,
                    limits = limits110
                ),
                Corridor(
                    id = "sultanhani_aksaray_aksaray",
                    name = "Sultanhanı - Aksaray Yolu (Aksaray Yönü)",
                    startLat = 38.252194,
                    startLon = 33.566917,
                    endLat = 38.341417,
                    endLon = 33.947083,
                    distanceKm = 35.10,
                    limits = limits110
                ),
                Corridor(
                    id = "sultanhani_aksaray_sultanhani",
                    name = "Sultanhanı - Aksaray Yolu (Sultanhanı Yönü)",
                    startLat = 38.341500,
                    startLon = 33.946944,
                    endLat = 38.252333,
                    endLon = 33.566917,
                    distanceKm = 35.10,
                    limits = limits110
                ),
                Corridor(
                    id = "konya_adana_ana_hat",
                    name = "Konya - Adana Yolu (Ana Hat)",
                    startLat = 37.898528,
                    startLon = 32.536583,
                    endLat = 37.870472,
                    endLon = 32.548083,
                    distanceKm = 3.35,
                    limits = limits70,
                    overpassExitLat = 37.893889,
                    overpassExitLon = 32.538722,
                    overpassExitDistKm = 0.56
                ),
                Corridor(
                    id = "konya_adana_1_ust_cikis",
                    name = "Konya - Adana Yolu (1. Üst Geçit Çıkışı)",
                    startLat = 37.898528,
                    startLon = 32.536583,
                    endLat = 37.893889,
                    endLon = 32.538722,
                    distanceKm = 0.56,
                    limits = limits70,
                    isOverpassBranch = true
                ),
                Corridor(
                    id = "konya_adana_1_ust_giris",
                    name = "Konya - Adana Yolu (1. Üst Geçit Giriş - Çıkış)",
                    startLat = 37.890000,
                    startLon = 32.540583,
                    endLat = 37.870472,
                    endLon = 32.548083,
                    distanceKm = 2.32,
                    limits = limits70
                ),
                Corridor(
                    id = "adana_konya_ana_hat",
                    name = "Adana - Konya Yolu (Ana Hat)",
                    startLat = 37.870472,
                    startLon = 32.548083,
                    endLat = 37.898528,
                    endLon = 32.536583,
                    distanceKm = 3.35,
                    limits = limits70,
                    overpassExitLat = 37.890000,
                    overpassExitLon = 32.540583,
                    overpassExitDistKm = 2.32
                ),
                Corridor(
                    id = "adana_konya_1_ust_cikis",
                    name = "Adana - Konya Yolu (1. Üst Geçit Çıkışı)",
                    startLat = 37.870472,
                    startLon = 32.548083,
                    endLat = 37.890000,
                    endLon = 32.540583,
                    distanceKm = 2.32,
                    limits = limits70,
                    isOverpassBranch = true
                ),
                Corridor(
                    id = "adana_konya_1_ust_giris",
                    name = "Adana - Konya Yolu (1. Üst Geçit Giriş - Çıkış)",
                    startLat = 37.893889,
                    startLon = 32.538722,
                    endLat = 37.898528,
                    endLon = 32.536583,
                    distanceKm = 0.56,
                    limits = limits70
                ),
                Corridor(
                    id = "aliya_begovic_organize",
                    name = "Aliya İzzetbegoviç Cad. (Organize Yönü)",
                    startLat = 38.023639,
                    startLon = 32.525306,
                    endLat = 37.999639,
                    endLon = 32.576917,
                    distanceKm = 5.35,
                    limits = limits82
                ),
                Corridor(
                    id = "aliya_begovic_merkez",
                    name = "Aliya İzzetbegoviç Cad. (Merkez Yönü)",
                    startLat = 37.999639,
                    startLon = 32.576917,
                    endLat = 38.023639,
                    endLon = 32.525306,
                    distanceKm = 5.35,
                    limits = limits82
                )
            )
        }
    }

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeechText: String? = null

    private val corridors = mutableListOf<Corridor>()
    private val spotCameras = mutableListOf<SpotCamera>()
    private var activeCorridor: Corridor? = null
    private var entryTimeMillis: Long = 0L
    private var lastTrackLocation: Location? = null
    private var manualTraveledKm: Double = 0.0
    private var lastCorridorTraveledKm: Double = 0.0
    private var lastCorridorRemainingKm: Double = 0.0

    // 500m ön uyarı ve sabit kamera uyarı hafızası
    private val preWarnedCorridorTimestamps = mutableMapOf<String, Long>()
    private val warnedSpotCameraTimestamps = mutableMapOf<String, Long>()

    // Alt geçit / üst geçit 150 metre doğrulama durumu
    private var pendingOverpassCrossMillis: Long = 0L
    private var pendingOverpassElapsedSec: Double = 0.0
    private var overpassBypassedForCurrentRun: Boolean = false

    private var lastWarningMillis: Long = 0L
    private var wasOverSpeed: Boolean = false
    private var recentlyFinishedId: String? = null
    private var recentlyFinishedMillis: Long = 0L

    private var trackingStartMillis: Long = 0L
    private var movingMillis: Long = 0L
    private var stoppedMillis: Long = 0L
    private var pausedMillis: Long = 0L
    private var lastTimerTickMillis: Long = 0L
    private var lastTripLocation: Location? = null

    private var maxSpeedKmh: Int = 0
    private var totalDistanceKm: Double = 0.0
    private var cityDistanceKm: Double = 0.0
    private var highwayDistanceKm: Double = 0.0
    private var violationCount: Int = 0
    private var tripLpgStartLiters: Double = 26.0

    private val tripBreadcrumbs = mutableListOf<Pair<Double, Double>>()
    private var lastBreadcrumbLocation: Location? = null

    private var lpgRemainingLiters: Double = 26.0
    private var lpgWarnKm: Int = 40
    private var lpgLowWarned: Boolean = false
    private var lpgUnsavedKmAccumulator: Double = 0.0

    private var nearestCorridorName: String = "Yeni İstanbul Cad."
    private var nearestCorridorDistKm: Double = 0.0
    private var currentOfficialLimit: Int = 82
    private var currentTargetSpeed: Int = 78

    private val timerHandler = Handler(Looper.getMainLooper())

    private var lastStatus = "BEKLEMEDE"
    private var lastCorridorName = "Aktif EDS Koridoru Yok"
    private var lastLimitInfo = "Kayıtlı yönler hazır"
    private var lastRemDistText = "Kalan: -- km"
    private var lastRemTimeText = "Güvenli Süre: --:--"
    private var lastCurrentSpeed = 0
    private var lastDisplayAvgSpeed = 0
    private var lastOverallAvgSpeed = 0
    private var lastIsDanger = false

    // Oto teyp Bluetooth bağlantı dinleyicisi
    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_BT_AUTO_ENABLED, false)) return
            val targetName = prefs.getString(KEY_BT_AUTO_DEVICE, "") ?: ""
            if (targetName.isBlank()) return

            @Suppress("DEPRECATION")
            val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent?.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                intent?.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
            val devName = try {
                device?.name ?: ""
            } catch (_: SecurityException) {
                ""
            }
            if (!devName.equals(targetName, ignoreCase = true)) return

            when (intent?.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    if (!isRunning) {
                        speak("Oto teyp bağlandı, sürüş takibi başladı.")
                        startForegroundTracking()
                    }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    if (isRunning) {
                        stopTracking()
                    }
                }
            }
        }
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            val now = System.currentTimeMillis()
            val delta = (now - lastTimerTickMillis).coerceAtLeast(0L)
            lastTimerTickMillis = now

            if (isPaused) {
                // Mola butonuna basılıysa SADECE mola sayacı artar, aktif sürüş süresi donar
                pausedMillis += delta
            } else {
                val speedKmh = lastLocation?.let { if (it.hasSpeed()) it.speed * 3.6f else 0f } ?: 0f
                if (speedKmh >= 3.0f) {
                    movingMillis += delta
                } else {
                    stoppedMillis += delta
                }
            }

            // Aktif EDS koridoru içindeyken mola verilse bile güvenli süreyi ve düşen ortalama hızı canlı güncelle
            if (activeCorridor != null) {
                val curSpd = if (isPaused) 0 else (lastLocation?.let { if (it.hasSpeed()) (it.speed * 3.6f).toInt() else 0 } ?: 0)
                val overallAvg = if (movingMillis > 3000L && totalDistanceKm > 0.02) {
                    (totalDistanceKm / (movingMillis / 3_600_000.0)).toInt()
                } else {
                    curSpd
                }
                refreshActiveCorridorLive(now, curSpd, overallAvg)
            }

            sendCurrentStateBroadcast()
            timerHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        initTtsEngine(tryGoogleFirst = true)
        createNotificationChannel()
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        autoStartEnabled = prefs.getBoolean(KEY_AUTO_START, true)
        currentVehicleType = prefs.getString(KEY_VEHICLE_TYPE, "otomobil") ?: "otomobil"
        loadLpgState()
        loadAllCorridors()

        try {
            val btFilter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(btReceiver, btFilter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(btReceiver, btFilter)
            }
        } catch (_: Exception) {
        }

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                lastLocation = loc
                try {
                    processLocation(loc)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun loadLpgState() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        lpgRemainingLiters = prefs.getFloat(KEY_LPG_REMAINING_LITERS, 26.0f).toDouble().coerceAtLeast(0.0)
        lpgWarnKm = prefs.getInt(KEY_LPG_WARN_KM, 40).coerceIn(10, 150)
        lpgLowWarned = prefs.getBoolean(KEY_LPG_LOW_WARNED, false)
    }

    private fun saveLpgState() {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_LPG_REMAINING_LITERS, lpgRemainingLiters.toFloat())
            .putBoolean(KEY_LPG_LOW_WARNED, lpgLowWarned)
            .apply()
    }

    private fun initTtsEngine(tryGoogleFirst: Boolean) {
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                configureTtsAudioAndLanguage()
            } else if (tryGoogleFirst) {
                initTtsEngine(tryGoogleFirst = false)
            }
        }
        tts = if (tryGoogleFirst) {
            TextToSpeech(this, listener, "com.google.android.tts")
        } else {
            TextToSpeech(this, listener)
        }
    }

    private fun configureTtsAudioAndLanguage() {
        tts?.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        var res = tts?.setLanguage(Locale("tr", "TR"))
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            res = tts?.setLanguage(Locale.getDefault())
        }
        ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
        if (ttsReady) {
            val queued = pendingSpeechText
            pendingSpeechText = null
            if (!queued.isNullOrBlank()) {
                speak(queued)
            }
        }
    }

    private fun isVoiceEnabled(): Boolean {
        return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_VOICE_ENABLED, true)
    }

    private fun getSafetyMargin(): Int {
        return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_SAFETY_MARGIN, 4)
            .coerceIn(0, 15)
    }

    private fun speak(text: String) {
        if (!isVoiceEnabled()) return
        if (!ttsReady || tts == null) {
            pendingSpeechText = text
            return
        }
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "kau_tts_${System.currentTimeMillis()}")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startForegroundTracking()
            ACTION_STOP -> stopTracking()
            ACTION_TOGGLE_PAUSE -> togglePauseState()
            ACTION_SET_VEHICLE -> {
                currentVehicleType = intent.getStringExtra("vehicleType") ?: "otomobil"
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString(KEY_VEHICLE_TYPE, currentVehicleType).apply()
                sendCurrentStateBroadcast()
            }
            ACTION_SET_AUTO_START -> {
                autoStartEnabled = intent.getBooleanExtra("autoStart", true)
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_AUTO_START, autoStartEnabled).apply()
                sendCurrentStateBroadcast()
            }
            ACTION_RELOAD_CORRIDORS -> {
                loadAllCorridors()
                sendCurrentStateBroadcast()
            }
            ACTION_RELOAD_LPG -> {
                loadLpgState()
                sendCurrentStateBroadcast()
            }
            ACTION_SPEAK -> {
                val msg = intent.getStringExtra("text")
                if (!msg.isNullOrBlank()) speak(msg)
            }
            ACTION_START_MANUAL -> {
                val distKm = intent.getDoubleExtra("distanceKm", 0.0)
                val limitKmh = intent.getIntExtra("limitKmh", 82)
                if (distKm > 0.05 && limitKmh > 10) {
                    if (!isRunning) {
                        startForegroundTracking()
                    }
                    isPaused = false
                    val manual = Corridor(
                        id = "manual_${System.currentTimeMillis()}",
                        name = "Manuel Koridor (${String.format(Locale.US, "%.1f", distKm)} km)",
                        startLat = 0.0,
                        startLon = 0.0,
                        endLat = 0.0,
                        endLon = 0.0,
                        distanceKm = distKm,
                        limits = mapOf(currentVehicleType to limitKmh),
                        isManual = true
                    )
                    enterCorridor(manual)
                }
            }
        }
        return START_STICKY
    }

    private fun togglePauseState() {
        if (!isRunning) return
        val now = System.currentTimeMillis()
        val delta = (now - lastTimerTickMillis).coerceAtLeast(0L)
        lastTimerTickMillis = now
        if (isPaused) {
            pausedMillis += delta
        } else {
            val speedKmh = lastLocation?.let { if (it.hasSpeed()) it.speed * 3.6f else 0f } ?: 0f
            if (speedKmh >= 3.0f) {
                movingMillis += delta
            } else {
                stoppedMillis += delta
            }
        }

        isPaused = !isPaused
        lastTripLocation = null
        lastTrackLocation = lastLocation
        if (isPaused) {
            saveLpgState()
            speak("Sürüş molası verildi.")
            updateNotification("Mola Verildi | Mesafe: ${String.format(Locale.US, "%.1f", totalDistanceKm)} km")
        } else {
            speak("Mola bitti, takip devam ediyor.")
        }
        sendCurrentStateBroadcast()
    }

    private fun startForegroundTracking() {
        if (isRunning) return
        val notification = buildNotification("EDS koridorları taranıyor...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        isRunning = true
        isPaused = false
        val now = System.currentTimeMillis()
        trackingStartMillis = now
        lastTimerTickMillis = now
        movingMillis = 0L
        stoppedMillis = 0L
        pausedMillis = 0L
        lastTripLocation = lastLocation

        maxSpeedKmh = 0
        totalDistanceKm = 0.0
        cityDistanceKm = 0.0
        highwayDistanceKm = 0.0
        violationCount = 0
        lpgUnsavedKmAccumulator = 0.0
        loadLpgState()
        tripLpgStartLiters = lpgRemainingLiters

        tripBreadcrumbs.clear()
        lastBreadcrumbLocation = null
        lastLocation?.let { loc ->
            tripBreadcrumbs.add(loc.latitude to loc.longitude)
            lastBreadcrumbLocation = loc
        }

        timerHandler.removeCallbacks(timerRunnable)
        timerHandler.postDelayed(timerRunnable, 1000L)

        requestLocationUpdates()
        speak("Sürüş takibi başlatıldı.")
        updateStateAndBroadcast(
            status = "AKTİF",
            corridorName = "Koridor dışı",
            limitInfo = "Kayıtlı ${corridors.size} yön izleniyor",
            remainingDistText = "Kalan: -- km",
            remainingTimeText = "Güvenli Süre: --:--",
            currentSpeed = 0,
            displayAvgSpeed = 0,
            overallAvgSpeed = 0,
            isDanger = false
        )
    }

    private fun stopTracking() {
        saveLpgState()

        if (totalDistanceKm >= 0.30) {
            val now = System.currentTimeMillis()
            val totalTripDurationMs = (movingMillis + stoppedMillis + pausedMillis).coerceAtLeast(0L)
            val avgSpeed = if (movingMillis > 3000L && totalDistanceKm > 0.02) {
                (totalDistanceKm / (movingMillis / 3_600_000.0)).toInt()
            } else {
                lastOverallAvgSpeed
            }
            val ptsArr = JSONArray()
            for (pt in tripBreadcrumbs) {
                ptsArr.put(JSONArray().apply {
                    put(pt.first)
                    put(pt.second)
                })
            }
            val tripObj = JSONObject().apply {
                put("id", "trip_$now")
                put("timestamp", now)
                put("distanceKm", String.format(Locale.US, "%.2f", totalDistanceKm).toDouble())
                put("cityKm", String.format(Locale.US, "%.2f", cityDistanceKm).toDouble())
                put("highwayKm", String.format(Locale.US, "%.2f", highwayDistanceKm).toDouble())
                put("durationMs", totalTripDurationMs)
                put("movingMs", movingMillis)
                put("stoppedMs", pausedMillis)
                put("avgSpeed", avgSpeed)
                put("maxSpeed", maxSpeedKmh)
                put("violations", violationCount)
                val usedLpg = (tripLpgStartLiters - lpgRemainingLiters).coerceAtLeast(0.0)
                put("lpgUsedLiters", String.format(Locale.US, "%.2f", usedLpg).toDouble())
                put("vehicleType", currentVehicleType)
                put("points", ptsArr)
            }
            pendingFinishedTripJson = tripObj.toString()
            sendBroadcast(Intent(ACTION_TRIP_FINISHED).apply { setPackage(packageName) })
        }

        isRunning = false
        isPaused = false
        activeCorridor = null
        currentActiveCorridorId = null
        isCurrentDanger = false
        pendingOverpassCrossMillis = 0L
        overpassBypassedForCurrentRun = false
        timerHandler.removeCallbacks(timerRunnable)
        fusedLocationClient.removeLocationUpdates(locationCallback)
        speak("Sürüş takibi durduruldu.")
        updateStateAndBroadcast(
            status = "BEKLEMEDE",
            corridorName = "Koridor dışı",
            limitInfo = "Kayıtlı ${corridors.size} yön hazır",
            remainingDistText = "Kalan: -- km",
            remainingTimeText = "Güvenli Süre: --:--",
            currentSpeed = 0,
            displayAvgSpeed = 0,
            overallAvgSpeed = 0,
            isDanger = false
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun requestLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
            .setMinUpdateIntervalMillis(1000L)
            .build()
        fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
    }

    private fun loadAllCorridors() {
        corridors.clear()
        val seenIds = mutableSetOf<String>()
        fun addUnique(list: List<Corridor>) {
            for (c in list) {
                if (seenIds.add(c.id)) {
                    corridors.add(c)
                }
            }
        }
        try {
            val jsonStr = assets.open("corridors.json").bufferedReader().use { it.readText() }
            addUnique(parseCorridorJson(jsonStr))
        } catch (_: Exception) {
        }
        addUnique(getBuiltInCorridors())
        try {
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val customStr = prefs.getString(KEY_CUSTOM_CORRIDORS, "[]") ?: "[]"
            addUnique(parseCorridorJson(customStr))
        } catch (_: Exception) {
        }
        loadedCorridors = corridors.toList()
        nearestCorridorName = corridors.firstOrNull()?.name ?: "Yeni İstanbul Cad."

        spotCameras.clear()
        val seenCamIds = mutableSetOf<String>()
        fun addUniqueCameras(camJsonStr: String) {
            try {
                val camArr = JSONArray(camJsonStr)
                for (i in 0 until camArr.length()) {
                    val o = camArr.getJSONObject(i)
                    val camId = o.getString("id")
                    if (seenCamIds.add(camId)) {
                        spotCameras.add(
                            SpotCamera(
                                id = camId,
                                name = o.getString("name"),
                                type = o.optString("type", "RADAR"),
                                lat = o.getDouble("lat"),
                                lon = o.getDouble("lon"),
                                speedLimit = o.optInt("speedLimit", 70),
                                bearing = o.optDouble("bearing", -1.0).toFloat()
                            )
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }

        // 1. Önce Türkiye geneli sabit radar/EDS kameralarını (assets/spot_cameras_tr.json) yükle
        try {
            val builtInCamStr = assets.open("spot_cameras_tr.json").bufferedReader().use { it.readText() }
            addUniqueCameras(builtInCamStr)
        } catch (_: Exception) {
        }

        // 2. Ardından kullanıcının kendi eklediği kameraları birleştir
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        addUniqueCameras(prefs.getString(KEY_SPOT_CAMERAS, "[]") ?: "[]")

        loadedSpotCameras = spotCameras.toList()
    }

    private fun parseCorridorJson(jsonStr: String): List<Corridor> {
        val result = mutableListOf<Corridor>()
        val array = JSONArray(jsonStr)
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val limitsObj = obj.optJSONObject("limits") ?: JSONObject()
            val limitsMap = mutableMapOf<String, Int>()
            limitsObj.keys().forEach { key ->
                limitsMap[key] = limitsObj.getInt(key)
            }
            result.add(
                Corridor(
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
        return result
    }

    private fun enterCorridor(corridor: Corridor) {
        activeCorridor = corridor
        currentActiveCorridorId = corridor.id
        entryTimeMillis = System.currentTimeMillis()
        lastTrackLocation = lastLocation
        manualTraveledKm = 0.0
        lastCorridorTraveledKm = 0.0
        lastCorridorRemainingKm = corridor.distanceKm
        lastWarningMillis = 0L
        wasOverSpeed = false
        pendingOverpassCrossMillis = 0L
        pendingOverpassElapsedSec = 0.0
        overpassBypassedForCurrentRun = false

        val officialLimit = corridor.limits[currentVehicleType] ?: corridor.limits["otomobil"] ?: 82
        val safeLimit = (officialLimit - getSafetyMargin()).coerceAtLeast(20)
        currentOfficialLimit = officialLimit
        currentTargetSpeed = safeLimit
        val safeRequiredSec = (corridor.distanceKm / safeLimit) * 3600.0

        val min = (safeRequiredSec.toInt()) / 60
        val sec = (safeRequiredSec.toInt()) % 60
        speak("EDS koridoruna girildi. Sınır $officialLimit, güvenli süre $min dakika $sec saniye.")
    }

    private fun finishCorridorWithCustomDistance(
        corridor: Corridor,
        effectiveDistanceKm: Double,
        elapsedSec: Double,
        customLabel: String? = null
    ) {
        val officialLimit = corridor.limits[currentVehicleType] ?: corridor.limits["otomobil"] ?: 82
        val officialMinSec = (effectiveDistanceKm / officialLimit) * 3600.0
        val labelNote = if (customLabel != null) ", $customLabel" else ""

        if (elapsedSec >= officialMinSec) {
            speak("EDS koridoru bitti$labelNote, geçiş güvenli.")
        } else {
            violationCount++
            speak("EDS koridoru bitti$labelNote, ortalama hız sınırı aşıldı.")
        }

        recentlyFinishedId = corridor.id
        recentlyFinishedMillis = System.currentTimeMillis()
        activeCorridor = null
        currentActiveCorridorId = null
        isCurrentDanger = false
        wasOverSpeed = false
        pendingOverpassCrossMillis = 0L
        overpassBypassedForCurrentRun = false
    }

    private fun finishCorridor(corridor: Corridor, elapsedSec: Double) {
        finishCorridorWithCustomDistance(corridor, corridor.distanceKm, elapsedSec, null)
    }

    private fun recordBreadcrumbIfNeeded(location: Location) {
        if (tripBreadcrumbs.size >= 1500) return
        val last = lastBreadcrumbLocation
        if (last == null || last.distanceTo(location) >= 40f) {
            tripBreadcrumbs.add(location.latitude to location.longitude)
            lastBreadcrumbLocation = location
        }
    }

    private fun deductLpgFuel(stepKm: Double, isHighway: Boolean) {
        val kmPerLiter = if (isHighway) LPG_HIGHWAY_KM_PER_LITER else LPG_CITY_KM_PER_LITER
        val consumedLiters = stepKm / kmPerLiter
        lpgRemainingLiters = (lpgRemainingLiters - consumedLiters).coerceAtLeast(0.0)
        lpgUnsavedKmAccumulator += stepKm
        if (lpgUnsavedKmAccumulator >= 0.25) {
            lpgUnsavedKmAccumulator = 0.0
            saveLpgState()
        }

        val estCityKm = (lpgRemainingLiters * LPG_CITY_KM_PER_LITER).toInt()
        val estHighwayKm = (lpgRemainingLiters * LPG_HIGHWAY_KM_PER_LITER).toInt()
        if (!lpgLowWarned && estCityKm <= lpgWarnKm) {
            lpgLowWarned = true
            saveLpgState()
            speak("LPG yakıtı azaldı. Kalan menzil $estCityKm kilometre.")
            sendBroadcast(Intent(ACTION_LOW_FUEL_ALERT).apply {
                setPackage(packageName)
                putExtra("remainingLiters", lpgRemainingLiters)
                putExtra("cityKm", estCityKm)
                putExtra("highwayKm", estHighwayKm)
            })
        }
    }

    private fun normalizeAngleDiff(a: Float, b: Float): Float {
        var diff = abs((a - b) % 360f)
        if (diff > 180f) diff = 360f - diff
        return diff
    }

    // Araç konumunun koridor ekseninden dik uzaklığı (metre) - Alt/üst geçit ve paralel yan yol ayrımı için
    private fun crossTrackDistanceMeters(loc: Location, c: Corridor): Float {
        val startLoc = Location("").apply {
            latitude = c.startLat
            longitude = c.startLon
        }
        val endLoc = Location("").apply {
            latitude = c.endLat
            longitude = c.endLon
        }
        val distStartToLoc = startLoc.distanceTo(loc).toDouble()
        val bearingStartToLoc = Math.toRadians(startLoc.bearingTo(loc).toDouble())
        val bearingStartToEnd = Math.toRadians(startLoc.bearingTo(endLoc).toDouble())
        return abs(distStartToLoc * sin(bearingStartToLoc - bearingStartToEnd)).toFloat()
    }

    private fun checkSpotCameras(location: Location, currentSpeedKmh: Int, now: Long) {
        val myLat = location.latitude
        val myLon = location.longitude
        for (cam in spotCameras) {
            // Hızlı koordinat kutusu filtresi (yaklaşık 500m dışındakileri anında atlar)
            if (abs(cam.lat - myLat) > 0.005 || abs(cam.lon - myLon) > 0.006) continue

            val camLoc = Location("").apply {
                latitude = cam.lat
                longitude = cam.lon
            }
            val dist = location.distanceTo(camLoc)
            if (dist in 60f..350f) {
                // YÖN KONTROLÜ: Ters şeritteki veya uzaklaşılan kamerayı sustur
                if (location.hasBearing() && currentSpeedKmh >= 10) {
                    val bearingToCam = location.bearingTo(camLoc)
                    // 1. Kamera aracın önünde olmalı (gidiş yönü ile kamera konumu arası <= 50 derece)
                    if (normalizeAngleDiff(location.bearing, bearingToCam) > 50f) continue
                    // 2. Kameranın kendi yönü tanımlıysa aynı yöne bakmalı
                    if (cam.bearing >= 0f && normalizeAngleDiff(location.bearing, cam.bearing) > 55f) continue
                }

                val lastWarn = warnedSpotCameraTimestamps[cam.id] ?: 0L
                if (now - lastWarn > 90_000L) {
                    warnedSpotCameraTimestamps[cam.id] = now
                    if (cam.type == "RED_LIGHT") {
                        speak("300 metre ileride kırmızı ışık kamerası.")
                    } else {
                        if (currentSpeedKmh > cam.speedLimit) {
                            speak("300 metre ileride sabit radar. Hızını ${cam.speedLimit} kilometreye düşür.")
                        } else {
                            speak("300 metre ileride sabit radar, sınır ${cam.speedLimit}.")
                        }
                    }
                }
            }
        }
    }

    private fun processLocation(location: Location) {
        val now = System.currentTimeMillis()
        if (isPaused) {
            // Mola açıkken mesafe ve LPG düşmez; koridordaysan EDS süresi canlı akmaya devam eder
            lastTripLocation = location
            lastTrackLocation = location
            if (activeCorridor != null) {
                val overallAvg = if (movingMillis > 3000L && totalDistanceKm > 0.02) {
                    (totalDistanceKm / (movingMillis / 3_600_000.0)).toInt()
                } else {
                    0
                }
                refreshActiveCorridorLive(now, 0, overallAvg)
            }
            sendCurrentStateBroadcast()
            return
        }

        if (recentlyFinishedId != null && now - recentlyFinishedMillis > 45_000L) {
            recentlyFinishedId = null
        }

        val currentSpeedKmh = if (location.hasSpeed()) (location.speed * 3.6f).toInt() else 0
        if (currentSpeedKmh > maxSpeedKmh && currentSpeedKmh < 260) {
            maxSpeedKmh = currentSpeedKmh
        }

        checkSpotCameras(location, currentSpeedKmh, now)
        recordBreadcrumbIfNeeded(location)

        lastTripLocation?.let { prev ->
            val stepMeters = prev.distanceTo(location)
            if (stepMeters in 1.5f..250f) {
                val stepKm = stepMeters / 1000.0
                totalDistanceKm += stepKm
                val isHighway = currentSpeedKmh >= 75
                if (isHighway) {
                    highwayDistanceKm += stepKm
                } else {
                    cityDistanceKm += stepKm
                }
                deductLpgFuel(stepKm, isHighway)
            }
        }
        lastTripLocation = location

        val overallAvg = if (movingMillis > 3000L && totalDistanceKm > 0.02) {
            (totalDistanceKm / (movingMillis / 3_600_000.0)).toInt()
        } else {
            currentSpeedKmh
        }

        val current = activeCorridor

        if (current == null) {
            var closestCorridor: Corridor? = null
            var minDistMeters = Float.MAX_VALUE

            for (c in corridors) {
                if (c.isOverpassBranch) continue
                if (c.id == recentlyFinishedId) continue
                val startLoc = Location("").apply {
                    latitude = c.startLat
                    longitude = c.startLon
                }
                val endLoc = Location("").apply {
                    latitude = c.endLat
                    longitude = c.endLon
                }
                val dist = location.distanceTo(startLoc)
                if (dist < minDistMeters) {
                    minDistMeters = dist
                    closestCorridor = c
                }

                val corridorBearing = startLoc.bearingTo(endLoc)

                // 500 METRE KALA EDS ÖN UYARISI (Yön doğrulaması ile)
                if (dist in 380f..520f && currentSpeedKmh >= 20) {
                    val lastPre = preWarnedCorridorTimestamps[c.id] ?: 0L
                    if (now - lastPre > 120_000L) {
                        val bearingToEntry = location.bearingTo(startLoc)
                        val angleDiff = normalizeAngleDiff(bearingToEntry, corridorBearing)
                        val headingMatch = !location.hasBearing() || normalizeAngleDiff(location.bearing, corridorBearing) <= 60f

                        if (angleDiff <= 60f && headingMatch) {
                            preWarnedCorridorTimestamps[c.id] = now
                            val lim = c.limits[currentVehicleType] ?: c.limits["otomobil"] ?: 82
                            speak("İleride EDS koridoru, hız sınırı $lim.")
                        }
                    }
                }

                // KORİDOR GİRİŞİ: Ters şeritten geçerken yanlışlıkla koridora sokmamak için gidiş açısı kontrolü
                if (autoStartEnabled && dist <= 55f) {
                    val headingOk = !location.hasBearing() || currentSpeedKmh < 12 ||
                        normalizeAngleDiff(location.bearing, corridorBearing) <= 65f
                    if (headingOk) {
                        enterCorridor(c)
                        break
                    }
                }
            }

            if (closestCorridor != null) {
                nearestCorridorName = closestCorridor.name
                nearestCorridorDistKm = (minDistMeters / 1000.0).coerceAtLeast(0.0)
                val lim = closestCorridor.limits[currentVehicleType] ?: closestCorridor.limits["otomobil"] ?: 82
                currentOfficialLimit = lim
                currentTargetSpeed = (lim - getSafetyMargin()).coerceAtLeast(20)
            }

            if (activeCorridor == null) {
                updateNotification("Aktif | Anlık: $currentSpeedKmh km/s • Ort: $overallAvg km/s")
                updateStateAndBroadcast(
                    status = "AKTİF",
                    corridorName = "Koridor dışı",
                    limitInfo = "Yakındaki: $nearestCorridorName (${String.format(Locale.US, "%.1f", nearestCorridorDistKm)} km)",
                    remainingDistText = "Kalan: -- km",
                    remainingTimeText = "Güvenli Süre: --:--",
                    currentSpeed = currentSpeedKmh,
                    displayAvgSpeed = overallAvg,
                    overallAvgSpeed = overallAvg,
                    isDanger = false
                )
                return
            }
        }

        val c = activeCorridor ?: return
        val elapsedSec = (now - entryTimeMillis) / 1000.0

        // ALT GEÇİT / ÜST GEÇİT 150 METRE YOL AYRIMI VE EKSEN SAPMA KONTROLÜ
        if (c.overpassExitLat != 0.0 && !overpassBypassedForCurrentRun) {
            val opLoc = Location("").apply {
                latitude = c.overpassExitLat
                longitude = c.overpassExitLon
            }
            val distToOverpass = location.distanceTo(opLoc)

            if (pendingOverpassCrossMillis == 0L) {
                if (distToOverpass <= 45f && elapsedSec > 8.0) {
                    pendingOverpassCrossMillis = now
                    pendingOverpassElapsedSec = elapsedSec
                }
            } else {
                val crossTrack = crossTrackDistanceMeters(location, c)
                // Üst geçit koluna sapıldıysa (eksenden >55m uzaklaşma) veya 140m ileride ana hattan ayrıldıysa hemen bitir
                if (crossTrack > 55f || distToOverpass >= 140f) {
                    val mainEndLoc = Location("").apply {
                        latitude = c.endLat
                        longitude = c.endLon
                    }
                    val totalMainDist = Location("").apply {
                        latitude = c.startLat
                        longitude = c.startLon
                    }.distanceTo(mainEndLoc)
                    val overpassToEndDist = opLoc.distanceTo(mainEndLoc)
                    val expectedDistIfOnMainRoad = overpassToEndDist - 140f
                    val actualDistToMainEnd = location.distanceTo(mainEndLoc)

                    if (crossTrack <= 55f && actualDistToMainEnd <= expectedDistIfOnMainRoad + 45f && totalMainDist > 300f) {
                        overpassBypassedForCurrentRun = true
                        pendingOverpassCrossMillis = 0L
                    } else {
                        val branchDist = if (c.overpassExitDistKm > 0.05) c.overpassExitDistKm else 0.88
                        finishCorridorWithCustomDistance(
                            c,
                            branchDist,
                            pendingOverpassElapsedSec,
                            "Ara Çıkış"
                        )
                        return
                    }
                }
            }
        }

        val remainingKm: Double
        val traveledKm: Double

        if (c.isManual) {
            val deltaKm = (lastTrackLocation?.distanceTo(location)?.div(1000.0)) ?: 0.0
            manualTraveledKm += deltaKm
            traveledKm = manualTraveledKm
            remainingKm = (c.distanceKm - traveledKm).coerceAtLeast(0.0)
            if (remainingKm <= 0.02 && elapsedSec > 5.0) {
                finishCorridor(c, elapsedSec)
                return
            }
        } else {
            val startLoc = Location("").apply {
                latitude = c.startLat
                longitude = c.startLon
            }
            val endLoc = Location("").apply {
                latitude = c.endLat
                longitude = c.endLon
            }
            val distToEndMeters = location.distanceTo(endLoc)
            if (distToEndMeters <= 55f && elapsedSec > 10.0) {
                finishCorridor(c, elapsedSec)
                return
            }
            val straightTotalMeters = startLoc.distanceTo(endLoc).coerceAtLeast(100f)
            val progressRatio = (1.0 - (distToEndMeters / straightTotalMeters)).coerceIn(0.0, 1.0)
            traveledKm = c.distanceKm * progressRatio
            remainingKm = (c.distanceKm - traveledKm).coerceAtLeast(0.0)
        }
        lastTrackLocation = location
        lastCorridorTraveledKm = traveledKm
        lastCorridorRemainingKm = remainingKm

        refreshActiveCorridorLive(now, currentSpeedKmh, overallAvg)
    }

    private fun refreshActiveCorridorLive(now: Long, currentSpeedKmh: Int, overallAvg: Int) {
        val c = activeCorridor ?: return
        val elapsedSec = ((now - entryTimeMillis) / 1000.0).coerceAtLeast(0.1)
        val traveledKm = lastCorridorTraveledKm
        val remainingKm = lastCorridorRemainingKm

        val officialLimit = c.limits[currentVehicleType] ?: c.limits["otomobil"] ?: 82
        val safeLimit = (officialLimit - getSafetyMargin()).coerceAtLeast(20)
        val safeRequiredSec = (c.distanceKm / safeLimit) * 3600.0
        val remainingSafeSec = safeRequiredSec - elapsedSec

        val corridorAvgSpeed = if (elapsedSec > 2.0 && traveledKm > 0.02) {
            (traveledKm / (elapsedSec / 3600.0)).toInt()
        } else {
            currentSpeedKmh
        }

        val targetSpeed = if (remainingSafeSec <= 1.0) {
            safeLimit
        } else {
            val needed = (remainingKm / (remainingSafeSec / 3600.0)).toInt()
            if (needed < safeLimit) needed.coerceAtLeast(10) else safeLimit
        }

        currentOfficialLimit = officialLimit
        currentTargetSpeed = targetSpeed

        val isOverSafe = corridorAvgSpeed > safeLimit || (!isPaused && targetSpeed < safeLimit && currentSpeedKmh > targetSpeed + 1)
        isCurrentDanger = isOverSafe

        if (isOverSafe && !isPaused) {
            wasOverSpeed = true
            if (now - lastWarningMillis >= 15_000L) {
                lastWarningMillis = now
                val timeDeficitSec = ((traveledKm / safeLimit) * 3600.0 - elapsedSec).toInt().coerceAtLeast(0)
                if (remainingKm < 1.2 && timeDeficitSec >= 10) {
                    speak("Ceza riski yüksek. Hızını $targetSpeed kilometreye düşür veya $timeDeficitSec saniye bekle.")
                } else {
                    speak("Ortalama hız yüksek. Hızını $targetSpeed kilometreye düşür.")
                }
            }
        } else if (wasOverSpeed && corridorAvgSpeed <= safeLimit && currentSpeedKmh <= targetSpeed) {
            wasOverSpeed = false
            speak("Ortalama hız güvenli.")
        }

        val remSecInt = remainingSafeSec.coerceAtLeast(0.0).toInt()
        val remTimeFormatted = String.format(Locale.US, "%02d:%02d", remSecInt / 60, remSecInt % 60)
        val remDistFormatted = String.format(Locale.US, "Kalan: %.2f km", remainingKm)

        updateNotification("${c.name} | Ort: $corridorAvgSpeed | Önerilen: $targetSpeed km/s")
        updateStateAndBroadcast(
            status = if (isOverSafe) "LİMİT AŞILDI" else "KORİDORDA",
            corridorName = c.name,
            limitInfo = "Resmi: $officialLimit km/s • Güvenli: $safeLimit km/s",
            remainingDistText = remDistFormatted,
            remainingTimeText = "Güvenli Kalan: $remTimeFormatted",
            currentSpeed = currentSpeedKmh,
            displayAvgSpeed = corridorAvgSpeed,
            overallAvgSpeed = overallAvg,
            isDanger = isOverSafe
        )
    }

    private fun updateStateAndBroadcast(
        status: String,
        corridorName: String,
        limitInfo: String,
        remainingDistText: String,
        remainingTimeText: String,
        currentSpeed: Int,
        displayAvgSpeed: Int,
        overallAvgSpeed: Int,
        isDanger: Boolean
    ) {
        lastStatus = status
        lastCorridorName = corridorName
        lastLimitInfo = limitInfo
        lastRemDistText = remainingDistText
        lastRemTimeText = remainingTimeText
        lastCurrentSpeed = currentSpeed
        lastDisplayAvgSpeed = displayAvgSpeed
        lastOverallAvgSpeed = overallAvgSpeed
        lastIsDanger = isDanger
        sendCurrentStateBroadcast()
    }

    private fun sendCurrentStateBroadcast() {
        val activeDriveMs = if (isRunning) {
            (movingMillis + stoppedMillis).coerceAtLeast(0L)
        } else {
            0L
        }
        val activeMolaMs = if (isRunning) {
            pausedMillis.coerceAtLeast(0L)
        } else {
            0L
        }
        val intent = Intent(ACTION_UI_UPDATE).apply {
            setPackage(packageName)
            putExtra("isRunning", isRunning)
            putExtra("isPaused", isPaused)
            putExtra("isInsideCorridor", activeCorridor != null)
            putExtra("status", if (isPaused) "MOLADA" else lastStatus)
            putExtra("corridorName", lastCorridorName)
            putExtra("limitInfo", lastLimitInfo)
            putExtra("remainingDistText", lastRemDistText)
            putExtra("remainingTimeText", lastRemTimeText)
            putExtra("currentSpeed", lastCurrentSpeed)
            putExtra("displayAvgSpeed", lastDisplayAvgSpeed)
            putExtra("overallAvgSpeed", lastOverallAvgSpeed)
            putExtra("maxSpeed", maxSpeedKmh)
            putExtra("targetSpeed", currentTargetSpeed)
            putExtra("officialLimit", currentOfficialLimit)
            putExtra("isDanger", lastIsDanger)

            putExtra("totalDistanceKm", totalDistanceKm)
            putExtra("cityDistanceKm", cityDistanceKm)
            putExtra("highwayDistanceKm", highwayDistanceKm)
            putExtra("violationCount", violationCount)

            putExtra("nearestCorridorName", nearestCorridorName)
            putExtra("nearestCorridorDistKm", nearestCorridorDistKm)

            putExtra("totalTimeText", formatShortDuration(activeDriveMs))
            putExtra("clockTimeText", formatClockDuration(activeDriveMs))
            putExtra("movingTimeText", formatClockDuration(if (isRunning) movingMillis else 0L))
            putExtra("stoppedTimeText", formatClockDuration(activeMolaMs))

            putExtra("lpgRemainingLiters", lpgRemainingLiters)
            putExtra("lpgCityKm", (lpgRemainingLiters * LPG_CITY_KM_PER_LITER).toInt())
            putExtra("lpgHighwayKm", (lpgRemainingLiters * LPG_HIGHWAY_KM_PER_LITER).toInt())
        }
        sendBroadcast(intent)
    }

    private fun formatShortDuration(millis: Long): String {
        val totalSec = millis / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) "${h} sa ${m} dk" else "${m} dk ${s} sn"
    }

    private fun formatClockDuration(millis: Long): String {
        val totalSec = millis / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "KAUpilot EDS Takip Servisi",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("KAUpilot Aktif")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        isPaused = false
        saveLpgState()
        try {
            unregisterReceiver(btReceiver)
        } catch (_: Exception) {
        }
        timerHandler.removeCallbacks(timerRunnable)
        fusedLocationClient.removeLocationUpdates(locationCallback)
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
