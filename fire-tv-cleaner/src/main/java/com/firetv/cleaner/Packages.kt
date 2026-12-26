package com.firetv.cleaner

/** One package on the TV: its technical id and a plain-words name and note. */
data class PackageInfo(val id: String, val name: String, val note: String)

object FireTvPackages {

    /**
     * Ads, tracking and shopping packages that are tested safe to turn off on Fire OS 7.
     * Source: jannikloehr/debloatfiretv (tested on Fire OS 7.7.1.7, Fire TV 2-Series).
     * They are only disabled for the current user and can be turned back on at any time.
     */
    val SAFE: List<PackageInfo> = listOf(
        PackageInfo(
            "com.amazon.tv.acr",
            "Screen tracker (ACR)",
            "Recognises what is on screen to help target ads."
        ),
        PackageInfo(
            "com.amazon.tv.fw.metrics",
            "Fire TV usage measurements",
            "Sends Fire TV usage data to Amazon."
        ),
        PackageInfo(
            "com.amazon.wirelessmetrics.service",
            "Wi-Fi and network measurements",
            "Uploads Wi-Fi and Bluetooth quality data."
        ),
        PackageInfo(
            "com.amazon.perfcollection",
            "Performance data collector",
            "Collects app speed and performance data."
        ),
        PackageInfo(
            "com.amazon.dp.logger",
            "Diagnostic log uploader",
            "Sends device logs to Amazon."
        ),
        PackageInfo(
            "com.amazon.logan",
            "Crash and log uploader",
            "Uploads crash and diagnostic logs."
        ),
        PackageInfo(
            "com.amazon.neo.minerva.logcat",
            "Log collector (Minerva)",
            "Collects system logs for Amazon analytics."
        ),
        PackageInfo(
            "com.amazon.connectivitydiag",
            "Network diagnostics",
            "Runs network tests and sends the results."
        ),
        PackageInfo(
            "com.amazon.hybridadidservice",
            "Advertising ID service",
            "Gives apps an ad ID to build an ad profile."
        ),
        PackageInfo(
            "com.amazon.kso.blackbird",
            "Home screen ads (Special Offers)",
            "Loads Amazon's sponsored ads and offers."
        ),
        PackageInfo(
            "com.amazon.sneakpeek",
            "Autoplay trailers on Home",
            "Plays trailer previews on the home screen."
        ),
        PackageInfo(
            "com.amazon.shoptv.client",
            "Shopping on TV",
            "Amazon shopping overlays and prompts."
        )
    )

    val SAFE_IDS: Set<String> = SAFE.map { it.id }.toSet()

