# Gradle Plugins

- [Plugins](#plugins)
- [Quick start](#quick-start)
- [Migrating from 2.0.0 to 3.0.0](#migrating-from-200-to-300)
- [Requirements](#requirements)
- [Cutting a release](#cutting-a-release)
- [License](#license)

[![Build](https://github.com/denis-markushin/gradle-plugins/actions/workflows/gradle-ci.yml/badge.svg)](https://github.com/denis-markushin/gradle-plugins/actions/workflows/gradle-ci.yml)
[![Gradle Plugin Portal](https://img.shields.io/gradle-plugin-portal/v/org.demalab.spring-service?label=plugin%20portal)](https://plugins.gradle.org/u/dmarkushin)
[![License](https://img.shields.io/github/license/denis-markushin/gradle-plugins)](LICENSE)
[![JDK](https://img.shields.io/badge/JDK-25%2B-blue)](#requirements)

A multi-module repository hosting opinionated Gradle convention plugins published under the `org.demalab` group on
the [Gradle Plugin Portal](https://plugins.gradle.org/u/dmarkushin).

## Plugins

| Plugin ID                                                                      | Description                                                                    |
|--------------------------------------------------------------------------------|--------------------------------------------------------------------------------|
| [`org.demalab.spring-service`](build-logic/spring-service/README.md)           | Convention plugin for production-ready Spring Boot microservices               |
| [`org.demalab.kotlin-library`](build-logic/kotlin-library/README.md)           | Convention plugin for Kotlin library projects                                  |
| [`org.demalab.kotlin`](build-logic/kotlin/README.md)                           | Foundational Kotlin convention plugin (toolchain, compiler args)               |
| [`org.demalab.spotless`](build-logic/spotless/README.md)                       | Spotless code formatting convention plugin                                     |
| [`org.demalab.jcabi`](build-logic/jcabi-gradle-plugin/README.md)               | Wires jcabi-aspects AspectJ post-compile weaving into your build               |
| [`org.demalab.jooq-codegen`](build-logic/jooq-codegen-gradle-plugin/README.md) | Generates jOOQ sources from a Liquibase changelog via Testcontainers           |
| [`org.demalab.openapi-contracts`](build-logic/openapi-contracts-gradle-plugin/README.md) | Publishes every OpenAPI spec under a docs tree as its own versioned client artifact |

## Quick start

All plugins are published to the Gradle Plugin Portal, so no extra plugin repository is needed. The plugins declare no
dependency repositories: list them in `settings.gradle.kts`.

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
  repositories {
    mavenCentral()
  }
}
```

```kotlin
// build.gradle.kts
plugins {
  id("org.demalab.spring-service") version "3.0.0"
}
```

Each plugin's README lists what it configures and which options it exposes.

## Migrating from 2.0.0 to 3.0.0

`org.demalab.kotlin` stopped adding `mavenLocal()` and `mavenCentral()` to each project. This also
affects `org.demalab.kotlin-library` and `org.demalab.spring-service`, which apply the Kotlin plugin.
List all required dependency repositories under `dependencyResolutionManagement.repositories` in
`settings.gradle.kts`, as shown above. Add `mavenLocal()` there if the build uses locally published artifacts.

Keep the existing `org.demalab` plugin IDs and update their versions. The
[comparison of v2.0.0 and v3.0.0](https://github.com/denis-markushin/gradle-plugins/compare/v2.0.0...v3.0.0)
also includes the addition of the opt-in [`org.demalab.openapi-contracts`](build-logic/openapi-contracts-gradle-plugin/README.md) plugin.

## Requirements

- Java 25 — the Gradle daemon itself must run on JDK 25 or newer
- Gradle 9+

## Cutting a release

Releases are cut from the GitHub **Actions** tab with the manual **Release** workflow, which asks for a release type:

- **MAJOR** / **MINOR** — run from the `master` branch.
- **PATCH** — run from a `release/*` branch.

Vercraft's `makeRelease` creates and pushes the release branch and tag for MAJOR and MINOR. For PATCH,
the workflow tags the selected release branch with the project version calculated by Vercraft. The tag push triggers
`publish-plugin.yml`, which publishes the plugins to the Gradle Plugin Portal.

The Release workflow then updates the README examples on `master` to the latest stable version from
this repository's release tags.

## License

[Apache License 2.0](LICENSE)
