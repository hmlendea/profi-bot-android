# Security Policy

This policy states how suspected vulnerabilities in Profi Bot are reported and handled, and which releases receive security maintenance. The application is installed from source or from a GitHub release, and it handles credentials that deserve a careful disclosure process.

## 📑 Table of Contents

- [Supported Versions](#supported-versions)
- [Reporting a Vulnerability](#reporting-a-vulnerability)
- [Scope](#scope)
- [Disclosure Policy](#disclosure-policy)
- [Automated Security Scanning](#automated-security-scanning)
- [Safe Harbour](#safe-harbour)
- [Recognition](#recognition)

## 🛡️ Supported Versions

Use this table to indicate which project versions currently receive security maintenance.

| Version | Distribution Channel | Supported |
|---------|--------------------|-----------|
| Latest version | GitHub Releases | ✅ |
| Latest version | Installation from source | ✅ |
| Latest version | Unofficial third-party distribution channels | ❌ |
| Preceding versions | Any distribution channel | ❌ |

## 🚨 Reporting a Vulnerability

Please do not disclose suspected vulnerabilities publicly before maintainers have had an opportunity to validate and remediate them.

To report a vulnerability:
- [GitHub Security Advisories](https://github.com/hmlendea/profi-bot-android/security/advisories)
- Contact the maintainers directly

## 📌 Scope

The original maintainers are not responsible for changes, modifications, or security issues introduced by downstream forks.

The subsequent report categories are in scope for this repository:
- Leakage of the bot server API key, the bot server password, or an account password through storage, logs, notifications, or the user interface.
- Incorrect or weakened HMAC signing that would let a request be replayed or forged against the bot server.
- Missing or incorrect permission, backup, or device-transfer declarations that expose credentials.
- Defects that let one account operate on the data or transactions of another user.

The subsequent categories are out of scope unless explicitly stated to the contrary:
- The behaviour of the Profi Bot Server, the Lobyco identity provider, or the Profi mobile-application APIs.
- The security of a self-hosted bot server, including its configuration, its data store, and its administration endpoints.
- A device that is rooted, or that is otherwise already compromised.
- Missing hardening on a device whose user has disabled the platform protections.
- Social engineering against a user of the application.

## 📢 Disclosure Policy

This project follows coordinated disclosure:
1. Vulnerabilities are investigated privately.
2. A remediation plan is prepared and validated.
3. Public disclosure is published after a fix, mitigation, or agreed risk decision is available.
4. Credit is attributed in accordance with reporter preference and project policy.

## 🔍 Automated Security Scanning

This repository runs automated security scans on every push, pull request, and weekly schedule. The scan includes:
- **Vulnerable dependency detection** Submits the resolved Gradle dependency graph so that vulnerable dependencies raise Dependabot alerts
- **CodeQL static analysis** Performs semantic code analysis to detect security issues in the Kotlin and Java source code

Results are published to the [Security](https://github.com/hmlendea/profi-bot-android/security) tab and the [Actions](https://github.com/hmlendea/profi-bot-android/actions/workflows/security.yml) workflow page.

## 🧾 Safe Harbour

If your investigation is conducted in good faith, confined to authorised scope, and disclosed responsibly, the maintainers will not pursue action for policy-compliant activity.

## 🙏 Recognition

We appreciate responsible disclosure. Reporters who desire public attribution may be acknowledged in release notes, advisories, or a dedicated acknowledgements section.
