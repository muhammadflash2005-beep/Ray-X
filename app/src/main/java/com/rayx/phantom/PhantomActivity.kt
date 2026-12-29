package com.rayx.phantom

import com.rayx.BuildConfig
import com.rayx.R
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
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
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
    private lateinit var forwardingSetupButton: Button
    private lateinit var dndSetupSwitch: Switch
    private lateinit var dndToggleSwitch: Switch
    private lateinit var dndStatusText: TextView
    private lateinit var settingsRoleStatus: TextView
    private lateinit var settingsRoleSwitch: Switch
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
            setPadding(dp(4), dp(6), dp(4), dp(6))
            background = rounded(surface, dp(18))
        }
        listOf("Home", "Management", "DND", "Network", "Settings").forEach { page ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(7), dp(4), dp(7))
                contentDescription = page
                isClickable = true
                isFocusable = true
                setOnClickListener { showPage(page) }
                val icon = ImageView(this@PhantomActivity).apply {
                    setImageDrawable(iconDrawable(PhantomIconCatalog.navigation(page), secondaryText, dp(28)))
                    contentDescription = page
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                addView(icon, LinearLayout.LayoutParams(dp(32), dp(32)))
            }
            navigation.addView(item, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            })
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
            val b = buildActionTile(value, PhantomIconCatalog.action(value), click, 104)
            parent.addView(b, LinearLayout.LayoutParams(dp(112), dp(112)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(10)
            })
            return b
        }
        when (page) {
            "Home" -> {
                val backToNexora = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(20).toFloat()
                        setColor(surface)
                        setStroke(dp(1), blendThemeColor(accent, surface, 0.48f))
                    }
                    isClickable = true
                    isFocusable = true
                    contentDescription = "Back to NEXORA"
                    setOnClickListener { finish() }
                    addView(ImageView(this@PhantomActivity).apply {
                        setImageResource(R.drawable.rayx_icon)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = "NEXORA app icon"
                    }, LinearLayout.LayoutParams(dp(54), dp(54)))
                    addView(TextView(this@PhantomActivity).apply {
                        text = "NEXORA"
                        textSize = 10f
                        letterSpacing = 0.08f
                        setTextColor(primaryText)
                        setTypeface(null, Typeface.BOLD)
                        gravity = Gravity.CENTER
                    }, matchWrap())
                }
                body.addView(backToNexora, LinearLayout.LayoutParams(dp(112), dp(112)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(4)
                })
                heading("GHOST MODE", " ")
                val control = card()
                control.gravity = Gravity.CENTER_HORIZONTAL
                ghostStatus = TextView(this).apply {
                    text = "Checking Ghost Mode status…"
                    visibility = View.GONE
                }
                control.addView(ghostStatus, matchWrap())
                ghostButton = Button(this).apply {
                    text = "OFF"
                    textSize = 23f
                    isAllCaps = false
                    gravity = Gravity.CENTER
                    compoundDrawablePadding = dp(10)
                    setTextColor(if (isLightColor(accent)) Color.BLACK else Color.WHITE)
                    setCompoundDrawablesWithIntrinsicBounds(null, getGhostArtwork(), null, null)
                    background = createGhostButtonBackground(false)
                    elevation = dp(10).toFloat()
                    setOnClickListener { toggleGhostMode() }
                }
                control.addView(ghostButton, LinearLayout.LayoutParams(dp(248), dp(248)).apply {
                    gravity = Gravity.CENTER
                })
                label(control, "GHOST MODE REQUIRES VERIFIED CALL FORWARDING AND ANDROID CALL-SCREENING ACCESS.", 12f)
                body.addView(control, matchWrap())
            }
            "Management" -> {
                heading("Management", "Manage call forwarding for each detected SIM.")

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
                    label(empty, "Insert a SIM card to manage call forwarding.", 12f)
                    body.addView(empty, matchWrap())
                } else {
                    // CALL FORWARDING
                    heading("Call Forwarding", "")
                    val forwardingGrid = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    detectedSlots.forEach { sim ->
                        val simCard = card()
                        val simTitle = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                        }
                        simTitle.addView(ImageView(this).apply {
                            setImageDrawable(iconDrawable(PhantomIconCatalog.SIM, accent, dp(22)))
                            contentDescription = "SIM $sim"
                        }, LinearLayout.LayoutParams(dp(26), dp(26)))
                        label(simTitle, "SIM $sim", 13f)
                        simCard.addView(simTitle, matchWrap())

                        val actionGrid = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                        }
                        val topRow = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER
                        }
                        val bottomRow = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER
                        }
                        val contactTile = buildForwardingTile(
                            "Choose contact", R.drawable.phantom_forward_contact
                        ) { chooseForwardingContact() }
                        destinationText = contactTile.getChildAt(1) as TextView
                        topRow.addView(contactTile, LinearLayout.LayoutParams(0, dp(104), 1f).apply {
                            marginEnd = dp(6)
                            bottomMargin = dp(6)
                        })
                        topRow.addView(buildForwardingTile(
                            "Set", R.drawable.phantom_forward_set
                        ) { openForwardingMmi(sim, "activate") }, LinearLayout.LayoutParams(0, dp(104), 1f).apply {
                            bottomMargin = dp(6)
                        })
                        bottomRow.addView(buildForwardingTile(
                            "Check", R.drawable.phantom_forward_check
                        ) { launchGuidedForwarding(sim, "check") }, LinearLayout.LayoutParams(0, dp(104), 1f).apply {
                            marginEnd = dp(6)
                        })
                        bottomRow.addView(buildForwardingTile(
                            "Cancel", R.drawable.phantom_forward_cancel
                        ) { openForwardingMmi(sim, "cancel") }, LinearLayout.LayoutParams(0, dp(104), 1f))
                        actionGrid.addView(topRow, matchWrap())
                        actionGrid.addView(bottomRow, matchWrap())
                        simCard.addView(actionGrid, LinearLayout.LayoutParams(-1, -2).apply {
                            topMargin = dp(10)
                        })
                        forwardingGrid.addView(simCard, LinearLayout.LayoutParams(-1, -2).apply {
                            bottomMargin = dp(8)
                        })
                    }
                    body.addView(forwardingGrid, LinearLayout.LayoutParams(-1, -2).apply {
                        topMargin = dp(8)
                    })
                    refreshDestinationUi()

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
                    setPadding(0, 0, 0, dp(8))
                }
                dnd.addView(dndStatusText, matchWrap())

                fun addDndSwitchRow(title: String, iconRes: Int, description: String): Switch {
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(12), 0, dp(12))
                    }
                    row.addView(ImageView(this).apply {
                        setImageDrawable(iconDrawable(iconRes, accent, dp(24)))
                        contentDescription = title
                    }, LinearLayout.LayoutParams(dp(30), dp(30)))
                    val labels = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(10), 0, dp(8), 0)
                    }
                    labels.addView(TextView(this).apply {
                        text = title
                        textSize = 14f
                        setTextColor(primaryText)
                        setTypeface(null, Typeface.BOLD)
                    }, matchWrap())
                    labels.addView(TextView(this).apply {
                        text = description
                        textSize = 11f
                        setTextColor(secondaryText)
                    }, matchWrap())
                    row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
                    val control = Switch(this).apply {
                        text = ""
                        showText = false
                        thumbTintList = android.content.res.ColorStateList.valueOf(accent)
                        trackTintList = android.content.res.ColorStateList.valueOf(blendThemeColor(accent, surface, 0.48f))
                    }
                    row.addView(control, LinearLayout.LayoutParams(-2, -2))
                    dnd.addView(row, matchWrap())
                    return control
                }

                dndToggleSwitch = addDndSwitchRow(
                    "Do Not Disturb",
                    PhantomIconCatalog.action("DND mode"),
                    "Suppress notification and call interruptions"
                ).apply {
                    setOnCheckedChangeListener { _, _ -> toggleDeviceDnd() }
                }
                dndSetupSwitch = addDndSwitchRow(
                    "Android DND access",
                    PhantomIconCatalog.action("DND access"),
                    "Allow PHANTOM to control the system setting"
                ).apply {
                    setOnCheckedChangeListener { _, _ -> openDndPermissionSettings() }
                }
                body.addView(dnd, matchWrap())
                val note = card()
                label(note, "The first switch controls Android Do Not Disturb. The second reflects Android's special access permission and opens system settings because only Android can grant or revoke it. PHANTOM does not change ringtone or media volume.")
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
                val screeningRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(10), 0, dp(10))
                }
                screeningRow.addView(ImageView(this).apply {
                    setImageDrawable(iconDrawable(android.R.drawable.ic_lock_lock, accent, dp(26)))
                    contentDescription = "Call-screening access"
                }, LinearLayout.LayoutParams(dp(32), dp(32)))
                val screeningLabels = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), 0, dp(8), 0)
                }
                screeningLabels.addView(TextView(this).apply {
                    text = "Call-screening access"
                    textSize = 14f
                    setTextColor(primaryText)
                    setTypeface(null, Typeface.BOLD)
                }, matchWrap())
                settingsRoleStatus = TextView(this).apply {
                    text = "Checking Android role status…"
                    textSize = 12f
                    setTextColor(secondaryText)
                }
                screeningLabels.addView(settingsRoleStatus, matchWrap())
                screeningRow.addView(screeningLabels, LinearLayout.LayoutParams(0, -2, 1f))
                settingsRoleSwitch = Switch(this).apply {
                    showText = false
                    thumbTintList = android.content.res.ColorStateList.valueOf(accent)
                    trackTintList = android.content.res.ColorStateList.valueOf(blendThemeColor(accent, surface, 0.48f))
                    setOnCheckedChangeListener { _, checked ->
                        val roleManager = getSystemService(RoleManager::class.java)
                        val currentlyGranted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                            roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
                            roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
                        if (checked && !currentlyGranted) {
                            requestScreeningRole()
                        } else if (!checked && currentlyGranted) {
                            toggleScreeningRoleAccess()
                            refreshRoleStatus()
                        }
                    }
                }
                screeningRow.addView(settingsRoleSwitch, LinearLayout.LayoutParams(-2, -2))
                settings.addView(screeningRow, matchWrap())
                label(settings, "PHANTOM uses Android's call-screening role to handle cellular calls. Android requires you to confirm access and controls how it can be revoked.")
                body.addView(settings, matchWrap())

                val info = card()
                label(info, "Carrier forwarding status is determined by your mobile operator. Mobile-data continuity during calls depends on device, network and VoLTE support.")
                body.addView(info, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
            }
        }
        scroll.addView(body)
        pageHost.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        for (i in 0 until navigation.childCount) {
            val item = navigation.getChildAt(i) as LinearLayout
            val destination = item.contentDescription.toString()
            val isCurrent = destination == page
            val icon = item.getChildAt(0) as ImageView
            val tint = if (isCurrent) accent else secondaryText
            icon.setImageDrawable(iconDrawable(
                PhantomIconCatalog.navigation(destination), tint, dp(28)
            ))
            item.background = if (isCurrent) rounded(blendThemeColor(accent, surface, 0.82f), dp(12)) else null
            item.alpha = if (isCurrent) 1f else 0.82f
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
            .show().also { decorateDialogActions(it) }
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

    private fun decorateDialogActions(dialog: AlertDialog) {
        listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL).forEach { which ->
            val button = dialog.getButton(which) ?: return@forEach
            val label = button.text?.toString().orEmpty()
            val icon = PhantomIconCatalog.action(label)
            button.setCompoundDrawablesWithIntrinsicBounds(iconDrawable(icon, accent, dp(18)), null, null, null)
            button.compoundDrawablePadding = dp(7)
            button.minHeight = dp(44)
        }
    }

    private fun buildForwardingTile(
        title: String,
        iconRes: Int,
        onClick: () -> Unit
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        contentDescription = title
        setPadding(dp(5), dp(8), dp(5), dp(8))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(surface)
            setStroke(dp(1), blendThemeColor(accent, surface, 0.48f))
        }
        addView(ImageView(this@PhantomActivity).apply {
            setImageDrawable(iconDrawable(iconRes, accent, dp(34)))
            contentDescription = title
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        addView(TextView(this@PhantomActivity).apply {
            text = title
            textSize = 11.5f
            gravity = Gravity.CENTER
            maxLines = 2
            includeFontPadding = false
            setTextColor(primaryText)
        }, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(7)
        })
        setOnClickListener { onClick() }
    }

    private fun createSimActionRow(sim: Int): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        fun addAction(label: String, action: String, onClick: () -> Unit) {
            val button = buildActionTile(label, PhantomIconCatalog.action(label), onClick, 86)
            row.addView(button, LinearLayout.LayoutParams(0, dp(92), 1f).apply {
                marginEnd = dp(4)
            })
        }
        addAction("Set", "activate") { openForwardingMmi(sim, "activate") }
        addAction("Check", "check") { launchGuidedForwarding(sim, "check") }
        addAction("Cancel", "cancel") { openForwardingMmi(sim, "cancel") }
        return row
    }

    private fun buildActionTile(label: String, iconRes: Int, onClick: () -> Unit, size: Int): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 11.5f
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(5), dp(4), dp(5))
            setTextColor(primaryText)
            setPhantomIcon(iconRes, accent, dp(if (size >= 100) 30 else 25))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(19).toFloat()
                setColor(surface)
                setStroke(dp(1), blendThemeColor(accent, surface, 0.48f))
            }
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setOnClickListener { onClick() }
        }

    private fun iconDrawable(resource: Int, tint: Int, size: Int): android.graphics.drawable.Drawable? =
        getDrawable(resource)?.mutate()?.apply {
            setTint(tint)
            setBounds(0, 0, size, size)
        }

    private fun TextView.setPhantomIcon(resource: Int, tint: Int, size: Int) {
        setCompoundDrawables(null, iconDrawable(resource, tint, size), null, null)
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
            "Choose contact"
        } else {
            name?.takeIf { it.isNotBlank() } ?: "Contact selected"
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
            .show().also { decorateDialogActions(it) }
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
            .show().also { decorateDialogActions(it) }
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
                .show().also { decorateDialogActions(it) }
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
                .show().also { decorateDialogActions(it) }
            return
        }
        if (getSharedPreferences("phantom_settings", MODE_PRIVATE)
                .getBoolean("ghost_mode_enabled", false)) {
            AlertDialog.Builder(this)
                .setMessage("Ghost Mode is currently managing Do Not Disturb. Turn Ghost Mode off before changing DND manually.")
                .setPositiveButton("OK", null)
                .show().also { decorateDialogActions(it) }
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
                .show().also { decorateDialogActions(it) }
        }
    }

    private fun openDndPermissionSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        } catch (_: Exception) {
            AlertDialog.Builder(this)
                .setMessage("Open Android Settings and grant or revoke PHANTOM notification-policy access.")
                .setPositiveButton("OK", null)
                .show().also { decorateDialogActions(it) }
        }
    }

    private fun refreshDndUi() {
        if (!::dndStatusText.isInitialized) return
        val nm = getSystemService(NotificationManager::class.java)
        val accessGranted = nm.isNotificationPolicyAccessGranted
        val dndOn = accessGranted &&
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        dndStatusText.text = when {
            !accessGranted -> "DND is unavailable until Android access is granted."
            dndOn -> "Do Not Disturb is ON"
            else -> "Do Not Disturb is OFF"
        }
        if (::dndToggleSwitch.isInitialized) {
            dndToggleSwitch.setOnCheckedChangeListener(null)
            dndToggleSwitch.isEnabled = accessGranted &&
                !getSharedPreferences("phantom_settings", MODE_PRIVATE)
                    .getBoolean("ghost_mode_enabled", false)
            dndToggleSwitch.isChecked = dndOn
            dndToggleSwitch.setOnCheckedChangeListener { _, _ -> toggleDeviceDnd() }
        }
        if (::dndSetupSwitch.isInitialized) {
            dndSetupSwitch.setOnCheckedChangeListener(null)
            dndSetupSwitch.isChecked = accessGranted
            dndSetupSwitch.setOnCheckedChangeListener { _, _ -> openDndPermissionSettings() }
        }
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
                .show().also { decorateDialogActions(it) }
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
                .setPositiveButton("Cancel SIM 1 forwarding") { _, _ -> launchGuidedForwarding(1, "cancel") }.show().also { decorateDialogActions(it) }
        } else if (prefs.getBoolean("forwarding_sim2_enabled_by_phantom", false)) {
            promptCancelSecondSim()
        } else {
            AlertDialog.Builder(this).setTitle("No PHANTOM forwarding record")
                .setMessage("PHANTOM has no confirmed forwarding setup to cancel. Any forwarding enabled manually may remain active. Turn off call protection and Do Not Disturb anyway?")
                .setNegativeButton("Keep active", null)
                .setPositiveButton("Turn off Ghost Mode") { _, _ -> finishGuidedDeactivation() }.show().also { decorateDialogActions(it) }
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
            .setPositiveButton("Cancel SIM 2") { _, _ -> launchGuidedForwarding(2, "cancel") }.show().also { decorateDialogActions(it) }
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

        refreshDndUi()
        if (::ghostButton.isInitialized) {
            val enabled = prefs.getBoolean("ghost_mode_enabled", false)
            val ready = isSetupReady()
            ghostButton.isEnabled = enabled || ready
            ghostButton.alpha = if (enabled || ready) 1f else 0.55f
            ghostButton.text = if (enabled) "ON" else "OFF"
            ghostButton.setTextColor(if (isLightColor(accent)) Color.BLACK else Color.WHITE)
            ghostButton.setCompoundDrawablesWithIntrinsicBounds(null, getGhostArtwork(), null, null)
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
                    .show().also { decorateDialogActions(it) }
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
            .show().also { decorateDialogActions(it) }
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
        if (::settingsRoleStatus.isInitialized && ::settingsRoleSwitch.isInitialized) {
            settingsRoleStatus.text = when {
                !available -> "Not available on this Android device"
                held -> "Access granted"
                else -> "Access not granted"
            }
            settingsRoleSwitch.setOnCheckedChangeListener(null)
            settingsRoleSwitch.isChecked = held
            settingsRoleSwitch.isEnabled = available
            settingsRoleSwitch.setOnCheckedChangeListener { _, checked ->
                val roleManager = getSystemService(RoleManager::class.java)
                val currentlyGranted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
                    roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
                if (checked && !currentlyGranted) {
                    requestScreeningRole()
                } else if (!checked && currentlyGranted) {
                    toggleScreeningRoleAccess()
                    refreshRoleStatus()
                }
            }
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

    private fun getGhostArtwork(): android.graphics.drawable.Drawable {
        val drawable = getDrawable(com.rayx.R.drawable.phantom_ghost_badge)
            ?: return android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        drawable.setBounds(0, 0, dp(190), dp(190))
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
