package com.alertetcl.shared.models

/**
 * Le véhicule que dessinent les illustrations de l'interface : celui qui roule vraiment à Lyon. Un bus
 * articulé, un trolleybus et un trambus ne se ressemblent pas, chacun a donc son dessin ; pour le tramway,
 * c'est la mascotte de l'application. [key] nomme les images, les mêmes sur les deux plateformes (cf.
 * `VehicleDrawing`).
 */
enum class VehicleModel(
    val key: String, val displayName: String,
    /** Du sol au plus haut de son dessin de trois quarts, perches et pantographe compris (en largeurs de véhicule, mesuré sur l'image). */
    internal val height: Double
) {
    METRO("metro", "Métro", 1.74),
    FUNICULAR("funicular", "Funiculaire", 1.60),
    TRAM("tram", "Tramway", 1.89),
    TRAMBUS("trambus", "Trambus", 2.33),
    TROLLEYBUS("trolley", "Trolleybus", 2.33),
    BUS("bus", "Bus", 1.57),
    ARTICULATED_BUS("articule", "Bus articulé", 1.70),
    NAVIGONE("navigone", "Navigône", 1.46);

    companion object {
        /** Hess lighTram des lignes TB11 et TB12, dans la livrée des trams. */
        private val trambusSeries = 4901..4999

        /** Hess lighTram et Irisbus Cristalis des lignes C1, C2, C13, C14 et C18. */
        private val trolleybusSeries = listOf(1901..1925, 2001..2099, 2801..2999)

        /** Bus de 18 m : Urbanway, Citelis et Lion's City. */
        private val articulatedBusSeries = listOf(
            1001..1030, 1101..1112, 1201..1218, 1301..1333, 1401..1417, 1501..1536, 1601..1615,
            1701..1743, 2101..2124, 2201..2279, 2301..2328, 4401..4414, 6101..6106
        )

        /** Le modèle d'un véhicule suivi en direct : son numéro de parc dit sa série, sinon c'est celui de sa ligne. */
        fun of(vehicle: Vehicle): VehicleModel = when (vehicle.vehicleType) {
            VehicleType.BUS, VehicleType.TROLLEY -> ofFleetNumber(vehicle.fleetNumber) ?: ofLine(vehicle.lineName)
            else -> of(vehicle.vehicleType)
        }

        /** Null si le numéro n'est pas du parc urbain, dont tous les numéros ont quatre chiffres. */
        private fun ofFleetNumber(fleetNumber: String?): VehicleModel? {
            val number = fleetNumber?.takeIf { it.length == 4 }?.toIntOrNull() ?: return null
            return when {
                number in trambusSeries -> TRAMBUS
                trolleybusSeries.any { number in it } -> TROLLEYBUS
                articulatedBusSeries.any { number in it } -> ARTICULATED_BUS
                else -> BUS
            }
        }

        /** Le modèle courant d'une ligne, d'après l'index des fiches horaires, sinon d'après son nom. */
        fun ofLine(line: String): VehicleModel = LineRegistry.vehicleModelOf(line) ?: when (TransportMode.detectFromLine(line)) {
            TransportMode.METRO -> METRO
            TransportMode.FUNICULAR -> FUNICULAR
            TransportMode.TRAMWAY -> if (line.startsWith("TB", ignoreCase = true)) TRAMBUS else TRAM
            TransportMode.NAVIGONE -> NAVIGONE
            TransportMode.BUS_C, TransportMode.BUS -> BUS
        }

        /** Le modèle qui représente une famille de véhicules, dans les filtres de la carte. */
        fun of(type: VehicleType): VehicleModel = when (type) {
            VehicleType.METRO -> METRO
            VehicleType.FUNICULAR -> FUNICULAR
            VehicleType.TRAM -> TRAM
            VehicleType.TROLLEY -> TRAMBUS
            VehicleType.NAVIGONE -> NAVIGONE
            VehicleType.BUS -> BUS
        }

        /** Le modèle d'un mode de l'index des fiches horaires (`horaires/README.md`). */
        internal fun ofTimetableMode(mode: String): VehicleModel = when (mode) {
            "metro" -> METRO
            "funicular" -> FUNICULAR
            "tram" -> TRAM
            "trambus" -> TRAMBUS
            "trolleybus" -> TROLLEYBUS
            "ferry" -> NAVIGONE
            else -> BUS
        }
    }
}
