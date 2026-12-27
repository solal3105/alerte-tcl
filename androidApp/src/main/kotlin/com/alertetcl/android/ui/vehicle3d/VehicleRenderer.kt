package com.alertetcl.android.ui.vehicle3d

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES11Ext
import android.opengl.GLES30.*
import android.opengl.GLUtils
import com.alertetcl.android.ui.gl.glBytes
import com.alertetcl.android.ui.gl.glCorners
import com.alertetcl.android.ui.gl.glDrawCorners
import com.alertetcl.android.ui.gl.glNew
import com.alertetcl.android.ui.gl.glProgram
import com.alertetcl.shared.vehicle3d.DrawState
import com.alertetcl.shared.vehicle3d.Faces
import com.alertetcl.shared.vehicle3d.Frame
import com.alertetcl.shared.vehicle3d.LidMesh
import com.alertetcl.shared.vehicle3d.Mesh
import com.alertetcl.shared.vehicle3d.Model3D
import com.alertetcl.shared.vehicle3d.ModelImage
import com.alertetcl.shared.vehicle3d.ShaderLayout
import com.alertetcl.shared.vehicle3d.Stencil
import com.alertetcl.shared.vehicle3d.VehicleShader
import com.alertetcl.shared.vehicle3d.VertexFormat

/**
 * Peint un véhicule avec OpenGL ES 3 : le module partagé dit quoi dessiner et dans quel ordre ([Frame]), et fournit les
 * programmes ([VehicleShader]). Tout se passe sur le fil qui tient le contexte OpenGL ; le détruire libère tout.
 *
 * L'image se peint d'abord sur une toile à quatre points par pixel, puis se réduit et passe à l'écran, l'opacité comprise.
 */
internal class VehicleRenderer(model: Model3D, mouthIndices: ByteArray, private val programs: Programs = Programs()) {
    private val meshes = mapOf(
        Mesh.MODEL to GpuMesh(model.vertices, model.indices),
        Mesh.LIDS to GpuMesh(LidMesh.vertices, LidMesh.indices),
        Mesh.MOUTH to GpuMesh(null, mouthIndices)
    )
    private val corners = glCorners()
    private val lightMap = lightMapTexture(model)
    private val images = ModelImage.entries.associateWith { imageTexture(model.image(it), hasMipmaps = it !in SHADOWS) }
    private val uniforms = glNew(::glGenBuffers)
    private var uniformBytes = glBytes(0)
    private var mouthVersion = -1
    private var canvas: Canvas? = null

    /** Peint l'image et l'envoie à l'écran. */
    fun draw(frame: Frame) = finish(paint(frame), 0)

    /** Peint l'image pour la garder, comme une photo ; [drawUnder] dessine d'abord ce qu'il y a dessous. */
    fun picture(frame: Frame, drawUnder: (android.graphics.Canvas) -> Unit = {}): Bitmap {
        val canvas = paint(frame)
        finish(canvas, canvas.photo.target)
        return canvas.photo.develop(drawUnder)
    }

    private fun finish(canvas: Canvas, target: Int) {
        glBindFramebuffer(GL_FRAMEBUFFER, target)
        drawCorners(programs.finish, canvas.image)
        glBindVertexArray(0)
    }

