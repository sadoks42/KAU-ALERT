package com.kau.alert

import android.location.Location
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

class SmartCoPilotEngine {

    private var continuousDrivingMillis: Long = 0L
    private var lastTickMillis: Long = 0L
    private var nextFatigueAlertMinutes: Int = 90

    private var prevSpeedKmh: Float = -1f
    private var prevBearing: Float = -1f
    private var prevSampleMillis: Long = 0L
    private var lastEventSpeechMillis: Long = 0L

    private var harshBrakeCount: Int = 0
    private var sharpTurnCount: Int = 0

    private var waitingForCorridorRecovery: Boolean = false
    private var lastRecoveryAnnouncedSec: Int = -1

    fun reset(now: Long) {
        continuousDrivingMillis = 0L
        lastTickMillis = now
        nextFatigueAlertMinutes = 90
        prevSpeedKmh = -1f
        prevBearing = -1f
        prevSampleMillis = 0L
        lastEventSpeechMillis = 0L
        harshBrakeCount = 0
        sharpTurnCount = 0
        waitingForCorridorRecovery = false
        lastRecoveryAnnouncedSec = -1
    }

    fun onPauseChanged(isPaused: Boolean, now: Long) {
        lastTickMillis = now
        if (!isPaused) {
            // Mola verildiyse kesintisiz sürüş yorgunluk sayacını sıfırla
            continuousDrivingMillis = 0L
            nextFatigueAlertMinutes = 90
        }
    }

    fun onTimerTick(now: Long, isPaused: Boolean, isMoving: Boolean, speak: (String) -> Unit) {
        if (lastTickMillis == 0L) {
            lastTickMillis = now
            return
        }
        val delta = (now - lastTickMillis).coerceAtLeast(0L)
        lastTickMillis = now

        if (!isPaused && isMoving) {
            continuousDrivingMillis += delta
            val drivenMinutes = (continuousDrivingMillis / 60_000L).toInt()
            if (drivenMinutes >= nextFatigueAlertMinutes) {
                nextFatigueAlertMinutes += 45
                speak("Kesintisiz $drivenMinutes dakikadır sürüş yapıyorsun. Kısa bir kahve molası vermen iyi olabilir.")
            }
        }
    }

    fun onLocationSample(location: Location, now: Long, speak: (String) -> Unit) {
        if (!location.hasSpeed()) return
        val speedKmh = location.speed * 3.6f

        if (prevSampleMillis > 0L && prevSpeedKmh >= 0f) {
            val dtSec = (now - prevSampleMillis) / 1000.0
            if (dtSec in 0.5..3.0) {
                val speedDrop = prevSpeedKmh - speedKmh
                if (speedDrop >= 24f && prevSpeedKmh >= 45f) {
                    harshBrakeCount++
                }

                if (location.hasBearing() && prevBearing >= 0f && speedKmh >= 65f) {
                    var angleDiff = abs((location.bearing - prevBearing) % 360f)
                    if (angleDiff > 180f) angleDiff = 360f - angleDiff
                    if (angleDiff >= 38f && now - lastEventSpeechMillis > 45_000L) {
                        sharpTurnCount++
                        lastEventSpeechMillis = now
                        speak("Keskin viraj algılandı, kontrollü ilerle.")
                    }
                }
            }
        }

        prevSpeedKmh = speedKmh
        if (location.hasBearing()) {
            prevBearing = location.bearing
        }
        prevSampleMillis = now
    }

    fun evaluateCorridorRecovery(
        traveledKm: Double,
        safeLimit: Int,
        elapsedSec: Double,
        corridorAvgSpeed: Int,
        isPaused: Boolean,
        speak: (String) -> Unit
    ): Int {
        val requiredElapsedForCurrentDist = (traveledKm / safeLimit.coerceAtLeast(10)) * 3600.0
        val deficitSec = ceil(requiredElapsedForCurrentDist - elapsedSec).toInt().coerceAtLeast(0)

        if (deficitSec > 0 && corridorAvgSpeed > safeLimit) {
            waitingForCorridorRecovery = true
            lastRecoveryAnnouncedSec = deficitSec
        } else if (waitingForCorridorRecovery && deficitSec == 0) {
            waitingForCorridorRecovery = false
            lastRecoveryAnnouncedSec = -1
            if (isPaused) {
                speak("Bekleme süresi tamamlandı, koridor ortalaması güvenli seviyeye düştü. Yola devam edebilirsin.")
            }
        }

        return deficitSec
    }

    fun clearCorridorState() {
        waitingForCorridorRecovery = false
        lastRecoveryAnnouncedSec = -1
    }

    fun buildTripSummarySpeech(
        distanceKm: Double,
        avgSpeed: Int,
        violationCount: Int
    ): String {
        var score = 100
        score -= (violationCount * 15)
        score -= (harshBrakeCount * 3)
        score -= (sharpTurnCount * 2)
        score = score.coerceIn(40, 100)

        val distFormatted = String.format(Locale.US, "%.1f", distanceKm).replace('.', ',')
        return "Sürüş tamamlandı. Toplam $distFormatted kilometre, ortalama hız $avgSpeed, sürüş puanın 100 üzerinden $score."
    }
}
