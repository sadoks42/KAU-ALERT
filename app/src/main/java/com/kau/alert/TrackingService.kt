package com.kau.alert

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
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

class TrackingService : Service(), TextToSpeech.OnInitListener {

    data class Corridor(
        val id: String,
        val name: String,
        val startLat: Double,
        val startLon: Double,
        val endLat: Double,
        val endLon: Double,
        val distanceKm: Double,
        val limits: Map<String, Int>,
        val isManual: Boolean = false
    )

    companion object {
        const val ACTION_START = "com.kau.alert.ACTION_START"
        const val ACTION_STOP = "com.kau.alert.ACTION_STOP"
        const val ACTION_START_MANUAL = "com.kau.alert.ACTION_START_MANUAL"
        const val ACTION_SET_VEHICLE = "com.kau.alert.ACTION_SET_VEHICLE"
        const val ACTION_RELOAD_CORRIDORS = "com.kau.alert.ACTION_RELOAD_CORRIDORS"
        const val ACTION_UI_UPDATE = "com.kau.alert.ACTION_UI_UPDATE"

        const val PREFS_NAME = "kau_alert_prefs"
        const val KEY_CUSTOM_CORRIDORS = "custom_corridors"

        private const val CHANNEL_ID = "kau_alert_tracking_channel"
        private const val NOTIFICATION_ID = 4201

        @Volatile
        var isRunning: Boolean = false

        @Volatile
        var lastLocation: Location? = null

        @Volatile
        var currentVehicleType: String = "otomobil"

        @Volatile
        var loadedCorridors: List<Corridor> = emptyList()

        @Volatile
        var currentActiveCorridorId: String? = null

        @Volatile
        var isCurrentDanger: Boolean = false
    }

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val corridors = mutableListOf<Corridor>()
    private var activeCorridor: Corridor? = null
    private var entryTimeMillis: Long = 0L
    private var lastTrackLocation: Location? = null
    private var manualTraveledKm: Double = 0.0

    private var lastWarningMillis: Long = 0L
    private var wasOverSpeed: Boolean = false
    private var recentlyFinishedId: String? = null
    private var recentlyFinishedMillis: Long = 0L

    // Yolculuk Süre Sayaçları
    private var trackingStartMillis: Long = 0L
    private var movingMillis: Long = 0L
    private var stoppedMillis: Long = 0L
    private var lastTimerTickMillis: Long = 0L
    private val timerHandler = Handler(Looper.getMainLooper())

    private var lastStatus = "BEKLEMEDE"
    private var lastCorridorName = "Aktif EDS Koridoru Yok"
    private var lastLimitInfo = "Harita ve otomatik EDS taraması hazır"
    private var lastRemDistText = "Kalan: -- km"
    private var lastRemTimeText = "Güvenli Süre: --:--"
    private var lastCurrentSpeed = 0
    private var lastAvgSpeed = 0
    private var lastTargetSpeedText = "--"
    private var lastIsDanger = false

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            val now = System.currentTimeMillis()
            val delta = (now - lastTimerTickMillis).coerceAtLeast(0L)
            lastTimerTickMillis = now

            val speedKmh = lastLocation?.let { if (it.hasSpeed()) it.speed * 3.6f else 0f } ?: 0f
            if (speedKmh >= 3.0f) {
                movingMillis += delta
            } else {
                stoppedMillis += delta
            }

