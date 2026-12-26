package com.alertetcl.shared.design

import com.alertetcl.shared.vehicle3d.keys
import com.alertetcl.shared.vehicle3d.smooth
import kotlin.math.roundToInt

/**
 * L'affiche de « Prochaine ligne », sur la page « À propos » : le réseau que Solal y a publié se dessine sur le plan de Lyon,
 * une ligne après l'autre, pendant que les années passent. Les instants sont en secondes depuis qu'elle est à l'écran, les
 * longueurs dans l'unité du plan, large de [WIDTH].
 */
object NetworkPoster {
    const val RED = "#E30613"
    const val WIDTH = 1170.0

    /** Un trait blanc, sur un bord rouge qui le détache des rues et des lignes déjà là. */
    const val STROKE = 14.0
    const val CASING = 26.0
    const val STOP_RADIUS = 13.0
    const val STOP_STROKE = 7.0

    /** Ce qui est écrit avant l'année, qui défile jusqu'à [LAST_YEAR]. */
    const val TITLE = "Construisez\nle réseau\nTCL de"
    const val LAST_YEAR = 2038
    private const val FIRST_YEAR = 2026

    /** Au bout de ce temps, plus rien ne bouge. */
    const val DURATION = 5.0
    private const val STARTS = 0.25
    private const val LINE_DRAWN_IN = 1.1
    private const val YEARS_PASS_IN = 4.1

    class Line internal constructor(val points: List<DrawnPoint>, internal val start: Double) {
        /** De 0 à 1, ce qui en est dessiné. */
        fun drawn(t: Double): Double = smooth((t - start) / LINE_DRAWN_IN)
    }

    /** Le bout d'une ligne, qui éclôt quand elle y passe. */
    class Stop internal constructor(val at: DrawnPoint, private val start: Double) {
        /** Son échelle : 0 avant, puis un peu plus de 1, puis 1. */
        fun scale(t: Double): Double = keys(t - start, 0.0, 0.0, 0.22, 1.16, 0.42, 1.0)
    }

    val lines: List<Line> = PATHS.mapIndexed { rank, path -> Line(DrawnPoint.list(path), STARTS + rank * 0.275) }

    val stops: List<Stop> = lines
        .flatMap { line -> listOf(Stop(line.points.first(), line.start), Stop(line.points.last(), line.start + 0.85 * LINE_DRAWN_IN)) }
        .filter { it.at.x in 0.0..WIDTH }

    fun year(t: Double): Int = FIRST_YEAR + ((LAST_YEAR - FIRST_YEAR) * ((t - STARTS) / YEARS_PASS_IN).coerceIn(0.0, 1.0)).roundToInt()
}

private val PATHS: List<String>
    get() = listOf(
        "1643,304 1631,301 1630,299 1630,294 1627,292 1312,236 1302,234 1294,229 1280,217 1271,211 1261,209 1248,210 1206,234 " +
            "1152,280 1131,293 1040,326 982,345 943,361 920,368 782,394 774,397 765,402 758,409 747,413 698,417 684,416 658,411 " +
            "649,408 633,396 633,348",
        "380,568 434,476 458,434 484,381 492,360 495,339 494,282 496,250 502,225 513,194",
        "298,182 292,192 291,195 290,201 291,205 293,209 300,216 302,219 303,222 304,232 303,246 305,278 304,287 304,294 " +
            "305,305 306,308 309,311 388,344 403,348 436,355 442,357 448,360 461,372 471,384 476,388 481,390 484,390 506,387 " +
            "510,388 514,389 723,492 737,499 744,502 754,504 758,505 764,511 773,528 786,547 792,555 794,558 795,563 794,568 " +
            "789,580 787,591 779,605 778,609 781,658 780,667 778,676 784,698 785,714 786,741 786,753 781,780 781,785 782,789 " +
            "785,799 786,809",
        "977,355 979,366 979,392 975,408 970,417 964,431 961,439 958,453 958,460 961,470 965,478 968,490 972,510 974,517 " +
            "988,537 954,549 954,552 955,559 962,584 961,588 946,629 946,635 943,648 943,658 942,668 938,676 932,683 913,702 " +
            "867,762 857,778 845,797 827,826 825,828 818,829 788,812",
        "385,514 311,480 297,463 279,428 267,400 254,385 239,375 179,380 156,378 125,367 96,403 101,420",
        "640,277 642,237 666,226 660,194 654,183 680,174 697,177 793,146 802,166 816,166 833,155 852,165 856,188 890,187 " +
            "902,181 913,157 929,165 942,195 978,215 996,214 1033,199 1045,243 1052,251 1045,258 1045,290 1051,329 1050,367 " +
            "978,362 976,358",
        "413,594 412,620 420,633 456,634 506,638 529,641 534,645 535,648 534,654 539,678 540,697 544,724 545,733 544,737 " +
            "537,741 534,745 534,749 535,750 534,755 535,759 550,770 576,777 602,788 610,789 642,789 648,790 690,797 712,803 " +
            "731,814 737,826 745,841 759,837 769,835 776,833 782,828 784,824 784,802 786,802 790,805 790,811",
        "850,416 908,432 930,441 946,449 957,452 971,451 1016,474 1044,486",
        "1046,488 1074,495 1066,532 1060,540 1045,570 1042,578 1030,601 1023,619 1018,629 1013,636 1005,643 984,655 976,668 " +
            "988,683 996,689 1036,698 1005,730 1002,734 982,746 977,754 974,756 969,772 958,791 940,826 788,694",
        "104,420 37,457 23,461 -221,461",
        "429,305 449,298 459,327 495,324 704,323 801,358 889,350 910,343 906,330 906,327 913,320 912,315",
        "429,442 434,433 457,381 459,378 470,373 472,371 474,368 479,357 481,348 483,290 484,287 486,285 491,283 529,282 " +
            "594,274 620,270 645,267 670,263 679,263 688,263 707,268 904,320 934,328 942,331 978,347",
        "482,289 483,263 458,235 434,196 433,191 434,177 438,170 462,144"
    )
