package com.alertetcl.android.ui.gl

import android.opengl.GLES30.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Ce que tous nos dessins en OpenGL ES 3 ont en commun, sur le fil qui tient le contexte ([GlWindow]).

internal fun glBytes(size: Int): ByteBuffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())

internal fun glNew(create: (Int, IntArray, Int) -> Unit): Int = IntArray(1).also { create(1, it, 0) }[0]

/** Un programme prêt à servir, et déjà choisi. */
internal fun glProgram(vertex: String, fragment: String): Int {
    val program = glCreateProgram()
    for ((type, source) in listOf(GL_VERTEX_SHADER to vertex, GL_FRAGMENT_SHADER to fragment)) {
        val shader = glCreateShader(type)
        glShaderSource(shader, source)
        glCompileShader(shader)
        glAttachShader(program, shader)
        glDeleteShader(shader)
    }
    glLinkProgram(program)
    val isLinked = IntArray(1).also { glGetProgramiv(program, GL_LINK_STATUS, it, 0) }[0] == GL_TRUE
    check(isLinked) { "Programme refusé par la carte graphique : ${glGetProgramInfoLog(program)}" }
    glUseProgram(program)
    return program
}

/** Un rectangle donné par ses quatre coins, de 0 à 1 ; se dessine avec [glDrawCorners]. */
internal fun glCorners(): Int {
    val array = glNew(::glGenVertexArrays)
    glBindVertexArray(array)
    glBindBuffer(GL_ARRAY_BUFFER, glNew(::glGenBuffers))
    glBufferData(GL_ARRAY_BUFFER, 8, glBytes(8).put(byteArrayOf(0, 0, 1, 0, 0, 1, 1, 1)).rewind(), GL_STATIC_DRAW)
    glEnableVertexAttribArray(0)
    glVertexAttribPointer(0, 2, GL_UNSIGNED_BYTE, false, 0, 0)
    glBindVertexArray(0)
    return array
}

internal fun glDrawCorners(corners: Int) {
    glBindVertexArray(corners)
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
}
