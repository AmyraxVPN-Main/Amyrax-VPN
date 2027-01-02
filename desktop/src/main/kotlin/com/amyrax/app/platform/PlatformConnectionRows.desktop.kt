package com.amyrax.app.platform

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.desktop.net.TrafficWay
import com.amyrax.desktop.net.tunnel.TunnelProblem
import com.amyrax.desktop.net.tunnel.TunnelTexts
import com.amyrax.desktop.net.tunnel.WholeComputer
import com.amyrax.app.settings.AdvancedSettingsStore
import com.amyrax.app.settings.CONNECTION_MODE_PROXY
import com.amyrax.app.ui.LocalHomePersian
import com.amyrax.app.ui.AmyraxMotion
import com.amyrax.app.ui.localizePersian
import com.amyrax.app.ui.GlassSwitch
import com.amyrax.app.ui.theme.AmyraxColors

@Composable
internal fun PlatformConnectionRows() {
    if (!PlatformFeatures.WHOLE_COMPUTER) return
    val context = LocalContext.current
    val store = remember(context) { AdvancedSettingsStore(context) }
    val advanced by store.state.collectAsStateWithLifecycle()
    if (advanced.connectionMode == CONNECTION_MODE_PROXY) return

    val persian = LocalHomePersian.current
    val texts = remember(persian) { TunnelTexts(persian) }
    fun shown(text: String) = if (persian) localizePersian(text) else text
    val view = WholeComputer.view
    var expanded by rememberSaveable { mutableStateOf(false) }
    val tint = if (view.on) AmyraxColors.Accent else AmyraxColors.TextSecondary
    val troubled = view.on && view.way != TrafficWay.TUNNEL && (view.problem != null || view.asking)
    val arrowTurn = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AmyraxMotion.standard(),
        label = "whole-computer-arrow",
    )

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .defaultMinSize(minHeight = 60.dp)
                    .padding(start = 8.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(32.dp).background(tint.copy(alpha = 0.13f), RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Computer, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        shown(texts.title), color = AmyraxColors.TextPrimary,
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp,
                    )
                    Text(
                        shown(texts.status(view)), color = if (troubled) AmyraxColors.Disconnecting else tint,
                        fontSize = 13.sp, lineHeight = 19.sp,
                    )
                }
                Spacer(Modifier.size(4.dp))
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Outlined.ExpandMore, contentDescription = null,
                        tint = AmyraxColors.TextSecondary.copy(alpha = 0.72f),
                        modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = arrowTurn.value },
                    )
                }
            }
            GlassSwitch(
                checked = view.on,
                onCheckedChange = { WholeComputer.onSwitch(it) },
                modifier = Modifier.semantics { contentDescription = texts.title },
            )
        }
        if (troubled && !view.asking && view.problem != TunnelProblem.OTHER_VPN) {
            Text(
                shown(texts.askAgain), color = AmyraxColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(start = INSET - 12.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { WholeComputer.onAskAgain() }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        AnimatedVisibility(visible = expanded, enter = AmyraxMotion.expandIn, exit = AmyraxMotion.collapseOut) {
            Text(
                shown(texts.help(view.mode)), color = AmyraxColors.TextSecondary, fontSize = 13.sp, lineHeight = 21.sp,
                modifier = Modifier.fillMaxWidth().padding(start = INSET, end = 14.dp, bottom = 12.dp),
            )
        }
        Box(
            Modifier.fillMaxWidth().padding(start = INSET, end = 14.dp).height(1.dp)
                .background(AmyraxColors.Fill),
        )
    }
}

private val INSET = 58.dp
