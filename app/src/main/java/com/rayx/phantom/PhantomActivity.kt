package com.rayx.phantom

import com.rayx.BuildConfig
import com.rayx.RayXThemeTokens

import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.role.RoleManager
import android.Manifest
import android.content.Intent
import android.provider.ContactsContract
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.content.pm.PackageManager
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.text.InputType
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

class PhantomActivity : Activity() {
    private lateinit var statusText: TextView
    private lateinit var statusDetail: TextView
    private lateinit var requestButton: Button
    private lateinit var versionStatus: TextView
    private lateinit var updateButton: Button
    private lateinit var updateProgress: ProgressBar
    private lateinit var updateProgressText: TextView
    private lateinit var ghostStatus: TextView
    private lateinit var ghostButton: Button
    private lateinit var destinationText: TextView
    private lateinit var destinationButton: Button
    private lateinit var forwardingSetupButton: Button
    private lateinit var dndSetupButton: Button
    private lateinit var dndToggleButton: Button
    private lateinit var dndStatusText: TextView
    private lateinit var settingsRoleStatus: TextView
    private lateinit var settingsRoleButton: Button
    private lateinit var networkInfoText: TextView
    private lateinit var networkSpeedText: TextView
    private var networkPermissionPromptShown = false
    private val networkHandler = Handler(Looper.getMainLooper())
    private var previousNetworkRx = -1L
    private var previousNetworkTx = -1L
    private var previousNetworkSampleTime = 0L
    private val networkMonitor = object : Runnable {
        override fun run() {
            if (activePage != "Network") return
            refreshNetworkInfo()
            updateNetworkSpeed()
            networkHandler.postDelayed(this, 1000L)
        }
    }
    private lateinit var pageHost: FrameLayout
    private lateinit var navigation: LinearLayout
    private var activePage = "Home"

    private var background = RayXThemeTokens.DarkThemes.first().background
    private var surface = Color.rgb(27, 24, 39)
    private var primaryText = Color.rgb(246, 247, 249)
    private var secondaryText = Color.rgb(190, 181, 207)
    private var accent = RayXThemeTokens.DarkThemes.first().accent
    private var appliedBackground = Int.MIN_VALUE
    private var appliedAccent = Int.MIN_VALUE

