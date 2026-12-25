package com.alertetcl.shared.design

/** Un point d'un dessin, vers la droite et vers le bas. */
data class DrawnPoint(val x: Double, val y: Double) {
    internal companion object {
        /** Des points écrits « x,y x,y ». */
        fun list(text: String): List<DrawnPoint> = text.split(' ').map { point -> point.split(',').let { (x, y) -> DrawnPoint(x.toDouble(), y.toDouble()) } }
    }
}
