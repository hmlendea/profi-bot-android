package ro.nucilandia.profi.bot

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ro.nucilandia.profi.bot.botserver.BotServerClient
import ro.nucilandia.profi.bot.checkin.CheckInResult
import ro.nucilandia.profi.bot.checkin.CheckInWorkflow
import ro.nucilandia.profi.bot.logging.ActivityLogger
import ro.nucilandia.profi.bot.logging.ActivityLogSeverity
import ro.nucilandia.profi.bot.network.ActiveConnectionTypeResolver
import ro.nucilandia.profi.bot.network.CheckInNetworkPolicy
import ro.nucilandia.profi.bot.network.HttpTransport
import ro.nucilandia.profi.bot.network.PublicIpAddressResolver
import ro.nucilandia.profi.bot.scheduling.CheckInScheduler
import ro.nucilandia.profi.bot.session.SessionManager
import ro.nucilandia.profi.bot.settings.AppSettings
import ro.nucilandia.profi.bot.settings.SettingsManager

/**
 * Main screen of the application.
 *
 * It reports the connection state, the most recent check-in, and the interval that the scheduler
 * uses, and it exposes the settings, the manual check-in, the sign-out, and the donation actions.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvInterval: TextView
    private lateinit var tvLastCheckIn: TextView
    private lateinit var tvLastCheckInTime: TextView
    private lateinit var swSchedulingEnabled: SwitchCompat
    private lateinit var viewStatusDot: View
    private lateinit var progressCheckIn: View
    private lateinit var btnCheckInNow: Button
    private lateinit var btnSettings: ImageButton
    private lateinit var btnSignOut: Button
    private lateinit var btnDonate: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        SystemBarPadding.applyTo(findViewById(R.id.mainContent), supportActionBar == null)

        if (!SettingsManager.getSettings().hasCredentials) {
            openLoginScreen()

            return
        }

        initialiseViews()
        setupListeners()
    }

    override fun onResume() {
        super.onResume()
        updateInterface()
    }

    private fun initialiseViews() {
        tvStatus = findViewById(R.id.tvStatus)
        tvInterval = findViewById(R.id.tvInterval)
        tvLastCheckIn = findViewById(R.id.tvLastCheckIn)
        tvLastCheckInTime = findViewById(R.id.tvLastCheckInTime)
        swSchedulingEnabled = findViewById(R.id.swSchedulingEnabled)
        viewStatusDot = findViewById(R.id.viewStatusDot)
        progressCheckIn = findViewById(R.id.progressCheckIn)
        btnCheckInNow = findViewById(R.id.btnCheckInNow)
        btnSettings = findViewById(R.id.btnSettings)
        btnSignOut = findViewById(R.id.btnSignOut)
        btnDonate = findViewById(R.id.btnDonate)
    }

    private fun setupListeners() {
        swSchedulingEnabled.setOnCheckedChangeListener { _, isChecked ->
            val settings = SettingsManager.getSettings().apply { schedulingEnabled = isChecked }
            SettingsManager.saveSettings(settings)
            CheckInScheduler.refresh(this)

            if (isChecked) {
                requestNotificationPermission()
                requestBatteryOptimisationExemption()
            }

            updateInterface()
        }

        btnCheckInNow.setOnClickListener { runCheckInNow() }
        btnSettings.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        btnSignOut.setOnClickListener { signOut() }
        btnDonate.setOnClickListener { openDonationPage() }
    }

    @Suppress("DEPRECATION")
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return
        }

        val isGranted = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

        if (!isGranted) {
            requestPermissions(
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                NOTIFICATION_PERMISSION_REQUEST_CODE
            )
        }
    }

    /**
     * Asks for the exemption that keeps the scheduler running while the device is idle.
     *
     * The request is made when automatic check-ins are enabled, because only then does the
     * application need to run without user interaction. The prompt is skipped when the exemption
     * is already held, so enabling the setting repeatedly does not nag. A device that refuses the
     * request keeps working, but its scheduled runs may be deferred, which is why the settings
     * screen keeps a manual action for this as well.
     */
    private fun requestBatteryOptimisationExemption() {
        val powerManager = getSystemService(android.os.PowerManager::class.java)

        if (powerManager?.isIgnoringBatteryOptimizations(packageName) == true) {
            return
        }

        try {
            startActivity(
                Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = android.net.Uri.parse("package:$packageName")
                }
            )
        } catch (exception: Exception) {
            // Some distributions do not expose the per-application dialog, so the settings list is
            // opened instead and the failure to do even that is recorded rather than fatal.
            android.util.Log.w(TAG, "The battery optimisation exemption was not requested.", exception)

            runCatching {
                startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }.onFailure { nestedException ->
                android.util.Log.w(TAG, "The battery optimisation settings were not opened.", nestedException)
            }
        }
    }

    private fun updateInterface() {
        val settings = SettingsManager.getSettings()

        swSchedulingEnabled.isChecked = settings.schedulingEnabled

        tvStatus.setText(
            if (settings.schedulingEnabled) R.string.status_enabled else R.string.status_disabled
        )
        viewStatusDot.setBackgroundResource(
            if (settings.schedulingEnabled) R.drawable.bg_status_dot_active else R.drawable.bg_status_dot_inactive
        )
        tvInterval.text = getString(
            R.string.interval_summary,
            settings.minimumIntervalMinutes,
            settings.maximumIntervalMinutes
        )
        tvLastCheckIn.text = settings.lastCheckInSummary.ifBlank {
            getString(R.string.activity_log_empty)
        }
        tvLastCheckInTime.text = formatLastCheckInTime(settings)
    }

    private fun formatLastCheckInTime(settings: AppSettings): String {
        val formattedTimestamp = settings.formatLastCheckInTimestamp()

        if (formattedTimestamp.isBlank()) {
            return ""
        }

        return getString(R.string.last_check_in_time, formattedTimestamp)
    }

    private fun runCheckInNow() {
        val settings = SettingsManager.getSettings()

        if (!settings.hasCredentials) {
            openLoginScreen()

            return
        }

        if (isBlockedByTheNetworkRestriction(settings)) {
            return
        }

        btnCheckInNow.isEnabled = false
        progressCheckIn.visibility = View.VISIBLE
        Toast.makeText(this, R.string.check_in_running, Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runWorkflow(settings) }

            btnCheckInNow.isEnabled = true
            progressCheckIn.visibility = View.GONE

            SettingsManager.recordCheckInResult(
                summary = result.message,
                isSuccessful = result.isSuccessful,
                timestampMillis = System.currentTimeMillis()
            )

            ActivityLogger.log(
                result.message,
                if (result.isSuccessful) ActivityLogSeverity.Information else ActivityLogSeverity.Warning
            )

            // A deferred run is the one case in which the schedule moves beyond the next interval, so
            // it is reported rather than left to the notification alone.
            if (result.deferToNextDay) {
                Toast.makeText(this@MainActivity, R.string.deferred_to_next_day, Toast.LENGTH_LONG).show()
            }

            updateInterface()
            Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
        }
    }

    private suspend fun runWorkflow(settings: AppSettings): CheckInResult {
        val transport = HttpTransport()
        val workflow = CheckInWorkflow(
            botServerClient = BotServerClient(transport),
            ipAddressResolver = PublicIpAddressResolver(transport),
            transport = transport
        )

        return try {
            workflow.run(settings, waitForReconciliation = false)
        } catch (exception: Exception) {
            CheckInResult.failed(exception.message ?: exception.javaClass.simpleName)
        }
    }

    private fun signOut() {
        // The scheduled work must survive the sign-out, so only the credentials are cleared.
        // The worker and the application object both cancel the schedule once the settings no
        // longer hold credentials.
        SettingsManager.clearSettings()
        SessionManager.clear()

        Toast.makeText(this, R.string.signed_out, Toast.LENGTH_SHORT).show()

        openLoginScreen()
    }

    private fun openLoginScreen() {
        startActivity(
            Intent(this, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }

    /**
     * Refuses a manual run when the configured network restriction excludes the current connection.
     *
     * Unlike the scheduled worker, which stays silent, a manual action reports the refusal to the
     * user, because the user is present and would otherwise see nothing happen.
     *
     * @param settings The current settings.
     * @return `true` when the run was refused, in which case the caller must not continue.
     */
    private fun isBlockedByTheNetworkRestriction(settings: AppSettings): Boolean {
        val connectionType = ActiveConnectionTypeResolver.resolve(this)

        if (CheckInNetworkPolicy.isPermitted(connectionType, settings.mobileDataOnly)) {
            return false
        }

        Toast.makeText(
            this,
            getString(
                R.string.check_in_restricted_to_mobile_data,
                CheckInNetworkPolicy.connectionDescription(connectionType)
            ),
            Toast.LENGTH_LONG
        ).show()

        return true
    }

    private fun openDonationPage() {
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(ProfiBotConstants.DONATION_URL))

        if (intent.resolveActivity(packageManager) == null) {
            Toast.makeText(this, R.string.donate_page_unavailable, Toast.LENGTH_LONG).show()

            return
        }

        startActivity(intent)
    }

    private companion object {
        const val NOTIFICATION_PERMISSION_REQUEST_CODE = 1001
        const val TAG = "MainActivity"
    }
}