package com.boardsettings.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private class Entry(
        val section: String,
        val title: String,
        val subtitle: String,
        val action: () -> Unit
    )

    private val entries = ArrayList<Entry>()
    private lateinit var listBox: LinearLayout
    private lateinit var status: TextView
    private lateinit var writeNote: TextView
    private lateinit var brightnessText: TextView
    private lateinit var brightnessBar: SeekBar
    private lateinit var timeoutBtn: Button

    private val timeoutMs = intArrayOf(15000, 30000, 60000, 120000, 300000, 600000, 1800000)
    private val timeoutNames = arrayOf(
        "15 seconds", "30 seconds", "1 minute", "2 minutes", "5 minutes", "10 minutes", "30 minutes"
    )

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildEntries()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        setContentView(ScrollView(this).apply { addView(root) })

        root.addView(label("Board Settings", 26f))
        status = label("", 14f)
        root.addView(status)

        root.addView(EditText(this).apply {
            hint = "Search settings"
            setSingleLine()
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { render(s?.toString() ?: "") }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        })

        // ---- quick controls ----
        root.addView(sectionTitle("Quick controls"))
        root.addView(volumeRow("Media volume", AudioManager.STREAM_MUSIC))
        root.addView(volumeRow("Ring volume", AudioManager.STREAM_RING))
        root.addView(volumeRow("Alarm volume", AudioManager.STREAM_ALARM))

        brightnessText = label("", 15f)
        root.addView(brightnessText)
        brightnessBar = SeekBar(this).apply {
            max = 254
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser || !canWrite()) return
                    val v = p + 1
                    try {
                        Settings.System.putInt(
                            contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                        )
                        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, v)
                    } catch (e: Exception) {
                    }
                    brightnessText.text = "Brightness: ${v * 100 / 255}%"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {
                    if (!canWrite()) askWritePermission()
                }
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        root.addView(brightnessBar)

        timeoutBtn = Button(this).apply {
            isAllCaps = false
            setOnClickListener { pickTimeout() }
        }
        root.addView(timeoutBtn)

        writeNote = label("", 12f)
        root.addView(writeNote)

        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox)
        render("")
    }

    override fun onResume() {
        super.onResume()
        val found = packageManager.resolveActivity(Intent("android.settings.SETTINGS"), 0) != null
        status.text = if (found)
            "System Settings app: FOUND. The pages below will open it."
        else
            "System Settings app: NOT FOUND. System pages may not open on this board."
        refreshQuick()
    }

    // ---------- quick controls helpers ----------

    private fun canWrite(): Boolean = Settings.System.canWrite(this)

    private fun askWritePermission() {
        Toast.makeText(this, "Allow 'Modify system settings' for Board Settings", Toast.LENGTH_LONG).show()
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            openSystem("android.settings.SETTINGS")
        }
    }

    private fun refreshQuick() {
        val b = try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        } catch (e: Exception) {
            128
        }
        brightnessBar.progress = (b - 1).coerceIn(0, 254)
        brightnessText.text = "Brightness: ${b * 100 / 255}%"

        val t = try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT)
        } catch (e: Exception) {
            60000
        }
        timeoutBtn.text = "Screen timeout: " + timeoutLabel(t)

        writeNote.text = if (canWrite()) ""
        else "Tap Brightness or Screen timeout once and allow 'Modify system settings'."
    }

    private fun timeoutLabel(ms: Int): String {
        val i = timeoutMs.indexOf(ms)
        return if (i >= 0) timeoutNames[i] else "${ms / 1000} seconds"
    }

    private fun pickTimeout() {
        if (!canWrite()) {
            askWritePermission()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Screen timeout")
            .setItems(timeoutNames) { _, i ->
                try {
                    Settings.System.putInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, timeoutMs[i])
                } catch (e: Exception) {
                }
                refreshQuick()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun volumeRow(name: String, stream: Int): View {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tv = label("", 15f)
        val bar = SeekBar(this)
        bar.max = am.getStreamMaxVolume(stream)
        bar.progress = am.getStreamVolume(stream)
        tv.text = "$name: ${bar.progress}/${bar.max}"
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (!fromUser) return
                try {
                    am.setStreamVolume(stream, p, 0)
                } catch (e: Exception) {
                }
                tv.text = "$name: $p/${bar.max}"
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(tv)
        box.addView(bar)
        return box
    }

    // ---------- the settings list ----------

    private fun sys(section: String, title: String, subtitle: String, action: String) {
        entries.add(Entry(section, title, subtitle) { openSystem(action) })
    }

    private fun buildEntries() {
        val net = "Network & internet"
        sys(net, "Wi-Fi", "Connect to networks", "android.settings.WIFI_SETTINGS")
        sys(net, "Network & internet", "Mobile network, hotspot", "android.settings.WIRELESS_SETTINGS")
        sys(net, "Airplane mode", "Turn wireless off", "android.settings.AIRPLANE_MODE_SETTINGS")
        sys(net, "VPN", "Virtual private networks", "android.settings.VPN_SETTINGS")

        val dev = "Connected devices"
        sys(dev, "Bluetooth", "Pair your remote and devices", "android.settings.BLUETOOTH_SETTINGS")
        sys(dev, "Cast", "Screen mirroring", "android.settings.CAST_SETTINGS")
        sys(dev, "NFC", "Near field communication", "android.settings.NFC_SETTINGS")
        sys(dev, "Printing", "Print services", "android.settings.ACTION_PRINT_SETTINGS")

        val ds = "Display & sound"
        sys(ds, "Display", "Brightness, screen timeout, font size", "android.settings.DISPLAY_SETTINGS")
        sys(ds, "Sound", "Volume, ringtone, notification sound", "android.settings.SOUND_SETTINGS")

        val apps = "Apps & storage"
        sys(apps, "All apps", "See, stop or uninstall apps", "android.settings.MANAGE_ALL_APPLICATIONS_SETTINGS")
        sys(apps, "Default apps", "Browser, launcher, keyboard", "android.settings.MANAGE_DEFAULT_APPS_SETTINGS")
        sys(apps, "Storage", "Free space and files", "android.settings.INTERNAL_STORAGE_SETTINGS")
        sys(apps, "Battery saver", "Power settings", "android.settings.BATTERY_SAVER_SETTINGS")

        val sec = "Privacy & security"
        sys(sec, "Location", "Location services", "android.settings.LOCATION_SOURCE_SETTINGS")
        sys(sec, "Security", "Screen lock and security", "android.settings.SECURITY_SETTINGS")
        sys(sec, "Privacy", "Permissions and privacy", "android.settings.PRIVACY_SETTINGS")

        val system = "System"
        sys(system, "Date & time", "Time zone, clock", "android.settings.DATE_SETTINGS")
        sys(system, "Language", "Language and region", "android.settings.LOCALE_SETTINGS")
        sys(system, "On-screen keyboards", "Enable and choose keyboards", "android.settings.INPUT_METHOD_SETTINGS")
        sys(system, "Physical keyboard", "Remote and keyboard options", "android.settings.HARD_KEYBOARD_SETTINGS")
        sys(system, "Accessibility", "Accessibility services", "android.settings.ACCESSIBILITY_SETTINGS")
        sys(system, "Accounts & sync", "Accounts on this board", "android.settings.SYNC_SETTINGS")
        sys(system, "System update", "Check for updates", "android.settings.SYSTEM_UPDATE_SETTINGS")
        sys(system, "Developer options", "For advanced users", "android.settings.APPLICATION_DEVELOPMENT_SETTINGS")
        sys(system, "Device info", "System information", "android.settings.DEVICE_INFO_SETTINGS")
        sys(system, "Open full system Settings", "Main Settings app", "android.settings.SETTINGS")

        entries.add(Entry("This board", "About this board", "Model, Android version, screen size") {
            showAbout()
        })
    }

    private fun openSystem(action: String) {
        try {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: Exception) {
        }
        try {
            startActivity(Intent("android.settings.SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: Exception) {
        }
        val launch = packageManager.getLaunchIntentForPackage("com.android.settings")
        if (launch != null) {
            startActivity(launch)
        } else {
            Toast.makeText(this, "This page is not available on this board", Toast.LENGTH_LONG).show()
        }
    }

    private fun showAbout() {
        val dm = resources.displayMetrics
        val info = "Model: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
                "Build: ${Build.DISPLAY}\n" +
                "Screen: ${dm.widthPixels} x ${dm.heightPixels} px, ${dm.densityDpi} dpi"
        AlertDialog.Builder(this)
            .setTitle("About this board")
            .setMessage(info)
            .setPositiveButton("OK", null)
            .show()
    }

    // ---------- drawing ----------

    private fun render(query: String) {
        listBox.removeAllViews()
        val q = query.trim().lowercase()
        var lastSection = ""
        var count = 0
        for (e in entries) {
            val hay = (e.title + " " + e.subtitle + " " + e.section).lowercase()
            if (q.isNotEmpty() && !hay.contains(q)) continue
            if (e.section != lastSection) {
                listBox.addView(sectionTitle(e.section))
                lastSection = e.section
            }
            listBox.addView(row(e))
            count++
        }
        if (count == 0) listBox.addView(label("\nNo results", 15f))
    }

    private fun row(e: Entry): View = Button(this).apply {
        text = e.title + "\n" + e.subtitle
        isAllCaps = false
        textSize = 16f
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        minimumHeight = dp(64)
        setOnClickListener { e.action() }
    }

    private fun sectionTitle(t: String) = TextView(this).apply {
        text = t
        textSize = 14f
        setTextColor(0xFF1565C0.toInt())
        setPadding(dp(4), dp(18), 0, dp(4))
    }

    private fun label(t: String, size: Float) = TextView(this).apply {
        text = t
        textSize = size
    }
}
