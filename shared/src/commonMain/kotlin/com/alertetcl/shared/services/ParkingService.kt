package com.alertetcl.shared.services

import com.alertetcl.shared.geo.GeoRegion
import com.alertetcl.shared.geo.MapTiles
import com.alertetcl.shared.models.Parking
import com.alertetcl.shared.models.ParkingState
import com.alertetcl.shared.models.ParkingType
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.NetworkConfiguration
import com.alertetcl.shared.network.dto.ParkingFeature
import com.alertetcl.shared.network.wholeLayer
import com.alertetcl.shared.util.AppLogger
import com.alertetcl.shared.util.TileCache
import com.alertetcl.shared.util.parseIsoEpoch
import io.ktor.client.HttpClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock

class ParkingService internal constructor(private val client: HttpClient) {
    private val baseURL = "https://data.grandlyon.com/geoserver/ogc/features/v1/collections"

    private val mutex = Mutex()
    private val simpleCache = mutableMapOf<ParkingType, Pair<List<Parking>, Long>>()
    private val simpleCacheValiditySeconds = 30L

    private val bikeTileCache = TileCache<Parking>()
    private val motoTileCache = TileCache<Parking>()

    private fun collectionName(type: ParkingType) = when (type) {
        ParkingType.CAR ->
            "metropole-de-lyon:parkings-de-la-metropole-de-lyon-disponibilites-temps-reel-v2"
        ParkingType.BIKE ->
            "metropole-de-lyon:pvo_patrimoine_voirie.pvostationnementvelo"
        ParkingType.MOTORIZED_2W ->
            "ville-de-lyon:vdl_deplacements.emplacement_moto"
        ParkingType.VELOV ->
            throw IllegalArgumentException("Les stations Vélo'v viennent de VelovService, pas du GeoServer")
    }

    suspend fun fetchParkings(type: ParkingType, forceRefresh: Boolean = false): List<Parking> {
        if (!forceRefresh) {
            mutex.withLock { simpleCache[type] }?.let { (parkings, ts) ->
                val age = Clock.System.now().epochSeconds - ts
                if (age < simpleCacheValiditySeconds) {
                    AppLogger.debug("ParkingService cache hit ${type.name}")
                    return parkings
                }
            }
        }
        val parkings = fetch(type)
        mutex.withLock { simpleCache[type] = parkings to Clock.System.now().epochSeconds }
        return parkings
    }

    /** Les arceaux ou les places de deux-roues que montre la carte : seuls les carrés qui manquent sont demandés. */
    suspend fun fetchParkingsInRegion(type: ParkingType, region: GeoRegion, forceRefresh: Boolean = false): List<Parking> {
        val tileCache = if (type == ParkingType.BIKE) bikeTileCache else motoTileCache
        // Rechargement demandé : ce qui est gardé ne sert plus
        if (forceRefresh) tileCache.clear()
        val (kept, missing) = tileCache.read(MapTiles.covering(region))
        if (missing.isEmpty()) return kept

        val received = fetch(type, "&bbox=${MapTiles.boundingBox(missing)}&limit=$PAGE_LIMIT")
        val byTile = received.groupBy { MapTiles.at(it.latitude, it.longitude) }
        missing.forEach { tileCache.keep(it, byTile[it].orEmpty()) }
        // Le rectangle demandé déborde sur des carrés déjà gardés
        return (kept + received).distinctBy { it.id }
    }

    private suspend fun fetch(type: ParkingType, area: String = ""): List<Parking> {
        val layer = "$baseURL/${collectionName(type)}/items?f=application/json&sortby=gid$area"
        return client.wholeLayer(layer, NetworkConfiguration.SHARED_TIMEOUT_SECONDS) { place: ParkingFeature -> decodeParking(place, type) }
    }

    private fun decodeParking(feature: ParkingFeature, type: ParkingType): Parking? {
        val coord = feature.geometry?.coordinates ?: return null
        if (coord.size < 2) return null
        val p = feature.properties
        val gid = p.gid ?: return null
        val capacity = when (type) {
            ParkingType.CAR          -> p.nb_places ?: 0
            ParkingType.BIKE         -> p.capacite ?: ((p.nbarceaux ?: 0) * 2)
            ParkingType.MOTORIZED_2W -> p.longueur?.toInt() ?: 0
            ParkingType.VELOV        -> 0
        }
        val avail = if (type == ParkingType.CAR) (p.places_disponibles ?: 0) else capacity
        val state = if (type == ParkingType.CAR) ParkingState.parse(p.etat) else ParkingState.OUVERT
        val isRealtime = true
        val rawId = "${type.iconKey}-$gid"
        return Parking(
            id = rawId,
            gid = gid,
            nom = p.nom ?: "Parking",
            gestionnaire = p.gestionnaire ?: "",
            adresse = p.adresse ?: "",
            latitude = coord[1],
            longitude = coord[0],
            capaciteTotale = capacity,
            placesDisponibles = avail,
            etat = state,
            lastUpdateEpoch = parseIsoEpoch(p.date_maj),
            parkingType = type,
            isParcRelais = false,
            hasRealtimeData = isRealtime,
            url = p.url,
            hauteurMax = p.hauteur_max,
            nbPmr = p.nb_pmr,
            nbVoituresElectriques = p.nb_voi_elec,
            nbVelo = p.nb_velo,
            nb2Rm = p.nb_2rm,
            nbAutopartage = p.nb_autopartage,
            tarif1h = p.tarif_1h, tarif2h = p.tarif_2h, tarif3h = p.tarif_3h,
            tarif4h = p.tarif_4h, tarif24h = p.tarif_24h,
            aboResident = p.abo_resident, aboNonResident = p.abo_non_resident
        )
    }

    companion object {
        /** Limite de features par page côté GeoServer. */
        private const val PAGE_LIMIT = 1000

        val shared = ParkingService(HttpClientProvider.client)
    }
}
