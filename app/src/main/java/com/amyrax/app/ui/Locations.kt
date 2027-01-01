package com.amyrax.app.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.app.engine.direct.DirectEngineStore
import com.amyrax.app.engine.direct.OpenRungDirectory
import com.amyrax.app.engine.pow.PowRegions
import com.amyrax.app.profiles.ProfileLibrary
import com.amyrax.app.profiles.ProxyProfile
import com.amyrax.app.profiles.ProxyProtocol
import com.amyrax.app.smart.SmartConnectStore
import com.amyrax.app.smart.SmartPolicy
import com.amyrax.app.smart.SmartTarget
import com.amyrax.app.ui.theme.AmyraxColors
import java.util.Locale

/** What the lists of places need to know. */
internal class Locations(
    val target: SmartTarget,
    val library: ProfileLibrary,
    val latencies: Map<String, Long>,
    val connected: Boolean,
    val onSelect: (SmartTarget) -> Unit,
    val onManage: () -> Unit,
)

/** The sheet for choosing where the connection comes out: the app decides, a country, or an own config. */
@Composable
internal fun HomeLocationDialog(visible: Boolean, places: Locations, onDismissRequest: () -> Unit) {
    val first = remember { FocusRequester() }
    AnimatedHomeMetricDialog(
        visible = visible,
        title = homeText("Location", "لوکیشن"),
        subtitle = homeText("Where the internet sees you", "اینترنت تو رو از کجا ببینه"),
        icon = Icons.Outlined.Public,
        onDismissRequest = onDismissRequest,
        expanded = true,
        panelModifier = Modifier.fillMaxWidth().fillMaxHeight(0.82f),
        initialFocus = first,
    ) { PowDirectional { LocationList(places, columns = 1, refresh = visible, first = first, modifier = Modifier.weight(1f)) } }
}

/** The same list, always in view beside or under the connect button. */
@Composable
internal fun LocationPane(places: Locations, columns: Int, modifier: Modifier = Modifier) {
    Column(modifier.panel(RoundedCornerShape(26.dp)).padding(start = 12.dp, end = 12.dp, top = 14.dp)) {
        Text(
            homeText("Location", "لوکیشن"), color = AmyraxColors.TextPrimary, fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold,
            fontFamily = homeLocalizedFont(), modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 10.dp),
        )
        LocationList(places, columns, refresh = true, first = null, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun LocationList(places: Locations, columns: Int, refresh: Boolean, first: FocusRequester?, modifier: Modifier) {
    val persian = LocalHomePersian.current
    val context = LocalContext.current
    val nameLocale = if (persian) Locale("fa") else Locale.ENGLISH
    val store = remember(context) { SmartConnectStore.get(context) }
    val openDirect = remember(refresh) { DirectEngineStore.get(context).snapshot().openRung }
    val openDirectCountries by OpenRungDirectory.countries.collectAsStateWithLifecycle()
    LaunchedEffect(refresh, openDirect) { if (refresh && openDirect) OpenRungDirectory.refresh(context) }
    val catalog = remember(refresh, openDirectCountries) { store.catalog() }
    val choice by store.choice.collectAsStateWithLifecycle()
    val countries = remember(catalog, choice.goal, nameLocale) {
        val order = PowRegions.RECOMMENDED.withIndex().associate { it.value to it.index }
        catalog.countries
            .map { code -> code to SmartPolicy.candidates(SmartTarget.Country(code), choice.goal, catalog) }
            .sortedWith(compareBy({ order[it.first] ?: Int.MAX_VALUE }, { PowRegions.name(it.first, nameLocale) }))
    }
    val own = places.library.customProfiles
    val target = places.target
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(refresh) { if (!refresh) query = "" }
    val wanted = query.trim()
    val found = remember(countries, wanted) {
        if (wanted.isEmpty()) countries else countries.filter { (code, _) ->
            code.equals(wanted, ignoreCase = true) || PowRegions.name(code, Locale.ENGLISH).contains(wanted, ignoreCase = true) ||
                PowRegions.name(code, Locale("fa")).contains(wanted)
        }
    }
    val line: (LazyGridItemSpanScope.() -> GridItemSpan) = { GridItemSpan(maxLineSpan) }
    Column(modifier) {
        CountrySearch(query) { query = it }
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(
            GridCells.Fixed(columns), Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (wanted.isEmpty()) item(key = "auto", span = line) {
                val selected = target == SmartTarget.Automatic
                PlaceRow(
                    title = homeText("Automatic", "خودکار"),
                    below = homeText("Finds the best route by itself", "بهترین مسیر رو خودش پیدا می‌کنه"),
                    selected = selected, connected = places.connected && selected, onClick = { places.onSelect(SmartTarget.Automatic) },
                    modifier = if (first != null) Modifier.focusRequester(first) else Modifier,
                ) { LocationMark(SmartTarget.Automatic, 36.dp) }
            }
            if (wanted.isEmpty() && own.isNotEmpty()) {
                item(key = "own-title", span = line) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HomeListHeading(homeText("My configs", "کانفیگ‌های خودم"), Modifier.weight(1f))
                        Text(
                            homeText("Manage", "مدیریت"), color = AmyraxColors.Accent, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
                            fontFamily = homeLocalizedFont(),
                            modifier = Modifier.clip(InnerShape).clickable(role = Role.Button, onClick = places.onManage).padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
                items(own, key = { "own:${it.id}" }) { profile ->
                    val selected = (target as? SmartTarget.OwnConfig)?.profileId == profile.id
                    PlaceRow(
                        title = profile.name,
                        below = "${profile.protocol.name} · ${profile.network.uppercase()} · ${profile.security.uppercase()}",
                        beside = places.latencies[profile.id]?.let { homeLtr("$it ms") }, besideInk = AmyraxColors.Connected,
                        selected = selected, connected = places.connected && selected, onClick = { places.onSelect(SmartTarget.OwnConfig(profile.id)) },
                    ) { HomeConfigProtocolBadge(profile) }
                }
            }
            if (found.isEmpty()) item(key = "none", span = line) {
                Text(
                    homeText("No country by that name", "کشوری با این اسم نیست"), color = AmyraxColors.TextSecondary, fontSize = 13.sp, lineHeight = 20.sp,
                    textAlign = TextAlign.Center, fontFamily = homeLocalizedFont(), modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                )
            } else {
                item(key = "country-title", span = line) { HomeListHeading(homeText("Countries", "کشورها")) }
                items(found, key = { "country:${it.first}" }) { (code, routes) ->
                    val selected = (target as? SmartTarget.Country)?.code == code
                    PlaceRow(
                        title = PowRegions.name(code, nameLocale), beside = SmartCopy.reach(persian, routes),
                        selected = selected, connected = places.connected && selected, onClick = { places.onSelect(SmartTarget.Country(code)) },
                    ) { LocationMark(SmartTarget.Country(code), 34.dp) }
                }
            }
        }
    }
}

@Composable
private fun CountrySearch(query: String, onQuery: (String) -> Unit) {
    BasicTextField(
        value = query, onValueChange = onQuery, singleLine = true, cursorBrush = SolidColor(AmyraxColors.Accent),
        textStyle = homeLocalizedTextStyle().copy(color = AmyraxColors.TextPrimary, fontSize = 14.sp, textAlign = TextAlign.Start),
        modifier = Modifier.fillMaxWidth(),
    ) { field ->
        Row(
            Modifier.fillMaxWidth().height(44.dp).clip(InnerShape).background(AmyraxColors.Fill).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Rounded.Search, null, tint = AmyraxColors.TextSecondary, modifier = Modifier.size(20.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(homeText("Search a country", "جستجوی کشور"), color = AmyraxColors.TextSecondary, fontSize = 14.sp, fontFamily = homeLocalizedFont())
                }
                field()
            }
        }
    }
}

@Composable
private fun HomeListHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = AmyraxColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        fontFamily = homeLocalizedFont(),
        modifier = modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 4.dp),
    )
}

