# Privacy and Personal Data

This document describes how Profi Bot, at [https://github.com/hmlendea/profi-bot-android](https://github.com/hmlendea/profi-bot-android), manages personal data. It covers the application conduct and verified integrations described below. The application is an Android client that an operator installs on their own device and points at their own Profi Bot Server, so the instance operator has separate responsibilities described below.

## 📑 Table of Contents

- [What This Document Covers](#what-this-document-covers)
- [Self-Hosted Deployments](#self-hosted-deployments)
- [Data We Handle](#data-we-handle)
  - [Data Provided to the Application](#data-provided-to-the-application)
  - [Data Generated or Collected by the Application](#data-generated-or-collected-by-the-application)
  - [Data Received from Integrations](#data-received-from-integrations)
- [Processing and Use](#processing-and-use)
- [Storage, Retention, and Deletion](#storage-retention-and-deletion)
- [External Processing and Integrations](#external-processing-and-integrations)
- [User Controls and Requests](#user-controls-and-requests)
- [International Transfers](#international-transfers)
- [Data Protection and Security](#data-protection-and-security)
- [Document Changes](#document-changes)
- [Contact](#contact)

## 🔎 What This Document Covers

This document describes how Profi Bot at [https://github.com/hmlendea/profi-bot-android](https://github.com/hmlendea/profi-bot-android) manages personal data. It covers the application conduct and verified integrations described below. The software is self-hosted in the sense that a user installs the application and connects it to a Profi Bot Server they control, so the instance operator has separate responsibilities described below.

## 🏠 Self-Hosted Deployments

This document covers the Profi Bot Android application only. The maintainers do not operate a bot server, and they neither receive nor store any data from a deployment.

The operator of the bot server controls its configuration, its data store, its logs, its backups, and its access controls, including the accounts and QR codes that the application reads. The application sends account credentials, balances, check-in records, and prizes to that server, and the operator decides how long the server retains them.

The first public IP address resolution request, the authenticating requests, and the loyalty requests are described below. None of them is directed at the maintainers.

## 📥 Data We Handle

### Data Provided to the Application

- The Profi Bot Server base URL, the bot server user name, the bot server user password, and the bot server user API key, all entered by the user on the sign-in screen.
- The check-in interval and the random jitter, entered by the user on the settings screen.

### Data Generated or Collected by the Application

- A bounded activity log that records the outcome of the check-ins performed on the device.
- The completion time and the summary of the most recent check-in.

The application does not collect analytics, diagnostics, telemetry, crash reports, or advertising identifiers, and it does not contact any service other than the integrations listed below.

### Data Received from Integrations

- Account identifiers, account phone numbers, account email addresses, account names, account passwords, balances, and lifetime balances, read from the configured Profi Bot Server.
- QR code identifiers, descriptions, store names, and store types, read from the configured Profi Bot Server.
- Check-in eligibility decisions and prize availability, read from the configured Profi Bot Server.
- The member profile, available balance, lifetime balance, coupons, collectible cards, current game, and check-in responses, read from the Lobyco and Profi mobile-application services after authenticating with the account credentials.
- The public IP address of the device, read from `api.ipify.org`.

## 🧭 Processing and Use

The application processes the data described above for these verified functions:
- Authenticating against the configured bot server — the base URL, user name, password, and API key.
- Retrieving the accounts, the QR codes, and the prizes of the authenticated user — the base URL, API key, and user name.
- Signing the account-scoped requests — the account password.
- Authenticating each selected account and performing the loyalty operations — the account login identifier, the account password, and the resulting OAuth access token.
- Reporting the balances, the check-ins, and the prizes to the configured bot server — the account identifier, the account password, the balances, the check-in details, and the prize details.
- Recording the network that performed a check-in — the public IP address of the device.
- Explaining what the background scheduler did — the activity log entries.

## 🗄️ Storage, Retention, and Deletion

The connection details, the scheduling settings, the most recent check-in state, and the activity log are stored in the private shared preferences of the application, which are not encrypted. Per-account OAuth sessions are stored in separate files in the private application storage. Android backup and device transfer are disabled for the application, so these values are not copied off the device by the platform.

The activity log retains at most the most recent 100 entries and can be cleared from the settings screen. Every stored value is removed when the user signs out.

Account passwords retrieved from the bot server are held in memory for the duration of a single workflow. OAuth access tokens are stored in the private application storage in a separate session file per account and are held in memory during the workflow. A cached token is removed when it expires, when the service rejects it, or when the user signs out.

The data sent to the configured bot server is stored by that server according to the policy and retention configuration chosen by its operator.

## 🔗 External Processing and Integrations

| Service or integration | Purpose | Data involved | Configuration or documentation |
|-----------------------|---------|---------------|--------------------------------|
| Profi Bot Server | Provides the account credentials and QR codes and records the balances, check-ins, and prizes | Server base URL, user name, API key, account identifier, account password, balances, check-in details, prizes, timestamp, and public IP address | Configured on the sign-in screen |
| Lobyco identity provider | Authenticates each selected account | Account login identifier and account password, within an OAuth 2.0 authorization-code flow | Fixed client identifier `mobile-app` |
| Profi and Lobyco mobile APIs | Provides the profile, balance, statistics, game, coupon, card, and check-in operations | OAuth access token and the account profile and loyalty data | Fixed endpoint configuration |
| `api.ipify.org` | Supplies the public IP address recorded with every check-in | The public IP address of the device | Fixed resolver URL |

## ⚙️ User Controls and Requests

The following documented controls or request procedures are available:
- Correct or replace the connection details — the settings screen rewrites the stored values.
- Remove every stored value, including the connection details and the activity log — the sign-out action on the main screen.
- Clear the activity log alone — the clear action on the settings screen.
- Stop the scheduled check-ins — disable the switch on the main screen, which cancels the pending background work.
- Uninstall the application — removes every value the application stored on the device.

Requests concerning data held by the configured bot server or by the Lobyco and Profi services must be directed to the operator of that server or to the corresponding service.

## 🌍 International Transfers

The application sends data to the Profi Bot Server that the user configures, which may be hosted in any country, and to the Lobyco and Profi services and the IP address resolver, which are Internet-accessible services whose processing locations are outside the control of the maintainers. The deployment location of the bot server is controlled by the instance operator.

## 🛡️ Data Protection and Security

The application restricts itself to the data required for the check-in workflow, keeps credentials out of every log message and notification, and relies on the private application storage of the platform to isolate the stored values from other applications. Android backup and device transfer are disabled so that the stored credentials are not copied to cloud or to another device.

No method of storage or transmission is perfectly secure, and no absolute security is promised. A user should keep the device protected with the platform lock screen and should treat the bot server credentials as sensitive, because they provide access to every account that the user owns on that server.

The original maintainers are not responsible for changes, modifications, or privacy issues introduced by downstream forks.

## 🔄 Document Changes

Update this document when application data processes, storage, integrations, or deployment responsibilities change. The current version is published at [PRIVACY.md](./PRIVACY.md).

## 📬 Contact

For questions about application data handling, contact the project maintainers through the [issue tracker](https://github.com/hmlendea/profi-bot-android/issues). For a self-hosted bot server, contact the instance operator, unless the project explicitly manages the request. Include the application version and a description of the data process concerned; do not send passwords, API keys, access tokens, or other secrets.
