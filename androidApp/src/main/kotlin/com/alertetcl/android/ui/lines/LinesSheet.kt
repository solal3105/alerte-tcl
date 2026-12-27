package com.alertetcl.android.ui.lines

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.components.BottomSheet
import com.alertetcl.android.ui.components.NothingFound
import com.alertetcl.android.ui.components.PictureAndText
import com.alertetcl.android.ui.components.SheetHeader
import com.alertetcl.android.ui.components.StackedPage
import com.alertetcl.android.ui.components.VehicleIllustration
import com.alertetcl.android.ui.film.FilmView
import com.alertetcl.android.ui.live.TimetableStart
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.design.Film
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.models.LinesHub
import com.alertetcl.shared.models.MergedStop
import com.alertetcl.shared.models.NetworkCut
import com.alertetcl.shared.models.NetworkCuts
import com.alertetcl.shared.models.NetworkCutsFile
import com.alertetcl.shared.models.TimetableIndex
import com.alertetcl.shared.models.TrafficNews
import com.alertetcl.shared.services.TimetableService
import com.alertetcl.shared.viewmodels.AlertsViewModel
import kotlinx.coroutines.launch

// « Lignes et horaires » : la feuille ouverte par la capsule de la carte Transport (recherche d'une ligne
// ou d'un arrêt, « Mes lignes », coupures annoncées, toutes les lignes), la page de chaque ligne
// (`LinePage.kt`). Tout ce qui est écrit ou décidé vient de
// [LinesHub] et [NetworkCuts] (module partagé) : ces vues ne font que dessiner. Parité iOS :
// LinesHubViews.swift. Règles dans DESIGN.md (« Lignes et horaires »).

/** Pages empilées dans une feuille de lignes. */
sealed class LinesPage {
    /** « Lignes et horaires ». */
    data object Hub : LinesPage()
    data class Line(val line: String) : LinesPage()
    data object Upcoming : LinesPage()
}

/**
 * Feuille de lignes ouverte sur [root] ; chaque page empilée garde le retour et « Fermer », qui referme la
 * feuille entière. [onStop] ouvre sur la carte l'arrêt trouvé par la recherche, [onTimetable] les horaires
 * d'un sens, [onShowCut] l'aperçu d'une coupure annoncée.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinesSheet(
    root: LinesPage,
    viewModel: AlertsViewModel,
    stops: List<LinesHub.SearchStop>,
    nowEpoch: Long,
    onStop: (MergedStop) -> Unit,
    onTimetable: (TimetableStart) -> Unit,
    onShowCut: (NetworkCut) -> Unit,
    onDismiss: () -> Unit
) {
    val stack = remember { mutableStateListOf(root) }
    val sheetState = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    val news by viewModel.news.collectAsState()
    val file by viewModel.networkCuts.collectAsState()
    val subscriptions = rememberSubscriptions()
    val followed = rememberFollowedLines(subscriptions)
    val following = rememberLineFollowing()
    // Une page poussée, ou la recherche, déploie la feuille : la place des résultats reste au-dessus du clavier.
    val expand: () -> Unit = { scope.launch { sheetState.expand() } }
    val open: (LinesPage) -> Unit = { stack.add(it); expand() }
    val back: () -> Unit = { stack.removeAt(stack.lastIndex) }
    val page = stack.last()

    BottomSheet(onDismiss = onDismiss, state = sheetState) {
        BackHandler(enabled = stack.size > 1, onBack = back)
        SheetHeader(
            title = when (page) {
                LinesPage.Hub -> "Lignes et horaires"
                // Le nom est en grand dans l'en-tête de la page ; la barre garde le retour et « Fermer ».
                is LinesPage.Line -> ""
                LinesPage.Upcoming -> "Coupures annoncées"
            },
            onClose = onDismiss,
            leading = if (stack.size > 1) {
                { IconButton(onClick = back, modifier = Modifier.size(32.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour") } }
            } else null
        )
        // La même hauteur pour toutes les pages : ouverte en grand, la feuille retomberait à mi-hauteur sur une page plus courte
        Box(Modifier.fillMaxSize()) {
            StackedPage(stack.size) {
                when (page) {
                    LinesPage.Hub -> LinesHubPage(
                        news = news, file = file, followed = followed, stops = stops, nowEpoch = nowEpoch,
                        onOpen = open, onSearch = expand, onStop = onStop, onUnfollow = following::unfollow
                    )
                    is LinesPage.Line -> LinePage(
                        line = page.line, news = news, file = file, subscriptions = subscriptions, following = following,
                        nowEpoch = nowEpoch, onTimetable = onTimetable, onShowCut = onShowCut
                    )
                    LinesPage.Upcoming -> UpcomingCutsPage(file, followed, nowEpoch, onOpen = open)
                }
            }
        }
    }
}

/** L'index des fiches horaires : le dernier connu tout de suite, puis le plus récent. */
@Composable
internal fun rememberTimetableIndex(): TimetableIndex? {
    LaunchedEffect(Unit) { runCatching { TimetableService.shared.fetchIndex() } }
    val index by TimetableService.shared.index.collectAsState()
    return index
}