/** Keeps "IP" and the full stop in their place inside a Persian sentence. */
@Composable
private fun sentenceStyle() = LocalTextStyle.current.copy(textDirection = TextDirection.Content)

/** One place to choose: its mark, its name, a word about it, and a tick when it is the present one. */
@Composable
private fun PlaceRow(
    title: String,
    selected: Boolean,
    connected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    below: String? = null,
    beside: String? = null,
    besideInk: Color = AmyraxColors.TextSecondary,
    mark: @Composable () -> Unit,
) {
    val font = homeLocalizedFont()
    val accent = if (connected) AmyraxColors.Connected else AmyraxColors.Accent
    val (interaction, remoteFocused) = rememberRemoteRowFocus()
    Row(
        modifier
            .fillMaxWidth()
            .clip(InnerShape)
            .background(if (selected) accent.copy(alpha = if (AmyraxColors.IsLight) 0.08f else 0.13f) else Color.Transparent)
            .then(if (remoteFocused) Modifier.border(2.dp, AmyraxColors.Accent, InnerShape) else Modifier)
            .semantics {
                this.selected = selected
                role = Role.RadioButton
            }
            .clickable(interactionSource = interaction, indication = LocalIndication.current, onClick = onClick)
            .heightIn(min = 54.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        mark()
        Column(Modifier.weight(1f)) {
            Text(
                title, color = AmyraxColors.TextPrimary, fontSize = 14.5.sp, lineHeight = 22.sp, fontFamily = font,
                style = LocalTextStyle.current.copy(textDirection = nameDirection(title)),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (below != null) {
                Text(
                    below, color = AmyraxColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 17.sp, fontFamily = font,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, style = sentenceStyle(),
                )
            }
        }
        if (beside != null) Text(beside, color = besideInk, fontSize = 11.5.sp, lineHeight = 17.sp, fontFamily = font, maxLines = 1)
        if (selected) {
            Icon(
                Icons.Rounded.CheckCircle, if (connected) homeText("Connected", "وصل است") else homeText("Selected", "انتخاب‌شده"),
                tint = accent, modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun HomeConfigProtocolBadge(profile: ProxyProfile) {
    val color = when (profile.protocol) {
        ProxyProtocol.VLESS -> AmyraxColors.Accent
        ProxyProtocol.VMESS -> AmyraxColors.Fair
        ProxyProtocol.TROJAN -> AmyraxColors.Accent
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .background(color.copy(alpha = 0.12f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (profile.country.isKnown) {
            CountryFlagIcon(profile.country, size = 27.dp)
        } else {
            Text(
                when (profile.protocol) {
                    ProxyProtocol.VLESS -> "V"
                    ProxyProtocol.VMESS -> "M"
                    ProxyProtocol.TROJAN -> "T"
                },
                color = color,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
