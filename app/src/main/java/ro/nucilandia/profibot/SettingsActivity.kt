package ro.nucilandia.profibot

import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ro.nucilandia.profibot.logging.ActivityLogger
import ro.nucilandia.profibot.checkin.AccountSelectionStrategy
import ro.nucilandia.profibot.scheduling.CheckInScheduler
import ro.nucilandia.profibot.settings.AppSettings
import ro.nucilandia.profibot.settings.SettingsManager
import ro.nucilandia.profibot.botserver.BotServerClient
import ro.nucilandia.profibot.botserver.dto.GetUserSettingsResponse
import ro.nucilandia.profibot.network.HttpTransport
import ro.nucilandia.profibot.theme.ThemeApplier
import ro.nucilandia.profibot.theme.ThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Configures the check-in interval, the jitter, and the bot server connection.
 *
 * The screen also exposes the recorded activity log and the battery optimisation exemption,
 * because WorkManager delays work while the application is optimised.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var etIntervalMinutes: EditText
    private lateinit var etJitterMinutes: EditText
    private lateinit var etServerUrl: EditText
    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var etApiKey: EditText
    private lateinit var spAccountSelection: Spinner
    private lateinit var spThemeMode: Spinner
    private lateinit var swMobileDataOnly: SwitchCompat
    private lateinit var tvIntervalRange: TextView
    private lateinit var lvActivityLog: LinearLayout
    private lateinit var btnBatteryExemption: Button
    private lateinit var btnClearActivityLog: Button
    private lateinit var btnSave: Button
    private lateinit var btnCancel: Button
    private lateinit var btnBack: ImageButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        SystemBarPadding.applyTo(findViewById(R.id.settingsContent), supportActionBar == null)
        initialiseViews()
        initialiseAccountSelectionOptions()
        initialiseThemeModeOptions()
        loadSettings()
        loadActivityLog()
        setupListeners()
        refreshServerSettings()
    }

    private fun refreshServerSettings() {
        val settings = SettingsManager.getSettings()

        if (!settings.hasCredentials) {
            return
        }

        val client = BotServerClient(HttpTransport())
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    client.getUserSettings(settings.serverBaseUrl, settings.apiKey, settings.username)
                }
            }
            result.fold(
                onSuccess = { serverSettings ->
                    SettingsManager.saveSettings(serverSettings.toAppSettings(settings))
                    ThemeApplier.apply(settings.resolvedThemeMode)
                    ThemeApplier.applyLanguage(serverSettings.localisation)
                    loadSettings()
                },
                onFailure = {
                    ActivityLogger.log("The bot server settings could not be retrieved; using the last synced settings.")
                }
            )
        }
    }

    private fun initialiseAccountSelectionOptions() {
        spAccountSelection.adapter = ArrayAdapter.createFromResource(
            this,
            R.array.account_selection_options,
            android.R.layout.simple_spinner_item
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
    }

    private fun initialiseThemeModeOptions() {
        spThemeMode.adapter = ArrayAdapter.createFromResource(
            this,
            R.array.theme_mode_options,
            android.R.layout.simple_spinner_item
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
    }

    private fun initialiseViews() {
        etIntervalMinutes = findViewById(R.id.etIntervalMinutes)
        etJitterMinutes = findViewById(R.id.etJitterMinutes)
        etServerUrl = findViewById(R.id.etServerUrl)
        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        etApiKey = findViewById(R.id.etApiKey)
        spAccountSelection = findViewById(R.id.spAccountSelection)
        spThemeMode = findViewById(R.id.spThemeMode)
        swMobileDataOnly = findViewById(R.id.swMobileDataOnly)
        tvIntervalRange = findViewById(R.id.tvIntervalRange)
        lvActivityLog = findViewById(R.id.lvActivityLog)
        btnBatteryExemption = findViewById(R.id.btnBatteryExemption)
        btnClearActivityLog = findViewById(R.id.btnClearActivityLog)
        btnSave = findViewById(R.id.btnSave)
        btnCancel = findViewById(R.id.btnCancel)
        btnBack = findViewById(R.id.btnBack)
    }

    private fun loadSettings() {
        val settings = SettingsManager.getSettings()

        etIntervalMinutes.setText(String.format(Locale.getDefault(), "%d", settings.intervalMinutes))
        etJitterMinutes.setText(String.format(Locale.getDefault(), "%d", settings.jitterMinutes))
        etServerUrl.setText(settings.serverBaseUrl)
        etUsername.setText(settings.username)
        etPassword.setText(settings.password)
        etApiKey.setText(settings.apiKey)

        spAccountSelection.setSelection(
            AccountSelectionStrategy.entries.indexOf(settings.resolvedAccountSelectionStrategy)
        )

        spThemeMode.setSelection(
            ThemeMode.entries.indexOf(settings.resolvedThemeMode)
        )

        swMobileDataOnly.isChecked = settings.mobileDataOnly

        updateIntervalRangePreview()
    }

    private fun setupListeners() {
        btnSave.setOnClickListener { saveSettings() }
        btnCancel.setOnClickListener { finish() }
        btnBack.setOnClickListener { finish() }
        btnBatteryExemption.setOnClickListener { requestBatteryExemption() }
        btnClearActivityLog.setOnClickListener {
            ActivityLogger.clear()

            loadActivityLog()
        }
    }

    private fun updateIntervalRangePreview() {
        val settings = collectFormValues()
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        val now = Date()

        tvIntervalRange.text = getString(
            R.string.interval_preview,
            settings.minimumIntervalMinutes,
            settings.maximumIntervalMinutes,
            formatter.format(Date(now.time + settings.minimumIntervalMinutes * MINUTE_MILLIS)),
            formatter.format(Date(now.time + settings.maximumIntervalMinutes * MINUTE_MILLIS))
        )
    }

    private fun collectFormValues(): AppSettings = SettingsManager.getSettings().apply {
        intervalMinutes = etIntervalMinutes.text.toString().toIntOrNull()
            ?: AppSettings.DEFAULT_INTERVAL_MINUTES
        jitterMinutes = etJitterMinutes.text.toString().toIntOrNull()
            ?: AppSettings.DEFAULT_JITTER_MINUTES
        serverBaseUrl = etServerUrl.text.toString().trim().trimEnd('/')
        username = etUsername.text.toString().trim()
        password = etPassword.text.toString()
        apiKey = etApiKey.text.toString().trim()
        themeMode = ThemeMode.entries
            .getOrElse(spThemeMode.selectedItemPosition) { ThemeMode.System }
            .name
    }

    private fun saveSettings() {
        val settings = collectFormValues()

        if (settings.intervalMinutes !in AppSettings.MINIMUM_ALLOWED_INTERVAL_MINUTES..
            AppSettings.MAXIMUM_ALLOWED_INTERVAL_MINUTES
        ) {
            Toast.makeText(this, R.string.invalid_interval, Toast.LENGTH_LONG).show()

            return
        }

        if (settings.jitterMinutes !in 0..AppSettings.MAXIMUM_ALLOWED_JITTER_MINUTES) {
            Toast.makeText(this, R.string.invalid_jitter, Toast.LENGTH_LONG).show()

            return
        }

        if (settings.minimumIntervalMinutes < AppSettings.MINIMUM_ALLOWED_INTERVAL_MINUTES) {
            Toast.makeText(this, R.string.invalid_jitter, Toast.LENGTH_LONG).show()

            return
        }

        if (!settings.hasCredentials) {
            Toast.makeText(this, R.string.settings_save_failed, Toast.LENGTH_LONG).show()

            return
        }

        val mobileDataOnly = swMobileDataOnly.isChecked
        val accountSelectionStrategy = AccountSelectionStrategy.entries
            .getOrElse(spAccountSelection.selectedItemPosition) { AccountSelectionStrategy.Random }
            .name
        val client = BotServerClient(HttpTransport())
        btnSave.isEnabled = false
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    client.updateUserSettings(
                        baseUrl = settings.serverBaseUrl,
                        apiKey = settings.apiKey,
                        username = settings.username,
                        intervalMinutes = settings.intervalMinutes,
                        jitterMinutes = settings.jitterMinutes,
                        mobileDataOnly = mobileDataOnly,
                        accountSelectionStrategy = accountSelectionStrategy,
                        localisation = settings.language
                    )
                    client.getUserSettings(settings.serverBaseUrl, settings.apiKey, settings.username)
                }
            }
            btnSave.isEnabled = true
            result.fold(
                onSuccess = { serverSettings ->
                    SettingsManager.saveSettings(serverSettings.toAppSettings(settings))
                    ThemeApplier.apply(settings.resolvedThemeMode)
                    ThemeApplier.applyLanguage(serverSettings.localisation)
                    CheckInScheduler.refresh(this@SettingsActivity)
                    Toast.makeText(this@SettingsActivity, R.string.settings_saved, Toast.LENGTH_SHORT).show()
                    finish()
                },
                onFailure = { exception ->
                    Toast.makeText(this@SettingsActivity, exception.message ?: getString(R.string.settings_save_failed), Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    private fun GetUserSettingsResponse.toAppSettings(local: AppSettings): AppSettings = local.copy(
        intervalMinutes = intervalMinutes,
        jitterMinutes = jitterMinutes,
        mobileDataOnly = mobileDataOnly,
        accountSelectionStrategy = accountSelectionStrategy,
        language = localisation
    )

    private fun loadActivityLog() {
        lvActivityLog.removeAllViews()

        val entries = ActivityLogger.getEntries()

        if (entries.isEmpty()) {
            lvActivityLog.addView(createLogLine(getString(R.string.activity_log_empty)))

            return
        }

        for (entry in entries.take(MAXIMUM_DISPLAYED_ENTRIES)) {
            lvActivityLog.addView(createLogLine("${entry.formattedTimestamp}  ${entry.message}"))
        }
    }

    private fun createLogLine(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = LOG_TEXT_SIZE
        setPadding(0, LOG_VERTICAL_PADDING, 0, LOG_VERTICAL_PADDING)
        val typedValue = android.util.TypedValue()
        context.theme.resolveAttribute(com.google.android.material.R.attr.colorOnSurfaceVariant, typedValue, true)
        setTextColor(typedValue.data)
    }

    private fun requestBatteryExemption() {
        try {
            startActivity(
                android.content.Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = android.net.Uri.parse("package:$packageName")
                }
            )
        } catch (exception: Exception) {
            Log.w(TAG, "The battery optimisation exemption could not be requested.", exception)

            try {
                startActivity(android.content.Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (nestedException: Exception) {
                Log.w(TAG, "The battery optimisation settings could not be opened.", nestedException)

                Toast.makeText(this, R.string.battery_exemption_requested, Toast.LENGTH_LONG).show()
            }
        }
    }

    private companion object {
        const val TAG = "SettingsActivity"
        const val MINUTE_MILLIS = 60_000L
        const val MAXIMUM_DISPLAYED_ENTRIES = 25
        const val LOG_TEXT_SIZE = 12f
        const val LOG_VERTICAL_PADDING = 4
    }
}