// ── Premier écran ────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinesHubPage(
    news: TrafficNews,
    file: NetworkCutsFile?,
    followed: List<String>,
    stops: List<LinesHub.SearchStop>,
    nowEpoch: Long,
    onOpen: (LinesPage) -> Unit,
    onSearch: () -> Unit,
    onStop: (MergedStop) -> Unit,
    onUnfollow: (String) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val index = rememberTimetableIndex()
    val signs = remember(file, news, nowEpoch) { LinesHub.signs(file, news, nowEpoch) }
    val sections = remember(index) { index?.let { LinesHub.sections(it) }.orEmpty() }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Ligne, arrêt ou terminus") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                { IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Effacer") } }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).onFocusChanged { if (it.isFocused) onSearch() }
        )
        if (query.isBlank()) {
            MyLines(news, file, followed, nowEpoch, onOpen, onUnfollow)
            UpcomingRow(file, followed, nowEpoch, onOpen)
            if (index == null) {
                Box(Modifier.fillMaxWidth().padding(top = 32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                }
            } else {
                LinesSectionTitle("Toutes les lignes", Modifier.padding(top = 14.dp))
                sections.forEach { section ->
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        VehicleIllustration(section.vehicle, VehicleDrawing.Place.LINE_FAMILY)
                        Text(section.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    FlowRow(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        section.lines.forEach { line ->
                            Box(
                                modifier = Modifier.widthIn(min = 50.dp).clickable { onOpen(LinesPage.Line(line)) },
                                contentAlignment = Alignment.Center
                            ) { LineSquareBadge(line, size = 44.dp, sign = signs[line.uppercase()]) }
                        }
                    }
                }
            }
        } else {
            LinesSearchResults(LinesHub.search(query, index?.lines.orEmpty(), stops), query, signs, onStop, onOpen)
        }
    }
}

