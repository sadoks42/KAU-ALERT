package com.kaupilot.eds

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

data class EdsCorridor(
    val id: String,
    val name: String,
    val startLat: Double,
    val startLon: Double,
    val endLat: Double,
    val endLon: Double,
    val distanceKm: Double,
    val limits: Map<String, Int>,
    val overpassExitLat: Double? = null,
    val overpassExitLon: Double? = null,
    val overpassDistanceKm: Double? = null
)

data class SpotCamera(
    val id: String,
    val name: String,
    val type: String, // "RADAR" veya "RED_LIGHT"
    val lat: Double,
    val lon: Double,
    val speedLimit: Int
)

class TrackingService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val ACTION_START = "com.kaupilot.eds.ACTION_START"
        const val ACTION_STOP = "com.kaupilot.eds.ACTION_STOP"
        const val ACTION_UPDATE = "com.kaupilot.eds.ACTION_UPDATE"
        const val CHANNEL_ID = "kaupilot_eds_channel"
        const val NOTIFICATION_ID = 1001

        @Volatile
        var isRunning: Boolean = false

        @Volatile
        var isInActiveCorridor: Boolean = false

        val DEFAULT_LIMITS = mapOf(
            "otomobil" to 82,
            "kamyonet" to 70,
            "otobus" to 70,
            "kamyon" to 60,
            "motosiklet" to 82
        )

        val BUILTIN_KONYA_CORRIDORS = listOf(
            EdsCorridor("kny_1", "Adana Çevre Yolu (Sedirler -> Ereğli Yolu)", 37.8617, 32.5364, 37.8485, 32.5782, 4.10, DEFAULT_LIMITS),
            EdsCorridor("kny_2", "Adana Çevre Yolu (Ereğli Yolu -> Sedirler)", 37.8488, 32.5780, 37.8620, 32.5362, 4.10, DEFAULT_LIMITS),
            EdsCorridor("kny_3", "Antalya Çevre Yolu (Meram -> Dutlukır)", 37.8391, 32.4785, 37.8112, 32.4561, 3.65, DEFAULT_LIMITS),
            EdsCorridor("kny_4", "Antalya Çevre Yolu (Dutlukır -> Meram)", 37.8115, 32.4564, 37.8394, 32.4788, 3.65, DEFAULT_LIMITS),
            EdsCorridor("kny_5", "İstanbul Yolu (Otogar -> Bosna Hersek)", 37.9512, 32.5078, 38.0156, 32.5194, 7.25, DEFAULT_LIMITS),
            EdsCorridor("kny_6", "İstanbul Yolu (Bosna Hersek -> Otogar)", 38.0154, 32.5191, 37.9510, 32.5075, 7.25, DEFAULT_LIMITS),
            EdsCorridor("kny_7", "Ankara Yolu (Büsan -> Havaalanı Kavşağı)", 37.9255, 32.5482, 37.9788, 32.5671, 6.15, DEFAULT_LIMITS),
            EdsCorridor("kny_8", "Ankara Yolu (Havaalanı Kavşağı -> Büsan)", 37.9785, 32.5668, 37.9252, 32.5479, 6.15, DEFAULT_LIMITS),
            EdsCorridor("kny_9", "Yeni İstanbul Cad. (Aydınlıkevler -> Otogar)", 37.9024, 32.4956, 37.9498, 32.5072, 5.40, DEFAULT_LIMITS),
            EdsCorridor("kny_10", "Yeni İstanbul Cad. (Otogar -> Aydınlıkevler)", 37.9495, 32.5069, 37.9021, 32.4953, 5.40, DEFAULT_LIMITS),
            EdsCorridor("kny_11", "Fetih Caddesi (Karatay -> Ahmet Özcan)", 37.8742, 32.5168, 37.8529, 32.5094, 2.50, mapOf("otomobil" to 70, "kamyonet" to 60, "otobus" to 60, "kamyon" to 50, "motosiklet" to 70)),
            EdsCorridor("kny_12", "Fetih Caddesi (Ahmet Özcan -> Karatay)", 37.8531, 32.5097, 37.8745, 32.5171, 2.50, mapOf("otomobil" to 70, "kamyonet" to 60, "otobus" to 60, "kamyon" to 50, "motosiklet" to 70)),
            EdsCorridor("kny_13", "Karaman Yolu (Çevre Yolu -> Kaşınhanı)", 37.8240, 32.5065, 37.7521, 32.5210, 8.10, DEFAULT_LIMITS),
            EdsCorridor("kny_14", "Karaman Yolu (Kaşınhanı -> Çevre Yolu)", 37.7524, 32.5213, 37.8243, 32.5068, 8.10, DEFAULT_LIMITS),
            EdsCorridor("kny_15", "Ereğli Yolu (Çevre Yolu -> Tatlıcak)", 37.8482, 32.5810, 37.8345, 32.6480, 6.10, DEFAULT_LIMITS),
            EdsCorridor("kny_16", "Ereğli Yolu (Tatlıcak -> Çevre Yolu)", 37.8348, 32.6478, 37.8485, 32.5808, 6.10, DEFAULT_LIMITS),
            EdsCorridor("kny_17", "Aksaray Yolu (Aslım -> Tömek)", 37.9120, 32.5890, 37.9590, 32.6710, 8.90, mapOf("otomobil" to 110, "kamyonet" to 90, "otobus" to 90, "kamyon" to 85, "motosiklet" to 100)),
            EdsCorridor("kny_18", "Aksaray Yolu (Tömek -> Aslım)", 37.9588, 32.6708, 37.9118, 32.5888, 8.90, mapOf("otomobil" to 110, "kamyonet" to 90, "otobus" to 90, "kamyon" to 85, "motosiklet" to 100)),
            EdsCorridor("kny_19", "Beyşehir Çevre Yolu (Sille -> Tıp Fakültesi)", 37.8965, 32.4632, 37.8768, 32.4355, 3.30, DEFAULT_LIMITS),
            EdsCorridor("kny_20", "Beyşehir Çevre Yolu (Tıp Fakültesi -> Sille)", 37.8770, 32.4358, 37.8968, 32.4635, 3.30, DEFAULT_LIMITS),
            EdsCorridor("kny_21", "Yeni Meram Caddesi (Yaka -> Konevi)", 37.8542, 32.4412, 37.8685, 32.4789, 3.70, mapOf("otomobil" to 70, "kamyonet" to 60, "otobus" to 60, "kamyon" to 50, "motosiklet" to 70)),
            EdsCorridor("kny_22", "Yeni Meram Caddesi (Konevi -> Yaka)", 37.8683, 32.4787, 37.8540, 32.4410, 3.70, mapOf("otomobil" to 70, "kamyonet" to 60, "otobus" to 60, "kamyon" to 50, "motosiklet" to 70)),
            EdsCorridor("kny_23", "Alparslan Türkeş Cad. (Yazır -> Sancak)", 37.9654, 32.4945, 37.9882, 32.5089, 2.85, mapOf("otomobil" to 70, "kamyonet" to 60, "otobus" to 60, "kamyon" to 50, "motosiklet" to 70)),
            EdsCorridor("kny_24", "Alparslan Türkeş Cad. (Sancak -> Yazır)", 37.9880, 32.5087, 37.9652, 32.4943, 2.85, mapOf("otomobil" to 70, "kamyonet" to 60, "otobus" to 60, "kamyon" to 50, "motosiklet" to 70)),
            EdsCorridor(
                "kny_25",
                "Konya-Ankara Yolu (Ortak Giriş -> Alt/Üst Geçit Ayrımı)",
                37.9420, 32.5540,
                37.9910, 32.5730,
                5.70,
                DEFAULT_LIMITS,
                overpassExitLat = 37.9650,
                overpassExitLon = 32.5645,
                overpassDistanceKm = 2.65
            ),
            EdsCorridor("kny_26", "Vatan Caddesi (Nalçacı -> Millet Bahçesi)", 37.8825, 32.4910, 37.8712, 32.4968, 1.40, mapOf("otomobil" to 50, "kamyonet" to 50, "otobus" to 50, "kamyon" to 40, "motosiklet" to 50))
        )

        fun getActiveProfileId(context: Context): String {
            val prefs = context.getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
            return prefs.getString("active_profile_id", "default_driver") ?: "default_driver"
        }

        fun loadAllCorridors(context: Context): List<EdsCorridor> {
            val result = mutableListOf<EdsCorridor>()
            val seenIds = mutableSetOf<String>()

            for (c in BUILTIN_KONYA_CORRIDORS) {
                result.add(c)
                seenIds.add(c.id)
            }

            // Asset koridorları (Konya + 9 komşu il)
            try {
                val jsonText = context.assets.open("corridors.json").bufferedReader().use { it.readText() }
                parseCorridorJsonArray(JSONArray(jsonText), result, seenIds)
            } catch (_: Exception) {
            }

            // Aktif profile özel canlı kaydedilen koridorlar
            try {
                val prefs = context.getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
                val profileId = getActiveProfileId(context)
                val customJson = prefs.getString("custom_corridors_$profileId", "[]") ?: "[]"
                parseCorridorJsonArray(JSONArray(customJson), result, seenIds)
            } catch (_: Exception) {
            }

            return result
        }

        private fun parseCorridorJsonArray(arr: JSONArray, out: MutableList<EdsCorridor>, seenIds: MutableSet<String>) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "cor_$i")
                if (seenIds.contains(id)) continue
                val name = obj.optString("name", "EDS Koridoru")
                val sLat = obj.optDouble("startLat", Double.NaN)
                val sLon = obj.optDouble("startLon", Double.NaN)
                val eLat = obj.optDouble("endLat", Double.NaN)
                val eLon = obj.optDouble("endLon", Double.NaN)
                val distKm = obj.optDouble("distanceKm", 0.0)
                if (sLat.isNaN() || sLon.isNaN() || eLat.isNaN() || eLon.isNaN() || distKm <= 0.05) continue

                val limitsObj = obj.optJSONObject("limits")
                val limits = mutableMapOf<String, Int>()
                if (limitsObj != null) {
                    for (k in limitsObj.keys()) {
                        limits[k] = limitsObj.optInt(k, 82)
                    }
                }
                if (limits.isEmpty()) limits.putAll(DEFAULT_LIMITS)

                val opLat = if (obj.has("overpassExitLat")) obj.optDouble("overpassExitLat") else null
                val opLon = if (obj.has("overpassExitLon")) obj.optDouble("overpassExitLon") else null
                val opDist = if (obj.has("overpassDistanceKm")) obj.optDouble("overpassDistanceKm") else null

                out.add(EdsCorridor(id, name, sLat, sLon, eLat, eLon, distKm, limits, opLat, opLon, opDist))
                seenIds.add(id)
            }
        }

        fun loadAllSpotCameras(context: Context): List<SpotCamera> {
            val result = mutableListOf<SpotCamera>()
            val seenIds = mutableSetOf<String>()

            try {
                val jsonText = context.assets.open("spot_cameras_tr.json").bufferedReader().use { it.readText() }
                parseCameraJsonArray(JSONArray(jsonText), result, seenIds)
            } catch (_: Exception) {
            }

            try {
                val prefs = context.getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
                val profileId = getActiveProfileId(context)
                val customJson = prefs.getString("custom_cameras_$profileId", "[]") ?: "[]"
                parseCameraJsonArray(JSONArray(customJson), result, seenIds)
            } catch (_: Exception) {
            }

            return result
        }

        private fun parseCameraJsonArray(arr: JSONArray, out: MutableList<SpotCamera>, seenIds: MutableSet<String>) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "cam_$i")
                if (seenIds.contains(id)) continue
                val name = obj.optString("name", "Sabit Kamera")
                val type = obj.optString("type", "RADAR")
                val lat = obj.optDouble("lat", Double.NaN)
                val lon = obj.optDouble("lon", Double.NaN)
                val limit = obj.optInt("speedLimit", 70)
                if (lat.isNaN() || lon.isNaN()) continue
                out.add(SpotCamera(id, name, type, lat, lon, limit))
                seenIds.add(id)
            }
        }

        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
            val r = 6371000.0
            val p1 = Math.toRadians(lat1)
            val p2 = Math.toRadians(lat2)
            val dp = Math.toRadians(lat2 - lat1)
            val dl = Math.toRadians(lon2 - lon1)
            val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
            return (2 * r * atan2(sqrt(a), sqrt(1 - a))).toFloat()
        }

        fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
            val p1 = Math.toRadians(lat1)
            val p2 = Math.toRadians(lat2)
            val dl = Math.toRadians(lon2 - lon1)
            val y = sin(dl) * cos(p2)
            val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
            val deg = Math.toDegrees(atan2(y, x))
            return ((deg + 360.0) % 360.0).toFloat()
        }

        fun angularDiffDegrees(a: Float, b: Float): Float {
            val diff = abs(a - b) % 360f
            return if (diff > 180f) 360f - diff else diff
        }
    }

    private lateinit var fusedClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var corridors: List<EdsCorridor> = emptyList()
    private var spotCameras: List<SpotCamera> = emptyList()

    private var activeCorridor: EdsCorridor? = null
    private var corridorEntryMillis: Long = 0L
    private var speedSumKmh: Double = 0.0
    private var speedSampleCount: Int = 0
    private var lastOverspeedVoiceMillis: Long = 0L
    private var lastCorridorEndMillis: Long = 0L

    // Alt geçit / üst geçit ayrımı için takip değişkenleri
    private var minOverpassDistMeters: Float = Float.MAX_VALUE
    private var enteredOverpassZoneMillis: Long = 0L

    // Kamera uyarı tekrar koruması ve yaklaşma takibi
    private val alertedCamerasMillis = mutableMapOf<String, Long>()
    private val lastCameraDistanceMap = mutableMapOf<String, Float>()

    // Son geçerli konum (hız/yön hesabı için)
    private var prevValidLocation: Location? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        tts = TextToSpeech(this, this)
        reloadDatabases()
    }

    private fun reloadDatabases() {
        corridors = loadAllCorridors(this)
        spotCameras = loadAllSpotCameras(this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("tr", "TR"))
            ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            tts?.setSpeechRate(1.06f)
        }
    }

    private fun speakShort(text: String) {
        val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
        val profileId = getActiveProfileId(this)
        val voiceEnabled = prefs.getBoolean("voice_enabled_$profileId", prefs.getBoolean("voice_enabled", true))
        if (!voiceEnabled || !ttsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "kaupilot_eds_tts")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTrackingCleanly()
                return START_NOT_STICKY
            }
            else -> {
                reloadDatabases()
                if (!isRunning) {
                    isRunning = true
                    startForeground(NOTIFICATION_ID, buildNotification("KAUpilot EDS Takibi Aktif"))
                    startLocationUpdates()
                }
            }
        }
        return START_STICKY
    }

    private fun stopTrackingCleanly() {
        isRunning = false
        isInActiveCorridor = false
        activeCorridor = null
        minOverpassDistMeters = Float.MAX_VALUE
        enteredOverpassZoneMillis = 0L
        try {
            locationCallback?.let { fusedClient.removeLocationUpdates(it) }
        } catch (_: Exception) {
        }
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun startLocationUpdates() {
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
            .setMinUpdateIntervalMillis(800L)
            .setMinUpdateDistanceMeters(2f)
            .build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                processLocation(loc)
            }
        }

        try {
            fusedClient.requestLocationUpdates(req, locationCallback!!, Looper.getMainLooper())
        } catch (_: SecurityException) {
            stopTrackingCleanly()
        }
    }

    private fun getEffectiveSpeedLimit(corridor: EdsCorridor): Int {
        val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
        val profileId = getActiveProfileId(this)
        val vehicleType = prefs.getString("vehicle_type_$profileId", prefs.getString("vehicle_type", "otomobil")) ?: "otomobil"
        val tolerancePct = prefs.getInt("tolerance_pct_$profileId", prefs.getInt("tolerance_pct", 10))
        val baseLimit = corridor.limits[vehicleType] ?: corridor.limits["otomobil"] ?: 82
        return (baseLimit * (1.0 + tolerancePct / 100.0)).toInt()
    }

    private fun resolveVehicleBearing(loc: Location): Float? {
        if (loc.hasBearing() && loc.speed >= 2.2f) {
            return loc.bearing
        }
        val prev = prevValidLocation ?: return null
        val moved = prev.distanceTo(loc)
        return if (moved >= 5f) {
            bearingDegrees(prev.latitude, prev.longitude, loc.latitude, loc.longitude)
        } else {
            null
        }
    }

    private fun processLocation(loc: Location) {
        // Tünel / alt geçit içindeki düşük doğruluklu GPS sıçramalarını filtrele
        if (loc.hasAccuracy() && loc.accuracy > 38f) {
            return
        }

        val currentSpeedKmh = if (loc.hasSpeed()) loc.speed * 3.6 else 0.0
        val vehicleBearing = resolveVehicleBearing(loc)
        val now = System.currentTimeMillis()

        // 1) Sabit Radar ve Kırmızı Işık Kamerası Kontrolü (Sadece gidiş yönünde ve yaklaşırken)
        checkSpotCameras(loc, vehicleBearing, currentSpeedKmh, now)

        // 2) Aktif EDS Koridoru Takibi
        val current = activeCorridor
        if (current == null) {
            isInActiveCorridor = false
            // Yeni biten koridorun hemen tekrar tetiklenmesini önle
            if (now - lastCorridorEndMillis > 12_000L) {
                for (c in corridors) {
                    val distToStart = haversineMeters(loc.latitude, loc.longitude, c.startLat, c.startLon)
                    if (distToStart <= 42f) {
                        val corridorBearing = bearingDegrees(c.startLat, c.startLon, c.endLat, c.endLon)
                        val bearingOk = vehicleBearing == null || angularDiffDegrees(vehicleBearing, corridorBearing) <= 50f
                        if (bearingOk) {
                            enterCorridor(c, currentSpeedKmh, now)
                            break
                        }
                    }
                }
            }
        } else {
            isInActiveCorridor = true
            speedSumKmh += currentSpeedKmh
            speedSampleCount += 1

            val elapsedSec = max(1.0, (now - corridorEntryMillis) / 1000.0)
            val avgSpeedKmh = if (speedSampleCount > 0) speedSumKmh / speedSampleCount else currentSpeedKmh
            val effectiveLimit = getEffectiveSpeedLimit(current)

            // Ortalama hız uyarısı (az ve öz, 22 sn aralıkla)
            if (avgSpeedKmh > effectiveLimit && now - lastOverspeedVoiceMillis > 22_000L) {
                lastOverspeedVoiceMillis = now
                speakShort("Ortalama hız yüksek, yavaşlayın.")
            }

            // Alt geçit / Üst geçit ayrımı kontrolü
            val opLat = current.overpassExitLat
            val opLon = current.overpassExitLon
            val opDistKm = current.overpassDistanceKm
            if (opLat != null && opLon != null && opDistKm != null) {
                val distToOverpass = haversineMeters(loc.latitude, loc.longitude, opLat, opLon)
                if (distToOverpass < minOverpassDistMeters) {
                    minOverpassDistMeters = distToOverpass
                }
                if (distToOverpass <= 45f && enteredOverpassZoneMillis == 0L) {
                    enteredOverpassZoneMillis = now
                }

                // Sadece araç gerçekten üst geçit çıkışına sapıp ana hattan ayrıldıysa koridoru bitir.
                // Alt geçitten düz devam eden araç ana bitiş noktasına (endLat/endLon) doğru ilerler.
                if (enteredOverpassZoneMillis > 0L && distToOverpass >= 145f) {
                    val mainLineBearing = bearingDegrees(opLat, opLon, current.endLat, current.endLon)
                    val bearingFromOverpass = bearingDegrees(opLat, opLon, loc.latitude, loc.longitude)
                    val divergingFromMainLine = angularDiffDegrees(mainLineBearing, bearingFromOverpass) >= 42f
                    val headingAwayFromMain = vehicleBearing != null &&
                        angularDiffDegrees(vehicleBearing, mainLineBearing) >= 42f

                    if (divergingFromMainLine && headingAwayFromMain) {
                        finishCorridor(current, opDistKm, avgSpeedKmh, effectiveLimit, "Üst Geçit Çıkışı", now)
                        prevValidLocation = loc
                        return
                    } else {
                        // Alt geçitten düz devam edildi -> üst geçit tetiklemesini sıfırla, ana koridorda kal!
                        enteredOverpassZoneMillis = 0L
                        minOverpassDistMeters = Float.MAX_VALUE
                    }
                }
            }

            // Ana koridor bitiş kontrolü
            val distToEnd = haversineMeters(loc.latitude, loc.longitude, current.endLat, current.endLon)
            if (distToEnd <= 45f && elapsedSec >= 8.0) {
                finishCorridor(current, current.distanceKm, avgSpeedKmh, effectiveLimit, "EDS Çıkışı", now)
            } else {
                val remKm = max(0.0, current.distanceKm - ((avgSpeedKmh * elapsedSec) / 3600.0))
                broadcastUpdate(
                    corridorName = current.name,
                    inCorridor = true,
                    currentSpeed = currentSpeedKmh,
                    avgSpeed = avgSpeedKmh,
                    effectiveLimit = effectiveLimit,
                    remainingKm = remKm
                )
            }
        }

        if (activeCorridor == null) {
            broadcastUpdate(
                corridorName = "Aktif EDS Yok",
                inCorridor = false,
                currentSpeed = currentSpeedKmh,
                avgSpeed = 0.0,
                effectiveLimit = 82,
                remainingKm = 0.0
            )
        }

        prevValidLocation = loc
    }

    private fun checkSpotCameras(loc: Location, vehicleBearing: Float?, currentSpeedKmh: Double, now: Long) {
        if (currentSpeedKmh < 12.0) return

        for (cam in spotCameras) {
            val dist = haversineMeters(loc.latitude, loc.longitude, cam.lat, cam.lon)
            val prevDist = lastCameraDistanceMap[cam.id]
            lastCameraDistanceMap[cam.id] = dist

            if (dist > 450f) continue

            // Kamerayı geçip uzaklaşıyorsa kesinlikle uyarma
            if (prevDist != null && dist > prevDist + 3f) {
                continue
            }

            // Aracın gidiş açısı kameraya doğru değilse (ters şerit / yan yol) kesinlikle uyarma
            val bearingToCam = bearingDegrees(loc.latitude, loc.longitude, cam.lat, cam.lon)
            if (vehicleBearing != null && angularDiffDegrees(vehicleBearing, bearingToCam) > 42f) {
                continue
            }

            // Kamera önümüzde (35m - 340m) ve son 90 saniyede uyarılmadıysa tek sefer kısa uyar
            val lastWarn = alertedCamerasMillis[cam.id] ?: 0L
            if (dist in 35f..340f && now - lastWarn > 90_000L) {
                alertedCamerasMillis[cam.id] = now
                val distRounded = ((dist.toInt() + 25) / 50) * 50
                val msg = if (cam.type == "RED_LIGHT") {
                    "$distRounded metre kırmızı ışık kamerası."
                } else {
                    "$distRounded metre sabit radar, limit ${cam.speedLimit}."
                }
                speakShort(msg)
                break
            }
        }
    }

    private fun enterCorridor(corridor: EdsCorridor, initialSpeedKmh: Double, now: Long) {
        activeCorridor = corridor
        isInActiveCorridor = true
        corridorEntryMillis = now
        speedSumKmh = initialSpeedKmh
        speedSampleCount = 1
        lastOverspeedVoiceMillis = 0L
        minOverpassDistMeters = Float.MAX_VALUE
        enteredOverpassZoneMillis = 0L

        val limit = getEffectiveSpeedLimit(corridor)
        speakShort("EDS girişi, limit $limit.")
        updateNotification("EDS Aktif: ${corridor.name} | Limit: $limit km/s")
    }

    private fun finishCorridor(
        corridor: EdsCorridor,
        measuredDistanceKm: Double,
        avgSpeedKmh: Double,
        effectiveLimit: Int,
        exitLabel: String,
        now: Long
    ) {
        val statusText = if (avgSpeedKmh <= effectiveLimit) "Temiz Geçiş" else "Limit Aşıldı"
        speakShort("$exitLabel. Ortalama hız ${avgSpeedKmh.toInt()}.")

        saveTripHistoryForActiveProfile(
            corridorName = "${corridor.name} ($exitLabel)",
            distanceKm = measuredDistanceKm,
            avgSpeed = avgSpeedKmh,
            limit = effectiveLimit,
            status = statusText
        )

        activeCorridor = null
        isInActiveCorridor = false
        lastCorridorEndMillis = now
        minOverpassDistMeters = Float.MAX_VALUE
        enteredOverpassZoneMillis = 0L
        updateNotification("KAUpilot EDS Takibi Aktif")
    }

    private fun saveTripHistoryForActiveProfile(
        corridorName: String,
        distanceKm: Double,
        avgSpeed: Double,
        limit: Int,
        status: String
    ) {
        try {
            val prefs = getSharedPreferences("kaupilot_prefs", Context.MODE_PRIVATE)
            val profileId = getActiveProfileId(this)
            val key = "trip_history_$profileId"
            val arr = JSONArray(prefs.getString(key, "[]") ?: "[]")

            val dateStr = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR")).format(Date())
            val obj = JSONObject().apply {
                put("date", dateStr)
                put("corridor", corridorName)
                put("distanceKm", String.format(Locale.US, "%.2f", distanceKm))
                put("avgSpeed", avgSpeed.toInt())
                put("limit", limit)
                put("status", status)
            }

            val updated = JSONArray()
            updated.put(obj)
            val maxItems = minOf(arr.length(), 49)
            for (i in 0 until maxItems) {
                updated.put(arr.get(i))
            }
            prefs.edit().putString(key, updated.toString()).apply()
        } catch (_: Exception) {
        }
    }

    private fun broadcastUpdate(
        corridorName: String,
        inCorridor: Boolean,
        currentSpeed: Double,
        avgSpeed: Double,
        effectiveLimit: Int,
        remainingKm: Double
    ) {
        val intent = Intent(ACTION_UPDATE).apply {
            setPackage(packageName)
            putExtra("corridor_name", corridorName)
            putExtra("in_corridor", inCorridor)
            putExtra("current_speed", currentSpeed)
            putExtra("avg_speed", avgSpeed)
            putExtra("effective_limit", effectiveLimit)
            putExtra("remaining_km", remainingKm)
        }
        sendBroadcast(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "KAUpilot EDS Sürüş Takibi",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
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
            .setContentTitle("KAUpilot")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    override fun onDestroy() {
        isRunning = false
        isInActiveCorridor = false
        try {
            locationCallback?.let { fusedClient.removeLocationUpdates(it) }
        } catch (_: Exception) {
        }
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
