package com.alertetcl.shared.vehicle3d

/** Un véhicule en 3D que l'écran peint image par image. */
interface Performer {
    /** Les triangles de sa bouche ; ses sommets sont dans [Frame.mouth]. */
    val mouthIndices: ByteArray
}
