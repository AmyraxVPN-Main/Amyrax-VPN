package com.amyrax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.ui.theme.AmyraxColors

@Composable
internal fun ToolPageBackground(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(AmyraxColors.Background)) { content() }
}

@Composable
internal fun ToolPageScaffold(
    header: @Composable () -> Unit,
    verticalSpacing: Dp = 12.dp,
    listState: LazyListState = rememberLazyListState(),
    textStyle: TextStyle = homeLocalizedTextStyle(),
    panes: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    ToolPageBackground {
        CompositionLocalProvider(LocalTextStyle provides textStyle) {
            PageColumn(
                Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)), panes = panes, header = header,
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = pageEndSpace()),
                    verticalArrangement = Arrangement.spacedBy(verticalSpacing),
                    content = content,
                )
            }
        }
    }
}

/** Free room under the last item, so that neither the tabs nor the system bar cover it. */
@Composable
internal fun pageEndSpace(): Dp =
    LocalTabSpace.current + WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + 16.dp

/** One header for every page: a way back when there is one, the title, and the actions of the page. */
@Composable
internal fun PageBar(
    title: String,
    subtitle: String?,
    onNavigate: () -> Unit,
    modifier: Modifier = Modifier,
    navigation: ImageVector? = pageNavigationIcon(),
    navigationLabel: String = homeText("Back", "برگشت"),
    actions: @Composable RowScope.() -> Unit = {},
) = PowDirectional {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (navigation != null) {
            RoundTool(navigation, navigationLabel, onNavigate)
        }
        Column(Modifier.weight(1f)) {
            Text(
                title, color = AmyraxColors.TextPrimary, fontSize = 22.sp, lineHeight = 31.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Start, fontFamily = homeTitleFont(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle, color = AmyraxColors.TextSecondary, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Start,
                    fontFamily = homeLocalizedFont(), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** Whether the page is one of the places in the bar. The others lead back to one. */
internal val LocalTopPlace = staticCompositionLocalOf { false }

@Composable
internal fun pageNavigationIcon(): ImageVector? = if (LocalTopPlace.current) null else Icons.AutoMirrored.Rounded.ArrowBack

@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = AmyraxColors.TextSecondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Start,
        fontFamily = homeTitleFont(),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
    )
}

internal val ToolCardShape = PanelShape
internal val ToolCardBrush: Brush get() = SolidColor(AmyraxColors.Surface)