            sendCurrentStateBroadcast()
            timerHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        tts = TextToSpeech(this, this)
        createNotificationChannel()
        loadAllCorridors()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                lastLocation = loc
                processLocation(loc)
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("tr", "TR"))
            ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    private fun speak(text: String) {
        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "kau_tts_${System.currentTimeMillis()}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startForegroundTracking()
            ACTION_STOP -> stopTracking()
            ACTION_SET_VEHICLE -> {
                currentVehicleType = intent.getStringExtra("vehicleType") ?: "otomobil"
            }
            ACTION_RELOAD_CORRIDORS -> loadAllCorridors()
            ACTION_START_MANUAL -> {
                val distKm = intent.getDoubleExtra("distanceKm", 0.0)
                val limitKmh = intent.getIntExtra("limitKmh", 82)
                if (distKm > 0.05 && limitKmh > 10) {
                    if (!isRunning) {
                        startForegroundTracking()
                    }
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

    private fun startForegroundTracking() {
        if (isRunning) return
        val notification = buildNotification("EDS koridorları taranıyor...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        isRunning = true
        val now = System.currentTimeMillis()
        trackingStartMillis = now
        lastTimerTickMillis = now
        movingMillis = 0L
        stoppedMillis = 0L

        timerHandler.removeCallbacks(timerRunnable)
        timerHandler.postDelayed(timerRunnable, 1000L)

        requestLocationUpdates()
        speak("K A U Alert sürüş takibi başlatıldı.")
        updateStateAndBroadcast(
            status = "AKTİF TARAMA",
            corridorName = "Aktif EDS Koridoru Yok",
            limitInfo = "Otomatik tarama devrede",
            remainingDistText = "Kalan: -- km",
            remainingTimeText = "Güvenli Süre: --:--",
            currentSpeed = 0,
            avgSpeed = 0,
            targetSpeedText = "--",
            isDanger = false
        )
    }

    private fun stopTracking() {
        isRunning = false
        activeCorridor = null
        currentActiveCorridorId = null
        isCurrentDanger = false
        timerHandler.removeCallbacks(timerRunnable)
        fusedLocationClient.removeLocationUpdates(locationCallback)
        speak("Sürüş takibi durduruldu.")
        updateStateAndBroadcast(
            status = "BEKLEMEDE",
            corridorName = "Aktif EDS Koridoru Yok",
            limitInfo = "Harita ve otomatik EDS taraması hazır",
            remainingDistText = "Kalan: -- km",
            remainingTimeText = "Güvenli Süre: --:--",
            currentSpeed = 0,
            avgSpeed = 0,
            targetSpeedText = "--",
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
        try {
            val jsonStr = assets.open("corridors.json").bufferedReader().use { it.readText() }
            parseCorridorJson(jsonStr)
        } catch (_: Exception) {
        }
        try {
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val customStr = prefs.getString(KEY_CUSTOM_CORRIDORS, "[]") ?: "[]"
            parseCorridorJson(customStr)
        } catch (_: Exception) {
        }
        loadedCorridors = corridors.toList()
    }

    private fun parseCorridorJson(jsonStr: String) {
        val array = JSONArray(jsonStr)
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val limitsObj = obj.optJSONObject("limits") ?: JSONObject()
            val limitsMap = mutableMapOf<String, Int>()
            limitsObj.keys().forEach { key ->
                limitsMap[key] = limitsObj.getInt(key)
            }
            corridors.add(
                Corridor(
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

    private fun enterCorridor(corridor: Corridor) {
        activeCorridor = corridor
        currentActiveCorridorId = corridor.id
        entryTimeMillis = System.currentTimeMillis()
        lastTrackLocation = lastLocation
        manualTraveledKm = 0.0
        lastWarningMillis = 0L
        wasOverSpeed = false

        val officialLimit = corridor.limits[currentVehicleType] ?: corridor.limits["otomobil"] ?: 82
        val safeLimit = (officialLimit - 4).coerceAtLeast(20)
        val safeRequiredSec = (corridor.distanceKm / safeLimit) * 3600.0

        val distSpeech = String.format(Locale.US, "%.2f", corridor.distanceKm).replace(".", " nokta ")
        val min = (safeRequiredSec.toInt()) / 60
        val sec = (safeRequiredSec.toInt()) % 60
        speak("Dikkat, ${corridor.name} E-D-S koridoruna girildi. Mesafe $distSpeech kilometre, güvenli geçiş süresi $min dakika $sec saniye.")
    }

    private fun finishCorridor(corridor: Corridor, elapsedSec: Double) {
        val officialLimit = corridor.limits[currentVehicleType] ?: corridor.limits["otomobil"] ?: 82
        val officialMinSec = (corridor.distanceKm / officialLimit) * 3600.0

        if (elapsedSec >= officialMinSec) {
            speak("E-D-S koridoru tamamlandı, geçiş süresi güvenli.")
        } else {
            speak("E-D-S koridoru tamamlandı, ortalama hız yasal sınırın üzerinde kaldı.")
        }

        recentlyFinishedId = corridor.id
        recentlyFinishedMillis = System.currentTimeMillis()
        activeCorridor = null
        currentActiveCorridorId = null
        isCurrentDanger = false
        wasOverSpeed = false
    }

    private fun processLocation(location: Location) {
        val now = System.currentTimeMillis()
        if (recentlyFinishedId != null && now - recentlyFinishedMillis > 45_000L) {
            recentlyFinishedId = null
        }

        val currentSpeedKmh = if (location.hasSpeed()) (location.speed * 3.6f).toInt() else 0
        val current = activeCorridor

        if (current == null) {
            for (c in corridors) {
                if (c.id == recentlyFinishedId) continue
                val startLoc = Location("").apply {
                    latitude = c.startLat
                    longitude = c.startLon
                }
                if (location.distanceTo(startLoc) <= 45f) {
                    enterCorridor(c)
                    break
                }
            }
            if (activeCorridor == null) {
                updateNotification("Tarama Aktif | Anlık: $currentSpeedKmh km/s")
                updateStateAndBroadcast(
                    status = "AKTİF TARAMA",
                    corridorName = "Aktif EDS Koridoru Yok",
                    limitInfo = "Kayıtlı ${corridors.size} yön haritada izleniyor",
                    remainingDistText = "Kalan: -- km",
                    remainingTimeText = "Güvenli Süre: --:--",
                    currentSpeed = currentSpeedKmh,
                    avgSpeed = 0,
                    targetSpeedText = "--",
                    isDanger = false
                )
                return
            }
        }

        val c = activeCorridor ?: return
        val elapsedSec = (now - entryTimeMillis) / 1000.0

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
            val endLoc = Location("").apply {
                latitude = c.endLat
                longitude = c.endLon
            }
            val distToEndMeters = location.distanceTo(endLoc)
            if (distToEndMeters <= 45f && elapsedSec > 10.0) {
                finishCorridor(c, elapsedSec)
                return
            }
            remainingKm = (distToEndMeters / 1000.0).coerceAtMost(c.distanceKm)
            traveledKm = (c.distanceKm - remainingKm).coerceAtLeast(0.0)
        }
        lastTrackLocation = location

        val officialLimit = c.limits[currentVehicleType] ?: c.limits["otomobil"] ?: 82
        val safeLimit = (officialLimit - 4).coerceAtLeast(20)
        val safeRequiredSec = (c.distanceKm / safeLimit) * 3600.0
        val remainingSafeSec = safeRequiredSec - elapsedSec

        val avgSpeed = if (elapsedSec > 2.0 && traveledKm > 0.02) {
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

        val isOverSafe = avgSpeed > safeLimit || (targetSpeed < safeLimit && currentSpeedKmh > targetSpeed + 1)
        isCurrentDanger = isOverSafe

        if (isOverSafe) {
            wasOverSpeed = true
            if (now - lastWarningMillis >= 15_000L) {
                lastWarningMillis = now
                speak("Dikkat! Biraz daha böyle devam edersen ceza yersin. Cezasız çıkış için hızını $targetSpeed kilometreye düşür.")
            }
        } else if (wasOverSpeed && avgSpeed <= safeLimit && currentSpeedKmh <= targetSpeed) {
            wasOverSpeed = false
            speak("Ortalama hız güvenli seviyeye indi, bu hızı koruyabilirsin.")
        }

        val remSecInt = remainingSafeSec.coerceAtLeast(0.0).toInt()
        val remTimeFormatted = String.format(Locale.US, "%02d:%02d", remSecInt / 60, remSecInt % 60)
        val remDistFormatted = String.format(Locale.US, "Kalan: %.2f km", remainingKm)

        updateNotification("${c.name} | Ort: $avgSpeed | Önerilen: $targetSpeed km/s")
        updateStateAndBroadcast(
            status = if (isOverSafe) "DİKKAT: HIZ YÜKSEK" else "KORİDORDA (GÜVENLİ)",
            corridorName = c.name,
            limitInfo = "Resmi Limit: $officialLimit km/s | Güvenli Hedef: $safeLimit km/s",
            remainingDistText = remDistFormatted,
            remainingTimeText = "Güvenli Kalan: $remTimeFormatted",
            currentSpeed = currentSpeedKmh,
            avgSpeed = avgSpeed,
            targetSpeedText = "$targetSpeed",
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
        avgSpeed: Int,
        targetSpeedText: String,
        isDanger: Boolean
    ) {
        lastStatus = status
        lastCorridorName = corridorName
        lastLimitInfo = limitInfo
        lastRemDistText = remainingDistText
        lastRemTimeText = remainingTimeText
        lastCurrentSpeed = currentSpeed
        lastAvgSpeed = avgSpeed
        lastTargetSpeedText = targetSpeedText
        lastIsDanger = isDanger
        sendCurrentStateBroadcast()
    }

    private fun sendCurrentStateBroadcast() {
        val totalMs = if (isRunning && trackingStartMillis > 0L) {
            (System.currentTimeMillis() - trackingStartMillis).coerceAtLeast(0L)
        } else {
            0L
        }
        val intent = Intent(ACTION_UI_UPDATE).apply {
            setPackage(packageName)
            putExtra("status", lastStatus)
            putExtra("corridorName", lastCorridorName)
            putExtra("limitInfo", lastLimitInfo)
            putExtra("remainingDistText", lastRemDistText)
            putExtra("remainingTimeText", lastRemTimeText)
            putExtra("currentSpeed", lastCurrentSpeed)
            putExtra("avgSpeed", lastAvgSpeed)
            putExtra("targetSpeedText", lastTargetSpeedText)
            putExtra("isDanger", lastIsDanger)
            putExtra("totalTimeText", formatDuration(totalMs))
            putExtra("movingTimeText", formatDuration(if (isRunning) movingMillis else 0L))
            putExtra("stoppedTimeText", formatDuration(if (isRunning) stoppedMillis else 0L))
        }
        sendBroadcast(intent)
    }

    private fun formatDuration(millis: Long): String {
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
                "KAU Alert EDS Takip Servisi",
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
            .setContentTitle("KAU Alert Aktif")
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
        timerHandler.removeCallbacks(timerRunnable)
        fusedLocationClient.removeLocationUpdates(locationCallback)
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
