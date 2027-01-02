package com.amyrax.desktop.system

/** The sentences of the desktop app are written for Windows; this changes the parts that are different on Unix desktops. */
internal object SystemWords {
    fun fit(text: String): String {
        if (MARKS.none { it in text }) return text
        return PARTS.fold(text) { now, (from, to) -> now.replace(from, to) }
    }

    private val MARKS = listOf("Windows", "ویندوز", "antivirus", "آنتی‌ویروس")

    /** Longer parts come first. */
    private val PARTS = listOf(
        "Windows asks for your permission once each time you start the app. If this is off or Windows does not allow it, " to
            "No password is needed. If this is off or the system does not allow it, ",
        "هر بار که برنامه را باز می‌کنید، ویندوز یک بار اجازه می‌خواهد. اگر این گزینه خاموش باشد یا ویندوز اجازه ندهد، " to
            "رمز لازم نیست. اگر این گزینه خاموش باشد یا سیستم اجازه ندهد، ",
        "Windows is asking for permission. Please choose \"Yes\"." to "Preparing the tunnel for all programs…",
        "ویندوز اجازه می‌خواهد. لطفاً «بله» را بزنید." to "در حال آماده کردن تونل برای همهٔ برنامه‌ها…",
        "because Windows was not given permission" to "because the system did not allow the tunnel",
        "چون به ویندوز اجازه داده نشد" to "چون سیستم اجازهٔ تونل را نداد",
        "because this Windows account may not allow more" to "because this user may not change the network",
        "چون این حساب ویندوز اجازهٔ بیشتری ندارد" to "چون این کاربر اجازهٔ تغییر شبکه را ندارد",
        "because an antivirus has probably removed a file of the app" to "because a file of the app is missing",
        "چون احتمالاً آنتی‌ویروس یک فایل برنامه را پاک کرده است" to "چون یک فایل برنامه پیدا نشد",
        "because Windows or an antivirus blocked the tunnel" to "because the system blocked the tunnel",
        "چون ویندوز یا آنتی‌ویروس جلوی تونل را گرفت" to "چون سیستم جلوی تونل را گرفت",
        "Windows settings are not touched" to "The settings of your desktop are not touched",
        "Windows is not changed" to "the system is not changed",
        "The app could not change the Windows proxy setting" to "The app could not change the proxy setting of the desktop",
        "برنامه نتوانست تنظیم پروکسی ویندوز را عوض کند" to "برنامه نتوانست تنظیم پروکسی سیستم را عوض کند",
        "\u202Bشاید آنتی‌ویروس جلوی یکی از فایل‌های برنامه (amyrax-guard.exe) را گرفته باشد.\u202C\n" to "",
        "Perhaps an antivirus program blocks one of its files (amyrax-guard.exe).\n" to "",
        " An antivirus program may have removed them." to "",
        " شاید آنتی‌ویروس آن‌ها را پاک کرده باشد." to "",
        "شاید دیسک پر شده یا آنتی‌ویروس جلوی آن را گرفته باشد" to "شاید دیسک پر شده باشد",
        "Perhaps the disk is full or an antivirus program blocks it." to "Perhaps the disk is full.",
        "already set in Windows" to "already set in the system",
        "taken by another program or by Windows" to "taken by another program",
        "در دست برنامهٔ دیگری یا خود ویندوز است" to "در دست برنامهٔ دیگری است",
        "the Windows proxy" to "the system proxy",
        "ویندوز" to "سیستم",
        "Windows" to "the system",
    )
}
