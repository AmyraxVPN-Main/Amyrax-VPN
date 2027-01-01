// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.ui

import com.amyrax.app.engine.pow.PowRegions
import com.amyrax.app.smart.ExitRisk
import com.amyrax.app.smart.LinkGrade
import com.amyrax.app.smart.SmartGoal
import com.amyrax.app.smart.SmartPhase
import com.amyrax.app.smart.SmartPolicy
import com.amyrax.app.smart.SmartRoute
import com.amyrax.app.smart.SmartRouteKind
import com.amyrax.app.smart.SmartStatus
import com.amyrax.app.smart.SmartTarget
import java.util.Locale

/** Every sentence about the one smart connection. */
internal object SmartCopy {
    fun routeName(kind: SmartRouteKind): String = when (kind) {
        SmartRouteKind.DIRECT -> "Direct"
        SmartRouteKind.DIRECT_RISEUP -> "Direct + Riseup"
        SmartRouteKind.DIRECT_PSIPHON -> "Direct + Psiphon"
        SmartRouteKind.DIRECT_GATE -> "Direct + VPN Gate"
        SmartRouteKind.POW_WARP -> "PoW"
        SmartRouteKind.POW_DOUBLE -> "PoW ×2"
        SmartRouteKind.POW_PSIPHON -> "Psiphon"
        SmartRouteKind.POW_CHAIN -> "PoW + Psiphon"
        SmartRouteKind.XRAY_AUTO -> "Xray"
        SmartRouteKind.XRAY_OWN -> "Xray"
        SmartRouteKind.TOR -> "Tor"
        SmartRouteKind.TOR_RISEUP -> "Tor + Riseup"
    }

    fun goalTitle(persian: Boolean, goal: SmartGoal): String = when (goal) {
        SmartGoal.BALANCED -> if (persian) "بهترین انتخاب" else "Best overall"
        SmartGoal.FASTEST -> if (persian) "سریع‌ترین" else "Fastest"
        SmartGoal.MORE_SITES -> if (persian) "بدون محدودیت" else "Unrestricted"
    }

    /** For the small tile on the home screen. */
    fun goalShort(persian: Boolean, goal: SmartGoal): String = when (goal) {
        SmartGoal.BALANCED -> if (persian) "بهترین انتخاب" else "Best overall"
        SmartGoal.FASTEST -> if (persian) "سریع‌ترین" else "Fastest"
        SmartGoal.MORE_SITES -> if (persian) "بدون محدودیت" else "Unrestricted"
    }

    fun goalDetail(persian: Boolean, goal: SmartGoal): String = when (goal) {
        SmartGoal.BALANCED ->
            if (persian) "پایدار و سریع برای همه‌ی کارها" else "Steady and quick for everything"
        SmartGoal.FASTEST ->
            if (persian) "کمترین پینگ برای بازی و تماس" else "The lowest ping for games and calls"
        SmartGoal.MORE_SITES ->
            if (persian) "با IP خارج؛ برای جمینای و سایت‌هایی که ایران رو بستن" else "A foreign IP, for Gemini and sites that turn Iran away"
    }

    fun risk(persian: Boolean, risk: ExitRisk): String? = when (risk) {
        ExitRisk.LOW -> if (persian) "IP کم‌ریسک" else "low-risk IP"
        ExitRisk.MEDIUM -> if (persian) "IP با ریسک متوسط" else "medium-risk IP"
        ExitRisk.HIGH -> if (persian) "IP پرریسک" else "high-risk IP"
        ExitRisk.UNKNOWN -> null
    }

    fun targetLabel(persian: Boolean, target: SmartTarget, configName: String): String = when (target) {
        SmartTarget.Automatic -> if (persian) "خودکار · بهترین مسیر" else "Automatic · best route"
        is SmartTarget.Country -> PowRegions.name(target.code, if (persian) Locale("fa") else Locale.ENGLISH)
        is SmartTarget.OwnConfig -> configName
    }

    /** One line under "Connected": how it does and what to expect of its address. */
    fun connected(persian: Boolean, status: SmartStatus): String? {
        val route = status.route ?: return null
        val quality = status.quality
        val state = when {
            quality == null -> if (persian) "در حال سنجش کیفیت…" else "Checking the quality…"
            else -> grade(persian, quality.grade)
        }
        val address = if (route.kind.volunteer) volunteer(persian) else risk(persian, route.kind.risk)
        return listOfNotNull(state, address).joinToString(" · ")
    }

    fun grade(persian: Boolean, grade: LinkGrade): String? = when (grade) {
        LinkGrade.GOOD -> if (persian) "کیفیت عالی" else "Great quality"
        LinkGrade.FAIR -> if (persian) "کیفیت خوب" else "Good quality"
        LinkGrade.POOR -> if (persian) "اینترنت ضعیف" else "Weak line"
        LinkGrade.UNKNOWN -> null
    }

    /** What the country row says about the services that reach it. Most have several; then there is nothing to say. */
    fun reach(persian: Boolean, routes: List<SmartRoute>): String? {
        val usual = routes.count { !it.kind.volunteer && it.kind != SmartRouteKind.TOR }
        return when {
            SmartPolicy.onlyVolunteers(routes) -> volunteer(persian)
            usual == 0 -> if (persian) "فقط از Tor · کندتر" else "Through Tor only · slower"
            else -> null
        }
    }

    /** VPN Gate relays belong to volunteers and log who connects. */
    private fun volunteer(persian: Boolean): String =
        if (persian) "سرور داوطلب · اتصال‌ها رو ثبت می‌کنه" else "Volunteer server · logs connections"

    private fun ltr(persian: Boolean, text: String): String = if (persian) homeLtr(text) else text
}