    private fun applyNexoraTheme(): Boolean {
        val prefs = getSharedPreferences("rayx_theme", MODE_PRIVATE)
        val nextBackground = prefs.getInt("background_rgb", RayXThemeTokens.DarkThemes.first().background)
        val nextAccent = prefs.getInt("accent_rgb", RayXThemeTokens.DarkThemes.first().accent)
        val changed = nextBackground != appliedBackground || nextAccent != appliedAccent
        val luminance = 0.2126 * Color.red(nextBackground) +
            0.7152 * Color.green(nextBackground) + 0.0722 * Color.blue(nextBackground)
        val isDark = luminance < 122.4
        background = nextBackground
        accent = nextAccent
        surface = if (isDark) {
            Color.rgb(
                (Color.red(background) * 0.72 + Color.red(accent) * 0.08).toInt().coerceIn(0, 255),
                (Color.green(background) * 0.72 + Color.green(accent) * 0.08).toInt().coerceIn(0, 255),
                (Color.blue(background) * 0.72 + Color.blue(accent) * 0.08).toInt().coerceIn(0, 255)
            )
        } else Color.rgb(255, 255, 255)
        primaryText = if (isDark) Color.rgb(248, 247, 252) else Color.rgb(24, 34, 48)
        secondaryText = if (isDark) Color.rgb(195, 190, 207) else Color.rgb(71, 84, 103)
        appliedBackground = nextBackground
        appliedAccent = nextAccent
        window.statusBarColor = background
        window.navigationBarColor = background
        window.decorView.systemUiVisibility = if (isDark) 0 else
            (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        return changed
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyNexoraTheme()
        buildScreen()
        migrateSetupVerification()
        createNotificationChannel()
        refreshRoleStatus()
        refreshGhostModeUi()
        refreshDestinationUi()
    }

    override fun onResume() {
        super.onResume()
        val themeChanged = applyNexoraTheme()
        if (themeChanged && ::pageHost.isInitialized) {
            val pageToRestore = activePage
            buildScreen()
            showPage(pageToRestore)
        }
        if (::statusText.isInitialized) {
            refreshRoleStatus()
            refreshGhostModeUi()
            refreshDestinationUi()
            refreshSetupUi()
            refreshDndUi()
            if (activePage == "Network") startNetworkMonitor()
        }
    }

    override fun onPause() {
        networkHandler.removeCallbacks(networkMonitor)
        super.onPause()
    }

    private fun buildScreen() {
        val shell = FrameLayout(this).apply { setBackgroundColor(this@PhantomActivity.background) }
        shell.addView(CircuitBackgroundView(this, background, accent), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(10))
        }
        val header = TextView(this).apply {
            text = "PHANTOM"
            textSize = 14f
            letterSpacing = 0.22f
            setTextColor(accent)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(4), dp(5), 0, dp(16))
        }
        layout.addView(header, matchWrap())
        pageHost = FrameLayout(this)
        layout.addView(pageHost, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(5), dp(4), dp(5))
            background = rounded(surface, dp(20))
            elevation = dp(5).toFloat()
        }
        listOf(
            Triple("Home", android.R.drawable.ic_menu_view, "Ghost"),
            Triple("Management", android.R.drawable.ic_menu_directions, "Manage"),
            Triple("DND", android.R.drawable.ic_lock_silent_mode, "DND"),
            Triple("Network", android.R.drawable.ic_menu_compass, "Network"),
            Triple("Settings", android.R.drawable.ic_menu_preferences, "Settings")
        ).forEach { (page, iconRes, caption) ->
            val item = LinearLayout(this).apply {
                tag = page
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(5), dp(2), dp(5))
                isClickable = true
                isFocusable = true
                setOnClickListener { showPage(page) }
            }
            item.addView(ImageView(this).apply {
                if (page == "Home") setImageDrawable(getGhostIconDrawable()) else setImageResource(iconRes)
                setColorFilter(if (activePage == page) accent else secondaryText)
                contentDescription = caption
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dp(23), dp(23)))
            item.addView(TextView(this).apply {
                text = caption
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(if (activePage == page) accent else secondaryText)
                setTypeface(null, if (activePage == page) Typeface.BOLD else Typeface.NORMAL)
                setPadding(0, dp(3), 0, 0)
            }, matchWrap())
            navigation.addView(item, LinearLayout.LayoutParams(0, dp(54), 1f))
        }
        layout.addView(navigation, matchWrap())
        shell.addView(layout, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        setContentView(shell)
        showPage("Home")
    }

    private fun showPage(page: String) {
        activePage = page
        if (::navigation.isInitialized) {
            for (index in 0 until navigation.childCount) {
                val item = navigation.getChildAt(index) as? LinearLayout ?: continue
                val selected = item.tag == page
                (item.getChildAt(0) as? ImageView)?.setColorFilter(if (selected) accent else secondaryText)
                (item.getChildAt(1) as? TextView)?.apply {
                    setTextColor(if (selected) accent else secondaryText)
                    setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                }
                item.background = if (selected) rounded(Color.argb(24, Color.red(accent), Color.green(accent), Color.blue(accent)), dp(12)) else null
            }
        }
        pageHost.removeAllViews()
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(18))
        }
        fun heading(value: String, detail: String? = null) {
            body.addView(TextView(this).apply {
                text = value
                textSize = 26f
                setTextColor(primaryText)
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(2), dp(12), dp(2), dp(5))
            }, matchWrap())
            if (detail != null) body.addView(TextView(this).apply {
                text = detail
                textSize = 13f
                setTextColor(secondaryText)
                setPadding(dp(2), 0, dp(2), dp(16))
            }, matchWrap())
        }
        fun card(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(17), dp(16), dp(17), dp(16))
            background = rounded(surface, dp(17))
        }
        fun label(parent: LinearLayout, value: String, size: Float = 14f) {
            parent.addView(TextView(this).apply {
                text = value
                textSize = size
                setTextColor(secondaryText)
                setLineSpacing(dp(3).toFloat(), 1f)
            }, matchWrap())
        }
        fun action(parent: LinearLayout, value: String, click: () -> Unit): Button {
            val destructive = value.contains("cancel", true) || value.contains("delete", true) ||
                value.contains("remove", true) || value.contains("disable", true)
            val iconRes = when {
                value.contains("contact", true) -> android.R.drawable.ic_menu_myplaces
                value.contains("forward", true) || value.contains("send", true) -> android.R.drawable.ic_menu_directions
                value.contains("check", true) || value.contains("verify", true) -> android.R.drawable.ic_menu_info_details
                value.contains("refresh", true) || value.contains("retry", true) -> android.R.drawable.ic_popup_sync
                value.contains("network", true) || value.contains("wifi", true) -> android.R.drawable.ic_menu_compass
                value.contains("setting", true) || value.contains("permission", true) || value.contains("access", true) -> android.R.drawable.ic_menu_preferences
                value.contains("download", true) || value.contains("install", true) -> android.R.drawable.stat_sys_download
                value.contains("scan", true) || value.contains("detect", true) -> android.R.drawable.ic_menu_search
                value.contains("password", true) -> android.R.drawable.ic_lock_lock
                value.contains("dialler", true) || value.contains("phone", true) -> android.R.drawable.ic_menu_call
                value.contains("enable", true) || value.contains("allow", true) || value.contains("confirm", true) -> android.R.drawable.checkbox_on_background
                else -> android.R.drawable.ic_menu_info_details
            }
            val foreground = if (destructive) Color.rgb(220, 55, 65) else if (isLightColor(accent)) Color.BLACK else Color.WHITE
            val b = Button(this).apply {
                text = value
                isAllCaps = false
                textSize = 12f
                gravity = Gravity.CENTER
                compoundDrawablePadding = dp(5)
                setCompoundDrawablesWithIntrinsicBounds(null, getDrawable(iconRes)?.mutate()?.apply { setTint(foreground) }, null, null)
                setTextColor(foreground)
                background = rounded(if (destructive) Color.argb(28, 220, 55, 65) else accent, dp(13))
                minHeight = dp(64)
                setOnClickListener { click() }
            }
            parent.addView(b, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(66)
            ).apply { topMargin = dp(10) })
            return b
        }
        when (page) {
            "Home" -> {
                heading("GHOST MODE", " ")
                val control = card()
                control.gravity = Gravity.CENTER_HORIZONTAL
                ghostStatus = TextView(this).apply {
                    text = "Checking Ghost Mode status…"
                    visibility = View.GONE
                }
                control.addView(ghostStatus, matchWrap())
                ghostButton = Button(this).apply {
                    text = "GHOST MODE OFF"
                    textSize = 15f
                    isAllCaps = false
                    gravity = Gravity.CENTER
                    compoundDrawablePadding = dp(12)
                    setTextColor(if (isLightColor(accent)) Color.BLACK else Color.WHITE)
                    setCompoundDrawablesWithIntrinsicBounds(null, getGhostIconDrawable(), null, null)
                    background = createGhostButtonBackground(false)
                    elevation = dp(10).toFloat()
                    contentDescription = "Toggle Ghost Mode"
                    setOnClickListener { toggleGhostMode() }
                }
                control.addView(ghostButton, LinearLayout.LayoutParams(dp(224), dp(224)).apply {
                    gravity = Gravity.CENTER
                })
                label(control, "GHOST MODE REQUIRES VERIFIED CALL FORWARDING, CALL BARRING AND ANDROID CALL-SCREENING ACCESS.", 12f)
                body.addView(control, matchWrap())
            }
            "Management" -> {
                heading("Management", "Manage call forwarding and network call restrictions for each detected SIM.")

                val detectedSlots = getDetectedSimSlots()
                if (detectedSlots == null) {
                    val permission = card()
                    label(permission, "SIM detection permission is required before PHANTOM can show SIM-specific controls.", 12f)
                    action(permission, "Allow SIM detection") {
                        requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), REQUEST_SIM_DETECTION_PERMISSION)
                    }
                    body.addView(permission, matchWrap())
                } else if (detectedSlots.isEmpty()) {
                    val empty = card()
                    label(empty, "NO SIM DETECTED", 13f)
                    label(empty, "Insert a SIM card to manage call forwarding or call barring.", 12f)
                    body.addView(empty, matchWrap())
                } else {
                    // CALL FORWARDING
                    heading("Call Forwarding", "Choose a contact, then manage forwarding separately for each detected SIM.")
                    val destination = card()
                    label(destination, "FORWARDING DESTINATION", 11f)
                    val contactRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(8), 0, dp(8))
                    }
                    val contactIcon = ImageView(this).apply {
                        setImageResource(android.R.drawable.ic_menu_myplaces)
                        setColorFilter(accent)
                        contentDescription = "Forwarding contact"
                    }
                    contactRow.addView(contactIcon, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                        marginEnd = dp(12)
                    })
                    destinationText = TextView(this).apply {
                        text = "No contact selected"
                        textSize = 15f
                        setTextColor(primaryText)
                        setPadding(0, dp(4), 0, dp(4))
                    }
                    contactRow.addView(destinationText, LinearLayout.LayoutParams(0, -2, 1f))
                    destination.addView(contactRow, matchWrap())
                    destinationButton = action(destination, "Choose contact") { chooseForwardingContact() }
                    body.addView(destination, matchWrap())

                    val forwardingGrid = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        weightSum = detectedSlots.size.toFloat()
                    }
                    detectedSlots.forEach { sim ->
                        val simCard = card()
                        label(simCard, "SIM $sim", 14f)
                        simCard.addView(createSimActionRow(sim), matchWrap())
                        forwardingGrid.addView(simCard, LinearLayout.LayoutParams(0, -2, 1f).apply {
                            marginEnd = dp(6)
                        })
                    }
                    body.addView(forwardingGrid, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
                    refreshDestinationUi()

                    // CALL BARRING
                    heading("Call Barring", "Check which SIMs are available and manage carrier restrictions.")
                    val detected = card()
                    label(detected, "DETECTED SIM CARDS · ${detectedSlots.size} detected", 11f)
                    detectedSlots.forEach { sim ->
                        val simLine = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(0, dp(5), 0, dp(5))
                        }
                        label(simLine, "SIM $sim", 13f)
                        val active = TextView(this).apply {
                            text = "DETECTED"
                            textSize = 11f
                            setTextColor(accent)
                            setTypeface(null, Typeface.BOLD)
                            gravity = Gravity.END
                        }
                        simLine.addView(active, LinearLayout.LayoutParams(0, -2, 1f))
                        detected.addView(simLine, matchWrap())
                    }
                    body.addView(detected, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

                    heading("Call Restrictions", "Select a restriction to enable, disable or check on a detected SIM.")
                    var selectedBarringSim = detectedSlots.first()
                    val selectedSimLabel = TextView(this).apply {
                        text = "Selected SIM: SIM $selectedBarringSim"
                        textSize = 13f
                        setTextColor(primaryText)
                        setTypeface(null, Typeface.BOLD)
                    }
                    val simPicker = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    detectedSlots.forEach { sim ->
                        val choose = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER
                            setPadding(dp(5), dp(4), dp(5), dp(4))
                            background = rounded(surface, dp(11))
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                selectedBarringSim = sim
                                selectedSimLabel.text = "Selected SIM: SIM $sim"
                                for (i in 0 until simPicker.childCount) {
                                    simPicker.getChildAt(i).alpha = if (simPicker.getChildAt(i) === this) 1f else 0.65f
                                }
                            }
                        }
                        choose.addView(ImageView(this).apply {
                            setImageResource(android.R.drawable.ic_menu_manage)
                            setColorFilter(accent)
                            contentDescription = "SIM $sim"
                        }, LinearLayout.LayoutParams(dp(22), dp(22)))
                        choose.addView(TextView(this).apply {
                            text = "SIM $sim"
                            textSize = 10f
                            setTextColor(primaryText)
                        }, matchWrap())
                        simPicker.addView(choose, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                            marginEnd = dp(6)
                        })
                    }
                    body.addView(selectedSimLabel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
                    body.addView(simPicker, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })

                    val restrictionGrid = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        weightSum = 4f
                    }
                    val restrictions = listOf(
                        Triple(android.R.drawable.ic_menu_call, "Incoming", "35"),
                        Triple(android.R.drawable.ic_menu_send, "Outgoing", "33"),
                        Triple(android.R.drawable.ic_menu_mapmode, "International", "331"),
                        Triple(android.R.drawable.ic_menu_directions, "Roaming", "351")
                    )
                    restrictions.forEach { (iconRes, title, code) ->
                        val item = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER
                            setPadding(dp(3), dp(8), dp(3), dp(8))
                            background = rounded(surface, dp(12)).apply { setStroke(dp(1), accent) }
                            isClickable = true
                            isFocusable = true
                            contentDescription = "$title call restriction"
                            setOnClickListener {
                                AlertDialog.Builder(this@PhantomActivity)
                                    .setTitle(title + " calls · SIM $selectedBarringSim")
                                    .setItems(arrayOf("Enable", "Check status", "Disable")) { _, which ->
                                        val action = when (which) { 0 -> "enable"; 1 -> "check"; else -> "disable" }
                                        requestCallBarring(code, action, selectedBarringSim)
                                    }
                                    .setNegativeButton("Cancel", null)
                                    .show().also { styleDialogButtons(it) }
                            }
                        }
                        item.addView(ImageView(this).apply {
                            setImageResource(iconRes)
                            setColorFilter(accent)
                            contentDescription = title
                        }, LinearLayout.LayoutParams(dp(27), dp(27)).apply { bottomMargin = dp(5) })
                        item.addView(TextView(this).apply {
                            text = title
                            textSize = 10f
                            setTextColor(primaryText)
                            gravity = Gravity.CENTER
                        }, matchWrap())
                        restrictionGrid.addView(item, LinearLayout.LayoutParams(0, dp(86), 1f).apply {
                            marginEnd = dp(6)
                        })
                    }
                    body.addView(restrictionGrid, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
                    val passwordHelpCard = card()
                    label(passwordHelpCard, "CALL-BARRING PASSWORD", 11f)
                    label(passwordHelpCard, "Need the password for this SIM? PHANTOM can guide you through getting it reset by your network or changing it if you already know the current password.", 12f)
                    action(passwordHelpCard, "Get / reset password") {
                        showCallBarringPasswordHelp(selectedBarringSim)
                    }
                    body.addView(passwordHelpCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

                    val checkAllCard = card()
                    action(checkAllCard, "Check all restrictions") {
                        AlertDialog.Builder(this@PhantomActivity)
                            .setTitle("Check restrictions · SIM $selectedBarringSim")
                            .setMessage("PHANTOM must submit each carrier status code separately. The dialler will open for incoming-call barring first. Repeat for outgoing, international and roaming restrictions, and read each carrier response.")
                            .setPositiveButton("Check incoming") { _, _ ->
                                launchCallBarringDialler("35", "check", selectedBarringSim, null)
                            }
                            .setNegativeButton("Cancel", null)
                            .show().also { styleDialogButtons(it) }
                    }
                    body.addView(checkAllCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
                    val note = card()
                    label(note, "CARRIER CONFIRMATION REQUIRED", 11f)
                    label(note, "These are network-level services. PHANTOM opens the dialler with the carrier code; select the correct SIM and submit it. The carrier's response determines whether a restriction is active.", 12f)
                    body.addView(note, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
                }
            }
            "DND" -> {
                heading("DND & Notifications", "Control the phone's system Do Not Disturb mode.")
                val dnd = card()
                dndStatusText = TextView(this).apply {
                    text = "Checking Android DND status…"
                    textSize = 15f
                    setTextColor(primaryText)
                    setTypeface(null, Typeface.BOLD)
                }
                dnd.addView(dndStatusText, matchWrap())
                dndToggleButton = action(dnd, "Turn DND on") { toggleDeviceDnd() }
                dndSetupButton = action(dnd, "Allow Android DND control") { openDndSetup() }
                body.addView(dnd, matchWrap())
                val note = card()
                label(note, "This switch turns your phone’s Android Do Not Disturb mode on or off. Permission is only needed to let PHANTOM operate that Android setting.")
                body.addView(note, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
            }
            "Network" -> {
                heading("Network", "SIM, mobile network and Wi-Fi information.")
                val network = card()
                networkInfoText = TextView(this).apply {
                    text = "Checking network information…"
                    textSize = 13f
                    setTextColor(primaryText)
                    setLineSpacing(dp(5).toFloat(), 1f)
                }
                network.addView(networkInfoText, matchWrap())
                networkSpeedText = TextView(this).apply {
                    text = "Download: —    Upload: —"
                    textSize = 14f
                    setTextColor(accent)
                    setTypeface(null, Typeface.BOLD)
                    setPadding(0, dp(14), 0, dp(4))
                }
                network.addView(networkSpeedText, matchWrap())
                action(network, "Refresh network information") {
                    requestNetworkPermissionsIfNeeded(forcePrompt = true)
                    refreshNetworkInfo()
                }
                body.addView(network, matchWrap())
                val note = card()
                label(note, "SIM phone numbers may be hidden by the carrier or Android. Wi-Fi link speed is the connection rate; live download and upload figures are measured separately.")
                body.addView(note, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
            }
            "Settings" -> {
                heading("Settings", "Access controls and technical information.")
                val settings = card()
                label(settings, "CALL-SCREENING ACCESS")
                settingsRoleStatus = TextView(this).apply {
                    text = "Checking Android role status…"
                    textSize = 14f
                    setTextColor(primaryText)
                    setPadding(0, dp(8), 0, dp(4))
                }
                settings.addView(settingsRoleStatus, matchWrap())
                settingsRoleButton = action(settings, "Turn call-screening access on") {
                    toggleScreeningRoleAccess()
                }
                label(settings, "PHANTOM uses Android's call-screening role to reject cellular calls routed to its service. Android controls removal of this role.")
                body.addView(settings, matchWrap())

                val info = card()
                label(info, "Carrier forwarding status is determined by your mobile operator. Mobile-data continuity during calls depends on device, network and VoLTE support.")
                body.addView(info, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
            }
        }
        scroll.addView(body)
        pageHost.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        for (i in 0 until navigation.childCount) {
            val item = navigation.getChildAt(i) as TextView
            val selected = item.text.toString() == page
            item.setTextColor(if (selected) accent else secondaryText)
            item.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
            item.background = if (selected) rounded(surface, dp(12)) else null
        }
        if (page == "Home") {
            refreshRoleStatus()
            refreshGhostModeUi()
        }
        if (page == "Management") refreshDestinationUi()
        if (page == "DND") {
            refreshSetupUi()
            refreshDndUi()
        }
        if (page == "Network") {
            previousNetworkRx = -1L
            previousNetworkTx = -1L
            requestNetworkPermissionsIfNeeded()
            startNetworkMonitor()
        }
        if (page == "Settings") {
            refreshRoleStatus()
            checkLatestVersion()
        }
    }


    private fun getDetectedSimSlots(): List<Int>? {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        return try {
            SubscriptionManager.from(this).activeSubscriptionInfoList.orEmpty()
                .map { it.simSlotIndex + 1 }
                .filter { it in 1..2 }
                .distinct()
                .sorted()
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun chooseBarringSim(serviceCode: String, action: String) {
        val detectedSlots = getDetectedSimSlots()
        if (detectedSlots == null || detectedSlots.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage(if (detectedSlots == null) "Allow phone-state permission to detect installed SIMs first." else "No active SIM detected.")
                .setPositiveButton("OK", null)
                .show().also { styleDialogButtons(it) }
            return
        }
        val options = detectedSlots.map { "SIM $it" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Choose detected SIM")
            .setItems(options) { _, which ->
                requestCallBarring(serviceCode, action, detectedSlots[which])
            }
            .setNegativeButton("Cancel", null)
            .show().also { styleDialogButtons(it) }
    }

    private fun requestCallBarring(serviceCode: String, action: String, sim: Int) {
        if (action == "check") {
            launchCallBarringDialler(serviceCode, action, sim, null)
            return
        }
        val passwordInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "Carrier call-barring password"
            setSingleLine(true)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
            addView(passwordInput, matchWrap())
            addView(TextView(this@PhantomActivity).apply {
                text = "This password is supplied by your mobile operator. Nexora will use it only to prepare this request and will not save it."
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(0, dp(8), 0, 0)
            }, matchWrap())
        }
        AlertDialog.Builder(this)
            .setTitle(if (action == "enable") "Enable call barring" else "Disable call barring")
            .setMessage("Enter the call-barring password for SIM $sim. Leave it blank only if your carrier says no password is required.")
            .setView(content)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Continue") { _, _ ->
                val password = passwordInput.text?.toString()?.trim().orEmpty()
                launchCallBarringDialler(serviceCode, action, sim, password)
            }
            .show().also { styleDialogButtons(it) }
    }

    private fun showCallBarringPasswordHelp(sim: Int) {
        AlertDialog.Builder(this)
            .setTitle("Call-barring password · SIM $sim")
            .setMessage(
                "The password is controlled by your mobile network and cannot be read from Android or the SIM.\\n\\n" +
                "Forgot it? Contact your network operator and ask them to provide or reset the call-barring password for SIM $sim. They may verify your account first.\\n\\n" +
                "Already know the current password? You can change it using the carrier's call-barring password-change request. Network support and the exact procedure may vary."
            )
            .setPositiveButton("Change known password") { _, _ ->
                showChangeBarringPasswordDialog(sim)
            }
            .setNegativeButton("Close", null)
            .show().also { styleDialogButtons(it) }
    }

    private fun showChangeBarringPasswordDialog(sim: Int) {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }
        val oldPassword = EditText(this).apply {
            hint = "Current password"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val newPassword = EditText(this).apply {
            hint = "New password"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val confirmPassword = EditText(this).apply {
            hint = "Confirm new password"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setSingleLine(true)
        }
        content.addView(oldPassword, matchWrap())
        content.addView(newPassword, matchWrap())
        content.addView(confirmPassword, matchWrap())
        AlertDialog.Builder(this)
            .setTitle("Change barring password · SIM $sim")
            .setMessage("This sends the standard GSM call-barring password-change request. Your carrier must support it.")
            .setView(content)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Open dialler", null)
            .create().apply {
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val oldValue = oldPassword.text?.toString()?.trim().orEmpty()
                        val newValue = newPassword.text?.toString()?.trim().orEmpty()
                        val confirmValue = confirmPassword.text?.toString()?.trim().orEmpty()
                        if (oldValue.isBlank() || newValue.isBlank() || newValue != confirmValue) {
                            AlertDialog.Builder(this@PhantomActivity)
                                .setMessage("Enter the current password and matching new-password fields.")
                                .setPositiveButton("OK", null)
                                .show().also { styleDialogButtons(it) }
                            return@setOnClickListener
                        }
                        val code = "**03*330*$oldValue*$newValue*$newValue#"
                        try {
                            startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", code, null)))
                            dismiss()
                            AlertDialog.Builder(this@PhantomActivity)
                                .setMessage("Dialler opened. Select SIM $sim and submit the request. The carrier confirms whether the password was changed.")
                                .setPositiveButton("OK", null)
                                .show().also { styleDialogButtons(it) }
                        } catch (error: Exception) {
                            AlertDialog.Builder(this@PhantomActivity)
                                .setMessage("Could not open the dialler: " + (error.message ?: "unknown error"))
                                .setPositiveButton("OK", null)
                                .show().also { styleDialogButtons(it) }
                        }
                    }
                }
            }.show().also { styleDialogButtons(it) }
    }

    private fun launchCallBarringDialler(serviceCode: String, action: String, sim: Int, password: String?) {
        if (action != "check" && password.isNullOrBlank()) {
            AlertDialog.Builder(this)
                .setMessage("Enter the call-barring password supplied by your mobile operator. Nexora cannot guess or reset this password.")
                .setPositiveButton("OK", null)
                .show().also { styleDialogButtons(it) }
            return
        }
        val dialString = when (action) {
            "enable" -> "*$serviceCode*$password#"
            "disable" -> "#$serviceCode*$password#"
            else -> "*#$serviceCode#"
        }
        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", dialString, null))
        try {
            startActivity(intent)
            AlertDialog.Builder(this)
                .setTitle("SIM $sim request ready")
                .setMessage("The dialler is open with the carrier code. Confirm SIM $sim, then press Call to submit it. Nexora cannot read the carrier's response automatically, so check the network message before assuming the restriction changed.")
                .setPositiveButton("Got it", null)
                .show().also { styleDialogButtons(it) }
        } catch (error: Exception) {
            AlertDialog.Builder(this)
                .setMessage("Could not open the carrier dialler: " + (error.message ?: "unknown error"))
                .setPositiveButton("OK", null)
                .show().also { styleDialogButtons(it) }
        }
    }

    private fun requestNetworkPermissionsIfNeeded(forcePrompt: Boolean = false) {
        val required = mutableListOf(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_PHONE_NUMBERS,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= 33) required.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        val missing = required.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            networkPermissionPromptShown = false
            refreshNetworkInfo()
            return
        }
        if (networkPermissionPromptShown && !forcePrompt) return
        networkPermissionPromptShown = true
        AlertDialog.Builder(this)
            .setTitle("Network information access")
            .setMessage("PHANTOM needs phone-state and phone-number access to read SIM details, and nearby Wi-Fi/location access to identify the connected Wi-Fi network. You can deny any permission; unavailable details will remain hidden.")
            .setNegativeButton("Not now") { _, _ -> refreshNetworkInfo() }
            .setPositiveButton("Continue") { _, _ ->
                requestPermissions(missing.toTypedArray(), REQUEST_NETWORK_PERMISSIONS)
            }
            .show().also { styleDialogButtons(it) }
    }

    private fun startNetworkMonitor() {
        networkHandler.removeCallbacks(networkMonitor)
        previousNetworkRx = -1L
        previousNetworkTx = -1L
        previousNetworkSampleTime = 0L
        networkHandler.post(networkMonitor)
    }

    private fun refreshNetworkInfo() {
        if (activePage != "Network" || !::networkInfoText.isInitialized) return
        val lines = mutableListOf<String>()
        lines.add("SIM CARDS")
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            try {
                val subscriptions = SubscriptionManager.from(this).activeSubscriptionInfoList.orEmpty()
                if (subscriptions.isEmpty()) {
                    lines.add("No active SIM cards detected.")
                } else {
                    val manager = getSystemService(TelephonyManager::class.java)
                    subscriptions.sortedBy { it.simSlotIndex }.forEach { sub ->
                        val slot = sub.simSlotIndex + 1
                        val carrier = sub.carrierName?.toString()?.takeIf { it.isNotBlank() }
                            ?: sub.displayName?.toString()?.takeIf { it.isNotBlank() }
                            ?: "Unknown carrier"
                        val number = if (checkSelfPermission(Manifest.permission.READ_PHONE_NUMBERS) == PackageManager.PERMISSION_GRANTED) {
                            sub.number?.takeIf { it.isNotBlank() } ?: "Unavailable from carrier/Android"
                        } else "Permission not granted"
                        val perSim = manager.createForSubscriptionId(sub.subscriptionId)
                        val network = networkTypeName(perSim.dataNetworkType)
                        val signal = try {
                            perSim.signalStrength?.level?.let { "$it/4" } ?: "Unavailable"
                        } catch (_: SecurityException) { "Permission restricted" }
                        lines.add("SIM $slot: $carrier")
                        lines.add("  Number: $number")
                        lines.add("  Operator: " + (perSim.networkOperatorName?.takeIf { it.isNotBlank() } ?: carrier))
                        lines.add("  Network: $network")
                        lines.add("  Signal: $signal")
                    }
                }
            } catch (_: SecurityException) {
                lines.add("SIM details require phone-state permission.")
            } catch (error: Exception) {
                lines.add("SIM details unavailable: " + (error.message ?: "system restriction"))
            }
        } else {
            lines.add("Grant phone-state permission to read SIM details.")
        }

        val connectivity = getSystemService(ConnectivityManager::class.java)
        val activeNetwork = connectivity.activeNetwork
        val activeCapabilities = activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
        val wifiConnected = connectivity.allNetworks.any { network ->
            connectivity.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }

        lines.add("")
        lines.add("WI-FI")
        if (wifiConnected) {
            try {
                val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
                val info = wifi.connectionInfo
                val hasLocationPermission =
                    checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                val locationEnabled = if (Build.VERSION.SDK_INT >= 28) {
                    getSystemService(android.location.LocationManager::class.java).isLocationEnabled
                } else {
                    android.provider.Settings.Secure.getInt(
                        contentResolver, android.provider.Settings.Secure.LOCATION_MODE,
                        android.provider.Settings.Secure.LOCATION_MODE_OFF
                    ) != android.provider.Settings.Secure.LOCATION_MODE_OFF
                }
                val ssid = when {
                    !hasLocationPermission -> "Allow Location permission to show the Wi-Fi name"
                    !locationEnabled -> "Turn on Location on your phone to show the Wi-Fi name"
                    else -> info?.ssid?.removeSurrounding("\\\"")?.takeIf {
                        it.isNotBlank() && it != WifiManager.UNKNOWN_SSID && it != "<unknown ssid>"
                    } ?: "Wi-Fi connected; name unavailable from Android"
                }
                lines.add("Connected")
                lines.add("Name: $ssid")
                if (info != null && info.linkSpeed > 0) lines.add("Link speed: ${info.linkSpeed} Mbps")
                if (info != null && info.rssi != -127) lines.add("Signal: ${info.rssi} dBm")
                if (info != null && info.frequency > 0) lines.add("Frequency: ${info.frequency} MHz")
            } catch (_: SecurityException) {
                lines.add("Connected; Wi-Fi details are restricted by Android permissions.")
            } catch (_: Exception) {
                lines.add("Connected; detailed Wi-Fi information unavailable.")
            }
        } else {
            lines.add("Not connected")
        }

        val active = when {
            activeCapabilities == null -> "No active network"
            activeCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            activeCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            activeCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Other network"
        }

        lines.add("")
        lines.add("ACTIVE CONNECTION")
        lines.add(active)
        networkInfoText.text = lines.joinToString("\n")
    }

    private fun updateNetworkSpeed() {
        if (activePage != "Network" || !::networkSpeedText.isInitialized) return
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        val wifiActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val mobileActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val totalRx = TrafficStats.getTotalRxBytes()
        val totalTx = TrafficStats.getTotalTxBytes()
        val mobileRx = TrafficStats.getMobileRxBytes()
        val mobileTx = TrafficStats.getMobileTxBytes()
        if (totalRx < 0L || totalTx < 0L || mobileRx < 0L || mobileTx < 0L) {
            networkSpeedText.text = "Live traffic speed unavailable on this device."
            return
        }
        val rx = if (wifiActive) (totalRx - mobileRx).coerceAtLeast(0L) else if (mobileActive) mobileRx else 0L
        val tx = if (wifiActive) (totalTx - mobileTx).coerceAtLeast(0L) else if (mobileActive) mobileTx else 0L
        val now = SystemClock.elapsedRealtime()
        if (previousNetworkSampleTime > 0L && now > previousNetworkSampleTime &&
            previousNetworkRx >= 0L && previousNetworkTx >= 0L) {
            val seconds = (now - previousNetworkSampleTime) / 1000.0
            val down = ((rx - previousNetworkRx).coerceAtLeast(0L) / seconds / 1024.0)
            val up = ((tx - previousNetworkTx).coerceAtLeast(0L) / seconds / 1024.0)
            val label = if (wifiActive) "Wi-Fi" else if (mobileActive) "Mobile" else "Network"
            networkSpeedText.text = "$label speed  ↓ ${String.format(java.util.Locale.US, "%.1f", down)} KB/s    ↑ ${String.format(java.util.Locale.US, "%.1f", up)} KB/s"
        } else {
            networkSpeedText.text = "Measuring live download and upload speed…"
        }
        previousNetworkRx = rx
        previousNetworkTx = tx
        previousNetworkSampleTime = now
    }

    private fun networkTypeName(type: Int): String = when (type) {
        TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE,
        TelephonyManager.NETWORK_TYPE_CDMA, TelephonyManager.NETWORK_TYPE_1xRTT,
        TelephonyManager.NETWORK_TYPE_IDEN -> "2G"
        TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_EVDO_0,
        TelephonyManager.NETWORK_TYPE_EVDO_A, TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_EVDO_B, TelephonyManager.NETWORK_TYPE_EHRPD,
        TelephonyManager.NETWORK_TYPE_HSPAP -> "3G"
        TelephonyManager.NETWORK_TYPE_LTE -> "4G / LTE"
        TelephonyManager.NETWORK_TYPE_NR -> "5G"
        TelephonyManager.NETWORK_TYPE_UNKNOWN -> "Unknown"
        else -> "Other"
    }

    private fun createSimActionRow(sim: Int): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        fun addAction(label: String, action: String, iconRes: Int, destructive: Boolean = false) {
            val foreground = if (destructive) Color.rgb(220, 55, 65) else primaryText
            val button = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 11f
                gravity = Gravity.CENTER
                compoundDrawablePadding = dp(2)
                setCompoundDrawablesWithIntrinsicBounds(null, getDrawable(iconRes)?.mutate()?.apply { setTint(foreground) }, null, null)
                setTextColor(foreground)
                background = rounded(if (destructive) Color.argb(28, 220, 55, 65) else surface, dp(11))
                setOnClickListener { openForwardingMmi(sim, action) }
            }
            row.addView(button, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(58)
            ).apply { bottomMargin = dp(6) })
        }
        addAction("Set forwarding", "activate", android.R.drawable.ic_menu_directions)
        addAction("Check status", "check", android.R.drawable.ic_menu_info_details)
        addAction("Cancel forwarding", "cancel", android.R.drawable.ic_menu_close_clear_cancel, true)
        return row
    }

    private fun openForwardingMmi(sim: Int, action: String) {
        val destination = getSharedPreferences("phantom_settings", MODE_PRIVATE)
            .getString("forward_destination_number", null)
        if (action == "activate" && destination.isNullOrBlank()) {
            statusDetail.text = "Choose a forwarding contact first."
            return
        }
        if (action == "check") {
            launchGuidedForwarding(sim, "check")
            return
        }
        val dialString = when (action) {
            "activate" -> "*21*" + destination!!.filter { it.isDigit() || it == '+' } + "#"
            else -> "##21#"
        }
        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", dialString, null))
        try {
            startActivity(intent)
            statusDetail.text = "Dialer opened for SIM " + sim + ". Select SIM " + sim + " before sending the carrier request. PHANTOM cannot verify the carrier result automatically."
        } catch (error: Exception) {
            statusDetail.text = "Could not open the phone dialer: " + (error.message ?: "unknown error")
        }
    }

    private fun chooseForwardingContact() {
        val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_PICK_CONTACT)
    }

    private fun refreshDestinationUi() {
        if (!::destinationText.isInitialized) return
        val number = getSharedPreferences("phantom_settings", MODE_PRIVATE)
            .getString("forward_destination_number", null)
        val name = getSharedPreferences("phantom_settings", MODE_PRIVATE)
            .getString("forward_destination_name", null)
        destinationText.text = if (number.isNullOrBlank()) {
            "No contact selected"
        } else {
            (name ?: "Selected contact") + "\\n" + number
        }
    }

    private fun savePickedContact(uri: Uri?) {
        if (uri == null) return
        var name: String? = null
        var number: String? = null
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        try {
            contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    name = cursor.getString(0)
                    number = cursor.getString(1)
                }
            }
        } catch (error: Exception) {
            statusDetail.text = "Could not read the selected contact: " + (error.message ?: "unknown error")
        }
        if (!number.isNullOrBlank()) {
            getSharedPreferences("phantom_settings", MODE_PRIVATE).edit()
                .putString("forward_destination_name", name)
                .putString("forward_destination_number", number)
                .putBoolean("forwarding_sim1_verified", false)
                .putBoolean("forwarding_sim2_verified", false)
                .putBoolean("forwarding_sim1_enabled_by_phantom", false)
                .putBoolean("forwarding_sim2_enabled_by_phantom", false)
                .putBoolean("forwarding_sim2_skipped", false)
                .apply()
            refreshDestinationUi()
            statusDetail.text = "Destination saved. Carrier forwarding has not been configured yet."
        } else {
            statusDetail.text = "No phone number was returned for that contact."
        }
    }

    private fun toggleGhostMode() {
        val roleManager = getSystemService(RoleManager::class.java)
        if (!roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) ||
            !roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
            statusText.text = "Call-screening access required"
            statusDetail.text = "Set up Android call-screening access before activating Ghost Mode."
            requestScreeningRole()
            return
        }
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        if (prefs.getBoolean("ghost_mode_enabled", false)) {
            beginDisableForwardingFlow()
            return
        }
        val destination = prefs.getString("forward_destination_number", null)
        if (destination.isNullOrBlank()) {
            statusDetail.text = "Choose a forwarding contact before activating Ghost Mode."
            chooseForwardingContact()
            return
        }
        if (!isSetupReady()) {
            statusDetail.text = "Verify call forwarding first. Allow Android DND access so Ghost Mode can suppress notification interruptions without changing volume."
            refreshSetupUi()
            return
        }
        requestNotificationPermissionThenEnable()
    }

    private fun launchGuidedForwarding(sim: Int, action: String) {
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        val destination = prefs.getString("forward_destination_number", null)
        if (action == "activate" && destination.isNullOrBlank()) {
            statusDetail.text = "Choose a forwarding contact first."
            return
        }
        val dialString = when (action) {
            "activate" -> "*21*" + destination!!.filter { it.isDigit() || it == '+' } + "#"
            "check" -> "*#21#"
            else -> "##21#"
        }
        prefs.edit().putString("guided_flow_action", action).putInt("guided_flow_sim", sim).apply()
        statusDetail.text = "Choose SIM $sim in the dialler, then press the call button to send the carrier request."
        try {
            startActivityForResult(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", dialString, null)), REQUEST_GUIDED_FORWARDING)
        } catch (error: Exception) {
            statusDetail.text = "Could not open the carrier dialler: " + (error.message ?: "unknown error")
        }
    }

    private fun continueGuidedFlowAfterDialler() {
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        val action = prefs.getString("guided_flow_action", null) ?: return
        val sim = prefs.getInt("guided_flow_sim", 1)
        val title = if (action == "check") "SIM $sim forwarding status" else "SIM $sim carrier confirmation"
        val question = when (action) {
            "activate" -> "Did the carrier confirm that call forwarding was successfully enabled on SIM $sim? Only confirm if the network displayed success."
            "check" -> "Did the carrier status screen show that call forwarding is ACTIVE on SIM $sim and points to your selected destination? Only confirm if you checked the displayed status."
            else -> "Did the carrier confirm that call forwarding was cancelled on SIM $sim?"
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(question)
            .setNegativeButton("No / not active") { _, _ ->
                prefs.edit()
                    .putBoolean("forwarding_sim" + sim + "_enabled_by_phantom", false)
                    .putBoolean("forwarding_sim" + sim + "_verified", false)
                    .remove("guided_flow_action").apply()
                refreshSetupUi()
                statusDetail.text = "SIM $sim forwarding is not verified. It will not count as complete."
            }
            .setPositiveButton("Yes, confirmed") { _, _ ->
                val active = action != "cancel"
                prefs.edit()
                    .putBoolean("forwarding_sim" + sim + "_enabled_by_phantom", active)
                    .putBoolean("forwarding_sim" + sim + "_verified", active)
                    .remove("guided_flow_action").apply()
                if (action == "cancel") {
                    if (sim == 1) continueDisableForSecondSim() else finishGuidedDeactivation()
                } else if (sim == 1) {
                    askToConfigureSecondSim(if (action == "check") "check" else "activate")
                } else {
                    refreshSetupUi()
                    statusDetail.text = "SIM $sim forwarding status verified."
                }
            }
            .show().also { styleDialogButtons(it) }
    }

    private fun askToConfigureSecondSim(nextAction: String = "activate") {
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        AlertDialog.Builder(this)
            .setTitle("Configure SIM 2?")
            .setMessage("Use the same selected contact for SIM 2 as well. If this phone currently has only one SIM, choose Skip.")
            .setNegativeButton("Skip — one SIM") { _, _ ->
                prefs.edit().putBoolean("forwarding_sim2_skipped", true).apply()
                refreshSetupUi()
                statusDetail.text = "SIM 1 forwarding is saved. Verify SIM 2 too, or skip it if this phone has one SIM."
            }
            .setPositiveButton("Configure SIM 2") { _, _ ->
                prefs.edit().putBoolean("forwarding_sim2_skipped", false).apply()
                launchGuidedForwarding(2, nextAction)
            }
            .setCancelable(false)
            .show().also { styleDialogButtons(it) }
    }

    private fun migrateSetupVerification() {
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        if (prefs.getInt("setup_verification_version", 0) < 1) {
            // Previous releases could retain assumed SIM2 skip/forwarding flags.
            // Require a fresh carrier status check instead of treating old flags as proof.
            prefs.edit()
                .putBoolean("forwarding_sim1_enabled_by_phantom", false)
                .putBoolean("forwarding_sim2_enabled_by_phantom", false)
                .putBoolean("forwarding_sim1_verified", false)
                .putBoolean("forwarding_sim2_verified", false)
                .putBoolean("forwarding_sim2_skipped", false)
                .putInt("setup_verification_version", 1)
                .apply()
        }
    }

    private fun openDndSetup() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.isNotificationPolicyAccessGranted) {
            refreshSetupUi()
            refreshDndUi()
            return
        }
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        } catch (_: Exception) {
            AlertDialog.Builder(this)
                .setMessage("Open Android Settings and grant PHANTOM notification-policy access.")
                .setPositiveButton("OK", null)
                .show().also { styleDialogButtons(it) }
        }
    }

    private fun toggleDeviceDnd() {
        val nm = getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            AlertDialog.Builder(this)
                .setTitle("DND access required")
                .setMessage("Android requires notification-policy access before PHANTOM can switch the phone's Do Not Disturb mode.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Open settings") { _, _ -> openDndSetup() }
                .show().also { styleDialogButtons(it) }
            return
        }
        if (getSharedPreferences("phantom_settings", MODE_PRIVATE)
                .getBoolean("ghost_mode_enabled", false)) {
            AlertDialog.Builder(this)
                .setMessage("Ghost Mode is currently managing Do Not Disturb. Turn Ghost Mode off before changing DND manually.")
                .setPositiveButton("OK", null)
                .show().also { styleDialogButtons(it) }
            return
        }
        val currentlyOn = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        try {
            if (currentlyOn) {
                restorePhantomDndIfNeeded()
            } else {
                saveDndStateIfNeeded(nm)
                applyPhantomQuietPolicy(nm)
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            }
            refreshDndUi()
        } catch (_: SecurityException) {
            AlertDialog.Builder(this)
                .setMessage("Android did not allow PHANTOM to change Do Not Disturb. Check notification-policy access in Settings.")
                .setPositiveButton("OK", null)
                .show().also { styleDialogButtons(it) }
        }
    }

    private fun refreshDndUi() {
        if (!::dndStatusText.isInitialized || !::dndToggleButton.isInitialized) return
        val nm = getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            dndStatusText.text = "Android DND control is not allowed yet. Allow PHANTOM to control your phone’s DND setting."
            dndToggleButton.text = "Turn Android DND on"
            return
        }
        val on = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        dndStatusText.text = if (on) "Phone Do Not Disturb is ON" else "Phone Do Not Disturb is OFF"
        dndToggleButton.text = if (on) "Turn DND off" else "Turn DND on"
    }

    private fun finishGuidedActivation() {
        refreshSetupUi()
        statusDetail.text = "Call forwarding setup saved. Ghost Mode unlocks once forwarding is verified and call-screening access is granted."
    }

    private fun requestNotificationPermissionThenEnable() {
        val nm = getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            AlertDialog.Builder(this)
                .setTitle("Allow notification control")
                .setMessage("Ghost Mode uses Android DND to suppress notification and call interruptions. Media playback and alarms remain allowed; PHANTOM never changes volume levels or volume-button behaviour.")
                .setNegativeButton("Not now", null)
                .setPositiveButton("Open settings") { _, _ -> openDndSetup() }
                .show().also { styleDialogButtons(it) }
            return
        }
        restorePhantomDndIfNeeded()
        if (!enableGhostModeDnd()) return
        setGhostModeEnabled(true)
        statusDetail.text = "Ghost Mode is active. Notification and call interruptions are suppressed. Media playback and alarms remain allowed; volume levels are unchanged."
    }

    private fun saveDndStateIfNeeded(nm: NotificationManager) {
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        if (prefs.getBoolean("dnd_changed_by_phantom", false)) return
        val previous = nm.notificationPolicy
        prefs.edit()
            .putInt("previous_dnd_categories", previous.priorityCategories)
            .putInt("previous_dnd_call_senders", previous.priorityCallSenders)
            .putInt("previous_dnd_message_senders", previous.priorityMessageSenders)
            .putInt("previous_dnd_suppressed_effects", previous.suppressedVisualEffects)
            .putInt("previous_dnd_filter", nm.currentInterruptionFilter)
            .putBoolean("dnd_changed_by_phantom", true)
            .commit()
    }

    private fun applyPhantomQuietPolicy(nm: NotificationManager) {
        val suppressedVisuals =
            NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK or
            NotificationManager.Policy.SUPPRESSED_EFFECT_FULL_SCREEN_INTENT
        val allowedCategories =
            NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA or
            NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS or
            NotificationManager.Policy.PRIORITY_CATEGORY_SYSTEM
        // Keep media, alarms and system sounds allowed. DND suppresses notification/call interruptions.
        // No AudioManager calls or volume writes are made by PHANTOM.
        nm.notificationPolicy = NotificationManager.Policy(allowedCategories, 0, 0, suppressedVisuals)
    }

    private fun enableGhostModeDnd(): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        saveDndStateIfNeeded(nm)
        return try {
            applyPhantomQuietPolicy(nm)
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            refreshDndUi()
            true
        } catch (_: SecurityException) {
            restorePhantomDndIfNeeded()
            statusDetail.text = "Android did not allow Ghost Mode to enable notification suppression. Check DND access and try again."
            false
        }
    }

    private fun restorePhantomDndIfNeeded() {
        val nm = getSystemService(NotificationManager::class.java)
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        if (!prefs.getBoolean("dnd_changed_by_phantom", false) || !nm.isNotificationPolicyAccessGranted) return
        try {
            val oldPolicy = NotificationManager.Policy(
                prefs.getInt("previous_dnd_categories", 0),
                prefs.getInt("previous_dnd_call_senders", 0),
                prefs.getInt("previous_dnd_message_senders", 0),
                prefs.getInt("previous_dnd_suppressed_effects", 0)
            )
            nm.notificationPolicy = oldPolicy
            nm.setInterruptionFilter(
                prefs.getInt("previous_dnd_filter", NotificationManager.INTERRUPTION_FILTER_ALL)
            )
            prefs.edit().putBoolean("dnd_changed_by_phantom", false).apply()
        } catch (_: SecurityException) {
            // Keep the recovery flag so the saved DND state can be restored later.
        }
    }

    private fun beginDisableForwardingFlow() {
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        if (prefs.getBoolean("forwarding_sim1_enabled_by_phantom", false)) {
            AlertDialog.Builder(this).setTitle("Turn off Ghost Mode")
                .setMessage("PHANTOM will open the carrier dialler to cancel the forwarding it enabled on SIM 1. Confirm the correct SIM before sending the cancellation code.")
                .setNegativeButton("Keep Ghost Mode on", null)
                .setPositiveButton("Cancel SIM 1 forwarding") { _, _ -> launchGuidedForwarding(1, "cancel") }.show().also { styleDialogButtons(it) }
        } else if (prefs.getBoolean("forwarding_sim2_enabled_by_phantom", false)) {
            promptCancelSecondSim()
        } else {
            AlertDialog.Builder(this).setTitle("No PHANTOM forwarding record")
                .setMessage("PHANTOM has no confirmed forwarding setup to cancel. Any forwarding enabled manually may remain active. Turn off call protection and Do Not Disturb anyway?")
                .setNegativeButton("Keep active", null)
                .setPositiveButton("Turn off Ghost Mode") { _, _ -> finishGuidedDeactivation() }.show().also { styleDialogButtons(it) }
        }
    }

    private fun continueDisableForSecondSim() {
        if (getSharedPreferences("phantom_settings", MODE_PRIVATE).getBoolean("forwarding_sim2_enabled_by_phantom", false)) promptCancelSecondSim()
        else finishGuidedDeactivation()
    }

    private fun promptCancelSecondSim() {
        AlertDialog.Builder(this).setTitle("Cancel SIM 2 forwarding?")
            .setMessage("PHANTOM previously enabled forwarding on SIM 2. Cancel it now as well?")
            .setNegativeButton("Leave SIM 2 forwarding on") { _, _ -> statusDetail.text = "SIM 2 forwarding may remain active. Ghost Mode stays on until you cancel it." }
            .setPositiveButton("Cancel SIM 2") { _, _ -> launchGuidedForwarding(2, "cancel") }.show().also { styleDialogButtons(it) }
    }

    private fun finishGuidedDeactivation() {
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        restorePhantomDndIfNeeded()
        prefs.edit()
            .putBoolean("forwarding_sim1_enabled_by_phantom", false)
            .putBoolean("forwarding_sim2_enabled_by_phantom", false)
            .putBoolean("forwarding_sim2_skipped", false).apply()
        setGhostModeEnabled(false)
        statusDetail.text = "Ghost Mode is off. Your previous Android DND policy has been restored; volume levels were never changed."
    }

    private fun setGhostModeEnabled(enabled: Boolean) {
        getSharedPreferences("phantom_settings", MODE_PRIVATE).edit().putBoolean("ghost_mode_enabled", enabled).commit()
        if (enabled) showGhostModeNotification() else getSystemService(NotificationManager::class.java).cancel(GHOST_NOTIFICATION_ID)
        refreshGhostModeUi()
    }

    private fun refreshGhostModeUi() {
        if (!::ghostStatus.isInitialized || !::ghostButton.isInitialized) return
        val roleManager = getSystemService(RoleManager::class.java)
        val roleHeld = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
            roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        var enabled = prefs.getBoolean("ghost_mode_enabled", false)
        if (!roleHeld && enabled) {
            restorePhantomDndIfNeeded()
            prefs.edit().putBoolean("ghost_mode_enabled", false).commit()
            getSystemService(NotificationManager::class.java).cancel(GHOST_NOTIFICATION_ID)
            enabled = false
        } else if (enabled &&
            getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted &&
            !prefs.getBoolean("dnd_changed_by_phantom", false)) {
            // Re-apply notification suppression after upgrading from a build where
            // Ghost Mode did not manage DND.
            enableGhostModeDnd()
        }
        val hasDestination = !prefs.getString("forward_destination_number", null).isNullOrBlank()
        ghostStatus.text = when {
            enabled && hasDestination -> "●  GHOST MODE ACTIVE · NOTIFICATION DND ON"
            enabled -> "●  CALL PROTECTION ACTIVE · SELECT A DESTINATION"
            !roleHeld -> "Call-screening access is required first"
            else -> "○  Ghost Mode is off"
        }
        refreshSetupUi()
        if (enabled) showGhostModeNotification()
    }

    private fun isForwardingReady(prefs: android.content.SharedPreferences): Boolean {
        val sim1Verified = prefs.getBoolean("forwarding_sim1_verified", false) &&
            prefs.getBoolean("forwarding_sim1_enabled_by_phantom", false)
        val sim2Verified = prefs.getBoolean("forwarding_sim2_verified", false) &&
            prefs.getBoolean("forwarding_sim2_enabled_by_phantom", false)
        val skippedSim2 = prefs.getBoolean("forwarding_sim2_skipped", false)
        return !prefs.getString("forward_destination_number", null).isNullOrBlank() &&
            sim1Verified && (sim2Verified || skippedSim2)
    }

    private fun isSetupReady(): Boolean {
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        val role = getSystemService(RoleManager::class.java)
        return isForwardingReady(prefs) &&
            role.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
            role.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    }

    private fun refreshSetupUi() {
        val prefs = getSharedPreferences("phantom_settings", MODE_PRIVATE)
        val forwardingDone = isForwardingReady(prefs)
        val dndDone = getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        if (::forwardingSetupButton.isInitialized) {
            forwardingSetupButton.text = if (forwardingDone) "Call forwarding verified" else "Verify call forwarding status"
            forwardingSetupButton.isEnabled = true
            forwardingSetupButton.alpha = 1f
        }
        if (::dndSetupButton.isInitialized) {
            dndSetupButton.text = if (dndDone) "Android DND control allowed" else "Allow Android DND control"
            dndSetupButton.isEnabled = true
            dndSetupButton.alpha = 1f
        }
        refreshDndUi()
        if (::ghostButton.isInitialized) {
            val enabled = prefs.getBoolean("ghost_mode_enabled", false)
            val ready = isSetupReady()
            ghostButton.isEnabled = enabled || ready
            ghostButton.alpha = if (enabled || ready) 1f else 0.55f
            ghostButton.text = if (enabled) "GHOST MODE ON" else "GHOST MODE OFF"
            ghostButton.setTextColor(if (isLightColor(accent)) Color.BLACK else Color.WHITE)
            ghostButton.setCompoundDrawablesWithIntrinsicBounds(null, getGhostIconDrawable(), null, null)
            ghostButton.background = createGhostButtonBackground(enabled)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                GHOST_CHANNEL_ID, "Ghost Mode", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent status while PHANTOM Ghost Mode is active"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun showGhostModeNotification() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, PhantomActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, GHOST_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder.setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle("PHANTOM · Ghost Mode active")
            .setContentText("Call forwarding is configured; notification pop-ups are suppressed")
            .setContentIntent(openApp)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
        getSystemService(NotificationManager::class.java).notify(GHOST_NOTIFICATION_ID, notification)
    }

    @Deprecated("Deprecated by Android")
    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTIFICATION_PERMISSION) {
            ghostStatus.text = "Ghost Mode does not require notification permission. Call protection works without changing DND or volume."
        } else if (requestCode == REQUEST_NETWORK_PERMISSIONS) {
            networkPermissionPromptShown = false
            refreshNetworkInfo()
        } else if (requestCode == REQUEST_SIM_DETECTION_PERMISSION) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                showPage(activePage)
            } else {
                AlertDialog.Builder(this)
                    .setMessage("Without phone-state permission Nexora cannot safely determine which SIM slots are active, so SIM-specific controls stay hidden.")
                    .setPositiveButton("OK", null)
                    .show().also { styleDialogButtons(it) }
            }
        }
    }

    private fun checkLatestVersion() {
        if (!::versionStatus.isInitialized || !::updateButton.isInitialized) return
        updateButton.isEnabled = false
        if (::updateProgress.isInitialized) {
            updateProgress.visibility = View.GONE
            updateProgressText.visibility = View.GONE
        }
        versionStatus.text = "Latest available version: Checking…"
        UpdateManager.check(this) { result ->
            runOnUiThread {
                updateButton.isEnabled = true
                when (result) {
                    is UpdateManager.Result.Available -> {
                        versionStatus.text = "Latest available version: " + result.release.version
                        updateButton.text = "Install version " + result.release.version
                        updateButton.setOnClickListener {
                            UpdateManager.prompt(
                                this,
                                result.release,
                                onDownloadStarted = {
                                    updateProgress.visibility = View.VISIBLE
                                    updateProgressText.visibility = View.VISIBLE
                                    updateProgress.progress = 0
                                    updateProgress.isIndeterminate = true
                                    updateProgressText.text = "Connecting to download server…"
                                    updateButton.isEnabled = false
                                },
                                onProgress = { downloaded, total ->
                                    updateProgress.visibility = View.VISIBLE
                                    updateProgressText.visibility = View.VISIBLE
                                    if (total > 0L) {
                                        updateProgress.isIndeterminate = false
                                        updateProgress.progress = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                        val downloadedMb = downloaded / (1024.0 * 1024.0)
                                        val totalMb = total / (1024.0 * 1024.0)
                                        updateProgressText.text = "Downloading update… ${updateProgress.progress}%  (${String.format(java.util.Locale.US, "%.1f", downloadedMb)} / ${String.format(java.util.Locale.US, "%.1f", totalMb)} MB)"
                                    } else {
                                        updateProgress.isIndeterminate = true
                                        updateProgressText.text = "Downloading update… ${downloaded / (1024 * 1024)} MB"
                                    }
                                },
                                onDownloadComplete = {
                                    updateProgress.isIndeterminate = false
                                    updateProgress.progress = 100
                                    updateProgressText.text = "Download complete. Opening Android installer…"
                                    updateButton.isEnabled = true
                                },
                                onError = { message ->
                                    updateButton.isEnabled = true
                                    updateProgress.isIndeterminate = false
                                    updateProgressText.text = "Update download failed: $message"
                                }
                            )
                        }
                    }
                    UpdateManager.Result.Current -> {
                        versionStatus.text = "Latest available version: " + BuildConfig.VERSION_NAME + " (up to date)"
                        updateButton.text = "Check for updates"
                        updateButton.setOnClickListener { checkLatestVersion() }
                    }
                    is UpdateManager.Result.Failed -> {
                        versionStatus.text = "Update check unavailable. " + result.reason
                        updateButton.text = "Try again"
                        updateButton.setOnClickListener { checkLatestVersion() }
                    }
                }
            }
        }
    }

    private fun toggleScreeningRoleAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            refreshRoleStatus()
            return
        }
        val manager = getSystemService(RoleManager::class.java)
        if (!manager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
            refreshRoleStatus()
            return
        }
        if (!manager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
            requestScreeningRole()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Turn call-screening access off")
            .setMessage("Android does not let PHANTOM silently remove its own call-screening role. Open Android's default-app settings and select another call-screening app or system option to revoke PHANTOM's access. Ghost Mode will stop when the role is removed.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Open Android settings") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            }
            .show().also { styleDialogButtons(it) }
    }

    private fun requestScreeningRole() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            statusText.text = "Not supported on this Android version"
            statusDetail.text = "PHANTOM requires Android 10 or newer."
            return
        }
        val manager = getSystemService(RoleManager::class.java)
        if (!manager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
            statusText.text = "Not available on this device"
            statusDetail.text = "Your Android version does not offer the call-screening role."
            return
        }
        if (manager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
            refreshRoleStatus()
            return
        }
        @Suppress("DEPRECATION")
        startActivityForResult(
            manager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING),
            REQUEST_CALL_SCREENING_ROLE
        )
    }

    private fun refreshRoleStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            statusText.text = "Not supported"
            statusDetail.text = "Android 10 or newer is required."
            requestButton.isEnabled = false
            return
        }
        val manager = getSystemService(RoleManager::class.java)
        val available = manager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)
        val held = available && manager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        if (::statusText.isInitialized && ::statusDetail.isInitialized && ::requestButton.isInitialized) {
            statusText.text = if (held) "Permission granted" else "Permission not set up"
            statusDetail.text = if (held) {
                "Android has assigned the call-screening role to PHANTOM."
            } else {
                "Tap below to open Android's permission screen."
            }
            requestButton.text = if (held) "Call-screening access granted" else "Set up call screening"
            requestButton.isEnabled = !held && available
            requestButton.alpha = if (requestButton.isEnabled) 1f else 0.65f
        }
        if (::settingsRoleStatus.isInitialized && ::settingsRoleButton.isInitialized) {
            settingsRoleStatus.text = when {
                !available -> "Call-screening role is not available on this Android device."
                held -> "PHANTOM currently has call-screening access."
                else -> "PHANTOM does not currently have call-screening access."
            }
            settingsRoleButton.text = if (held) "Turn call-screening access off" else "Turn call-screening access on"
            settingsRoleButton.isEnabled = available
        }
    }

    @Deprecated("Deprecated by Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CALL_SCREENING_ROLE) refreshRoleStatus()
        if (requestCode == REQUEST_PICK_CONTACT && resultCode == RESULT_OK) savePickedContact(data?.data)
        if (requestCode == REQUEST_GUIDED_FORWARDING) continueGuidedFlowAfterDialler()
    }

    private fun createGhostButtonBackground(enabled: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (enabled) blendThemeColor(accent, surface, 0.30f) else accent)
            setStroke(dp(3), if (enabled) secondaryText else lighten(accent))
        }

    private fun blendThemeColor(foreground: Int, background: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(foreground) * (1f - t) + Color.red(background) * t).toInt(),
            (Color.green(foreground) * (1f - t) + Color.green(background) * t).toInt(),
            (Color.blue(foreground) * (1f - t) + Color.blue(background) * t).toInt()
        )
    }

    private fun styleDialogButtons(dialog: AlertDialog) {
        val slots = intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)
        slots.forEach { which ->
            val button = dialog.getButton(which) ?: return@forEach
            val label = button.text?.toString().orEmpty()
            if (label.isBlank()) return@forEach
            val destructive = label.contains("cancel", true) || label.contains("disable", true) ||
                label.contains("turn off", true) || label.contains("no", true)
            val iconRes = when {
                destructive -> android.R.drawable.ic_menu_close_clear_cancel
                label.contains("setting", true) || label.contains("open", true) -> android.R.drawable.ic_menu_preferences
                label.contains("dial", true) || label.contains("call", true) -> android.R.drawable.ic_menu_call
                label.contains("retry", true) || label.contains("again", true) -> android.R.drawable.ic_popup_sync
                label.contains("later", true) || label.contains("now", true) || label.contains("keep", true) -> android.R.drawable.ic_menu_recent_history
                label.contains("check", true) || label.contains("confirm", true) || label.contains("yes", true) || label.contains("got it", true) -> android.R.drawable.checkbox_on_background
                else -> android.R.drawable.ic_media_play
            }
            val color = if (destructive) Color.rgb(220, 55, 65) else accent
            button.setTextColor(color)
            button.textSize = 11f
            button.gravity = Gravity.CENTER
            button.compoundDrawablePadding = dp(3)
            button.setCompoundDrawablesWithIntrinsicBounds(null, getDrawable(iconRes)?.mutate()?.apply { setTint(color) }, null, null)
            button.minHeight = dp(58)
        }
    }

    private fun getGhostIconDrawable(): android.graphics.drawable.Drawable =
        PhantomGlyphDrawable("ghost", accent, dp(112))

    private fun getGhostArtwork(): android.graphics.drawable.Drawable {
        val drawable = getDrawable(com.rayx.R.drawable.phantom_ghost_badge)
            ?: return android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        drawable.setBounds(0, 0, dp(104), dp(104))
        return drawable
    }

    private fun isLightColor(color: Int): Boolean =
        (0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color)) > 160

    private fun lighten(color: Int): Int = Color.rgb(
        (Color.red(color) + 255) / 2,
        (Color.green(color) + 255) / 2,
        (Color.blue(color) + 255) / 2
    )

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    )

    companion object {
        private const val REQUEST_CALL_SCREENING_ROLE = 1001
        private const val REQUEST_NOTIFICATION_PERMISSION = 1002
        private const val REQUEST_PICK_CONTACT = 1003
        private const val REQUEST_GUIDED_FORWARDING = 1004
        private const val REQUEST_NETWORK_PERMISSIONS = 1005
        private const val REQUEST_SIM_DETECTION_PERMISSION = 1006
        private const val GHOST_NOTIFICATION_ID = 2202
        private const val GHOST_CHANNEL_ID = "phantom_ghost_mode"
    }
}