/** « Mes lignes » : les lignes suivies avec ce qui s'y passe, et « Modifier » pour en retirer. */
@Composable
private fun MyLines(
    news: TrafficNews,
    file: NetworkCutsFile?,
    followed: List<String>,
    nowEpoch: Long,
    onOpen: (LinesPage) -> Unit,
    onUnfollow: (String) -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    LinesSectionTitle("Mes lignes") {
        if (followed.isNotEmpty()) {
            TextButton(onClick = { editing = !editing }) {
                Text(if (editing) "OK" else "Modifier", fontWeight = if (editing) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
    if (followed.isEmpty()) {
        LinesCard {
            // La mascotte montre à quoi sert la cloche
            PictureAndText(Modifier.padding(16.dp), picture = { FilmView(Film.BELL) }) {
                Text(
                    "Suivez une ligne avec la cloche de sa page : elle s'affichera ici avec ce qui s'y passe, et une notification vous préviendra quand elle sera perturbée.",
                    fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }
    val states = remember(file, news, followed, nowEpoch) { LinesHub.myLines(file, news, followed, nowEpoch) }
    if (editing) {
        LinesGroup(states) { state ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onUnfollow(state.line) }, modifier = Modifier.padding(start = 4.dp)) {
                    Icon(Icons.Filled.RemoveCircle, contentDescription = "Ne plus suivre ${state.name}", tint = Tokens.error)
                }
                LineSignRow(state.line, state.sign, state.name, state.text, startPadding = 0.dp, onClick = null)
            }
        }
        return
    }
    val summary = remember(states) { LinesHub.myLinesSummary(states) }
    val calm = summary.calmText?.let { listOf(MyLinesRow.Calm(it, summary.calm, summary.isKnown)) }.orEmpty()
    LinesGroup(summary.touched.map { MyLinesRow.Touched(it) } + calm) { row ->
        when (row) {
            // Le badge dit déjà quelle ligne : seule sa phrase s'écrit.
            is MyLinesRow.Touched -> LinesRow(
                onClick = { onOpen(LinesPage.Line(row.state.line)) },
                leading = { LineSquareBadge(row.state.line, size = 36.dp, sign = row.state.sign) }
            ) { Text(row.state.text, fontSize = 14.sp) }
            is MyLinesRow.Calm -> CalmLinesRow(row, onOpen)
        }
    }
}

/** Une rangée de « Mes lignes » hors modification (`LinesHub.myLinesSummary`). */
private sealed class MyLinesRow {
    /** Une ligne qui a quelque chose à dire : coupée, perturbée, ou coupée plus tard dans la journée. */
    class Touched(val state: LinesHub.LineState) : MyLinesRow()
    /** Toutes celles qui circulent normalement, ou dont l'application ne sait rien. */
    class Calm(val text: String, val lines: List<String>, val isKnown: Boolean) : MyLinesRow()
}

/** Les lignes suivies qui n'ont rien à dire, sur une seule rangée : la phrase, puis leurs badges, chacun ouvrant la page de sa ligne. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalmLinesRow(row: MyLinesRow.Calm, onOpen: (LinesPage) -> Unit) {
    LinesRow(
        onClick = null,
        leading = { if (row.isKnown) LinesRowIcon(Icons.Filled.Check, tint = Tokens.success) else LinesRowIcon(Icons.Filled.QuestionMark) }
    ) {
        Text(row.text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(modifier = Modifier.padding(top = 2.dp)) {
            row.lines.forEach { line ->
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).clickable { onOpen(LinesPage.Line(line)) }.padding(3.dp),
                    contentAlignment = Alignment.Center
                ) { LineSquareBadge(line, size = 30.dp) }
            }
        }
    }
}

/** Rangée « Coupures annoncées », quand TCL a publié quelque chose pour plus tard. */
@Composable
private fun UpcomingRow(file: NetworkCutsFile?, followed: List<String>, nowEpoch: Long, onOpen: (LinesPage) -> Unit) {
    val summary = remember(file, followed, nowEpoch) { NetworkCuts.upcomingSummary(NetworkCuts.upcomingDays(file, followed, nowEpoch)) } ?: return
    LinesCard(modifier = Modifier.padding(top = 14.dp)) {
        LinesRow(onClick = { onOpen(LinesPage.Upcoming) }, leading = { LinesRowIcon(Icons.Filled.CalendarMonth) }) {
            Text("Coupures annoncées", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(summary, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── Recherche ────────────────────────────────────────────────────────────

/** Résultats de « Ligne, arrêt ou terminus » : les arrêts (ouverts sur la carte), puis les lignes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinesSearchResults(
    results: LinesHub.SearchResults,
    query: String,
    signs: Map<String, NetworkCuts.Sign>,
    onStop: (MergedStop) -> Unit,
    onOpen: (LinesPage) -> Unit
) {
    if (results.isEmpty) NothingFound(LinesHub.nothingFound(query))
    if (results.stops.isNotEmpty()) {
        LinesSectionTitle("Arrêts")
        LinesGroup(results.stops) { found ->
            LinesRow(onClick = { onStop(found.place) }, leading = { LinesRowIcon(Icons.Filled.Place, CircleShape) }) {
                Text(found.place.nom, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    found.place.allLines.forEach { line -> LineSquareBadge(line, size = 22.dp, sign = signs[line.uppercase()]) }
                }
            }
        }
    }
    if (results.lines.isNotEmpty()) {
        LinesSectionTitle("Lignes")
        LinesGroup(results.lines) { summary ->
            LineSignRow(
                summary.line, signs[summary.line.uppercase()], NetworkCuts.lineName(summary.line), LinesHub.termini(summary),
                onClick = { onOpen(LinesPage.Line(summary.line)) }
            )
        }
    }
}

// ── Coupures annoncées ───────────────────────────────────────────────────

/**
 * Ce que TCL a déjà publié pour plus tard, jour par jour : les lignes suivies d'abord, et les lignes d'un
 * même évènement sur une seule carte.
 */
@Composable
private fun UpcomingCutsPage(file: NetworkCutsFile?, followed: List<String>, nowEpoch: Long, onOpen: (LinesPage) -> Unit) {
    val days = remember(file, followed, nowEpoch) { NetworkCuts.upcomingDays(file, followed, nowEpoch) }
    var selectedTitle by rememberSaveable { mutableStateOf<String?>(null) }
    val day = days.firstOrNull { it.title == selectedTitle } ?: days.firstOrNull()
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Text(
            "Ce que TCL a déjà publié pour plus tard. Ce qui est coupé en ce moment est sur la carte.",
            fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp)
        )
        if (day == null) {
            Text("TCL n'a rien annoncé pour les prochains jours.", fontSize = 16.sp, modifier = Modifier.padding(20.dp))
            return@Column
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            days.forEach { chip ->
                val selected = chip.title == day.title
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) Tokens.accent else linesCardColor)
                        .clickable { selectedTitle = chip.title }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(chip.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface)
                    if (chip.mine) Spacer(Modifier.size(7.dp).clip(CircleShape).background(if (selected) Color.White else Tokens.accent))
                }
            }
        }
        Text(day.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp))
        val mine = day.cards.filter { it.mine }
        val others = day.cards.filter { !it.mine }
        if (mine.isNotEmpty()) UpcomingGroup(if (others.isEmpty()) null else "Vos lignes", mine, onOpen)
        if (others.isNotEmpty()) UpcomingGroup(if (mine.isEmpty()) null else "Autres lignes", others, onOpen)
    }
}

@Composable
private fun UpcomingGroup(title: String?, cards: List<NetworkCuts.UpcomingCard>, onOpen: (LinesPage) -> Unit) {
    if (title != null) {
        Text(
            title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp)
        )
    }
    cards.forEach { card -> UpcomingCardView(card, onOpen) }
}

/**
 * Une carte : les badges (chacun ouvre sa ligne quand il y en a plusieurs), l'heure, ce qui ne roulera pas
 * quand il n'y a qu'une ligne, et la cause telle que TCL l'écrit.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpcomingCardView(card: NetworkCuts.UpcomingCard, onOpen: (LinesPage) -> Unit) {
    val single = card.lines.singleOrNull()
    val shape = RoundedCornerShape(20.dp)
    LinesCard(modifier = Modifier.padding(top = 10.dp), shape = shape) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (single != null) Modifier.clickable { onOpen(LinesPage.Line(single)) } else Modifier)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    card.lines.forEach { line ->
                        Box(if (single == null) Modifier.clickable { onOpen(LinesPage.Line(line)) } else Modifier) {
                            LineSquareBadge(line, size = 30.dp)
                        }
                    }
                }
                if (single != null) {
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 3.dp))
                }
            }
            Text(card.time, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
            card.detail?.let { Text(it, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp)) }
            card.cause?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}
