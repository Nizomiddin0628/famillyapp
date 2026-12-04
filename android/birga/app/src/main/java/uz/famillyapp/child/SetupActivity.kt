package uz.famillyapp.child

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Toast

/**
 * The permissions the protection needs, each with the reason for it and a button that opens the
 * right settings page. Required ones first; the phone maker's own "autostart" settings last.
 */
class SetupActivity : BaseActivity() {

    companion object {
        /** Opened from the home screen to look the permissions over, not as a step of the first start. */
        const val EXTRA_REVIEW = "review"

        /** Which version of this screen the child went through (see MainActivity.SETUP_VERSION). */
        const val EXTRA_VERSION = "version"

        private const val ASK_NOTIFICATIONS = 1
        private const val ASK_LOCATION = 2
        private const val ASK_LOCATION_ALWAYS = 3
        private const val ASK_STEPS = 4
    }

    private lateinit var rows: LinearLayout
    private var askedForNotifications = false
    private var askedForLocation = false
    private var askedForLocationAlways = false
    private var askedForSteps = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        page.addView(Ui.label(this, getString(R.string.setup_title), 24f, heading = true))
        page.addView(Ui.gap(this, 10))
        page.addView(Ui.label(this, getString(R.string.setup_intro), 16f, R.color.text_second))
        page.addView(Ui.gap(this, 16))

        if (Permissions.installedFromFile(this)) {
            val hint = Ui.card(this, R.color.saffron_tint)
            hint.addView(Ui.label(this, getString(R.string.restricted_title), 16f, weight = 600))
            hint.addView(Ui.gap(this, 6))
            hint.addView(Ui.label(this, getString(R.string.restricted_body), 14f))
            hint.addView(Ui.gap(this, 12))
            hint.addView(Ui.button(this, getString(R.string.restricted_button), primary = false) {
                open(Permissions.appDetailsScreen(this))
            })
            page.addView(hint)
            page.addView(Ui.gap(this, 12))
        }

        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(rows)
        page.addView(Ui.gap(this, 8))
        page.addView(Ui.button(this, getString(R.string.setup_continue)) { onContinue() })
        if (uz.famillyapp.Dev.on(this)) {
            // The home screen of the child part opens only with the required permissions on: a
            // developer who is not giving them now must still be able to leave this part.
            page.addView(Ui.gap(this, 10))
            page.addView(Ui.button(this, getString(R.string.dev_button), primary = false) { uz.famillyapp.Dev.toParent(this) })
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun refresh() {
        rows.removeAllViews()
        row(R.string.perm_usage, R.string.perm_usage_why, Permissions.hasUsageAccess(this), required = true) {
            open(Permissions.usageAccessScreen())
        }
        row(R.string.perm_overlay, R.string.perm_overlay_why, Permissions.hasOverlay(this), required = true) {
            open(Permissions.overlayScreen(this))
        }
        row(R.string.perm_notify, R.string.perm_notify_why, Permissions.hasNotifications(this), required = true) {
            // Android shows its own question once or twice; after that only the settings page can turn them on.
            if (Build.VERSION.SDK_INT >= 33 && !askedForNotifications) {
                askedForNotifications = true
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), ASK_NOTIFICATIONS)
            } else {
                open(Permissions.notificationScreen(this))
            }
        }
        // Location: first "while using the app", then (Android 10 and newer) "all the time", which Android
        // only lets an app ask for once the first one is given.
        val located = Places.allowed(this)
        val locationWhy = if (located && !Places.switchedOn(this)) R.string.location_switched_off else R.string.perm_location_why
        row(R.string.perm_location, locationWhy, located, required = false) {
            if (!askedForLocation) {
                askedForLocation = true
                requestPermissions(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                    ASK_LOCATION,
                )
            } else {
                open(Permissions.appDetailsScreen(this))
            }
        }
        if (Build.VERSION.SDK_INT >= 29) {
            row(R.string.perm_location_always, R.string.perm_location_always_why, Places.allowedAlways(this), required = false) {
                when {
                    !located -> Toast.makeText(this, getString(R.string.perm_location_first), Toast.LENGTH_LONG).show()
                    !askedForLocationAlways -> {
                        askedForLocationAlways = true
                        requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), ASK_LOCATION_ALWAYS)
                    }
                    else -> open(Permissions.appDetailsScreen(this))
                }
            }
        }
        // Sogʻlom hayot: Android 10 and newer ask before an app may read the step counter.
        if (Build.VERSION.SDK_INT >= 29 && uz.famillyapp.health.Steps.available(this)) {
            row(R.string.perm_steps, R.string.perm_steps_why, uz.famillyapp.health.Steps.allowed(this), required = false) {
                if (!askedForSteps) {
                    askedForSteps = true
                    requestPermissions(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION), ASK_STEPS)
                } else {
                    open(Permissions.appDetailsScreen(this))
                }
            }
        }
        row(R.string.perm_battery, R.string.perm_battery_why, Permissions.ignoresBatteryLimits(this), required = false) {
            open(Permissions.batteryScreen(this))
        }
        row(R.string.perm_autostart, R.string.perm_autostart_why, null, required = false) {
            open(Permissions.autostartScreen(this))
        }
        if (Permissions.isXiaomi()) {
            row(R.string.perm_popup, R.string.perm_popup_why, null, required = false) {
                open(Permissions.xiaomiOtherPermissions(this))
            }
        }
        // The service can run as soon as the two it cannot do without are on.
        if (Store.status(this) == Store.ACTIVE && Permissions.ready(this) && !GuardService.isRunning) {
            GuardService.start(this, "permissions granted")
        }
    }

    /** [granted] null = the phone cannot tell us, so the row only offers to open the page. */
    private fun row(title: Int, why: Int, granted: Boolean?, required: Boolean, onOpen: () -> Unit) {
        val card = Ui.card(this)
        val state = when {
            granted == true -> getString(R.string.perm_on)
            required -> getString(R.string.perm_required)
            else -> getString(R.string.perm_recommended)
        }
        val stateColor = when {
            granted == true -> R.color.teal
            required -> R.color.danger
            else -> R.color.text_second
        }
        card.addView(Ui.label(this, state, 12f, stateColor, weight = 600))
        card.addView(Ui.label(this, getString(title), 17f, weight = 600))
        card.addView(Ui.label(this, getString(why), 14f, R.color.text_second))
        if (granted != true) {
            card.addView(Ui.gap(this, 12))
            val label = getString(if (granted == null) R.string.perm_open else R.string.perm_turn_on)
            card.addView(Ui.button(this, label, primary = granted == false && required) { onOpen() })
        }
        rows.addView(card)
        rows.addView(Ui.gap(this, 10))
    }

    private fun onContinue() {
        if (!Permissions.complete(this)) {
            Toast.makeText(this, getString(R.string.setup_missing), Toast.LENGTH_LONG).apply {
                setGravity(Gravity.CENTER, 0, 0)
            }.show()
            return
        }
        Store.setFlag(this, Store.SETUP_SEEN, true)
        val version = intent.getLongExtra(EXTRA_VERSION, 0L)
        if (version > Store.getLong(this, Store.SETUP_VERSION)) Store.setLong(this, Store.SETUP_VERSION, version)
        if (!intent.getBooleanExtra(EXTRA_REVIEW, false)) startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Permissions.appDetailsScreen(this))
            } catch (ignored: Exception) {
                Toast.makeText(this, getString(R.string.no_such_screen), Toast.LENGTH_LONG).show()
            }
        }
    }
}
