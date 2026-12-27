package com.alertetcl.android.ui.vehicle3d

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import com.alertetcl.android.ui.gl.GlWindow
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.Model3D
import com.alertetcl.shared.vehicle3d.StillVehicle

/**
 * Peint des véhicules immobiles ([StillVehicle]) sur un fil à lui, sans rien montrer ni faire attendre l'interface ; chaque
 * modèle n'y est chargé qu'une fois. Parité iOS StillPainter.
 */
internal class StillPainter {
    private val thread = HandlerThread("peintre").apply { start() }
    private val handler = Handler(thread.looper)
    private val interfaceThread = Handler(Looper.getMainLooper())
    private var window: GlWindow? = null
    private val programs by lazy { VehicleRenderer.Programs() }
    private val easels = mutableMapOf<VehicleModel, Pair<StillVehicle, VehicleRenderer>>()

    /** @param onPainted reçoit, sur l'interface, ce que [work] a peint ; rien si le téléphone n'y arrive pas. */
    fun <T> paint(model: VehicleModel, work: (StillVehicle, VehicleRenderer) -> T, onPainted: (T?) -> Unit) {
        handler.post {
            val painted = runCatching {
                window = window ?: GlWindow(null)
                val (vehicle, renderer) = easels.getOrPut(model) { easel(model) }
                work(vehicle, renderer)
            }.onFailure { Log.w("StillPainter", "Le véhicule ${model.key} ne se peint pas", it) }
            interfaceThread.post { onPainted(painted.getOrNull()) }
        }
    }

    /** Laisse là ce qui reste à peindre et rend la mémoire des modèles ; le peintre ne resservira pas. */
    fun close() {
        handler.removeCallbacksAndMessages(null)
        handler.post {
            window?.close()
            thread.quitSafely()
        }
    }

    private fun easel(model: VehicleModel): Pair<StillVehicle, VehicleRenderer> {
        val file = checkNotNull(Model3D.load(model.key)) { "Son modèle manque" }
        val vehicle = StillVehicle(file)
        return vehicle to VehicleRenderer(file, vehicle.mouthIndices, programs)
    }
}
