package com.alertetcl.shared.models

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.fastDistance2D
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** Ce qu'est un départ ou une arrivée de trajet, qui choisit son pictogramme. */
enum class VelovPlaceKind {
    /** La position du téléphone. */
    POSITION,

    /** Une gare, une station de métro ou de tram, un parc relais. */
    TRANSPORT,

    /** Une adresse, une rue, un quartier, un lieu nommé. */
    PLACE,

    /** Une station Vélo'v. */
    STATION
}

/**
 * Un départ ou une arrivée de trajet Vélo'v : la position, un lieu trouvé par la recherche d'adresses
 * ou une station. [area] dit où il se trouve (« Lyon 3e », « Villeurbanne »), sans la distance, qui
 * dépend du départ ([VelovTripSearch.detail]).
 */
data class VelovPlace(
    val name: String,
    val area: String?,
    val coordinate: LatLng,
    val kind: VelovPlaceKind,
    /** L'identifiant de la station, pour une station Vélo'v. */
    val stationId: Int? = null
) {
    companion object {
        /** La position du téléphone, sous le nom du champ de départ. */
        fun position(coordinate: LatLng): VelovPlace =
            VelovPlace(VelovTripSearch.MY_POSITION, null, coordinate, VelovPlaceKind.POSITION)

        fun station(station: VelovStation): VelovPlace =
            VelovPlace(station.displayName, null, station.coordinate, VelovPlaceKind.STATION, station.id)

        /** Centre de Lyon : une adresse à plus de [AREA_RADIUS_METERS] de lui n'est pas proposée. */
        private val LYON = LatLng(45.7600, 4.8400)
        private const val AREA_RADIUS_METERS = 20_000.0

        /** Deux lieux du même nom à moins de cette distance sont le même lieu (station de métro et de tram). */
        private const val SAME_PLACE_METERS = 250.0

        /**
         * Les lieux d'une réponse du service de géocodage de l'IGN (GeoJSON, adresses et lieux nommés),
         * dans son ordre, sans ceux qui sont loin de Lyon ni les doublons.
         */
        internal fun fromGeocoder(features: JsonArray): List<VelovPlace> {
            val places = features.mapNotNull { (it as? JsonObject)?.let(::fromFeature) }
                .filter { fastDistance2D(LYON, it.coordinate) <= AREA_RADIUS_METERS }
            return places.filterIndexed { rank, place ->
                places.take(rank).none { earlier ->
                    DirectionMatching.normalize(earlier.name) == DirectionMatching.normalize(place.name) &&
                        fastDistance2D(earlier.coordinate, place.coordinate) < SAME_PLACE_METERS
                }
            }
        }

        private fun fromFeature(feature: JsonObject): VelovPlace? {
            val coordinates = (feature["geometry"] as? JsonObject)?.get("coordinates") as? JsonArray ?: return null
            val coordinate = LatLng.fromGeoJSON(coordinates.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }) ?: return null
            val properties = feature["properties"] as? JsonObject ?: return null
            val name = first(properties["name"]) ?: first(properties["toponym"]) ?: return null
            val isPlace = first(properties["_type"]) == "poi"
            val categories = strings(properties["category"])
            return VelovPlace(
                name = name,
                area = area(strings(properties["city"]), first(properties["postcode"])),
                coordinate = coordinate,
                kind = if (isPlace && "transport" in categories) VelovPlaceKind.TRANSPORT else VelovPlaceKind.PLACE
            )
        }

        /**
         * « Lyon 3e » plutôt que « Lyon » ou « Lyon 3e Arrondissement » : l'arrondissement vient de la liste
         * des communes d'un lieu nommé, ou du code postal d'une adresse (69003).
         */
        internal fun area(cities: List<String>, postcode: String?): String? {
            cities.firstOrNull { it.endsWith(" Arrondissement") }?.let { return it.removeSuffix(" Arrondissement") }
            val city = cities.firstOrNull() ?: return null
            val district = postcode?.takeIf { city == "Lyon" && it.startsWith("6900") }?.last()?.digitToIntOrNull()
            return when (district) {
                null, 0 -> city
                1 -> "Lyon 1er"
                else -> "Lyon ${district}e"
            }
        }

        /** Un champ qui vaut un texte ou une liste de textes (les lieux nommés ont des listes). */
        private fun strings(element: JsonElement?): List<String> = when (element) {
            is JsonPrimitive -> listOfNotNull(element.contentOrNull)
            is JsonArray -> element.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            else -> emptyList()
        }

        private fun first(element: JsonElement?): String? = strings(element).firstOrNull()?.takeIf { it.isNotBlank() }
    }
}

/** Les textes et les règles de la recherche « Où allez-vous ? ». */
object VelovTripSearch {
    const val TITLE = "Où allez-vous ?"
    const val CANCEL = "Annuler"
    const val MY_POSITION = "Ma position"
    const val FROM_PLACEHOLDER = "D'où partez-vous ?"
    const val TO_PLACEHOLDER = "Adresse, lieu ou station"
    const val SWAP = "Inverser le départ et l'arrivée"
    const val PLACES = "Lieux"
    const val STATIONS = "Stations Vélo'v"
    const val NOTHING_FOUND = "Rien trouvé à ce nom dans la métropole."
    const val SEARCH_FAILED = "La recherche d'adresses ne répond pas pour le moment. Les stations Vélo'v restent proposées."
    const val NO_POSITION = "Votre position n'est pas connue : choisissez d'où vous partez."

    /** La recherche d'adresses part à partir de trois lettres. */
    const val MIN_QUERY_LENGTH = 3

    private const val MAX_STATIONS = 4

    /** Les stations dont le nom contient ce qui est tapé, sans tenir compte des accents ni de la ponctuation. */
    fun stations(query: String, stations: List<VelovStation>): List<VelovStation> {
        val wanted = DirectionMatching.normalize(query)
        if (wanted.isEmpty()) return emptyList()
        return stations
            .map { it to DirectionMatching.normalize(it.displayName) }
            .filter { (_, name) -> name.contains(wanted) }
            .sortedBy { (_, name) -> if (name.startsWith(wanted)) 0 else 1 }
            .take(MAX_STATIONS)
            .map { it.first }
    }

    /**
     * La seconde ligne d'un lieu proposé : « Lyon 3e · 2,7 km » pour un lieu, « 2,8 km · 30 bornes » pour
     * une station, la distance comptée depuis [from] s'il est connu.
     */
    fun detail(place: VelovPlace, from: LatLng?, station: VelovStation? = null): String? {
        val distance = from?.let { VelovDistances.distance(fastDistance2D(it, place.coordinate)) }
        val parts = if (station != null) listOf(distance, VelovStationCard.capacity(station)) else listOf(place.area, distance)
        return parts.filterNotNull().joinToString(" · ").ifEmpty { null }
    }
}