    private fun paint(frame: Frame): Canvas {
        val canvas = canvas?.takeIf { it.width == frame.width && it.height == frame.height } ?: Canvas(frame.width, frame.height).also {
            canvas?.release()
            canvas = it
        }
        upload(frame)
        glBindFramebuffer(GL_FRAMEBUFFER, canvas.painted)
        glViewport(0, 0, canvas.width, canvas.height)
        glDepthMask(true)
        glColorMask(true, true, true, true)
        glClearColor(0f, 0f, 0f, 0f)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT or GL_STENCIL_BUFFER_BIT)
        drawVehicle(frame)
        drawShadow(frame)
        canvas.reduce()
        return canvas
    }

    private fun upload(frame: Frame) {
        val size = frame.uniformCount * Float.SIZE_BYTES
        if (uniformBytes.capacity() < size) uniformBytes = glBytes(size)
        uniformBytes.clear()
        uniformBytes.asFloatBuffer().put(frame.uniforms, 0, frame.uniformCount)
        glBindBuffer(GL_UNIFORM_BUFFER, uniforms)
        glBufferData(GL_UNIFORM_BUFFER, size, uniformBytes, GL_STREAM_DRAW)
        glBindBufferRange(GL_UNIFORM_BUFFER, FRAME_BLOCK, uniforms, 0, ShaderLayout.FRAME_SIZE * VEC4_BYTES)
        if (frame.mouthVersion != mouthVersion) {
            meshes.getValue(Mesh.MOUTH).update(frame.mouth)
            mouthVersion = frame.mouthVersion
        }
    }

    private fun bindBlock(frame: Frame, draw: Int) = glBindBufferRange(
        GL_UNIFORM_BUFFER, DRAW_BLOCK, uniforms, frame.blockOf(draw) * Float.SIZE_BYTES, ShaderLayout.DRAW_SIZE * VEC4_BYTES
    )

    private fun drawVehicle(frame: Frame) {
        glEnable(GL_DEPTH_TEST)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        bind(0, lightMap)
        bind(1, images.getValue(ModelImage.PAINT))
        frame.draws.forEachIndexed { i, draw ->
            glUseProgram(if (draw.state.isCut) programs.lid else programs.vehicle)
            bindBlock(frame, i)
            draw.image?.let { bind(2, images.getValue(it)) }
            apply(draw.state)
            enable(GL_POLYGON_OFFSET_FILL, draw.depthOffset > 0)
            glPolygonOffset(draw.depthOffset, 0f)
            glBindVertexArray(meshes.getValue(draw.mesh).array)
            glDrawElements(GL_TRIANGLES, draw.count, GL_UNSIGNED_SHORT, draw.start * Short.SIZE_BYTES)
        }
    }

    private fun apply(state: DrawState) {
        enable(GL_CULL_FACE, state.faces != Faces.BOTH)
        glCullFace(if (state.faces == Faces.BACK) GL_FRONT else GL_BACK)
        glFrontFace(if (state.isMirrored) GL_CW else GL_CCW)
        enable(GL_BLEND, state.isBlended)
        glColorMask(state.writesColor, state.writesColor, state.writesColor, state.writesColor)
        glDepthMask(state.writesDepth)
        glDepthFunc(if (state.ignoresDepth) GL_ALWAYS else GL_LESS)
        enable(GL_STENCIL_TEST, state.stencil != Stencil.NONE)
        glStencilFunc(if (state.stencil == Stencil.MARK) GL_ALWAYS else GL_EQUAL, 1, 0xFF)
        glStencilOp(GL_KEEP, GL_KEEP, if (state.stencil == Stencil.MARK) GL_REPLACE else GL_KEEP)
    }

    private fun drawShadow(frame: Frame) {
        apply(DrawState.SHADOW)
        glDisable(GL_POLYGON_OFFSET_FILL)
        bindBlock(frame, frame.draws.size)
        drawCorners(programs.shadow, images.getValue(ModelImage.FRONT_SHADOW), images.getValue(ModelImage.REAR_SHADOW))
    }

    private fun drawCorners(program: Int, vararg textures: Int) {
        glUseProgram(program)
        textures.forEachIndexed(::bind)
        glDrawCorners(corners)
    }

    /** Les programmes du module partagé, compilés une fois pour tous les véhicules d'un même contexte OpenGL. */
    class Programs {
        val vehicle = program(VehicleShader.glslVertex, VehicleShader.glslFragment, VehicleShader.textures)
        val lid = program(VehicleShader.glslVertex, VehicleShader.glslLidFragment, VehicleShader.textures)
        val shadow = program(VehicleShader.glslShadowVertex, VehicleShader.glslShadowFragment, VehicleShader.shadowTextures)
        val finish = program(VehicleShader.glslFinishVertex, VehicleShader.glslFinishFragment, listOf("uImage"))
    }

    /** La toile : ce qu'on y peint a quatre points par pixel, puis se réduit dans une image. */
    private class Canvas(val width: Int, val height: Int) {
        private val color = glNew(::glGenRenderbuffers)
        private val depth = glNew(::glGenRenderbuffers)
        private val reduced = glNew(::glGenFramebuffers)
        val painted = glNew(::glGenFramebuffers)
        val image = glNew(::glGenTextures)

        /** Pour les images à garder seulement. */
        private val album = lazy { Photo(width, height) }
        val photo: Photo by album

        init {
            glBindFramebuffer(GL_FRAMEBUFFER, painted)
            for ((buffer, format, place) in listOf(
                Triple(color, GL_SRGB8_ALPHA8, GL_COLOR_ATTACHMENT0), Triple(depth, GL_DEPTH24_STENCIL8, GL_DEPTH_STENCIL_ATTACHMENT)
            )) {
                glBindRenderbuffer(GL_RENDERBUFFER, buffer)
                glRenderbufferStorageMultisample(GL_RENDERBUFFER, 4, format, width, height)
                glFramebufferRenderbuffer(GL_FRAMEBUFFER, place, GL_RENDERBUFFER, buffer)
            }
            checkCanvas()
            glBindTexture(GL_TEXTURE_2D, image)
            glTexStorage2D(GL_TEXTURE_2D, 1, GL_SRGB8_ALPHA8, width, height)
            filter(GL_NEAREST, GL_NEAREST)
            glBindFramebuffer(GL_FRAMEBUFFER, reduced)
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, image, 0)
            checkCanvas()
        }

        fun reduce() {
            glDisable(GL_BLEND)
            glDisable(GL_DEPTH_TEST)
            glBindFramebuffer(GL_READ_FRAMEBUFFER, painted)
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, reduced)
            glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST)
            // La toile ne resservira pas : inutile que le téléphone la recopie en mémoire
            glInvalidateFramebuffer(GL_READ_FRAMEBUFFER, 2, intArrayOf(GL_COLOR_ATTACHMENT0, GL_DEPTH_STENCIL_ATTACHMENT), 0)
        }

        fun release() {
            glDeleteFramebuffers(2, intArrayOf(painted, reduced), 0)
            glDeleteRenderbuffers(2, intArrayOf(color, depth), 0)
            glDeleteTextures(1, intArrayOf(image), 0)
            if (album.isInitialized()) photo.release()
        }

        private fun checkCanvas() =
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "Toile refusée par la carte graphique" }
    }

    /** Une image que le téléphone peut relire, pour la garder. */
    private class Photo(private val width: Int, private val height: Int) {
        private val buffer = glNew(::glGenRenderbuffers)
        private val pixels = glBytes(width * height * 4)
        private val upsideDown = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val target = glNew(::glGenFramebuffers)

        init {
            glBindFramebuffer(GL_FRAMEBUFFER, target)
            glBindRenderbuffer(GL_RENDERBUFFER, buffer)
            glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, width, height)
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, buffer)
        }

        /** Ce qui vient d'y être peint, remis à l'endroit. */
        fun develop(drawUnder: (android.graphics.Canvas) -> Unit): Bitmap {
            pixels.rewind()
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
            upsideDown.copyPixelsFromBuffer(pixels)
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                val canvas = android.graphics.Canvas(it)
                drawUnder(canvas)
                canvas.scale(1f, -1f, 0f, height / 2f)
                canvas.drawBitmap(upsideDown, 0f, 0f, null)
            }
        }

        fun release() {
            glDeleteFramebuffers(1, intArrayOf(target), 0)
            glDeleteRenderbuffers(1, intArrayOf(buffer), 0)
        }
    }

    /** Des sommets et leurs triangles, rangés dans la carte graphique ; sans [vertices], ils viendront à chaque changement. */
    private class GpuMesh(vertices: ByteArray?, indices: ByteArray) {
        val array = glNew(::glGenVertexArrays)
        private val buffer = glNew(::glGenBuffers)

        init {
            glBindVertexArray(array)
            vertices?.let(::update)
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, glNew(::glGenBuffers))
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, indices.size, glBytes(indices.size).put(indices).rewind(), GL_STATIC_DRAW)
            glBindBuffer(GL_ARRAY_BUFFER, buffer)
            VehicleShader.attributes.forEachIndexed { i, attribute ->
                val (type, size) = when (attribute.kind) {
                    VehicleShader.AttributeKind.UNSIGNED_SHORT -> GL_UNSIGNED_SHORT to attribute.size
                    VehicleShader.AttributeKind.SIGNED_TEN_BITS -> GL_INT_2_10_10_10_REV to 4
                    VehicleShader.AttributeKind.UNSIGNED_TEN_BITS -> GL_UNSIGNED_INT_2_10_10_10_REV to 4
                    VehicleShader.AttributeKind.UNSIGNED_BYTE -> GL_UNSIGNED_BYTE to attribute.size
                }
                glEnableVertexAttribArray(i)
                glVertexAttribPointer(i, size, type, true, VertexFormat.STRIDE, attribute.offset)
            }
            glBindVertexArray(0)
        }

        fun update(vertices: ByteArray) {
            glBindBuffer(GL_ARRAY_BUFFER, buffer)
            glBufferData(GL_ARRAY_BUFFER, vertices.size, glBytes(vertices.size).put(vertices).rewind(), GL_DYNAMIC_DRAW)
        }
    }

    private companion object {
        const val FRAME_BLOCK = 0
        const val DRAW_BLOCK = 1
        const val VEC4_BYTES = 4 * Float.SIZE_BYTES
        val SHADOWS = setOf(ModelImage.FRONT_SHADOW, ModelImage.REAR_SHADOW)

        fun enable(capability: Int, isOn: Boolean) = if (isOn) glEnable(capability) else glDisable(capability)

        fun bind(unit: Int, texture: Int) {
            glActiveTexture(GL_TEXTURE0 + unit)
            glBindTexture(GL_TEXTURE_2D, texture)
        }

        fun filter(smaller: Int, larger: Int) {
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, smaller)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, larger)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        }

        fun program(vertex: String, fragment: String, textures: List<String>): Int {
            val program = glProgram(vertex, fragment)
            textures.forEachIndexed { unit, name -> glUniform1i(glGetUniformLocation(program, name), unit) }
            for ((name, block) in listOf("Frame" to FRAME_BLOCK, "Draw" to DRAW_BLOCK)) {
                val index = glGetUniformBlockIndex(program, name)
                if (index != GL_INVALID_INDEX) glUniformBlockBinding(program, index, block)
            }
            return program
        }

        fun lightMapTexture(model: Model3D): Int {
            val texture = glNew(::glGenTextures)
            glBindTexture(GL_TEXTURE_2D, texture)
            val pixels = glBytes(model.lightMap.size).put(model.lightMap).rewind()
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, model.lightMapWidth, model.lightMapHeight, 0, GL_RGBA, GL_HALF_FLOAT, pixels)
            filter(GL_LINEAR, GL_LINEAR)
            return texture
        }

        /** Une image du modèle ; celles qu'il n'a pas sont transparentes. */
        fun imageTexture(file: ByteArray?, hasMipmaps: Boolean): Int {
            val texture = glNew(::glGenTextures)
            glBindTexture(GL_TEXTURE_2D, texture)
            if (file == null) {
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, glBytes(4))
            } else {
                val bitmap = checkNotNull(BitmapFactory.decodeByteArray(file, 0, file.size)) { "Image illisible" }
                GLUtils.texImage2D(GL_TEXTURE_2D, 0, bitmap, 0)
                bitmap.recycle()
            }
            if (hasMipmaps) {
                glGenerateMipmap(GL_TEXTURE_2D)
                filter(GL_LINEAR_MIPMAP_LINEAR, GL_LINEAR)
                glTexParameterf(GL_TEXTURE_2D, GLES11Ext.GL_TEXTURE_MAX_ANISOTROPY_EXT, 4f)
            } else {
                filter(GL_LINEAR, GL_LINEAR)
            }
            return texture
        }
    }
}
