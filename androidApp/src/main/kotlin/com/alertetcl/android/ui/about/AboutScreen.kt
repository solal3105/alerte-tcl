package com.alertetcl.android.ui.about

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.BuildConfig
import com.alertetcl.android.ui.openUrl
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.design.AboutImage
import com.alertetcl.shared.models.About
import com.alertetcl.shared.models.AboutQuestion
import com.alertetcl.shared.models.Phone
import com.alertetcl.shared.models.SocialNetwork
import com.alertetcl.shared.models.TextPiece
import kotlinx.coroutines.launch

/**
 * Onglet Info, la page « À propos » : le tram de l'icône et la promesse de l'application, qui l'a faite, les questions
 * fréquentes et de quoi écrire, les autres projets en affiches, puis les remerciements et les crédits, dont ceux du fond de
 * carte, que les cartes ne portent pas. Tout ce qui s'écrit vient du module partagé ([About]). Parité iOS AboutView.
 *
 * @param tabBar la hauteur que la barre d'onglets couvre, en bas de la page.
 */
@Composable
fun AboutScreen(tabBar: Dp) {
    val scroll = rememberScrollState()
    var openingHeight by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val isOpeningVisible by remember { derivedStateOf { scroll.value < openingHeight } }
    val showsPortrait = hasPortrait()
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val width = maxWidth
        Column(Modifier.fillMaxSize().verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
            AboutOpeningView(width, isOpeningVisible, Modifier.onSizeChanged { openingHeight = it.height })
            Column(
                Modifier.widthIn(max = 560.dp).padding(horizontal = if (width.isNarrow) 16.dp else 20.dp).padding(top = 18.dp, bottom = tabBar + 24.dp),
                verticalArrangement = Arrangement.spacedBy(40.dp)
            ) {
                Author(showsPortrait, width.isNarrow)
                Section(About.QUESTIONS, width.isNarrow) { Questions() }
                Section(About.PROJECTS, width.isNarrow) { ProjectPosters(tabBar) }
                Credits(showsPortrait)
            }
        }
        StatusBarVeil(isShown = !isOpeningVisible)
    }
}

/** Sur un petit téléphone, les marges et les grands textes se resserrent un peu. */
internal val Dp.isNarrow: Boolean get() = this <= 400.dp

/** Un texte de la page, dont les lignes ont des longueurs voisines. */
internal fun balanced(size: Int, lineHeight: Int, weight: FontWeight = FontWeight.Normal, align: TextAlign = TextAlign.Unspecified) =
    TextStyle(fontSize = size.sp, lineHeight = lineHeight.sp, fontWeight = weight, textAlign = align, lineBreak = LineBreak.Heading)

/** Garde l'heure et la batterie lisibles quand la page défile dessous. */
@Composable
private fun StatusBarVeil(isShown: Boolean) {
    val background = MaterialTheme.colorScheme.background
    val opacity by animateFloatAsState(if (isShown) 1f else 0f)
    Box(
        Modifier
            .fillMaxWidth()
            .height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp)
            .alpha(opacity)
            .background(Brush.verticalGradient(0.6f to background, 1f to background.copy(alpha = 0f)))
    )
}

@Composable
private fun Section(title: String, isNarrow: Boolean, content: @Composable ColumnScope.() -> Unit) {
    Column {
        val style = if (isNarrow) balanced(26, 32, FontWeight.Bold) else balanced(28, 34, FontWeight.Bold)
        Text(title, Modifier.padding(bottom = 14.dp).semantics { heading() }, style = style)
        content()
    }
}

@Composable
private fun Card(radius: Dp, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(radius), MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), content = content)
}

// ── Qui l'a faite ───────────────────────────────────────────────────

/** La photo n'est pas dans le dépôt ([AboutImage.PORTRAIT]) : l'application en a une, ou s'en passe. */
@Composable
private fun hasPortrait(): Boolean {
    val assets = LocalContext.current.assets
    return remember(assets) { AboutImage.PORTRAIT.file in assets.list("").orEmpty() }
}

/** Solal, à côté de sa photo. Quand les textes sont très grands, seul son nom tient à côté : ses phrases passent dessous. */
@Composable
private fun Author(showsPortrait: Boolean, isNarrow: Boolean) {
    val besidePortrait = Arrangement.spacedBy(if (isNarrow) 14.dp else 18.dp)
    Card(radius = if (isNarrow) 32.dp else 36.dp) {
        when {
            !showsPortrait -> Column(Modifier.padding(20.dp)) {
                Name(isNarrow)
                Presentation(isNarrow)
            }
            LocalDensity.current.fontScale > 1.35f -> Column(Modifier.padding(12.dp)) {
                Row(horizontalArrangement = besidePortrait, verticalAlignment = Alignment.CenterVertically) {
                    Portrait(isNarrow, Modifier.height(160.dp))
                    Name(isNarrow)
                }
                Presentation(isNarrow, Modifier.padding(6.dp))
            }
            else -> Row(Modifier.padding(12.dp).height(IntrinsicSize.Min), besidePortrait, Alignment.CenterVertically) {
                Portrait(isNarrow, Modifier.fillMaxHeight().heightIn(min = 200.dp))
                Column(Modifier.weight(1f).padding(top = 4.dp, end = 4.dp, bottom = 4.dp)) {
                    Name(isNarrow)
                    Presentation(isNarrow)
                }
            }
        }
    }
}