    /** Plain-words names for common Amazon packages. This list is for reading only. */
    private val KNOWN: List<PackageInfo> = listOf(
        PackageInfo("com.amazon.tv.launcher", "Fire TV home screen", "The home screen and Settings. Do not turn off."),
        PackageInfo("com.amazon.tv.settings", "Fire TV settings", "Settings menus. Do not turn off."),
        PackageInfo("com.amazon.tv.settings.v2", "Fire TV settings", "Settings menus. Do not turn off."),
        PackageInfo("com.amazon.firebat", "Prime Video", "Amazon's video app."),
        PackageInfo("com.amazon.amazonvideo.livingroom", "Prime Video", "Amazon's video app."),
        PackageInfo("com.amazon.avod", "Prime Video service", "Amazon's video service."),
        PackageInfo("com.amazon.venezia", "Amazon Appstore", "Installs and updates apps. Keep it on."),
        PackageInfo("com.amazon.cloud9", "Silk browser", "Amazon's web browser."),
        PackageInfo("com.amazon.bueller.music", "Amazon Music", "Amazon's music app."),
        PackageInfo("com.amazon.mp3", "Amazon Music (older)", "Amazon's music app."),
        PackageInfo("com.amazon.bueller.photos", "Amazon Photos", "Amazon's photo storage and slideshow app."),
        PackageInfo("com.amazon.tahoe", "Amazon Kids (FreeTime)", "Kids profiles and parental controls."),
        PackageInfo("com.amazon.gamehub", "Games hub", "Games row and game launcher."),
        PackageInfo("com.amazon.kindle.kso", "Kindle Store", "Book store app."),
        PackageInfo("com.amazon.hedwig", "Fire TV Channels", "Ad-supported news and channel rows."),
        PackageInfo("com.amazon.tv.livetv", "Live TV tab", "Antenna and input channel guide."),
        PackageInfo("com.amazon.tv.ftvambient", "Ambient experience", "Art and widgets when the TV is idle."),
        PackageInfo("com.amazon.ftv.screensaver", "Screensaver", "Photo screensaver."),
        PackageInfo("com.amazon.tv.notificationcenter", "Notification center", "Fire TV notifications and promos."),
        PackageInfo("com.amazon.tv.support", "Support app", "Fire TV help and support."),
        PackageInfo("com.amazon.tv.releasenotes", "What's new", "Notes shown after Fire OS updates."),
        PackageInfo("com.amazon.tv.easyupgrade", "Upgrade prompts", "Prompts to buy a newer Fire TV."),
        PackageInfo("com.amazon.tmm.tutorial", "Remote tutorial", "Shows how to use the remote."),
        PackageInfo("com.amazon.storm.lightning.tutorial", "Fire TV tutorial", "First-run tutorial."),
        PackageInfo("com.amazon.systemnotices", "System notices", "Amazon promos and notices."),
        PackageInfo("com.amazon.media.recommendations", "Recommended rows", "Suggested content rows on the home screen."),
        PackageInfo("com.amazon.shoptv.firetv.client", "Shopping tile", "Amazon Live Shopping tile."),
        PackageInfo("com.amazon.wifilocker", "Wi-Fi backup", "Uploads saved Wi-Fi passwords to Amazon."),
        PackageInfo("com.amazon.privacypassservice", "Ad token service", "Privacy Pass tokens used for ads."),
        PackageInfo("com.amazon.dee.app", "Alexa app", "Alexa setup and smart home app."),
        PackageInfo("com.amazon.vizzini", "Alexa voice engine", "Runs Alexa voice control."),
        PackageInfo("com.amazon.dcp", "Amazon device services", "Account and device registration. Keep it on."),
        PackageInfo("com.amazon.firehomestarter", "Home starter", "Starts the Fire TV home screen. Keep it on."),
        PackageInfo("com.amazon.device.software.ota", "Fire OS updates", "System updates. Keep it on."),
        PackageInfo("com.amazon.tv.forcedotaupdater.v2", "Forced update helper", "Helps push Fire OS updates."),
        PackageInfo("com.amazon.client.metrics", "Usage measurements", "Sends app usage events to Amazon."),
        PackageInfo("com.amazon.client.metrics.api", "Usage measurements API", "Helper for Amazon's usage measurements."),
        PackageInfo("com.amazon.device.metrics", "Device measurements", "Sends device activity data to Amazon."),
        PackageInfo("com.amazon.perfc", "Performance collector", "Collects app performance data."),
        PackageInfo("com.amazon.device.logmanager", "Log manager", "Gathers system logs."),
        PackageInfo("com.amazon.device.crashmanager", "Crash reporter", "Sends crash reports to Amazon."),
        PackageInfo("com.amazon.diode", "Diagnostic uploader", "Sends device diagnostics to Amazon."),
        PackageInfo("com.amazon.ceviche", "Data pipeline", "Syncs usage data to Amazon."),
        PackageInfo("com.amazon.ftvads.deeplinking", "Ad link handler", "Opens links from ads."),
        PackageInfo("com.amazon.videoads.app", "Video ads", "Plays video ads."),
        PackageInfo("com.amazon.android.service.networkmonitor", "Network monitor", "Checks network quality."),
        PackageInfo("com.amazon.tv.website_launcher", "Promo web pages", "Opens Amazon promo pages."),
        PackageInfo("com.amazon.firespotlight", "Search and spotlight", "Search and suggestions."),
        PackageInfo("com.amazon.ftv.glorialist", "Home content rows", "Extra rows cached by Amazon."),
        PackageInfo("com.amazon.minitv.android.app", "MiniTV", "Small free video app.")
    ).associateBy { it.id }.values.toList()

    private val BY_ID: Map<String, PackageInfo> = KNOWN.associateBy { it.id }

    /** Plain-words name and note for any Amazon package. Unknown packages get a generic note. */
    fun describe(id: String): PackageInfo = BY_ID[id] ?: PackageInfo(
        id,
        "Other Amazon app or service",
        "Not in our plain-words list. Leave it on."
    )

    fun isAmazonPackage(id: String): Boolean =
        id.startsWith("com.amazon.") || id.startsWith("com.fireos.")
}
