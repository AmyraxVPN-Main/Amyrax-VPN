package com.amyrax.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.amyrax.app.ads.Ad
import com.amyrax.app.ads.AdPlace
import com.amyrax.app.ads.AdStore
import com.amyrax.app.platform.PlatformFeatures
import com.amyrax.app.platform.readPicture
import com.amyrax.app.ui.theme.AmyraxColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Asks for the list of ads while the app is on the screen, and once more when a connection has just come up. */
@Composable
internal fun KeepAdsFresh(connected: Boolean) {
    val store = adStore()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(store, owner, connected) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            store.open()
            delay(SETTLE_MS)
            while (true) {
                store.refresh(PlatformFeatures.SYSTEM)
                delay(AGAIN_MS)
            }
        }
    }
}

private const val SETTLE_MS = 1_500L
private const val AGAIN_MS = 5 * 60_000L
private const val MOST_SIDE = 1_600

@Composable
private fun adStore(): AdStore {
    val context = LocalContext.current
    return remember(context) { AdStore.get(context) }
}

internal enum class AdShape { ROW, STANDING }

internal class AdFace(val ad: Ad, val icon: ImageBitmap?, val banner: ImageBitmap?)

/**
 * A place for an ad. Without one it is nothing at all: no frame, no gap that is out of the ordinary. With one it is a
 * quiet card like the others of its page, says that it is an ad, makes no noise and goes away when it is closed.
 */
@Composable
internal fun AdSlot(place: AdPlace, modifier: Modifier = Modifier, shape: AdShape = AdShape.ROW, roomy: Boolean = true, hidden: Boolean = false) {
    val store = adStore()
    val shown by store.state.collectAsStateWithLifecycle()
    val persian = LocalHomePersian.current
    val ad = remember(shown, persian) { store.pick(place, AdStore.reader(persian)) }
    // It appears with its pictures and not before them.
    val ready by produceState<AdFace?>(null, ad) {
        value = ad?.let { withContext(Dispatchers.IO) { AdFace(it, it.icon?.let { name -> readPicture(store.picture(name), MOST_SIDE) }, it.banner?.let { name -> readPicture(store.picture(name), MOST_SIDE) }) } }
    }
    var last by remember { mutableStateOf<AdFace?>(null) }
    LaunchedEffect(ready) { if (ready != null) last = ready }
    AnimatedVisibility(ready != null && ready?.ad == ad && !hidden, modifier, enter = AmyraxMotion.expandIn, exit = AmyraxMotion.collapseOut) {
        val face = ready ?: last ?: return@AnimatedVisibility
        val context = LocalContext.current
        val open = { openExternalLink(context, face.ad.link) }
        val close = { store.close(face.ad) }
        if (shape == AdShape.ROW) RowAd(face, persian, open, close) else StandingAd(face, persian, roomy, open, close)
    }
}

@Composable
internal fun RowAd(face: AdFace, persian: Boolean, onOpen: () -> Unit, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().panel().clickable(role = Role.Button, onClick = onOpen).heightIn(min = 60.dp).padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        face.icon?.let { Picture(it, Modifier.size(40.dp).clip(BadgeShape)) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Title(face, persian, Modifier.weight(1f, fill = false))
                AdMark()
            }
            Words(face, persian, lines = 2)
        }
        CloseAd(onClose)
    }
}

@Composable
internal fun StandingAd(face: AdFace, persian: Boolean, roomy: Boolean, onOpen: () -> Unit, onClose: () -> Unit) {
    val round = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().clip(round).background(AmyraxColors.Fill).border(1.dp, AmyraxColors.CardBorder, round).clickable(role = Role.Button, onClick = onOpen),
    ) {
        if (roomy) face.banner?.let { Picture(it, Modifier.fillMaxWidth().aspectRatio(16f / 9f)) }
        Row(Modifier.padding(start = 12.dp, end = 2.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            AdMark()
            Box(Modifier.weight(1f))
            CloseAd(onClose)
        }
        Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 11.dp)) {
            Title(face, persian)
            Words(face, persian, lines = if (roomy) 3 else 1)
            val button = face.ad.button?.of(persian)
            if (roomy && button != null) Text(
                button, color = AmyraxColors.Accent, fontSize = 12.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                fontFamily = homeLocalizedFont(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun Title(face: AdFace, persian: Boolean, modifier: Modifier = Modifier) = Text(
    face.ad.title.of(persian).orEmpty(), modifier, color = AmyraxColors.TextPrimary, fontSize = 13.5.sp, lineHeight = 21.sp,
    fontWeight = FontWeight.SemiBold, fontFamily = homeLocalizedFont(), maxLines = 1, overflow = TextOverflow.Ellipsis,
)

@Composable
private fun Words(face: AdFace, persian: Boolean, lines: Int) {
    val words = face.ad.text?.of(persian) ?: return
    Text(
        words, color = AmyraxColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 18.sp, fontFamily = homeLocalizedFont(),
        maxLines = lines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun AdMark() = Text(
    homeText("Ad", "تبلیغ"), color = AmyraxColors.TextSecondary, fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium,
    fontFamily = homeLocalizedFont(), maxLines = 1,
    modifier = Modifier.border(1.dp, AmyraxColors.TextSecondary.copy(alpha = 0.35f), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
)

@Composable
private fun CloseAd(onClose: () -> Unit) = Box(
    Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClose), contentAlignment = Alignment.Center,
) {
    Icon(Icons.Rounded.Close, homeText("Close this ad", "بستن تبلیغ"), tint = AmyraxColors.TextSecondary.copy(alpha = 0.75f), modifier = Modifier.size(16.dp))
}

@Composable
private fun Picture(picture: ImageBitmap, modifier: Modifier) = Image(picture, null, modifier, contentScale = ContentScale.Crop)