@Composable
private fun Portrait(isNarrow: Boolean, modifier: Modifier) {
    Box(modifier.width(if (isNarrow) 104.dp else 118.dp).clip(RoundedCornerShape(if (isNarrow) 22.dp else 25.dp))) {
        AboutPicture(AboutImage.PORTRAIT, Modifier.matchParentSize(), About.PORTRAIT, ContentScale.Crop, Alignment.TopCenter)
    }
}

@Composable
private fun Name(isNarrow: Boolean) {
    Text(About.AUTHOR, Modifier.semantics { heading() }, style = if (isNarrow) balanced(23, 28, FontWeight.Bold) else balanced(26, 32, FontWeight.Bold))
}

@Composable
private fun Presentation(isNarrow: Boolean, modifier: Modifier = Modifier) {
    Column(modifier) {
        About.authorTexts.forEach { Text(it, Modifier.padding(top = 7.dp), style = balanced(16, 22)) }
        Row(Modifier.padding(top = 13.dp), Arrangement.spacedBy(if (isNarrow) 5.dp else 8.dp)) {
            SocialNetwork.entries.forEach { NetworkButton(it, Modifier.weight(1f, fill = false).widthIn(max = 44.dp)) }
        }
    }
}

@Composable
private fun NetworkButton(network: SocialNetwork, modifier: Modifier) {
    val context = LocalContext.current
    Box(
        modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .background(Tokens.accent.copy(alpha = 0.12f))
            .clickable(role = Role.Button) { openUrl(context, network.address) },
        contentAlignment = Alignment.Center
    ) { AboutPicture(network.icon, Modifier.size(20.dp), network.title, tint = Tokens.accent) }
}

// ── Les questions, et de quoi écrire ────────────────────────────────

@Composable
private fun Questions() {
    Card(radius = 28.dp) {
        Column {
            About.questions(Phone.ANDROID).forEachIndexed { rank, question ->
                if (rank > 0) HorizontalDivider(Modifier.padding(start = 20.dp))
                Question(question)
            }
        }
    }
    WriteButton()
}

/** Une question ; la toucher ouvre sa réponse dessous, ou la referme. */
@Composable
private fun Question(question: AboutQuestion) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (isOpen) 180f else 0f)
    fun set(open: Boolean): Boolean {
        isOpen = open
        return true
    }
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { isOpen = !isOpen }
                .semantics { if (isOpen) collapse { set(false) } else expand { set(true) } }
                .heightIn(min = 70.dp)
                .padding(start = 20.dp, top = 15.dp, end = 16.dp, bottom = 15.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically
        ) {
            Text(question.title, Modifier.weight(1f), style = balanced(18, 24, FontWeight.SemiBold))
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, Modifier.size(26.dp).rotate(turn), Tokens.accent)
        }
        AnimatedVisibility(isOpen) {
            Text(
                question.answer(Phone.ANDROID).orEmpty(), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                style = TextStyle(fontSize = 17.sp, lineHeight = 25.sp, lineBreak = LineBreak.Paragraph)
            )
        }
    }
}

/** Ouvre un message déjà commencé dans la messagerie du téléphone ; sans messagerie, donne l'adresse. */
@Composable
private fun WriteButton() {
    val context = LocalContext.current
    var hasNoMailApp by remember { mutableStateOf(false) }
    Button(
        onClick = { hasNoMailApp = !writeTo(context) },
        Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(min = 58.dp), shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = Tokens.accent, contentColor = Color.White)
    ) {
        Icon(Icons.Rounded.Mail, contentDescription = null, Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Text(About.WRITE, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    }
    if (hasNoMailApp) NoMailApp(onClose = { hasNoMailApp = false })
}

/** @return faux si aucune messagerie n'est installée. */
private fun writeTo(context: Context): Boolean {
    val maker = Build.MANUFACTURER.replaceFirstChar(Char::uppercase)
    val link = About.mailLink(BuildConfig.VERSION_NAME, device = "$maker ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
    return runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse(link))) }.isSuccess
}

@Composable
private fun NoMailApp(onClose: () -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(About.NAME, About.MAIL)))
                    onClose()
                }
            }) { Text(About.COPY_MAIL) }
        },
        dismissButton = { TextButton(onClose) { Text("Fermer") } },
        text = { Text("${About.NO_MAIL_APP}\n${About.MAIL}", fontSize = 17.sp, lineHeight = 25.sp) }
    )
}

// ── Les remerciements et les crédits ────────────────────────────────

@Composable
private fun Credits(showsPortrait: Boolean) {
    val links = TextLinkStyles(SpanStyle(Tokens.accent, fontWeight = FontWeight.SemiBold))
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Text(About.THANKS, style = balanced(17, 25, align = TextAlign.Center))
        About.credits(Phone.ANDROID, BuildConfig.VERSION_NAME, showsPortrait).forEach {
            Text(it.linked(links), color = MaterialTheme.colorScheme.onSurfaceVariant, style = balanced(15, 22, align = TextAlign.Center))
        }
    }
}

/** Une phrase dont certains morceaux s'ouvrent. */
private fun List<TextPiece>.linked(style: TextLinkStyles): AnnotatedString = buildAnnotatedString {
    this@linked.forEach { piece ->
        val address = piece.address
        if (address == null) append(piece.text) else withLink(LinkAnnotation.Url(address, style)) { append(piece.text) }
    }
}
