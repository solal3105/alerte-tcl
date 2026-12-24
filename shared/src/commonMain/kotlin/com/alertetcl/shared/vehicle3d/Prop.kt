package com.alertetcl.shared.vehicle3d

/** Les accessoires des petites scènes ; [key] est leur nom dans les fichiers 3D. */
internal enum class Prop(val key: String) {
    PIN("epingle"), PARKING_SIGN("panneau_p"), BIKE_RACK("arceau"), BIKE("velo"), SCOOTER("scooter"), CONE("cone"), BELL("cloche"),
    LANTERN("lumignon"), LILY_OF_THE_VALLEY("muguet"),
    NIGHTCAP("bonnet_nuit"), HARD_HAT("casque_chantier"), BIKE_HELMET("casque_velo"), SANTA_HAT("bonnet_noel")
}
