package ro.nucilandia.profibot

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ro.nucilandia.profibot.botserver.BotServerClient
import ro.nucilandia.profibot.network.ApiException
import ro.nucilandia.profibot.network.HttpTransport
import ro.nucilandia.profibot.network.ServerUrlValidation
import ro.nucilandia.profibot.network.ServerUrlValidator
import ro.nucilandia.profibot.settings.AppSettings
import ro.nucilandia.profibot.settings.SettingsManager

/**
 * Collects the bot server connection details and verifies them before the main screen opens.
 *
 * The screen is also presented after signing out, and it is the launcher activity, so an
 * authenticated user is forwarded to [MainActivity] without being asked again.
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var etServerUrl: EditText
    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var etApiKey: EditText
    private lateinit var tvError: TextView
    private lateinit var cardLoginError: View
    private lateinit var btnSignIn: Button
    private lateinit var btnDonate: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (SettingsManager.getSettings().hasCredentials) {
            openMainScreen()

            return
        }

        setContentView(R.layout.activity_login)

        SystemBarPadding.applyTo(findViewById(R.id.loginContent), supportActionBar == null)
        initialiseViews()
        restoreFormValues()
        setupListeners()
    }

    private fun initialiseViews() {
        etServerUrl = findViewById(R.id.etServerUrl)
        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        etApiKey = findViewById(R.id.etApiKey)
        tvError = findViewById(R.id.tvLoginError)
        cardLoginError = findViewById(R.id.cardLoginError)
        btnSignIn = findViewById(R.id.btnSignIn)
        btnDonate = findViewById(R.id.btnDonate)

        etPassword.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        etApiKey.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }
    private fun restoreFormValues() {
        val settings = SettingsManager.getSettings()

        etServerUrl.setText(settings.serverBaseUrl)
        etUsername.setText(settings.username)
        etApiKey.setText(settings.apiKey)
    }

    private fun setupListeners() {
        btnSignIn.setOnClickListener { signIn() }
        btnDonate.setOnClickListener { openDonationPage() }
    }

    private fun signIn() {
        val settings = collectFormValues()

        if (!settings.hasCredentials) {
            showError(getString(R.string.login_all_fields_required))

            return
        }

        when (val validation = ServerUrlValidator.validate(settings.serverBaseUrl)) {
            is ServerUrlValidation.Invalid -> {
                showError(getString(validation.failure.messageResource))

                return
            }
            is ServerUrlValidation.Valid -> settings.serverBaseUrl = validation.url
        }

        setBusy(true)
        hideError()

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { verifyCredentials(settings) }
            }

            setBusy(false)

            result.fold(
                onSuccess = {
                    SettingsManager.saveSettings(settings)
                    openMainScreen()
                },
                onFailure = { throwable ->
                    showError(resolveFailureMessage(throwable))
                }
            )
        }
    }

    private fun resolveFailureMessage(throwable: Throwable): String {
        if (throwable is ApiException && throwable.isAuthenticationFailure) {
            return getString(R.string.login_invalid_credentials)
        }

        return throwable.message ?: getString(R.string.login_failed)
    }

    private fun collectFormValues(): AppSettings = SettingsManager.getSettings().apply {
        serverBaseUrl = etServerUrl.text.toString().trim().trimEnd('/')
        username = etUsername.text.toString().trim()
        password = etPassword.text.toString()
        apiKey = etApiKey.text.toString().trim()
    }
    private fun verifyCredentials(settings: AppSettings) {
        val client = BotServerClient(HttpTransport())
        val accounts = client.getAccounts(settings.serverBaseUrl, settings.apiKey, settings.username)

        if (accounts.isEmpty()) {
            throw ApiException(getString(R.string.login_no_accounts))
        }

        val serverSettings = client.getUserSettings(settings.serverBaseUrl, settings.apiKey, settings.username)
        settings.intervalMinutes = serverSettings.intervalMinutes
        settings.jitterMinutes = serverSettings.jitterMinutes
        settings.mobileDataOnly = serverSettings.mobileDataOnly
        settings.accountSelectionStrategy = serverSettings.accountSelectionStrategy
        settings.language = serverSettings.localisation
    }

    private fun openMainScreen() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }

    private fun openDonationPage() {
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(ProfiBotConstants.DONATION_URL))

        if (intent.resolveActivity(packageManager) == null) {
            Toast.makeText(this, R.string.donate_page_unavailable, Toast.LENGTH_LONG).show()

            return
        }

        startActivity(intent)
    }

    private fun setBusy(isBusy: Boolean) {
        btnSignIn.isEnabled = !isBusy
        btnSignIn.text = if (isBusy) getString(R.string.signing_in) else getString(R.string.sign_in)

        findViewById<View>(R.id.progressLogin).visibility = if (isBusy) View.VISIBLE else View.GONE
    }

    private fun showError(message: String) {
        tvError.text = message
        cardLoginError.visibility = View.VISIBLE
    }

    private fun hideError() {
        tvError.text = ""
        cardLoginError.visibility = View.GONE
    }
}