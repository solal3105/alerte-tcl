package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.models.DirectionMatching

/**
 * La girouette d'un véhicule, en colonnes de sept points lumineux : le numéro de la ligne, puis la destination, qui
 * défile à côté de lui quand elle est trop longue. Le bit 0 d'une colonne est son point du haut.
 */
internal class LedSign(line: String, destination: String?) {
    private val number = write(line)
    private val name = destination?.let(::write).orEmpty()
    private val head = if (name.isEmpty()) number else number + blank(GAP)
    private val loop = name + blank(LOOP_GAP)

    /** Tout le texte, qu'il tienne ou non. */
    val whole: List<Int> = head + name

    /** Ce qu'on lit sur une image fixe, où rien ne défile : la destination seulement si elle tient, elle aussi, dans [width] colonnes. */
    fun still(width: Int): List<Int> = if (whole.size <= width) whole else number

    /** Ce que montre à l'instant [time] une girouette de [width] colonnes. */
    fun at(time: Double, width: Int): List<Int> {
        if (whole.size <= width) return whole
        val moving = time.mod(PAUSE + loop.size / SPEED) - PAUSE
        val first = maxOf(0.0, moving * SPEED).toInt()
        return head + List(maxOf(0, width - head.size)) { loop[(first + it) % loop.size] }
    }

    private companion object {
        /** Colonnes éteintes entre le numéro et la destination, puis entre la fin de celle-ci et son retour. */
        const val GAP = 5
        const val LOOP_GAP = 14

        /** Le début de la destination reste [PAUSE] secondes en place, puis défile de [SPEED] colonnes par seconde. */
        const val PAUSE = 2.4
        const val SPEED = 26.0

        fun blank(columns: Int) = List(columns) { 0 }

        /** En capitales et sans accents, une colonne éteinte entre deux lettres. */
        fun write(text: String): List<Int> = DirectionMatching.withoutAccents(text).uppercase().flatMapIndexed { i, letter ->
            (if (i > 0) blank(1) else emptyList()) + (LETTERS[letter] ?: LETTERS.getValue(' '))
        }

        /** Chaque lettre : sa largeur, puis ses sept rangs de haut en bas, le point de gauche dans le bit de poids fort. */
        val ROWS = mapOf(
            'A' to intArrayOf(5, 14, 17, 17, 31, 17, 17, 17), 'B' to intArrayOf(5, 30, 17, 17, 30, 17, 17, 30),
            'C' to intArrayOf(5, 14, 17, 16, 16, 16, 17, 14), 'D' to intArrayOf(5, 30, 17, 17, 17, 17, 17, 30),
            'E' to intArrayOf(5, 31, 16, 16, 30, 16, 16, 31), 'F' to intArrayOf(5, 31, 16, 16, 30, 16, 16, 16),
            'G' to intArrayOf(5, 14, 17, 16, 23, 17, 17, 15), 'H' to intArrayOf(5, 17, 17, 17, 31, 17, 17, 17),
            'I' to intArrayOf(3, 7, 2, 2, 2, 2, 2, 7), 'J' to intArrayOf(5, 7, 2, 2, 2, 2, 18, 12),
            'K' to intArrayOf(5, 17, 18, 20, 24, 20, 18, 17), 'L' to intArrayOf(5, 16, 16, 16, 16, 16, 16, 31),
            'M' to intArrayOf(5, 17, 27, 21, 21, 17, 17, 17), 'N' to intArrayOf(5, 17, 25, 21, 19, 17, 17, 17),
            'O' to intArrayOf(5, 14, 17, 17, 17, 17, 17, 14), 'P' to intArrayOf(5, 30, 17, 17, 30, 16, 16, 16),
            'Q' to intArrayOf(5, 14, 17, 17, 17, 21, 18, 13), 'R' to intArrayOf(5, 30, 17, 17, 30, 20, 18, 17),
            'S' to intArrayOf(5, 15, 16, 16, 14, 1, 1, 30), 'T' to intArrayOf(5, 31, 4, 4, 4, 4, 4, 4),
            'U' to intArrayOf(5, 17, 17, 17, 17, 17, 17, 14), 'V' to intArrayOf(5, 17, 17, 17, 17, 17, 10, 4),
            'W' to intArrayOf(5, 17, 17, 17, 21, 21, 27, 17), 'X' to intArrayOf(5, 17, 17, 10, 4, 10, 17, 17),
            'Y' to intArrayOf(5, 17, 17, 10, 4, 4, 4, 4), 'Z' to intArrayOf(5, 31, 1, 2, 4, 8, 16, 31),
            '0' to intArrayOf(5, 14, 17, 19, 21, 25, 17, 14), '1' to intArrayOf(3, 2, 6, 2, 2, 2, 2, 7),
            '2' to intArrayOf(5, 14, 17, 1, 6, 8, 16, 31), '3' to intArrayOf(5, 14, 17, 1, 6, 1, 17, 14),
            '4' to intArrayOf(5, 2, 6, 10, 18, 31, 2, 2), '5' to intArrayOf(5, 31, 16, 30, 1, 1, 17, 14),
            '6' to intArrayOf(5, 14, 16, 16, 30, 17, 17, 14), '7' to intArrayOf(5, 31, 1, 2, 4, 8, 8, 8),
            '8' to intArrayOf(5, 14, 17, 17, 14, 17, 17, 14), '9' to intArrayOf(5, 14, 17, 17, 15, 1, 1, 14),
            '-' to intArrayOf(3, 0, 0, 0, 7, 0, 0, 0), ' ' to intArrayOf(2, 0, 0, 0, 0, 0, 0, 0),
            '\'' to intArrayOf(1, 1, 1, 0, 0, 0, 0, 0), '.' to intArrayOf(1, 0, 0, 0, 0, 0, 0, 1),
            '/' to intArrayOf(5, 1, 1, 2, 4, 8, 16, 16), '(' to intArrayOf(2, 1, 2, 2, 2, 2, 2, 1),
            ')' to intArrayOf(2, 2, 1, 1, 1, 1, 1, 2)
        )

        val LETTERS: Map<Char, List<Int>> = ROWS.mapValues { (_, rows) ->
            List(rows[0]) { x -> (0 until 7).fold(0) { bits, y -> bits or ((rows[y + 1] shr (rows[0] - 1 - x) and 1) shl y) } }
        }
    }
}
