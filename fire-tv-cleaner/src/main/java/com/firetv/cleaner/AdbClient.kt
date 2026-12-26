package com.firetv.cleaner

import android.content.Context
import dadb.AdbKeyPair
import dadb.Dadb
import dadb.SyncResult
import okio.source
import java.io.File

/**
 * Talks to the Fire TV over the ADB protocol on TCP port 5555.
 * No adb binary or computer is needed. The app keeps its own ADB key in private storage.
 */
class AdbClient(context: Context) {

    private val keyDir = File(context.filesDir, "adb").apply { mkdirs() }
    private val privateKeyFile = File(keyDir, "adbkey")
    private val publicKeyFile = File(keyDir, "adbkey.pub")

    private var dadb: Dadb? = null

    val isConnected: Boolean get() = dadb != null

    private fun keyPair(): AdbKeyPair {
        if (!privateKeyFile.exists() || !publicKeyFile.exists()) {
            privateKeyFile.delete()
            publicKeyFile.delete()
            AdbKeyPair.generate(privateKeyFile, publicKeyFile)
        }
        return AdbKeyPair.read(privateKeyFile, publicKeyFile)
    }

    /**
     * Opens the ADB connection. Blocks until the Fire TV accepts the key. On the first
     * connection the TV shows an "Allow ADB debugging?" question; the user must accept it.
     */
    fun connect(host: String, port: Int = 5555) {
        close()
        val conn = Dadb.create(
            host = host,
            port = port,
            keyPair = keyPair(),
            connectTimeout = 9000,
            socketTimeout = 45000
        )
        dadb = conn
        try {
            val answer = shell("getprop ro.product.model").trim()
            if (answer.isEmpty()) {
                throw IllegalStateException(
                    "The device answered, but ADB shell gave no answer. " +
                        "Check that ADB debugging is ON and accept the prompt on the TV."
                )
            }
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    /** Runs one shell command and returns all its text output. */
    fun shell(command: String): String {
        val conn = dadb ?: throw IllegalStateException("Not connected")
        val stream = conn.open("shell:$command")
        stream.use { opened ->
            return opened.source.readUtf8()
                .replace("\r\n", "\n")
                .replace("\r", "\n")
        }
    }

    /** Copies a local file to /data/local/tmp on the TV. */
    fun pushFile(file: File, remotePath: String) {
        val conn = dadb ?: throw IllegalStateException("Not connected")
        val result = conn.push(file.source(), remotePath, 420, file.lastModified())
        if (result is SyncResult.Failure) {
            throw IllegalStateException("Could not copy the file to the TV: ${result.reason}")
        }
    }

    /** Copies an APK to the TV and installs it with pm install -r. */
    fun installApk(file: File, remotePath: String = "/data/local/tmp/clean-home.apk") {
        pushFile(file, remotePath)
        val output = shell("pm install -r $remotePath").trim()
        try {
            shell("rm -f $remotePath")
        } catch (_: Exception) {
        }
        val lower = output.lowercase()
        if (!lower.contains("success") || lower.contains("failure")) {
            throw IllegalStateException("The TV refused the install: ${output.lines().lastOrNull { it.isNotBlank() } ?: "no answer"}")
        }
    }

    fun close() {
        val conn = dadb
        dadb = null
        try {
            conn?.close()
        } catch (_: Exception) {
        }
    }
}
