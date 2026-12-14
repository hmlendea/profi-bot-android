[![Donate](https://img.shields.io/badge/-%E2%99%A5%20Donate-%23ff69b4)](https://hmlendea.go.ro/funding)
[![Build Status](https://github.com/hmlendea/profi-bot-android/actions/workflows/android.yml/badge.svg)](https://github.com/hmlendea/profi-bot-android/actions/workflows/android.yml)
[![License](https://img.shields.io/github/license/hmlendea/profi-bot-android)](https://github.com/hmlendea/profi-bot-android/blob/master/LICENSE)

# Profi Bot

An Android application that automatically performs Profi loyalty check-ins on the accounts managed by a self-hosted Profi Bot Server, without the official mobile application.

## 📑 Table of Contents

- [Capabilities](#capabilities)
- [Usage](#usage)
- [Known Limitations](#known-limitations)
- [System Requirements](#system-requirements)
- [Installation](#installation)
  - [Installation from Source](#installation-from-source)
  - [Signing a Release](#signing-a-release)
  - [Verification](#verification)
- [Configuration](#configuration)
  - [Settings](#settings)
  - [Secret Management](#secret-management)
  - [Validation](#validation)
- [Compatibility](#compatibility)
- [Integrations](#integrations)
- [Authentication and Authorisation](#authentication-and-authorisation)
- [Permissions](#permissions)
- [Privacy and Data](#privacy-and-data)
  - [Data Locations](#data-locations)
- [Development](#development)
  - [Requirements](#requirements)
  - [Setup](#setup)
  - [Build](#build)
  - [Run](#run)
  - [Linting](#linting)
  - [Test](#test)
  - [Continuous Integration](#continuous-integration)
  - [Dependencies](#dependencies)
- [GitHub Actions](#github-actions)
- [Project Structure](#project-structure)
  - [Directories](#directories)
- [Troubleshooting](#troubleshooting)
- [Roadmap](#roadmap)
- [Contributing](#contributing)
- [Code of Conduct](#code-of-conduct)
- [Security](#security)
- [Support](#support)
- [Project Engagement](#project-engagement)
- [License](#license)

## ✨ Capabilities

- Performs a complete check-in cycle on a randomised schedule, every configured interval plus or minus a random offset of up to the configured maximum.
- Asks the bot server to select the account of every cycle from the enabled accounts of the authenticated user, according to the configured strategy.
- Reproduces the reference Profi Bot workflow, namely account credential retrieval, a random QR code, authentication, balance reporting, the daily game, prize reconciliation, collectible-card activation, coupon activation, eligibility verification, and the QR check-in.
- Reports the available balance, the lifetime balance, check-in attempts, and won prizes back to the bot server.
- Reports the available prizes so that the server can reconcile them, but records a won prize only
  when the game was actually won, because the server sends a win notification for every record.
- Runs unattended in the background, including after a reboot or an application update.
- Restores the schedule automatically and reports the outcome of every run through a notification.
- Optionally restricts the check-ins to mobile data, so that no check-in is attempted while the device uses Wi-Fi, Ethernet, or a connection whose kind cannot be determined.
- Follows the system-wide dark theme setting, and additionally lets the user pin the light or the dark presentation regardless of that setting.
- Collects the server URL, user name, password, and API key on a sign-in screen, and offers a sign-out action that also cancels the schedule.
- Keeps a bounded activity log of what the background scheduler did while the application was not open.

## 🚀 Usage

Install the application, open it, and complete the sign-in screen:

1. Enter the base URL of the Profi Bot Server, for example `https://profi.example.com`.
2. Enter the bot server user name and password.
3. Enter the bot server user API key. This is the user key, taken from `securitySettings.userApiKey` on the server; the administrator key is rejected, because every endpoint used by the application is bound to the user key.
4. Tap **Sign In**. The credentials are verified against the bot server before they are stored.

The main screen then reports the scheduling state and the most recent check-in. Tap **Settings** to review or change the interval, the maximum random offset, the account selection strategy, the mobile-data restriction, the theme, and the connection details, and use the switch on the main screen to enable or disable the automatic check-ins.

When the mobile-data restriction is enabled, a run that would otherwise start is skipped while the device is not connected to mobile data. A skipped run is recorded in the activity log without changing the most recent check-in, it is not notified, and the schedule keeps the ordinary randomised interval, so a check-in happens shortly after the device returns to mobile data.

## ⚠️ Known Limitations

- The application requires a self-hosted Profi Bot Server that already holds the accounts and QR codes; it does not create or manage them.
- Signing in requires both the bot server user password and the user API key configured on the server. The administrator API key is not accepted, because every endpoint the application uses is bound to the user key.
- The credentials are stored in the private shared preferences of the application, which are not encrypted. They are excluded from Android backup and device transfer.
- A successful check-in retains the workflow for five minutes before the balances are refreshed, because Profi reconciles the check-in balance asynchronously.
- Chooses the account of each run from every enabled account of the user, using a configurable strategy that defaults to a random pick, whereas the reference client acts on one configured account.
- A check-in that the server refuses for a reason that cannot clear before the calendar date changes defers the next attempt to the next day, measured in the `Europe/Bucharest` time zone, while a cooldown keeps the ordinary interval.
- The bot server caps how many check-ins a single account may perform per calendar day in the `Europe/Bucharest` time zone, and the default server configuration allows five. A ten-minute interval therefore succeeds for roughly the first hour of the day and is then rejected with `DisallowedDueToAccountExceedingDailyLimit` until the day changes, while the earlier workflow stages continue to run. Raise the interval or the cap to match the intended behaviour.
- The public IP address reported with every check-in is resolved through a third-party service and falls back to a placeholder address when it cannot be resolved.
- Scheduled work is subject to Android background restrictions, so a check-in may be delayed while the device is idle or battery-optimised.
- Profi and Lobyco control the external APIs used by the application, so route, response, or authentication changes can interrupt functionality.
- Use the application only with your own authorised Profi accounts and transactions.

## 🖥️ System Requirements

| Component | Minimum | Recommended |
|-----------|---------|-------------|
| Android | 8.0 (API 26) | 13 (API 33) or later |
| Network access | Access to the bot server, the Lobyco identity provider, and the Profi APIs | Stable Internet connection |

## 📦 Installation

### Installation from Source

```bash
git clone https://github.com/hmlendea/profi-bot-android.git
cd profi-bot-android
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

### Verification

```bash
adb shell pm list packages | grep ro.nucilandia.profi.bot
```

The command prints `package:ro.nucilandia.profi.bot` when the application is installed.

## ⚙️ Configuration

The application is configured from its own sign-in and settings screens. The values are stored in the private shared preferences of the application and are applied to the next scheduled check-in.

### Settings

The subsequent settings are recognised:
| Section | Key | Type | Default | Required | Description |
|---------|-----|------|---------|----------|-------------|
| Appearance | `themeMode` | `string` | `System` | Yes | Chooses whether the application follows the system theme or always uses the light or the dark presentation. |
| Connection | `serverBaseUrl` | `string` | — | Yes | Base URL of the Profi Bot Server. |
| Connection | `username` | `string` | — | Yes | Bot server user name that owns the accounts. |
| Connection | `password` | `string` | — | Yes | Bot server user password, sent when the sign-in is verified. |
| Connection | `apiKey` | `string` | — | Yes | Bot server user API key used as the bearer token of every request. |
| Scheduling | `intervalMinutes` | `integer` | `10` | Yes | Base interval between check-ins, between 5 and 1440 minutes. |
| Scheduling | `jitterMinutes` | `integer` | `3` | Yes | Largest random offset applied to each interval, between 0 and 720 minutes. |
| Scheduling | `schedulingEnabled` | `boolean` | `false` | Yes | Enables the automatic check-ins. |
| Scheduling | `mobileDataOnly` | `boolean` | `false` | Yes | Skips every check-in while the device is not connected to mobile data. |
| Status | `lastCheckInTimestamp` | `long` | `0` | No | Completion time of the most recent check-in. |
| Status | `lastCheckInSummary` | `string` | — | No | Summary of the most recent check-in. |
| Status | `lastCheckInWasSuccessful` | `boolean` | `false` | No | Whether the most recent check-in succeeded. |

### Secret Management

The bot server password, the API key, and the account passwords retrieved from the server are stored in the private shared preferences of the application. Per-account OAuth sessions are stored in separate files in the private application storage. Android backup and device transfer are disabled for the application so that these values are not copied off the device, and the activity log never records them.

### Validation

The sign-in screen verifies the connection details against the bot server before storing them and reports an error when the user has no registered account. The settings screen validates the interval and the maximum random offset against their allowed ranges and displays the effective interval before saving.

## 🧩 Compatibility

| Component | Supported Versions | Notes |
|-----------|--------------------|-------|
| Android | 8.0 (API 26) and later | The application targets API 36. |
| Profi Bot Server | A deployment exposing the account, QR, check-in, and prize endpoints used by the reference client | The endpoint contracts and the HMAC scheme are reproduced exactly. |
| Lobyco mobile services | The `mobile-app` OAuth client and the Profi mobile-application APIs | Authentication uses the OAuth 2.0 authorization-code flow. |
| WorkManager | 2.10.0 and later | Used for the scheduled background work. |

## 🔌 Integrations

| Integration | Compatibility | Purpose | Required |
|-------------|---------------|---------|----------|
| Profi Bot Server | HMAC-signed HTTP requests with a user API key | Provides the account credentials and QR codes and records balances, check-ins, and prizes. | Yes |
| Lobyco identity provider | OAuth 2.0 authorization-code flow | Authenticates each selected account. | Yes |
| Profi and Lobyco mobile APIs | HTTPS JSON APIs | Provides the profile, balance, statistics, game, coupon, card, and check-in operations. | Yes |
| `api.ipify.org` | HTTPS | Supplies the public IP address recorded with every check-in. | No |

## 🔐 Authentication and Authorisation

The application authenticates against the bot server with the user API key, which is sent as the bearer token of every request together with a stable client identifier, a request identifier, a timestamp, and, for account-scoped operations, an HMAC derived from the account password.

Each check-in authenticates the selected account against the Lobyco identity provider through the OAuth 2.0 authorization-code flow when that account has no usable cached session. The resulting access token is persisted in the private application storage in a separate file for that account and reused on later runs. A profile request validates a cached token before use; an HTTP 401 or 403 response invalidates that account's cache so the next attempt authenticates again.

| Role or Scope | Access | Intended Audience |
|---------------|--------|-------------------|
| Bot server user API key | Account listing, account detail, QR retrieval, check-in eligibility, check-in recording, balance updates, and prize operations | The application instance acting for a bot server user |
| Account password | HMAC signature of the account-scoped requests, and Lobyco authentication of the account | The application instance acting for a bot server user |
| OAuth scopes `profile bonus checkin offline_access openid` | Profile, bonus, and check-in operations of the authenticated account | The application instance acting for a bot server user |

## 🔑 Permissions

| Permission | Required | Purpose |
|------------|----------|---------|
| `INTERNET` | Yes | Reaches the bot server, the identity provider, and the Profi APIs. |
| `ACCESS_NETWORK_STATE` | Yes | Allows the scheduled work to wait for connectivity and lets the mobile-data restriction read the active connection type. |
| `POST_NOTIFICATIONS` | No | Reports the outcome of a scheduled check-in on Android 13 and later. |
| `RECEIVE_BOOT_COMPLETED` | Yes | Restores the schedule after a reboot. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | No | Requests the exemption that stops scheduled work from being deferred, both when automatic check-ins are enabled and from the settings screen. |

## 🛡️ Privacy and Data

Profi Bot processes bot server credentials, Profi account credentials, and loyalty data, and it stores the connection details, per-account session tokens, and a bounded activity log on the device.

For the detailed description of how the application handles privacy and personal data, see the [Privacy Statement](./PRIVACY.md).

| Data | Purpose | Storage | Retention | Optional |
|------|---------|---------|-----------|----------|
| Bot server URL, user name, and password | Authenticating against the bot server and retrieving the accounts of the user. | Private shared preferences of the application. | Until the user signs out or changes the settings. | No |
| Bot server user API key | Authorising every bot server request. | Private shared preferences of the application. | Until the user signs out or changes the settings. | No |
| Profi account password | Signing the account-scoped bot server requests and authenticating the account. | Retrieved from the bot server for the duration of a workflow. | Until the workflow finishes. | No |
| OAuth access token | Authorising the loyalty operations of the selected account. | Private application storage, one cache file per account, and memory during the workflow. | Until expiry, rejection, sign-out, or uninstall. | No |
| Balances, check-ins, and prizes | Reporting the account activity to the bot server. | Sent to the bot server; the response values are not persisted locally. | Controlled by the bot server. | No |
| Public IP address | Recording the network that performed the check-in. | Memory only, cached for the process lifetime. | Until the application process ends. | No |
| Activity log | Explaining what the background scheduler did. | Private shared preferences of the application. | The most recent 100 entries, until the user clears them. | No |

### Data Locations

| Platform or Scope | Location | Contents |
|-------------------|----------|----------|
| Android application storage | Private shared preferences `ProfiBotPrefs` and the private `sessions` directory | Connection details, scheduling settings, the most recent check-in, the activity log, and one OAuth session file per account. Clearing them through **Sign Out** removes every stored value. |

## 🛠️ Development

### Requirements

- JDK 17. The Gradle daemon is pinned to Java 17 through `gradle/gradle-daemon-jvm.properties`, so the build selects it even when a newer JDK is the system default.
- Android SDK with the API 36 platform and build tools.
- Android SDK location declared in `local.properties` through the `sdk.dir` property.

### Setup

```bash
git clone https://github.com/hmlendea/profi-bot-android.git
cd profi-bot-android
```

Then create `local.properties` with the path to the local Android SDK:

```properties
sdk.dir=/path/to/Android/Sdk
```

### Build

Debug APK:

```bash
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Release APK:

```bash
./gradlew clean assembleRelease
```

The release APK is written to `app/build/outputs/apk/release/app-release.apk`. It is signed when the release signing configuration is present and remains unsigned otherwise, so the build never fails for the absence of signing material.

#### Signing a Release

Release signing is driven by a `keystore.properties` file in the repository root, which is ignored by Git and must never be committed. Create the keystore once:

```bash
keytool -genkeypair -v -keystore profi-bot.jks -alias profi-bot \
  -keyalg RSA -keysize 4096 -validity 10000
```

Then create `keystore.properties` with the values that `keytool` prompted for:

```properties
storeFile=profi-bot.jks
storePassword=<the store password>
keyAlias=profi-bot
keyPassword=<the key password>
```

With that file present, `./gradlew assembleRelease` produces a signed `app/build/outputs/apk/release/app-release.apk`. Without it, the build still succeeds but emits the unsigned artefact, so a contributor and the continuous-integration workflow never require the signing material. Verify a signed artefact with `apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk`.

The keystore and its passwords must never be committed, and they must never be lost, because Android only accepts an update signed with the same key as the installed application. Keep them in a password manager, and register them as repository secrets so that GitHub Actions signs every release without a local copy being carried between machines.

### Run

Install the debug APK on a connected device or emulator and launch the application from the launcher:

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

Complete the sign-in screen with a reachable bot server before enabling the automatic check-ins.

### Linting

```bash
./gradlew lint
```

### Test

```bash
./gradlew test
```

The unit tests are located in `app/src/test`.

### Continuous Integration

The `Android` workflow builds the debug APK and runs the unit tests on every push and pull request targeting `master`, and the `GitHub Release` workflow restores the release signing configuration from repository secrets, builds the signed release APK and the debug APK, and attaches both to a published release. Reproduce them locally with:

```bash
./gradlew assembleDebug test
./gradlew clean assembleRelease
```

The `GitHub Release` workflow reads the signing material from four repository secrets, which are set once and then served to every runner:

| Secret | Contents |
|--------|----------|
| `ANDROID_KEYSTORE_BASE64` | The base64-encoded keystore file, produced with `base64 --wrap=0 profi-bot.jks`. |
| `ANDROID_KEYSTORE_PASSWORD` | The value of `storePassword`. |
| `ANDROID_KEY_ALIAS` | The value of `keyAlias`. |
| `ANDROID_KEY_PASSWORD` | The value of `keyPassword`. |

Register them once with an administrative GitHub token, which reads the local `keystore.properties` and the keystore itself so that no credential is typed or displayed:

```bash
gh secret set ANDROID_KEYSTORE_BASE64 --body "$(base64 --wrap=0 profi-bot.jks)"
gh secret set ANDROID_KEY_ALIAS --body "$(grep '^keyAlias=' keystore.properties | cut -d= -f2-)"
gh secret set ANDROID_KEYSTORE_PASSWORD --body "$(grep '^storePassword=' keystore.properties | cut -d= -f2-)"
gh secret set ANDROID_KEY_PASSWORD --body "$(grep '^keyPassword=' keystore.properties | cut -d= -f2-)"
```

After that, a release is signed by publishing a GitHub release, and no machine needs a local copy of the keystore beyond the first one.

### Dependencies

| Package | Version | Scope | Purpose |
|---------|---------|-------|---------|
| `androidx.appcompat:appcompat` | 1.7.0 | Runtime | Provides the activity and compat infrastructure. |
| `com.google.android.material:material` | 1.12.0 | Runtime | Provides the Material theme and the switch control. |
| `androidx.constraintlayout:constraintlayout` | 2.1.4 | Runtime | Provides the layout used by the screens. |
| `androidx.work:work-runtime-ktx` | 2.10.0 | Runtime | Schedules the periodic check-in work. |
| `com.squareup.okhttp3:okhttp` | 4.12.0 | Runtime | Provides the HTTP transport for both integrations. |
| `com.google.code.gson:gson` | 2.11.0 | Runtime | Serialises the bot server and Lobyco payloads. |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.9.0 | Runtime | Moves the network work off the main thread. |
| `junit:junit` | 4.13.2 | Test | Executes the unit tests. |

## ⚙️ GitHub Actions

| Workflow | Purpose | What it does |
|----------|---------|--------------|
| [ Android ](https://github.com/hmlendea/profi-bot-android/blob/master/.github/workflows/android.yml) | Build and test | Checks out the repository, sets up JDK 17 and Gradle, builds the debug APK with `./gradlew assembleDebug`, and runs the unit tests with `./gradlew test`. |
| [ GitHub Release ](https://github.com/hmlendea/profi-bot-android/blob/master/.github/workflows/github-release.yml) | Publish a release | Runs when a release is published, sets up JDK 17 and Gradle, restores the release signing configuration from repository secrets, builds the signed release APK with `./gradlew clean assembleRelease`, builds the debug APK with `./gradlew assembleDebug`, and uploads them as `ProfiBotAndroid_v[version].apk` and `ProfiBotAndroid_v[version]_debug.apk`. |

## 🗂️ Project Structure
The application is a single Android module whose logic is grouped by responsibility under `ro.nucilandia.profi.bot`, so that the signing scheme, both integrations, the check-in workflow, and the scheduling concerns remain independently testable.

### Directories

| Directory | Purpose |
|-----------|---------|
| `app/src/main/java/ro/nucilandia/profi/bot` | Activities, the application object, and the shared constants. |
| `app/src/main/java/ro/nucilandia/profi/bot/hmac` | The NuciSecurity-compatible HMAC signer. |
| `app/src/main/java/ro/nucilandia/profi/bot/botserver` | The bot server client, its request headers, and its payload models. |
| `app/src/main/java/ro/nucilandia/profi/bot/lobyco` | The identity provider and Profi mobile-application client and its payload models. |
| `app/src/main/java/ro/nucilandia/profi/bot/checkin` | The complete account and check-in workflow. |
| `app/src/main/java/ro/nucilandia/profi/bot/loyalty` | Prize selection and reconciliation models. |
| `app/src/main/java/ro/nucilandia/profi/bot/scheduling` | Interval derivation, the background worker, the scheduler, and the boot receiver. |
| `app/src/main/java/ro/nucilandia/profi/bot/network` | The shared HTTP transport, the public IP address resolver, and the API exception. |
| `app/src/main/java/ro/nucilandia/profi/bot/settings` | The settings model and its persistence. |
| `app/src/main/java/ro/nucilandia/profi/bot/logging` | The bounded activity log. |
| `app/src/main/java/ro/nucilandia/profi/bot/notification` | The check-in result notification. |
| `app/src/test/java/ro/nucilandia/profi/bot` | The unit tests. |

## 🩺 Troubleshooting

| Symptom | Probable Cause | Resolution |
|---------|----------------|------------|
| The sign-in fails | The server URL, the user name, the password, or the API key is incorrect, or the server is unreachable. | Verify the values against the bot server configuration and confirm that the URL is reachable from the device. |
| The sign-in fails although the API key looks right | The administrator key was supplied instead of the user key. | Use the user key, taken from `securitySettings.userApiKey`; the two keys are separate secrets with no access hierarchy. |
| The sign-in reports that no accounts are registered | The user owns no enabled accounts on the bot server. | Register an account for the user through the bot server administration endpoints. |
| No check-in runs | The automatic check-ins are disabled, or the schedule was cancelled by signing out. | Enable the switch on the main screen and confirm that the connection details are still stored. |
| The check-in result says that the attempt is not eligible | The server rejected the attempt because of a balance limit, a cooldown, or a daily cap. | Read the reported eligibility reason. A cooldown clears within the interval, while a daily or address limit defers the next attempt to the next day. Raise the interval when a cooldown keeps rejecting the runs. |
| The check-in runs late | Battery optimisation or Doze deferred the scheduled work. | Grant the battery optimisation exemption, which is requested when automatic check-ins are enabled and from the settings screen. |
| The balances appear unchanged after a successful check-in | Profi reconciles the check-in balance asynchronously. | Wait for the reconciliation delay and for the next cycle, which refresh the balances again. |
| No notification reports the outcome | The notification permission is missing on Android 13 and later. | Grant the notification permission to the application. |

## 🗺️ Roadmap

See [ROADMAP.md](./ROADMAP.md) for planned work and forthcoming changes.

## 🤝 Contributing

You are welcome to submit any suggestion, feedback, or modification to this project.

When doing so, please:
- Maintain cross-platform compatibility
- Submit focused pull requests that conform to the existing code style
- Maintain your branch synchronised with `master`
- Revise the documentation when functionality changes
- Properly test all modifications, including edge cases and error conditions
- Include tests for additional or modified functionality
- Raise a new [issue](https://github.com/hmlendea/profi-bot-android/issues) for problems or suggestions

See the [Contributing Guidelines](./CONTRIBUTING.md) for details on how to report issues, suggest enhancements, and submit changes.

## 📜 Code of Conduct

See the [Code of Conduct](./CODE_OF_CONDUCT.md) for the standards of conduct expected in all project spaces.

## 🔒 Security

Profi Bot handles credentials that must never be disclosed, so suspected vulnerabilities should be reported privately.

For information on reporting security vulnerabilities, see the [Security Policy](./SECURITY.md).

## 💬 Support

For support, please [open an issue](https://github.com/hmlendea/profi-bot-android/issues).

## 💝 Project Engagement

Discovered a problem with Profi Bot or have a suggestion for it? [Open an issue](https://github.com/hmlendea/profi-bot-android/issues)!

If you find this project useful, consider [funding it](https://hmlendea.go.ro/funding) or starring ⭐️ it on GitHub!

[![Donate](https://raw.githubusercontent.com/hmlendea/readme-assets/master/donate_generic.png)](https://hmlendea.go.ro/funding)

## 📄 License

This project is being distributed under the `GNU General Public License v3.0` or later.
See [LICENSE](./LICENSE) for additional information.
