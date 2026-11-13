# Contributing to Profi Bot

This document covers the guidelines and processes for contributing to this project, including how to report issues, suggest enhancements, submit code changes, and follow project standards.

## 📑 Table of Contents

- [Contributing](#contributing)
  - [Reporting Issues](#reporting-issues)
  - [Suggesting Enhancements](#suggesting-enhancements)
  - [Code Contributions](#code-contributions)
    - [Prerequisites](#prerequisites)
    - [Development Setup](#development-setup)
    - [Making Changes](#making-changes)
    - [Pull Request Guidelines](#pull-request-guidelines)
  - [Code Style](#code-style)
  - [Testing](#testing)
  - [Documentation](#documentation)
  - [Dependencies](#dependencies)
- [Code of Conduct](#code-of-conduct)
- [Security](#security)
- [License](#license)
- [Getting Assistance](#getting-assistance)

## 🤝 Contributing

### Reporting Issues

- Search existing issues first.
- Use the issue templates if available.
- Provide clear reproduction steps.
- Include environment details.

### Suggesting Enhancements

- Check the [ROADMAP](./ROADMAP.md) and the existing discussions.
- Explain the use case and expected conduct.
- Consider the implementation complexity.

### Code Contributions

#### Prerequisites

- JDK 17. The Gradle daemon is pinned to Java 17 through `gradle/gradle-daemon-jvm.properties`, so the build selects it even when a newer JDK is the system default.
- Android SDK with the API 36 platform and build tools.
- A `local.properties` file that declares the SDK location through the `sdk.dir` property.
- A reachable Profi Bot Server when a change is verified against a live service.

#### Development Setup

```bash
# Clone the repository
git clone https://github.com/hmlendea/profi-bot-android.git
cd profi-bot-android

# Declare the local Android SDK
printf 'sdk.dir=/path/to/Android/Sdk\n' > local.properties
```

#### Making Changes

1. Fork the repository.
2. Create a feature branch: `git checkout -b feature/your-feature-name`
3. Make your changes.
4. Run tests: `./gradlew test`
5. Run linters: `./gradlew lint`
6. Commit with clear and descriptive messages.
7. Push to your fork.
8. Open a Pull Request.

#### Pull Request Guidelines

- Target the `master` branch.
- Keep PRs focused and atomic.
- Revise documentation if applicable.
- Include tests for any new functionality.
- Ensure the CI checks pass.

### Code Style

Follow the project's coding standards:
- Four spaces per indentation level, no tabs, and a trailing empty line in every file.
- Descriptive names without abbreviations for types, methods, variables, and parameters.
- One responsibility per type, with logic placed in the package that owns it.
- No comments that restate the code, and no sensitive value in a log message.
- Run `./gradlew lint` before committing.

### Testing

```bash
# Run all tests
./gradlew test

# Run a single test class
./gradlew test --tests "*HmacSignerTests*"
```

Tests must be deterministic and isolated, and a defect correction must be accompanied by a regression test.

### Documentation

- Revise relevant docs for changes.
- Follow the documentation style guide.
- Preview changes locally if possible.
- When updating dependencies or modifying code that affects the project structure, update the relevant documentation files, such as `README.md`, `SECURITY.md`, `ROADMAP.md`, or any other project-specific documentation file, to reflect the changes.

### Dependencies

Direct dependencies are declared in `app/build.gradle.kts`. Prefer the AndroidX and Kotlin libraries already in use, and add a dependency only when the platform or an existing library cannot provide the required behaviour.

## 📜 Code of Conduct

This project follows the [Code of Conduct](./CODE_OF_CONDUCT.md).

## 🔒 Security

Report security vulnerabilities per the [Security Policy](./SECURITY.md).

## 📄 License

By contributing, you agree that your contributions will be licensed under the `GNU General Public License v3.0` or later.

## ❓ Getting Assistance

- [Open an issue](https://github.com/hmlendea/profi-bot-android/issues) for questions and defects.
- Check existing discussions and documentation first.
