package com.alertetcl.shared

import com.alertetcl.shared.models.DirectionMatching
import com.alertetcl.shared.models.StopNotice
import com.alertetcl.shared.models.LiveDepartures
import com.alertetcl.shared.models.LineColors
import com.alertetcl.shared.models.LinePalette
import com.alertetcl.shared.models.LineTimetable
import com.alertetcl.shared.models.Passage
import com.alertetcl.shared.models.PassageTexts
import com.alertetcl.shared.models.StopLineFocus
import com.alertetcl.shared.models.TimetableDay
import com.alertetcl.shared.models.TimetableDirectionSummary
import com.alertetcl.shared.models.TimetableIndex
import com.alertetcl.shared.models.TimetableKeys
import com.alertetcl.shared.models.TimetableLineSummary
import com.alertetcl.shared.models.TimetableLive
import com.alertetcl.shared.models.TimetableStop
import com.alertetcl.shared.models.TimetableTime
import com.alertetcl.shared.models.TimetableTrip
import com.alertetcl.shared.models.TimetableTrips
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleType
import com.alertetcl.shared.network.HttpClientProvider
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.jsonObject
import com.alertetcl.shared.models.TransportMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TimetableTest {

    /** Fiche minimale au format produit par horaires/build_timetables.py. */
    private val sampleJson = """
        {"format":1,"line":"C3","key":"C3","dir":"A","mode":"bus","headsign":"Vaulx-en-Velin La Grappinière",
         "validFrom":"2026-09-15","validTo":"2026-09-21",
         "stops":[{"id":100,"name":"Gare Saint-Paul"},{"id":200,"name":"Bellecour"},{"id":300,"name":"Part-Dieu Vivier Merle"},{"id":400,"name":"Vaulx-en-Velin La Grappinière"}],
         "patterns":[[0,1,2,3],[0,1,2]],
         "services":[[0,1,2,3,4],[5,6]],
         "trips":[{"p":0,"s":0,"t":[300,310,320,340]},{"p":1,"s":0,"t":[1430,1440,1450]},{"p":0,"s":1,"t":[600,612,625,650]},{"p":1,"s":0,"t":[60,70,80]}]}
    """.trimIndent()

    private val timetable: LineTimetable = HttpClientProvider.json.decodeFromString(LineTimetable.serializer(), sampleJson)

    @Test
    fun keepsEveryTripAsItIsWritten() {
        val json = HttpClientProvider.json
        val written = json.parseToJsonElement(sampleJson).jsonObject.getValue("trips")
        assertEquals(written, json.encodeToJsonElement(TimetableTrips.serializer(), timetable.trips))
        assertEquals(listOf(600, 612, 625, 650), timetable.calls(2).map { it.minutes })
        assertEquals(emptyList(), timetable.calls(4))
    }

    @Test
    fun decodeAndValidity() {
        assertEquals("C3", timetable.line)
        assertEquals(4, timetable.stops.size)
        assertTrue(timetable.isValidOn(LocalDate(2026, 9, 15)))
        assertTrue(timetable.isValidOn(LocalDate(2026, 9, 21)))
        assertFalse(timetable.isValidOn(LocalDate(2026, 9, 22)))
        assertFalse(timetable.isValidOn(LocalDate(2026, 9, 14)))
    }

    @Test
    fun departuresFollowServiceCalendar() {
        val weekday = timetable.departures(listOf(1), LocalDate(2026, 9, 16))
        assertEquals(listOf(310, 1440, 1510), weekday.map { it.minutes })
        assertEquals("Vaulx-en-Velin La Grappinière", weekday[0].terminus)
        assertEquals("Part-Dieu Vivier Merle", weekday[1].terminus, "course partielle : terminus réel")
        assertFalse(weekday[0].isTerminus)

        val weekend = timetable.departures(listOf(1), LocalDate(2026, 9, 20))
        assertEquals(listOf(612), weekend.map { it.minutes })

        val outside = timetable.departures(listOf(1), LocalDate(2026, 10, 1))
        assertTrue(outside.isEmpty())
    }

    /**
     * Le GTFS SYTRAL date les courses de nuit du lendemain à 00:xx : la course de 01:10 du 17 septembre
     * appartient à la journée de service du 16 (« +1 »), pas à celle du 17.
     */
    @Test
    fun nightTripsBelongToPreviousServiceDay() {
        val night = timetable.departures(listOf(1), LocalDate(2026, 9, 16)).last()
        assertEquals(1510, night.minutes)
        assertEquals("01:10", night.time)
        assertTrue(TimetableTime.isAfterMidnight(night.minutes))
        assertEquals(TimetableTime.MINUTES_PER_DAY, night.shiftMinutes)
        assertEquals(listOf(1500, 1510, 1520), timetable.calls(night.tripIndex, night.shiftMinutes).map { it.minutes })

        val nextDay = timetable.departures(listOf(1), LocalDate(2026, 9, 17))
        assertFalse(nextDay.any { it.minutes == 70 }, "la course de 01:10 n'est pas un départ du 17 au matin")

        val lastDay = timetable.departures(listOf(1), LocalDate(2026, 9, 21))
        assertTrue(lastDay.all { it.minutes < TimetableTime.MINUTES_PER_DAY }, "hors période, aucune nuit n'est reconstituée")
    }

    @Test
    fun terminusArrivalIsFlagged() {
        val atTerminus = timetable.departures(listOf(3), LocalDate(2026, 9, 15))
        assertEquals(1, atTerminus.size)
        assertTrue(atTerminus[0].isTerminus)
        val atPartialTerminus = timetable.departures(listOf(2), LocalDate(2026, 9, 15))
        assertEquals(listOf(false, true, true), atPartialTerminus.map { it.isTerminus })
    }

    @Test
    fun aLoopLeavesFromTheStopWhereItEnds() {
        // La 142 part de La Chaux et y revient, au même quai
        val loop = LineTimetable(
            line = "142", key = "142", dir = "A", validFrom = "2026-09-15", validTo = "2026-09-21",
            stops = listOf(TimetableStop(1, "La Chaux"), TimetableStop(2, "Bourg")), patterns = listOf(listOf(0, 1, 0)),
            services = listOf(listOf(0)), trips = TimetableTrips(listOf(TimetableTrip(p = 0, s = 0, t = intArrayOf(480, 490, 500))))
        )
        val departure = loop.departures(listOf(0), "2026-09-15").single()
        assertEquals("08:00", departure.time)
        assertFalse(departure.isTerminus)
        assertEquals(480, loop.tripStartMinutes(departure))
        assertEquals(true, loop.leavesFor("La Chaux", listOf(0)))
    }

    @Test
    fun stopLookupByIdThenByName() {
        assertEquals(listOf(1), timetable.stopIndexes(setOf(200, 999)))
        assertEquals(listOf(2), timetable.stopIndexes(setOf(999), "Part Dieu Vivier-Merle"))
        assertTrue(timetable.stopIndexes(setOf(999), "Inconnu").isEmpty())
        assertTrue(timetable.stopIndexes(setOf(999), "Vaulx-en-Velin Hôtel de Ville").isEmpty(), "un autre arrêt de la même commune")
    }

    @Test
    fun callsOfATrip() {
        val calls = timetable.calls(1)
        assertEquals(listOf("Gare Saint-Paul", "Bellecour", "Part-Dieu Vivier Merle"), calls.map { it.stop.name })
        assertEquals(listOf("23:50", "00:00", "00:10"), calls.map { it.time })
        assertTrue(timetable.calls(42).isEmpty())
    }

    @Test
    fun timeFormattingAndServiceDay() {
        assertEquals("05:00", TimetableTime.format(300))
        assertEquals("01:05", TimetableTime.format(1505))
        assertTrue(TimetableTime.isAfterMidnight(1440))
        assertEquals(LocalDate(2026, 9, 14), TimetableTime.serviceDate(LocalDateTime(2026, 9, 15, 1, 30)))
        assertEquals(LocalDate(2026, 9, 15), TimetableTime.serviceDate(LocalDateTime(2026, 9, 15, 4, 0)))
        assertEquals(1440 + 90, TimetableTime.serviceMinutes(LocalDateTime(2026, 9, 15, 1, 30)))
        assertEquals(8 * 60 + 5, TimetableTime.serviceMinutes(LocalDateTime(2026, 9, 15, 8, 5)))
    }

    /** Le 25 octobre 2026 à 3 h, les pendules reculent d'une heure : la nuit du 24 est encore à l'heure d'été. */
    @Test
    fun instantsAreReadInLyonTime() {
        fun epoch(utc: String) = Instant.parse(utc).epochSeconds
        val night = 1440 + 70
        assertEquals(epoch("2026-10-24T23:10:00Z"), TimetableTime.epochSeconds("2026-10-24", night))
        assertEquals(epoch("2026-10-25T07:00:00Z"), TimetableTime.epochSeconds("2026-10-25", 8 * 60))
        assertEquals("2026-10-24", TimetableTime.serviceDateIso(epoch("2026-10-24T23:10:00Z") * 1000))
        assertEquals(night, TimetableTime.serviceMinutes(epoch("2026-10-24T23:10:00Z") * 1000))
        assertEquals(8 * 60, TimetableTime.serviceMinutes(epoch("2026-10-25T07:00:00Z") * 1000))
    }

    @Test
    fun lineKeys() {
        assertEquals("C3", TimetableKeys.keyFor("c3"))
        assertEquals("RHNEXPRESS", TimetableKeys.keyFor("Rhônexpress"), "les lettres accentuées sont ignorées, comme dans le script Python")
        assertEquals("JD975", TimetableKeys.keyFor(" JD975 "))
        val index = HttpClientProvider.json.decodeFromString(
            TimetableIndex.serializer(),
            """{"format":1,"validFrom":"2026-09-15","validTo":"2026-10-01","lines":[{"line":"C3","key":"C3","mode":"bus","directions":[{"dir":"A","headsign":"X"}]}]}"""
        )
        assertEquals("C3", index.line("c3")?.line)
        assertNull(index.line("C4"))
    }

    @Test
    fun directionMatching() {
        assertEquals("gareparthdieuvmerle".replace("h", ""), DirectionMatching.normalize("Gare Part-Dieu V.Merle"))
        assertTrue(DirectionMatching.namesMatch("Vaulx-en-Velin La Soie", "Vaulx en Velin la soie"))
        assertTrue(DirectionMatching.namesMatch("St-Genis-Laval Hôp. Sud", "St-Genis-Laval Hôpital Lyon Sud"))
        assertTrue(DirectionMatching.namesMatch("Hôp. Feyzin Vénissieux", "Hôpital Feyzin Vénissieux"), "abréviation mot à mot")
        assertFalse(DirectionMatching.namesMatch("Gare de Vaise", "Gare de Vénissieux"))
        assertFalse(DirectionMatching.namesMatch("Perrache", "Bellecour"))
        assertFalse(DirectionMatching.namesMatch("", "Bellecour"))

        val termini = mapOf("C3|A" to "Vaulx-en-Velin La Grappinière", "C3|R" to "Gare Saint-Paul")
        assertEquals("A", DirectionMatching.resolveDirection("C3", "Vaulx-en-Velin La Grappinière", termini))
        assertEquals("R", DirectionMatching.resolveDirection("C3", "Gare St-Paul".replace("St", "Saint"), termini))
        assertNull(DirectionMatching.resolveDirection("C3", "Part-Dieu", termini))
        assertNull(DirectionMatching.resolveDirection("C4", "Gare Saint-Paul", termini))

        assertEquals("A", DirectionMatching.siriDirectionCode("outbound"))
        assertEquals("R", DirectionMatching.siriDirectionCode(" Inbound "))
        assertEquals("", DirectionMatching.siriDirectionCode(null))
    }

    @Test
    fun aShortRunKeepsTheDirectionOfItsPlatform() {
        val t4 = TimetableLineSummary(
            line = "T4", key = "T4",
            directions = listOf(TimetableDirectionSummary("A", "La Doua - Gaston Berger"), TimetableDirectionSummary("R", "Hôpital Feyzin Vénissieux"))
        )
        // Une rame qui s'arrête avant le bout de sa ligne ne nomme aucun des deux sens : son quai le donne
        assertNull(t4.directionOf(null, "Gare Part-Dieu Villette"))
        assertEquals("R", t4.directionOf("R", "Gare Part-Dieu Villette"))
        assertEquals("R", t4.directionOf(null, "Hôp. Feyzin Vénissieux"))
        // Une ligne à un seul sens n'en a pas d'autre à donner
        assertEquals("A", t4.copy(directions = t4.directions.take(1)).directionOf("R", "Gare Part-Dieu Villette"))
    }

    @Test
    fun paletteOverridesHeuristicColors() {
        LinePalette.reset()
        assertEquals("#E5E5EA", LineColors.backgroundHex("T2"), "sans palette : fond neutre, aucune charte en dur")
        val index = HttpClientProvider.json.decodeFromString(
            TimetableIndex.serializer(),
            """{"format":1,"validFrom":"2026-09-15","validTo":"2026-10-01","lines":[
                {"line":"T2","key":"T2","mode":"tram","color":"#6BA230","textColor":"#FFFFFF","directions":[]},
                {"line":"TS","key":"TS","mode":"tram","color":"#FFFFFF","textColor":"#CFB254","directions":[]}]}"""
        )
        var persisted: String? = null
        LinePalette.onChange = { persisted = it }
        val before = LinePalette.version.value
        LinePalette.apply(index)
        assertEquals(before + 1, LinePalette.version.value)
        assertEquals("#6BA230", LineColors.backgroundHex("t2"))
        assertEquals("#FFFFFF", LineColors.textHex("T2"))
        assertEquals("#6BA230", LineColors.routeStrokeHex("T2"))
        assertTrue(LineColors.needsBorder("TS"), "fond blanc : bordure")
        assertFalse(LineColors.needsBorder("T2"))
        assertEquals(listOf("#6BA230", "#FFFFFF"), listOf(LineColors.headingHex("T2"), LineColors.dotHeadingHex("T2")))
        assertEquals("#999999", LineColors.routeStrokeHex("TS"), "un trait blanc ne se verrait pas sur la carte")
        assertEquals(listOf("#CFB254", "#CFB254"), listOf(LineColors.headingHex("TS"), LineColors.dotHeadingHex("TS")))
        assertEquals("#E5E5EA", LineColors.backgroundHex("T9"), "ligne absente de la palette : fond neutre")

        LinePalette.apply(index)
        assertEquals(before + 1, LinePalette.version.value, "palette inchangée : pas de nouvelle version")

        val encoded = persisted
        LinePalette.reset()
        assertEquals("#E5E5EA", LineColors.backgroundHex("T2"))
        LinePalette.restore(encoded)
        assertEquals("#6BA230", LineColors.backgroundHex("T2"), "palette restaurée depuis la persistance")
        LinePalette.onChange = null
        LinePalette.reset()
    }

    @Test
    fun stopFocusFiltersLineAndDirection() {
        fun vehicle(line: String, direction: String) = Vehicle(
            id = "v-$line-$direction", latitude = 45.0, longitude = 4.8, bearing = 0.0, lineRef = "",
            lineName = line, vehicleType = VehicleType.BUS, destination = "", direction = direction, delay = 0
        )
        val focus = StopLineFocus("C3", "A", "Vaulx-en-Velin", "Bellecour", 45.0, 4.8)
        assertTrue(focus.matches(vehicle("C3", "A")))
        assertTrue(focus.matches(vehicle("c3", "")), "sens inconnu : on garde le véhicule")
        assertFalse(focus.matches(vehicle("C3", "R")))
        assertFalse(focus.matches(vehicle("C4", "A")))
        val lineOnly = focus.copy(direction = null)
        assertTrue(lineOnly.matches(vehicle("C3", "R")))
    }

    @Test
    fun staleWhenTheDayIsAfterTheLastCoveredOne() {
        val index = TimetableIndex(validFrom = "2026-09-15", validTo = "2026-12-01")
        assertFalse(index.isStaleOn("2026-12-01"))
        assertTrue(index.isStaleOn("2026-12-02"))
        assertTrue(com.alertetcl.shared.models.TimetableTexts.staleNotice("1er décembre").startsWith("Ces horaires ne sont plus à jour"))
    }

    @Test
    fun showOnMapOnlyForModesTrackedLive() {
        assertEquals(null, TransportMode.detectFromLine("A").showOnMapLabel)
        assertEquals(null, TransportMode.detectFromLine("F1").showOnMapLabel)
        assertEquals("Voir ces trams sur la carte", TransportMode.detectFromLine("T1").showOnMapLabel)
        assertEquals("Voir ces bus sur la carte", TransportMode.detectFromLine("C12").showOnMapLabel)
        assertEquals("Voir ces bus sur la carte", TransportMode.detectFromLine("27").showOnMapLabel)
    }

    @Test
    fun livePassagesKeepOnlyTheRunsThatLeaveInTheDirectionOfTheTimetable() {
        fun passage(line: String, direction: String, time: String, type: String = "E") =
            Passage(11518, line, direction, "5 min", "2026-09-15 $time", type)
        // Vers Feyzin, des courses s'arrêtent à Bellecour et d'autres à Grange Blanche
        val timetable = LineTimetable(
            line = "C12", key = "C12", dir = "A", headsign = "Hôpital Feyzin Vénissieux", validFrom = "2026-09-14", validTo = "2026-12-01",
            stops = listOf("Gorge de Loup", "Bellecour", "Grange Blanche", "Hôpital Feyzin Vénissieux").mapIndexed { id, name -> TimetableStop(id, name) },
            patterns = listOf(listOf(0, 1, 2, 3), listOf(0, 1), listOf(0, 1, 2)),
            services = listOf(listOf(0, 1, 2, 3, 4, 5, 6)),
            trips = TimetableTrips(listOf(TimetableTrip(p = 2, s = 0, t = intArrayOf(1300, 1312, 1320)), TimetableTrip(p = 0, s = 0, t = intArrayOf(1303, 1315, 1323, 1330))))
        )
        val passages = listOf(
            passage("C12", "Gorge de Loup", "21:50:00"),
            passage("C12", "Hôp. Feyzin Vénissieux", "21:55:00"),
            passage("C25", "Saint-Genis 2", "21:52:00"),
            passage("C12", "Hôp. Feyzin Vénissieux", "21:55:00"),
            passage("C12", "Bellecour", "21:51:00"),
            passage("C12", "Grange Blanche", "21:52:00", "T"),
        )
        val bellecour = listOf(1)
        val live = LiveDepartures.LOADING.refreshed(passages, timetable, bellecour)
        val next = live.passages
        assertEquals(listOf("Grange Blanche", "Hôp. Feyzin Vénissieux"), next.map { it.direction })
        // La course plus courte dit où elle va, et la grille ne la donne pas pour passée
        val now = TimetableTime.epochSeconds("2026-09-15", 1310) * 1000
        val upcoming = TimetableLive.upcoming(next, emptyList(), timetable, bellecour, now)
        assertEquals("prévu 21:52\u00A0· jusqu'à Grange Blanche", PassageTexts.rowDetail(upcoming[0], now))
        assertEquals("21:55", PassageTexts.rowDetail(upcoming[1], now))
        assertEquals(0, TimetableDay(timetable, bellecour, "2026-09-15").nextIndex(upcoming, now))
        // Dans un tunnel, ils restent ; la page ne dit jamais que rien n'est annoncé quand elle n'a pas pu le lire
        val underground = live.refreshed(null, timetable, bellecour)
        assertEquals(next, underground.passages)
        assertEquals(StopNotice.FAILED.title, underground.notice)
        assertEquals(PassageTexts.NONE_ANNOUNCED, underground.refreshed(emptyList(), timetable, bellecour).notice)
        assertTrue(LiveDepartures.LOADING.isLoading && !LiveDepartures.LOADING.refreshed(null, timetable, bellecour).isLoading)
    }

    @Test
    fun focusBannerTextsDependOnTheOrigin() {
        val fromStop = com.alertetcl.shared.models.StopLineFocus("C12", "A", "Hôp. Feyzin", "Bellecour", 45.75, 4.83)
        assertEquals("Vers Hôp. Feyzin", fromStop.bannerTitle)
        assertEquals("2 véhicules affichés, depuis l'arrêt Bellecour", fromStop.bannerSubtitle(2))
        val fromVehicle = com.alertetcl.shared.models.StopLineFocus("C12", null, "Hôp. Feyzin", "", 45.75, 4.83)
        assertEquals("Ligne C12", fromVehicle.bannerTitle)
        assertEquals("Aucun véhicule en circulation pour l'instant", fromVehicle.bannerSubtitle(0))
        assertTrue(fromVehicle.matches("C12", "R"))
        assertEquals(4.0, com.alertetcl.shared.design.MapStyle.routeWidth("A"))
        assertEquals(2.0, com.alertetcl.shared.design.MapStyle.routeWidth("27"))
        assertTrue(fromVehicle.isLine("c12"))
    }

    @Test
    fun stopsWithTheSameNameAreGroupedInOrder() {
        val timetable = com.alertetcl.shared.models.LineTimetable(
            line = "59", key = "59", dir = "R", mode = "bus", headsign = "X",
            validFrom = "2026-09-15", validTo = "2026-12-01",
            stops = listOf(
                com.alertetcl.shared.models.TimetableStop(1, "Perrache"),
                com.alertetcl.shared.models.TimetableStop(2768, "St-Clair Square Brosset"),
                com.alertetcl.shared.models.TimetableStop(10898, "St-Clair Square Brosset"),
                com.alertetcl.shared.models.TimetableStop(4, "Bellecour")
            )
        )
        val groups = timetable.stopGroups
        assertEquals(listOf("Perrache", "St-Clair Square Brosset", "Bellecour"), groups.map { it.name })
        assertEquals(listOf(1, 2), groups[1].stopIndexes)
    }
}
