package com.alertetcl.shared.services

import com.alertetcl.shared.geo.Headings
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.DirectionMatching
import com.alertetcl.shared.models.StopFinder
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleType
import com.alertetcl.shared.network.ApiError
import com.alertetcl.shared.util.DemoShowcase
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.LivePolling
import com.alertetcl.shared.network.askRelay
import com.alertetcl.shared.network.dto.MonitoredCallDto
import com.alertetcl.shared.network.dto.SIRIResponse
import com.alertetcl.shared.network.safeDecode
import com.alertetcl.shared.util.AppLogger
import com.alertetcl.shared.util.parseDurationSeconds
import com.alertetcl.shared.util.parseIsoEpoch
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Positions reçues, et délai annoncé par le relais avant sa copie suivante (cf. [LivePolling]). */
data class VehicleBatch(val vehicles: List<Vehicle>, val refreshInMs: Long?)

/**
 * Service de chargement des véhicules SIRI Lite (positions temps réel).
 * Le proxy convertit le XML SIRI en JSON.
 */
class SiriLiteService(private val client: HttpClient = HttpClientProvider.client) {

    private val lineNameRegex    = Regex("::([^:]+):SYTRAL")
    private val metroRegex        = Regex("^M[A-D]$")
    private val tramRegex         = Regex("^T\\d+$")
    private val trolleyRegex      = Regex("^TB\\d+$")
    private val funicularRegex    = Regex("^F\\d*$")
    private val reading = Mutex()
    private val headings = Headings()

    suspend fun fetchVehicles(): VehicleBatch {
        // Mode démo : états simulés pour capture d'écran, cf. DemoShowcase.
        DemoShowcase.current?.let { mode ->
            when (mode) {
                "vide"      -> return VehicleBatch(emptyList(), null)
                "erreur401" -> throw ApiError.Unauthorized
                "fige"      -> {
                    DemoShowcase.vehicleFetchCount += 1
                    if (DemoShowcase.vehicleFetchCount > 1) throw ApiError.HttpError(503)
                    return VehicleBatch(DemoShowcase.vehicles(), null)
                }
                else        -> return VehicleBatch(DemoShowcase.vehicles(), null)
            }
        }
        val response = client.askRelay("/vehicles")
        val lineMapping = LineMappingService.shared.loadMapping()
        val stops = TransitStopService.shared.finder()
        return VehicleBatch(
            reading.withLock { safeDecode { parseVehicles(response.body(), lineMapping, stops) } },
            LivePolling.refreshInMs(response.headers[LivePolling.REFRESH_IN_HEADER])
        )
    }

    internal fun parseVehicles(siri: SIRIResponse, lineMapping: Map<String, String>, stops: StopFinder): List<Vehicle> {
        val delivery = siri.Siri.ServiceDelivery.VehicleMonitoringDelivery?.firstOrNull()
        val activities = delivery?.VehicleActivity ?: return emptyList()

        if (delivery.MoreData == true) {
            AppLogger.warn("⚠️ MoreData=true — réponse tronquée, augmenter MaximumVehicles ou paginer")
        }

        return activities.mapNotNull { activity ->
            val journey = activity.MonitoredVehicleJourney ?: return@mapNotNull null
            val location = journey.VehicleLocation ?: return@mapNotNull null
            val lat = location.Latitude ?: return@mapNotNull null
            val lon = location.Longitude ?: return@mapNotNull null
            val monRef = activity.VehicleMonitoringRef?.value
            val vehRef = journey.VehicleRef?.value
            val vehicleId = if (!vehRef.isNullOrEmpty()) vehRef else (monRef ?: return@mapNotNull null)
            if (vehicleId.isEmpty()) return@mapNotNull null

            val lineRef = journey.LineRef?.value ?: ""
            val lineName = extractLineName(lineRef, lineMapping)
            val type = detectVehicleType(lineName)
            val direction = DirectionMatching.siriDirectionCode(journey.DirectionRef?.value)
            val delay = parseDurationSeconds(journey.Delay)
            val stopRef = journey.MonitoredCall?.StopPointRef?.value
            val destinationRef = journey.DestinationRef?.value

            Vehicle(
                id = vehicleId,
                latitude = lat,
                longitude = lon,
                bearing = journey.Bearing?.let { Headings.known(it) }
                    ?: headings.of(vehicleId, LatLng(lat, lon), stops.places(listOfNotNull(stopRef, destinationRef))),
                lineRef = lineRef,
                lineName = lineName,
                vehicleType = type,
                destination = destinationRef?.let(stops::destination),
                direction = direction,
                delay = delay,
                recordedAtEpoch = parseIsoEpoch(activity.RecordedAtTime),
                knownStop = stopRef?.let { stops.stop(it, journey.MonitoredCall?.aimedTimeEpoch, journey.Bearing, journey.MonitoredCall?.Order) }
            )
        }
    }

    private val MonitoredCallDto.aimedTimeEpoch: Long? get() = parseIsoEpoch(AimedArrivalTime ?: AimedDepartureTime)

    private fun extractLineName(ref: String, lineMapping: Map<String, String>): String {
        if (ref.isEmpty()) return "?"
        val match = lineNameRegex.find(ref)
        if (match != null) {
            val code = match.groupValues[1]
            return lineMapping[code] ?: code
        }
        return ref.split(":").lastOrNull() ?: ref
    }

    private fun detectVehicleType(lineName: String): VehicleType {
        val u = lineName.uppercase()
        return when {
            metroRegex.matches(u) -> VehicleType.METRO
            tramRegex.matches(u)  -> VehicleType.TRAM
            u == "RHONEXPRESS" || u == "RX" -> VehicleType.TRAM
            trolleyRegex.matches(u)   -> VehicleType.TROLLEY
            funicularRegex.matches(u) -> VehicleType.FUNICULAR
            u.startsWith("NAVI") || u == "7601" || u == "N1" -> VehicleType.NAVIGONE
            else -> VehicleType.BUS
        }
    }

    companion object { val shared = SiriLiteService() }
}
