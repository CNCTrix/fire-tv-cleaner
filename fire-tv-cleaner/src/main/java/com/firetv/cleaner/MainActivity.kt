package com.firetv.cleaner

import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var adb: AdbClient
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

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

    private var connected = false
    private var busy = false
    private var onPackages: Set<String> = emptySet()
    private var offPackages: Set<String> = emptySet()
    private val selected = HashMap<String, Boolean>()
    private val safeBoxes = ArrayList<CheckBox>()

    private companion object {
        const val PREFS = "fire_tv_cleaner"
        const val KEY_IP = "last_ip"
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

        ipEdit.setText(prefs.getString(KEY_IP, ""))
        connectButton.setOnClickListener { if (connected) disconnect() else connect() }
        offButton.setOnClickListener { turnOffSelected() }
        restoreButton.setOnClickListener { restoreAll() }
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
        offButton.isEnabled = connected && !busy
        restoreButton.isEnabled = connected && !busy
        for (box in safeBoxes) {
            box.isEnabled = !busy && box.tag == true
        }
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
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    connected = true
                    busy = false
                    deviceText.text = info
                    onPackages = states.first
                    offPackages = states.second
                    selected.clear()
                    statusText.setTextColor(getColor(R.color.ok))
                    statusText.text = "Connected to $host:5555."
                    actionStatus.text = ""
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
