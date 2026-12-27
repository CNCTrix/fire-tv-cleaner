package com.firetv.cleaner

import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var adb: AdbClient
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pickBackdrop =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) onBackdropPicked(uri)
        }

    private lateinit var ipEdit: EditText
    private lateinit var connectButton: Button
    private lateinit var statusText: TextView
    private lateinit var deviceCard: View
    private lateinit var deviceText: TextView
    private lateinit var actionsCard: View
    private lateinit var offButton: Button
    private lateinit var restoreButton: Button
    private lateinit var actionStatus: TextView
    private lateinit var safeCard: View
    private lateinit var safeList: LinearLayout
    private lateinit var otherCard: View
    private lateinit var otherCount: TextView
    private lateinit var otherList: LinearLayout
    private lateinit var cleanCard: View
    private lateinit var cleanInstallButton: Button
    private lateinit var cleanRemoveButton: Button
    private lateinit var cleanResetOrderButton: Button
    private lateinit var cleanResetProfileButton: Button
    private lateinit var cleanStatus: TextView
    private lateinit var dnsCard: View
    private lateinit var dnsOnButton: Button
    private lateinit var dnsOffButton: Button
    private lateinit var dnsStatus: TextView
    private lateinit var backdropPickButton: Button
    private lateinit var backdropSendButton: Button
    private lateinit var backdropRemoveButton: Button
    private lateinit var backdropProfileEdit: EditText
    private lateinit var backdropStatus: TextView
    private lateinit var backdropFile: java.io.File

    private var connected = false
    private var busy = false
    private var onPackages: Set<String> = emptySet()
    private var offPackages: Set<String> = emptySet()
    private var cleanHomeInstalled = false
    private var dnsMode = ""
    private var dnsSpecifier = ""
    private var dnsSupported = false
    private var backdropNote: String? = null
    private var backdropNoteError = false
    private val selected = HashMap<String, Boolean>()
    private val safeBoxes = ArrayList<CheckBox>()

    private companion object {
        const val PREFS = "fire_tv_cleaner"
        const val KEY_IP = "last_ip"
        const val CLEAN_PACKAGE = "com.firetv.cleanhome"
        const val CLEAN_SERVICE =
            "com.firetv.cleanhome/com.firetv.cleanhome.HomeWatcherService"
        const val MEDIA_SERVICE =
            "com.firetv.cleanhome/com.firetv.cleanhome.MediaListenerService"
        const val KEY_DNS_ORIG_MODE = "dns_orig_mode"
        const val KEY_DNS_ORIG_SPEC = "dns_orig_spec"
        const val DNS_HOST = "dns.adguard-dns.com"
        const val KEY_BACKDROP_NAME = "backdrop_name"
        const val KEY_BACKDROP_PROFILE = "backdrop_profile"
        const val BACKDROP_DIR = "/sdcard/Android/data/com.firetv.cleanhome/files"
        const val BACKDROP_NAME = "backdrop.jpg"
        const val KEY_ALARM_ORIG = "alarm_constants_orig"
    }

    /** Adds min_futurity=0 to the alarm setting, keeping any other values. */
    private fun withMinFuturityZero(raw: String): String {
        val parts = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        var found = false
        val updated = parts.map {
            if (it.startsWith("min_futurity=")) {
                found = true
                "min_futurity=0"
            } else {
                it
            }
        }
        return (if (found) updated else updated + "min_futurity=0").joinToString(",")
    }

    /** Only simple key=value lists are written into shell commands. */
    private fun safeAlarmValue(raw: String): String {
        val value = raw.trim()
        if (value.isEmpty() || value.equals("null", ignoreCase = true)) return ""
        return if (value.matches(Regex("[A-Za-z0-9_.,=%-]*"))) value else ""
    }

    /** Android user ids on the TV, e.g. owner 0 and kids profiles. */
    private fun readUserIds(): List<Int> {
        val result = ArrayList<Int>()
        val regex = Regex("UserInfo\\{(\\d+):")
        val out = adb.shell("pm list users")
        for (line in out.lines()) {
            val id = regex.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (id !in result) result.add(id)
        }
        return result
    }

    /** Turns on the Home helper for one Android user, keeping other accessibility services. */
    private fun enableHelperForUser(userId: Int) {
        if (userId != 0) {
            adb.shell("pm install-existing --user $userId $CLEAN_PACKAGE")
        }
        var current = adb.shell("settings --user $userId get secure enabled_accessibility_services").trim()
        if (current.equals("null", ignoreCase = true)) current = ""
        val parts = current.split(":").map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val updated = if (CLEAN_SERVICE in parts) parts else parts + CLEAN_SERVICE
        // Toggle accessibility off and on so the TV binds the helper again after an update.
        adb.shell("settings --user $userId put secure accessibility_enabled 0")
        adb.shell("settings --user $userId put secure enabled_accessibility_services ${updated.joinToString(":")}")
        adb.shell("settings --user $userId put secure accessibility_enabled 1")
    }

    /** Turns off only the Home helper for one Android user. */
    private fun disableHelperForUser(userId: Int) {
        var current = adb.shell("settings --user $userId get secure enabled_accessibility_services").trim()
        if (current.equals("null", ignoreCase = true)) current = ""
        val parts = current.split(":").map { it.trim() }
            .filter { it.isNotEmpty() && it != CLEAN_SERVICE }
        if (parts.isEmpty()) {
            adb.shell("settings --user $userId delete secure enabled_accessibility_services")
            adb.shell("settings --user $userId put secure accessibility_enabled 0")
        } else {
            adb.shell("settings --user $userId put secure enabled_accessibility_services ${parts.joinToString(":")}")
        }
    }

    /** Lets Clean Home see which app is playing sound, for the Now playing bar. */
    private fun enableMediaListenerForUser(userId: Int) {
        var current = adb.shell("settings --user $userId get secure enabled_notification_listeners").trim()
        if (current.equals("null", ignoreCase = true)) current = ""
        val parts = current.split(":").map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        if (MEDIA_SERVICE in parts) return
        val updated = parts + MEDIA_SERVICE
        adb.shell("settings --user $userId put secure enabled_notification_listeners ${updated.joinToString(":")}")
    }

    /** Removes only our media listener for one Android user, keeping other listeners. */
    private fun disableMediaListenerForUser(userId: Int) {
        var current = adb.shell("settings --user $userId get secure enabled_notification_listeners").trim()
        if (current.equals("null", ignoreCase = true)) current = ""
        val parts = current.split(":").map { it.trim() }
            .filter { it.isNotEmpty() && it != MEDIA_SERVICE }
        if (parts.isEmpty()) {
            adb.shell("settings --user $userId delete secure enabled_notification_listeners")
        } else {
            adb.shell("settings --user $userId put secure enabled_notification_listeners ${parts.joinToString(":")}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        adb = AdbClient(applicationContext)

        val scroll = findViewById<ScrollView>(R.id.scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        ipEdit = findViewById(R.id.ipEdit)
        connectButton = findViewById(R.id.connectButton)
        statusText = findViewById(R.id.statusText)
        deviceCard = findViewById(R.id.deviceCard)
        deviceText = findViewById(R.id.deviceText)
        actionsCard = findViewById(R.id.actionsCard)
        offButton = findViewById(R.id.offButton)
        restoreButton = findViewById(R.id.restoreButton)
        actionStatus = findViewById(R.id.actionStatus)
        safeCard = findViewById(R.id.safeCard)
        safeList = findViewById(R.id.safeList)
        otherCard = findViewById(R.id.otherCard)
        otherCount = findViewById(R.id.otherCount)
        otherList = findViewById(R.id.otherList)
        cleanCard = findViewById(R.id.cleanCard)
        cleanInstallButton = findViewById(R.id.cleanInstallButton)
        cleanRemoveButton = findViewById(R.id.cleanRemoveButton)
        cleanResetOrderButton = findViewById(R.id.cleanResetOrderButton)
        cleanResetProfileButton = findViewById(R.id.cleanResetProfileButton)
        cleanStatus = findViewById(R.id.cleanStatus)
        dnsCard = findViewById(R.id.dnsCard)
        dnsOnButton = findViewById(R.id.dnsOnButton)
        dnsOffButton = findViewById(R.id.dnsOffButton)
        dnsStatus = findViewById(R.id.dnsStatus)
        backdropPickButton = findViewById(R.id.backdropPickButton)
        backdropSendButton = findViewById(R.id.backdropSendButton)
        backdropRemoveButton = findViewById(R.id.backdropRemoveButton)
        backdropProfileEdit = findViewById(R.id.backdropProfileEdit)
        backdropStatus = findViewById(R.id.backdropStatus)
        backdropFile = java.io.File(filesDir, "backdrop-selected.img")
        backdropProfileEdit.setText(prefs.getString(KEY_BACKDROP_PROFILE, ""))

        ipEdit.setText(prefs.getString(KEY_IP, ""))
        connectButton.setOnClickListener { if (connected) disconnect() else connect() }
        offButton.setOnClickListener { turnOffSelected() }
        restoreButton.setOnClickListener { restoreAll() }
        cleanInstallButton.setOnClickListener { installCleanHome() }
        cleanRemoveButton.setOnClickListener { removeCleanHome() }
        cleanResetOrderButton.setOnClickListener { resetAppOrder() }
        cleanResetProfileButton.setOnClickListener { resetProfileAppOrder() }
        dnsOnButton.setOnClickListener { enableDns() }
        dnsOffButton.setOnClickListener { disableDns() }
        backdropPickButton.setOnClickListener { pickBackdrop.launch(arrayOf("image/*")) }
        backdropSendButton.setOnClickListener { sendBackdrop() }
        backdropRemoveButton.setOnClickListener { removeBackdrop() }
        updateUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.execute { adb.close() }
        executor.shutdownNow()
    }

    private fun updateUi() {
        connectButton.text = if (connected) "Disconnect" else "Connect"
        connectButton.isEnabled = !busy
        ipEdit.isEnabled = !connected && !busy
        deviceCard.visibility = if (connected) View.VISIBLE else View.GONE
        actionsCard.visibility = if (connected) View.VISIBLE else View.GONE
        safeCard.visibility = if (connected) View.VISIBLE else View.GONE
        otherCard.visibility = if (connected) View.VISIBLE else View.GONE
        cleanCard.visibility = if (connected) View.VISIBLE else View.GONE
        dnsCard.visibility = if (connected) View.VISIBLE else View.GONE
        offButton.isEnabled = connected && !busy
        restoreButton.isEnabled = connected && !busy
        cleanInstallButton.isEnabled = connected && !busy
        cleanRemoveButton.isEnabled = connected && !busy && cleanHomeInstalled
        cleanResetOrderButton.isEnabled = connected && !busy && cleanHomeInstalled
        cleanResetProfileButton.isEnabled = connected && !busy && cleanHomeInstalled
        val hasPhoto = ::backdropFile.isInitialized && backdropFile.exists() && backdropFile.length() > 0L
        backdropPickButton.isEnabled = connected && !busy
        backdropProfileEdit.isEnabled = connected && !busy
        backdropSendButton.isEnabled = connected && !busy && cleanHomeInstalled && hasPhoto
        backdropRemoveButton.isEnabled = connected && !busy && cleanHomeInstalled
        for (box in safeBoxes) {
            box.isEnabled = !busy && box.tag == true
        }
        updateDnsUi()
    }

    private fun connect() {
        if (busy) return
        val host = cleanHost(ipEdit.text.toString())
        if (host == null) {
            statusText.setTextColor(getColor(R.color.error))
            statusText.text = "Enter the Fire TV IP address, for example 192.168.1.50."
            return
        }
        prefs.edit().putString(KEY_IP, host).apply()
        ipEdit.setText(host)
        busy = true
        updateUi()
        statusText.setTextColor(getColor(R.color.text_dim))
        statusText.text = "Connecting to $host:5555…\n" +
            "If your TV asks \"Allow ADB debugging?\", choose Always allow with the TV remote."
        executor.execute {
            try {
                adb.connect(host)
                val info = readDeviceInfo()
                val states = readPackageStates()
                val dns = readDnsState()
                val supportsDns = readDnsSupported()
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    connected = true
                    busy = false
                    deviceText.text = info
                    onPackages = states.first
                    offPackages = states.second
                    dnsMode = dns.first
                    dnsSpecifier = dns.second
                    dnsSupported = supportsDns
                    selected.clear()
                    statusText.setTextColor(getColor(R.color.ok))
                    statusText.text = "Connected to $host:5555."
                    actionStatus.text = ""
                    backdropNote = null
                    backdropNoteError = false
                    buildPackageLists()
                    updateUi()
                }
            } catch (e: Exception) {
                adb.close()
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    connected = false
                    busy = false
                    statusText.setTextColor(getColor(R.color.error))
                    statusText.text = connectErrorText(e, host)
                    updateUi()
                }
            }
        }
    }

    private fun disconnect() {
        if (busy) return
        busy = true
        updateUi()
        statusText.setTextColor(getColor(R.color.text_dim))
        statusText.text = "Disconnecting…"
        executor.execute {
            adb.close()
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                connected = false
                busy = false
                onPackages = emptySet()
                offPackages = emptySet()
                selected.clear()
                safeBoxes.clear()
                safeList.removeAllViews()
                otherList.removeAllViews()
                actionStatus.text = ""
                deviceText.text = ""
                dnsMode = ""
                dnsSpecifier = ""
                dnsSupported = false
                dnsStatus.text = ""
                backdropNote = null
                backdropNoteError = false
                backdropStatus.text = ""
                statusText.text = "Not connected."
                updateUi()
            }
        }
    }

    private fun readDeviceInfo(): String {
        val model = adb.shell("getprop ro.product.model").trim().ifEmpty { "Fire TV" }
        val maker = adb.shell("getprop ro.product.manufacturer").trim()
        val os = adb.shell("getprop ro.build.version.name").trim()
            .ifEmpty { adb.shell("getprop ro.build.display.id").trim() }
        val first = if (maker.isNotEmpty() && !model.startsWith(maker, ignoreCase = true)) {
            "$maker $model"
        } else {
            model
        }
        return if (os.isEmpty()) first else "$first\n$os"
    }

    private fun readPackageStates(): Pair<Set<String>, Set<String>> {
        val all = parsePackageList(adb.shell("pm list packages"))
        val disabled = parsePackageList(adb.shell("pm list packages -d"))
        return all to disabled.intersect(all)
    }

    private fun parsePackageList(text: String): Set<String> {
        val result = HashSet<String>()
        for (line in text.lines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("package:")) {
                val id = trimmed.substringAfter("package:").trim()
                if (id.isNotEmpty()) result.add(id)
            }
        }
        return result
    }

    private fun buildPackageLists() {
        safeList.removeAllViews()
        otherList.removeAllViews()
        safeBoxes.clear()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()

        val presentSafe = FireTvPackages.SAFE.filter { it.id in onPackages }
        if (presentSafe.isEmpty()) {
            safeList.addView(smallText("These packages are not on this TV."))
        } else {
            for (info in presentSafe) {
                val isOn = info.id !in offPackages
                val box = CheckBox(this)
                box.text = if (isOn) {
                    "${info.name} — ${info.note}"
                } else {
                    "OFF · ${info.name} — ${info.note}"
                }
                box.textSize = 15f
                box.setTextColor(getColor(if (isOn) R.color.text else R.color.text_dim))
                box.isChecked = isOn && (selected[info.id] ?: true)
                box.tag = isOn
                box.isEnabled = isOn && !busy
                box.setPadding(0, dp(4), 0, dp(4))
                box.setOnCheckedChangeListener { _, checked -> selected[info.id] = checked }
                safeBoxes.add(box)
                safeList.addView(box)
            }
        }

        val others = onPackages
            .filter { FireTvPackages.isAmazonPackage(it) && it !in FireTvPackages.SAFE_IDS }
            .sortedWith(compareBy({ FireTvPackages.describe(it).name.lowercase() }, { it }))
        otherCount.text = "Read only. Your TV has ${others.size} other Amazon packages."
        if (others.isEmpty()) {
            otherList.addView(smallText("No other Amazon packages found."))
        } else {
            for (id in others) {
                val info = FireTvPackages.describe(id)
                val isOn = id !in offPackages
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(7), 0, dp(7))
                }
                val title = TextView(this).apply {
                    text = "${info.name} · ${if (isOn) "On" else "Off"}"
                    textSize = 15f
                    setTextColor(getColor(if (isOn) R.color.text else R.color.text_dim))
                }
                val detail = TextView(this).apply {
                    text = if (info.name.startsWith("Other Amazon")) id else "${info.note}\n$id"
                    textSize = 12.5f
                    setTextColor(getColor(R.color.text_dim))
                }
                row.addView(title)
                row.addView(detail)
                otherList.addView(row)
            }
        }
        updateCleanHomeUi()
        updateDnsUi()
    }

    private fun updateCleanHomeUi() {
        cleanHomeInstalled = onPackages.contains(CLEAN_PACKAGE)
        cleanInstallButton.text = if (cleanHomeInstalled) "Reinstall Clean Home" else "Install Clean Home"
        cleanRemoveButton.isEnabled = connected && !busy && cleanHomeInstalled
        cleanResetOrderButton.isEnabled = connected && !busy && cleanHomeInstalled
        cleanResetProfileButton.isEnabled = connected && !busy && cleanHomeInstalled
        cleanStatus.text = if (cleanHomeInstalled) {
            "Clean Home is installed on this TV. Press Reinstall Clean Home after each tablet update. Press Home on the TV remote to open it."
        } else {
            "Clean Home is not installed on this TV."
        }
        val hasPhoto = backdropFile.exists() && backdropFile.length() > 0L
        val photoName = prefs.getString(KEY_BACKDROP_NAME, "") ?: ""
        backdropStatus.setTextColor(getColor(if (backdropNoteError) R.color.error else R.color.text_dim))
        backdropStatus.text = backdropNote ?: if (hasPhoto) {
            "Photo ready: $photoName. Press Send photo to TV."
        } else {
            "No photo chosen. Clean Home uses its plain dark background."
        }
    }

    private fun smallText(message: String): TextView = TextView(this).apply {
        text = message
        textSize = 14f
        setTextColor(getColor(R.color.text_dim))
        setPadding(0, (8 * resources.displayMetrics.density + 0.5f).toInt(), 0, 0)
    }

    private fun turnOffSelected() {
        if (busy || !connected) return
        val targets = FireTvPackages.SAFE.filter {
            it.id in onPackages && it.id !in offPackages && (selected[it.id] ?: true)
        }
        if (targets.isEmpty()) {
            actionStatus.setTextColor(getColor(R.color.text_dim))
            actionStatus.text = "Nothing to turn off. Every item is already off or not selected."
            return
        }
        busy = true
        updateUi()
        actionStatus.setTextColor(getColor(R.color.text_dim))
        actionStatus.text = "Turning off ${targets.size} packages…"
        executor.execute {
            val failures = HashMap<String, String>()
            var lost: String? = null
            for (info in targets) {
                try {
                    val out = adb.shell("pm disable-user --user 0 ${info.id}")
                    val lower = out.lowercase()
                    if (lower.contains("error") || lower.contains("exception") || lower.contains("cannot disable")) {
                        failures[info.id] = shortReason(out)
                    }
                } catch (e: Exception) {
                    lost = e.message ?: e.javaClass.simpleName
                    break
                }
            }
            var newOff = offPackages
            var readError: String? = null
            if (lost == null) {
                try {
                    val states = readPackageStates()
                    onPackages = states.first
                    offPackages = states.second
                    newOff = states.second
                } catch (e: Exception) {
                    readError = e.message ?: e.javaClass.simpleName
                }
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                busy = false
                selected.clear()
                when {
                    lost != null -> {
                        connected = false
                        actionStatus.setTextColor(getColor(R.color.error))
                        actionStatus.text = "Lost the connection to the TV: $lost\n" +
                            "Check the TV and press Connect again to see what changed."
                    }
                    readError != null -> {
                        connected = false
                        actionStatus.setTextColor(getColor(R.color.error))
                        actionStatus.text = "Could not read the package list again: $readError\n" +
                            "Press Connect again to check the result."
                    }
                    else -> {
                        val done = targets.count { it.id in newOff }
                        val still = targets.filter { it.id !in newOff }
                        val text = buildString {
                            append("Turned off $done of ${targets.size} packages.")
                            if (still.isNotEmpty()) {
                                append("\nNot turned off:")
                                for (info in still) {
                                    val reason = failures[info.id]
                                        ?: "Amazon protects this package on your TV."
                                    append("\n· ${info.name} — $reason")
                                }
                            }
                        }
                        actionStatus.setTextColor(getColor(if (still.isEmpty()) R.color.ok else R.color.text_dim))
                        actionStatus.text = text
                    }
                }
                buildPackageLists()
                updateUi()
            }
        }
    }

    private fun restoreAll() {
        if (busy || !connected) return
        val targets = FireTvPackages.SAFE.filter { it.id in onPackages && it.id in offPackages }
        if (targets.isEmpty()) {
            actionStatus.setTextColor(getColor(R.color.text_dim))
            actionStatus.text = "Nothing to restore. Every package in the safe list is already on."
            return
        }
        busy = true
        updateUi()
        actionStatus.setTextColor(getColor(R.color.text_dim))
        actionStatus.text = "Turning ${targets.size} packages back on…"
        executor.execute {
            val failures = HashMap<String, String>()
            var lost: String? = null
            for (info in targets) {
                try {
                    var out = adb.shell("pm enable --user 0 ${info.id}")
                    var lower = out.lowercase()
                    if (lower.contains("error") || lower.contains("exception")) {
                        // Fallback without an explicit user id.
                        out = adb.shell("pm enable ${info.id}")
                        lower = out.lowercase()
                    }
                    if (lower.contains("error") || lower.contains("exception")) {
                        failures[info.id] = shortReason(out)
                    }
                } catch (e: Exception) {
                    lost = e.message ?: e.javaClass.simpleName
                    break
                }
            }
            var newOff = offPackages
            var readError: String? = null
            if (lost == null) {
                try {
                    val states = readPackageStates()
                    onPackages = states.first
                    offPackages = states.second
                    newOff = states.second
                } catch (e: Exception) {
                    readError = e.message ?: e.javaClass.simpleName
                }
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                busy = false
                selected.clear()
                when {
                    lost != null -> {
                        connected = false
                        actionStatus.setTextColor(getColor(R.color.error))
                        actionStatus.text = "Lost the connection to the TV: $lost\n" +
                            "Check the TV and press Connect again to see what changed."
                    }
                    readError != null -> {
                        connected = false
                        actionStatus.setTextColor(getColor(R.color.error))
                        actionStatus.text = "Could not read the package list again: $readError\n" +
                            "Press Connect again to check the result."
                    }
                    else -> {
                        val done = targets.count { it.id !in newOff }
                        val still = targets.filter { it.id in newOff }
                        val text = buildString {
                            append("Restored $done of ${targets.size} packages.")
                            if (still.isNotEmpty()) {
                                append("\nStill off:")
                                for (info in still) {
                                    val reason = failures[info.id] ?: "Could not turn it back on."
                                    append("\n· ${info.name} — $reason")
                                }
                            }
                        }
                        actionStatus.setTextColor(getColor(if (still.isEmpty()) R.color.ok else R.color.text_dim))
                        actionStatus.text = text
                    }
                }
                buildPackageLists()
                updateUi()
            }
        }
    }

    private fun installCleanHome() {
        if (busy || !connected) return
        busy = true
        updateUi()
        cleanStatus.setTextColor(getColor(R.color.text_dim))
        cleanStatus.text = "Installing Clean Home on the TV…"
        executor.execute {
            var failure: String? = null
            var lost: String? = null
            val extraUsers = ArrayList<Int>()
            try {
                val apk = copyAssetToCache("clean-home.apk")
                adb.installApk(apk)

                // Turn on the Home helper for every profile on the TV: the owner, adult profiles
                // and kids profiles (each kids profile is its own Android user).
                val userIds = try {
                    readUserIds()
                } catch (_: Exception) {
                    emptyList()
                }
                val ids = if (userIds.isEmpty()) listOf(0) else userIds
                for (id in ids) {
                    try {
                        enableHelperForUser(id)
                    } catch (_: Exception) {
                        extraUsers.add(id)
                        continue
                    }
                    val check = adb.shell("settings --user $id get secure enabled_accessibility_services").trim()
                    val helperOn = check.split(":").any { it.trim() == CLEAN_SERVICE }
                    if (!helperOn) extraUsers.add(id)
                    // Also turn on the media listener for the Now playing bar. It is optional:
                    // Clean Home still shows "Music is playing" and can stop it without this.
                    try {
                        enableMediaListenerForUser(id)
                    } catch (_: Exception) {
                    }
                }

                // Fire OS holds back an app start for five seconds after the Home button.
                // Let the Home helper's alarm fire at once, and keep the old value to restore.
                val origAlarm = safeAlarmValue(
                    adb.shell("settings get global alarm_manager_constants")
                )
                if (!prefs.contains(KEY_ALARM_ORIG)) {
                    prefs.edit().putString(KEY_ALARM_ORIG, origAlarm).apply()
                }
                adb.shell("settings put global alarm_manager_constants ${withMinFuturityZero(origAlarm)}")

                adb.shell("am start -n com.firetv.cleanhome/.HomeActivity")

                val states = readPackageStates()
                onPackages = states.first
                offPackages = states.second
            } catch (e: Exception) {
                if (adb.isConnected) {
                    failure = e.message ?: e.javaClass.simpleName
                } else {
                    lost = e.message ?: e.javaClass.simpleName
                }
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                busy = false
                updateCleanHomeUi()
                when {
                    lost != null -> {
                        connected = false
                        cleanStatus.setTextColor(getColor(R.color.error))
                        cleanStatus.text = "Lost the connection to the TV: $lost\nPress Connect again to check."
                    }
                    failure != null -> {
                        cleanStatus.setTextColor(getColor(R.color.error))
                        cleanStatus.text = "Could not install Clean Home: $failure"
                    }
                    else -> {
                        cleanStatus.setTextColor(getColor(if (extraUsers.isEmpty()) R.color.ok else R.color.text_dim))
                        cleanStatus.text = buildString {
                            append("Clean Home is installed and turned on.\n")
                            append("Press Home on the TV remote. Arrows and OK open apps; the Settings tile opens Fire TV Settings; the Profiles tile opens Fire TV profiles.\n")
                            append("Hold Home for 7 seconds for Amazon's home screen.\n")
                            append("Each Fire TV profile now keeps its own app order. In Clean Home, hold OK on an app, move it with the arrows, then press OK to save.\n")
                            append("Apps you open and leave with the Home button move to the front of the app grid, for that profile only. Press OK to open one. Hold OK on an open app to stop it.\n")
                            if (extraUsers.isNotEmpty()) {
                                append("Clean Home could not be turned on for profile user ")
                                append(extraUsers.joinToString(", "))
                                append(". Kids profiles may block sideloaded apps.\n")
                            }
                            append("To go back to Amazon's home screen, press Remove Clean Home.")
                        }
                    }
                }
                updateUi()
            }
        }
    }

    private fun removeCleanHome() {
        if (busy || !connected) return
        busy = true
        updateUi()
        cleanStatus.setTextColor(getColor(R.color.text_dim))
        cleanStatus.text = "Removing Clean Home…"
        executor.execute {
            var failure: String? = null
            var lost: String? = null
            try {
                // Turn off only our Home helper for every profile. Leave other services alone.
                val userIds = try {
                    readUserIds()
                } catch (_: Exception) {
                    emptyList()
                }
                val ids = if (userIds.isEmpty()) listOf(0) else userIds
                for (id in ids) {
                    try {
                        disableHelperForUser(id)
                    } catch (_: Exception) {
                    }
                    try {
                        disableMediaListenerForUser(id)
                    } catch (_: Exception) {
                    }
                }
                // Put the alarm setting back the way it was before Clean Home.
                val savedAlarm = prefs.getString(KEY_ALARM_ORIG, null)
                if (savedAlarm != null) {
                    if (savedAlarm.isEmpty()) {
                        adb.shell("settings delete global alarm_manager_constants")
                    } else {
                        adb.shell("settings put global alarm_manager_constants $savedAlarm")
                    }
                    prefs.edit().remove(KEY_ALARM_ORIG).apply()
                }
                adb.shell("pm uninstall $CLEAN_PACKAGE")
                try {
                    adb.shell("input keyevent 3")
                } catch (_: Exception) {
                }
                val states = readPackageStates()
                onPackages = states.first
                offPackages = states.second
            } catch (e: Exception) {
                if (adb.isConnected) {
                    failure = e.message ?: e.javaClass.simpleName
                } else {
                    lost = e.message ?: e.javaClass.simpleName
                }
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                busy = false
                selected.clear()
                updateCleanHomeUi()
                when {
                    lost != null -> {
                        connected = false
                        cleanStatus.setTextColor(getColor(R.color.error))
                        cleanStatus.text = "Lost the connection to the TV: $lost\nPress Connect again to check."
                    }
                    failure != null -> {
                        cleanStatus.setTextColor(getColor(R.color.error))
                        cleanStatus.text = "Could not remove Clean Home: $failure"
                    }
                    cleanHomeInstalled -> {
                        cleanStatus.setTextColor(getColor(R.color.error))
                        cleanStatus.text = "Clean Home is still on the TV. Press Remove Clean Home again."
                    }
                    else -> {
                        cleanStatus.setTextColor(getColor(R.color.ok))
                        cleanStatus.text = "Clean Home is removed. The Home button opens Amazon's home screen again."
                    }
                }
                buildPackageLists()
                updateUi()
            }
        }
    }

    /** Removes the saved app order and open apps for every Fire TV profile. */
    private fun resetAppOrder() {
        if (busy || !connected || !cleanHomeInstalled) return
        busy = true
        updateUi()
        cleanStatus.setTextColor(getColor(R.color.text_dim))
        cleanStatus.text = "Resetting the app order for every profile…"
        executor.execute {
            var failure: String? = null
            var lost: String? = null
            try {
                adb.shell("am broadcast -a $CLEAN_PACKAGE.RESET_ORDER -p $CLEAN_PACKAGE")
                adb.shell("am start -n $CLEAN_PACKAGE/.HomeActivity")
            } catch (e: Exception) {
                if (adb.isConnected) {
                    failure = e.message ?: e.javaClass.simpleName
                } else {
                    lost = e.message ?: e.javaClass.simpleName
                }
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                busy = false
                when {
                    lost != null -> {
                        connected = false
                        cleanStatus.setTextColor(getColor(R.color.error))
                        cleanStatus.text = "Lost the connection to the TV: $lost\nPress Connect again to check."
                    }
                    failure != null -> {
                        cleanStatus.setTextColor(getColor(R.color.error))
                        cleanStatus.text = "Could not reset the app order: $failure"
                    }
                    else -> {
                        cleanStatus.setTextColor(getColor(R.color.ok))
                        cleanStatus.text = "App order was reset to A–Z for every Fire TV profile. Settings and Profiles are first, then apps A to Z. Open apps lists were cleared too."
                    }
                }
                updateUi()
            }
        }
    }

    /** Removes the saved app order and open apps only for the profile that is open on the TV now. */
    private fun resetProfileAppOrder() {
        if (busy || !connected || !cleanHomeInstalled) return
        busy = true
        updateUi()
        cleanStatus.setTextColor(getColor(R.color.text_dim))
        cleanStatus.text = "Resetting the app order for the profile on the TV…"
        executor.execute {
            var failure: String? = null
            var lost: String? = null
            try {
                adb.shell("am broadcast -a $CLEAN_PACKAGE.RESET_PROFILE_ORDER -p $CLEAN_PACKAGE")
                adb.shell("am start -n $CLEAN_PACKAGE/.HomeActivity")
            } catch (e: Exception) {
                if (adb.isConnected) {
                    failure = e.message ?: e.javaClass.simpleName
                } else {
                    lost = e.message ?: e.javaClass.simpleName
                }
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                busy = false
                when {
                    lost != null -> {
                        connected = false
                        cleanStatus.setTextColor(getColor(R.color.error))
                        cleanStatus.text = "Lost the connection to the TV: $lost\nPress Connect again to check."
                    }
                    failure != null -> {
                        cleanStatus.setTextColor(getColor(R.color.error))
                        cleanStatus.text = "Could not reset the app order: $failure"
                    }
                    else -> {
                        cleanStatus.setTextColor(getColor(R.color.ok))
                        cleanStatus.text = "App order was reset to A–Z for the Fire TV profile that is open now. See the profile name at the top of Clean Home. Other profiles keep their own order."
                    }
                }
                updateUi()
            }
        }
    }

    private fun readDnsState(): Pair<String, String> {
        val mode = adb.shell("settings get global private_dns_mode").trim()
            .let { if (it.equals("null", ignoreCase = true)) "" else it }
        val spec = adb.shell("settings get global private_dns_specifier").trim()
            .let { if (it.equals("null", ignoreCase = true)) "" else it }
        return mode to spec
    }

    private fun readDnsSupported(): Boolean {
        val release = adb.shell("getprop ro.build.version.release").trim()
        val major = release.substringBefore('.').toIntOrNull() ?: 0
        if (major >= 9) return true
        val fireOs = adb.shell("getprop ro.build.version.name").trim()
        val fireMajor = Regex("Fire OS (\\d+)").find(fireOs)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return fireMajor >= 7
    }

    private fun isOurDns(): Boolean = dnsMode == "hostname" && dnsSpecifier == DNS_HOST

    private fun updateDnsUi() {
        if (!::dnsCard.isInitialized) return
        dnsOnButton.isEnabled = connected && !busy && dnsSupported && !isOurDns()
        val canTurnOff = isOurDns() || (dnsMode == "hostname" && prefs.contains(KEY_DNS_ORIG_MODE))
        dnsOffButton.isEnabled = connected && !busy && canTurnOff
        if (!connected) {
            dnsStatus.text = ""
            return
        }
        if (!dnsSupported) {
            dnsOnButton.isEnabled = false
            dnsOffButton.isEnabled = false
            dnsStatus.setTextColor(getColor(R.color.text_dim))
            dnsStatus.text = "Not available on this TV. Private DNS needs Fire OS 7 or newer."
            return
        }
        val on = isOurDns()
        dnsStatus.setTextColor(getColor(if (on) R.color.ok else R.color.text_dim))
        dnsStatus.text = when {
            on -> "On. The TV uses AdGuard DNS, which blocks ad and tracker domains for the whole TV."
            dnsMode == "hostname" && dnsSpecifier.isNotEmpty() ->
                "Another Private DNS is set on the TV: $dnsSpecifier. Turn on to use AdGuard DNS instead."
            else -> "Off. The TV uses normal DNS."
        }
    }

    /** Only simple host names and modes are written into shell commands. */
    private fun safeDnsValue(raw: String): String {
        val value = raw.trim()
        if (value.isEmpty() || value.equals("null", ignoreCase = true)) return ""
        return if (value.matches(Regex("[A-Za-z0-9._-]{1,253}"))) value else ""
    }

    private fun restoreDns(origMode: String, origSpec: String) {
        val mode = safeDnsValue(origMode)
        val spec = safeDnsValue(origSpec)
        if (mode.isEmpty()) {
            adb.shell("settings delete global private_dns_mode")
        } else {
            adb.shell("settings put global private_dns_mode $mode")
        }
        if (spec.isEmpty()) {
            adb.shell("settings delete global private_dns_specifier")
        } else {
            adb.shell("settings put global private_dns_specifier $spec")
        }
    }

    private fun enableDns() {
        if (busy || !connected || !dnsSupported) return
        busy = true
        updateUi()
        dnsStatus.setTextColor(getColor(R.color.text_dim))
        dnsStatus.text = "Turning on AdGuard DNS…"
        executor.execute {
            var failure: String? = null
            var lost: String? = null
            val originalMode = dnsMode
            val originalSpec = dnsSpecifier
            try {
                prefs.edit()
                    .putString(KEY_DNS_ORIG_MODE, originalMode)
                    .putString(KEY_DNS_ORIG_SPEC, originalSpec)
                    .apply()
                adb.shell("settings put global private_dns_mode hostname")
                adb.shell("settings put global private_dns_specifier $DNS_HOST")
                val state = readDnsState()
                if (state.first != "hostname" || state.second != DNS_HOST) {
                    throw IllegalStateException("The TV did not accept the DNS setting.")
                }
                // Safety check: if the TV cannot look up a common name, turn it back off at once.
                val ping = try {
                    adb.shell("ping -c 1 -w 3 example.com")
                } catch (_: Exception) {
                    ""
                }
                val lower = ping.lowercase()
                val dnsBroken = lower.contains("unknown host") ||
                    lower.contains("bad address") ||
                    lower.contains("no address associated") ||
                    lower.contains("cannot resolve") ||
                    lower.contains("name or service not known")
                if (dnsBroken) {
                    restoreDns(originalMode, originalSpec)
                    prefs.edit().remove(KEY_DNS_ORIG_MODE).remove(KEY_DNS_ORIG_SPEC).apply()
                    dnsMode = originalMode
                    dnsSpecifier = originalSpec
                    throw IllegalStateException(
                        "The TV could not look up names with this DNS. It was turned back off."
                    )
                }
                dnsMode = state.first
                dnsSpecifier = state.second
            } catch (e: Exception) {
                if (adb.isConnected) {
                    failure = e.message ?: e.javaClass.simpleName
                    try {
                        restoreDns(originalMode, originalSpec)
                        prefs.edit().remove(KEY_DNS_ORIG_MODE).remove(KEY_DNS_ORIG_SPEC).apply()
                        val state = readDnsState()
                        dnsMode = state.first
                        dnsSpecifier = state.second
                    } catch (_: Exception) {
                    }
                } else {
                    lost = e.message ?: e.javaClass.simpleName
                }
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                busy = false
                updateUi()
                when {
                    lost != null -> {
                        connected = false
                        dnsStatus.setTextColor(getColor(R.color.error))
                        dnsStatus.text = "Lost the connection to the TV: $lost\nPress Connect again to check."
                        updateUi()
                    }
                    failure != null -> {
                        dnsStatus.setTextColor(getColor(R.color.error))
                        dnsStatus.text = "Could not turn on DNS ad blocking: $failure"
                    }
                }
            }
        }
    }

    private fun disableDns() {
        if (busy || !connected) return
        busy = true
        updateUi()
        dnsStatus.setTextColor(getColor(R.color.text_dim))
        dnsStatus.text = "Turning off DNS ad blocking…"
        executor.execute {
            var failure: String? = null
            var lost: String? = null
            try {
                val origMode = prefs.getString(KEY_DNS_ORIG_MODE, "") ?: ""
                val origSpec = prefs.getString(KEY_DNS_ORIG_SPEC, "") ?: ""
                restoreDns(origMode, origSpec)
                val state = readDnsState()
                if (state.first == "hostname" && state.second == DNS_HOST) {
                    throw IllegalStateException("The TV did not accept the DNS change.")
                }
                dnsMode = state.first
                dnsSpecifier = state.second
                prefs.edit().remove(KEY_DNS_ORIG_MODE).remove(KEY_DNS_ORIG_SPEC).apply()
            } catch (e: Exception) {
                if (adb.isConnected) {
                    failure = e.message ?: e.javaClass.simpleName
                    try {
                        val state = readDnsState()
                        dnsMode = state.first
                        dnsSpecifier = state.second
                    } catch (_: Exception) {
                    }
                } else {
                    lost = e.message ?: e.javaClass.simpleName
                }
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                busy = false
                updateUi()
                when {
                    lost != null -> {
                        connected = false
                        dnsStatus.setTextColor(getColor(R.color.error))
                        dnsStatus.text = "Lost the connection to the TV: $lost\nPress Connect again to check."
                        updateUi()
                    }
                    failure != null -> {
                        dnsStatus.setTextColor(getColor(R.color.error))
                        dnsStatus.text = "Could not turn off DNS ad blocking: $failure"
                    }
                }
            }
        }
    }

    private fun onBackdropPicked(uri: Uri) {
        if (busy) return
        busy = true
        backdropNote = "Reading the photo…"
        backdropNoteError = false
        updateUi()
        executor.execute {
            var error: String? = null
            var name = "chosen photo"
            try {
                name = displayName(uri) ?: name
                val input = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Could not open the photo.")
                input.use { src ->
                    backdropFile.outputStream().use { dst -> src.copyTo(dst) }
                }
                if (backdropFile.length() <= 0L) {
                    throw IllegalStateException("The photo file was empty.")
                }
                prefs.edit().putString(KEY_BACKDROP_NAME, name).apply()
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                busy = false
                if (error != null) {
                    backdropNote = "Could not read the photo: $error"
                    backdropNoteError = true
                } else {
                    backdropNote = "Photo ready: $name. Press Send photo to TV."
                    backdropNoteError = false
                }
                updateCleanHomeUi()
                updateUi()
            }
        }
    }

    private fun displayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    /** Simple profile key, same rule as Clean Home: letters and numbers stay, the rest becomes "_". */
    private fun normalizeProfileKey(raw: String): String {
        val text = raw.trim().lowercase()
        return text.replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_')
    }

    /** File name on the TV: one shared photo, or one photo for a profile. */
    private fun backdropRemoteName(key: String): String =
        if (key.isEmpty()) BACKDROP_NAME else "backdrop-$key.jpg"

    private fun sendBackdrop() {
        if (busy || !connected || !cleanHomeInstalled) return
        if (!backdropFile.exists() || backdropFile.length() <= 0L) return
        val profileRaw = backdropProfileEdit.text.toString()
        prefs.edit().putString(KEY_BACKDROP_PROFILE, profileRaw).apply()
        val key = normalizeProfileKey(profileRaw)
        val remote = "$BACKDROP_DIR/${backdropRemoteName(key)}"
        busy = true
        backdropNote = "Sending the photo to the TV…"
        backdropNoteError = false
        updateUi()
        executor.execute {
            var failure: String? = null
            var lost: String? = null
            try {
                adb.shell("mkdir -p $BACKDROP_DIR")
                adb.pushFile(backdropFile, remote)
                val check = adb.shell("ls -l $remote").trim()
                if (check.isEmpty() || check.contains("No such file", ignoreCase = true)) {
                    throw IllegalStateException("The TV did not keep the photo file.")
                }
                adb.shell("am start -n $CLEAN_PACKAGE/.HomeActivity")
            } catch (e: Exception) {
                if (adb.isConnected) {
                    failure = e.message ?: e.javaClass.simpleName
                } else {
                    lost = e.message ?: e.javaClass.simpleName
                }
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                busy = false
                when {
                    lost != null -> {
                        connected = false
                        backdropNote = "Lost the connection to the TV: $lost\nPress Connect again to check."
                        backdropNoteError = true
                    }
                    failure != null -> {
                        backdropNote = "Could not send the photo to the TV: $failure"
                        backdropNoteError = true
                    }
                    else -> {
                        backdropNote = if (key.isEmpty()) {
                            "Photo sent to the TV for all profiles. Clean Home shows it behind the apps, with a dark layer so the names stay easy to read."
                        } else {
                            "Photo sent to the TV for profile $key. Clean Home shows it when profile $key is active, with a dark layer so the names stay easy to read."
                        }
                        backdropNoteError = false
                    }
                }
                updateCleanHomeUi()
                updateUi()
            }
        }
    }

    private fun removeBackdrop() {
        if (busy || !connected || !cleanHomeInstalled) return
        val profileRaw = backdropProfileEdit.text.toString()
        prefs.edit().putString(KEY_BACKDROP_PROFILE, profileRaw).apply()
        val key = normalizeProfileKey(profileRaw)
        val remote = "$BACKDROP_DIR/${backdropRemoteName(key)}"
        busy = true
        backdropNote = "Removing the photo from the TV…"
        backdropNoteError = false
        updateUi()
        executor.execute {
            var failure: String? = null
            var lost: String? = null
            try {
                adb.shell("rm -f $remote")
                adb.shell("am start -n $CLEAN_PACKAGE/.HomeActivity")
            } catch (e: Exception) {
                if (adb.isConnected) {
                    failure = e.message ?: e.javaClass.simpleName
                } else {
                    lost = e.message ?: e.javaClass.simpleName
                }
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                busy = false
                when {
                    lost != null -> {
                        connected = false
                        backdropNote = "Lost the connection to the TV: $lost\nPress Connect again to check."
                        backdropNoteError = true
                    }
                    failure != null -> {
                        backdropNote = "Could not remove the photo from the TV: $failure"
                        backdropNoteError = true
                    }
                    else -> {
                        backdropNote = if (key.isEmpty()) {
                            "All-profile photo removed from the TV. Profiles with their own photo keep it."
                        } else {
                            "Photo removed for profile $key. That profile shows the all-profile photo, or its plain dark background."
                        }
                        backdropNoteError = false
                    }
                }
                updateCleanHomeUi()
                updateUi()
            }
        }
    }

    private fun copyAssetToCache(name: String): java.io.File {
        val out = java.io.File(cacheDir, name)
        assets.open(name).use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        }
        return out
    }

    private fun shortReason(output: String): String {
        val line = output.lines()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && (it.contains("Error", true) || it.contains("Exception", true)) }
            ?: output.trim().lines().firstOrNull { it.isNotEmpty() }
            ?: "Failed"
        return line.take(160)
    }

    private fun cleanHost(raw: String): String? {
        val text = raw.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore('/')
            .substringBefore(':')
            .trim()
        if (text.isEmpty() || text.length > 253) return null
        if (!text.all { it.isLetterOrDigit() || it == '.' || it == '-' }) return null
        if (!text.contains('.')) return null
        return text
    }

    private fun connectErrorText(e: Exception, host: String): String {
        val name = e.javaClass.simpleName
        val message = e.message ?: ""
        return when {
            name.contains("SocketTimeout") || message.contains("timed out", ignoreCase = true) ->
                "The TV did not answer at $host:5555 in time.\n" +
                    "Check the address, that the tablet is on the same Wi-Fi, and that ADB debugging is ON.\n" +
                    "If the TV showed a prompt, choose Always allow with the remote."
            name.contains("ConnectException") || message.contains("refused", ignoreCase = true) ->
                "Connection refused at $host:5555.\n" +
                    "Check the Fire TV address: Settings → My Fire TV → About → Network.\n" +
                    "Check that ADB debugging is ON."
            name.contains("UnknownHost") ->
                "Bad address: $host"
            message.contains("auth", ignoreCase = true) || name.contains("Auth") ->
                "The TV did not accept the ADB key.\n" +
                    "Press Connect again and choose Always allow on the TV prompt."
            else ->
                "Could not connect to $host:5555.\n${e.message ?: name}"
        }
    }
}
