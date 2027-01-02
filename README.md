# i18next-kotlin

[![CI](https://github.com/o-nnerb/i18next-kotlin/actions/workflows/kotlin-ci.yaml/badge.svg?branch=main)](https://github.com/o-nnerb/i18next-kotlin/actions/workflows/kotlin-ci.yaml)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.o-nnerb/i18next-core)](https://central.sonatype.com/artifact/io.github.o-nnerb/i18next-core)
![Kotlin 2.2.21+](https://img.shields.io/badge/Kotlin-2.2.21%2B-7F52FF?logo=kotlin&logoColor=white)
![Platforms](https://img.shields.io/badge/platforms-JVM%20%7C%20Android%20%7C%20iOS%20%7C%20macOS-blue)
[![License: MIT](https://img.shields.io/badge/license-MIT-green)](LICENSE)

A Kotlin Multiplatform port of [i18next](https://github.com/i18next/i18next), and the sibling of
[i18next-swift](https://github.com/o-nnerb/i18next-swift).

## Installation

From Maven Central:

```kotlin
dependencies {
    implementation("io.github.o-nnerb:i18next-core:0.1.0")
    // Optional: number, currency, datetime, relativetime and list formatters. Not in a release yet.
    // Optional: translations over HTTP. 0.1.0 is for the JVM and Android only.
    implementation("io.github.o-nnerb:i18next-http:0.1.0")
    // Optional: ICU MessageFormat. Not in a release yet.
}
```

In a multiplatform project they all go in `commonMain`, except that `i18next-http` 0.1.0 is for `androidMain` or
`jvmMain` only.

> [!NOTE]
> Before 1.0, a new version may change the API.

## Usage

```kotlin
val i18n =
    I18next {
        lng = "es-AR"
        fallbackLng = FallbackLanguages.of("pt")
        resources = mapOf("pt" to mapOf("translation" to ResourceJson.parse("""{"item_other":"{{count}} itens"}""")))
    }

i18n.t("item", "count" to 3) // "3 itens"
```

Variables go inline (`t("hi", "name" to "Ana")`), as do `count`, `context`, `ordinal`, `defaultValue`, `lng` and
`ns`. `TranslationOptions` holds every option of a call.

With a `Backend`, bundles are loaded as they are needed. Loading and changing language are `suspend` functions, `t`
is not:

```kotlin
val i18n =
    I18next {
        lng = "pt-BR"
        fallbackLng = FallbackLanguages.of("pt")
        backend = FileSystemBackend("locales")
    }
i18n.initialize()
i18n.changeLanguage("es-AR")
```

Over HTTP, with the `http` module:

```kotlin
backend = httpBackend("https://cdn.example.com/app", cacheDirectory = cachePath)
```

`httpBackend` works from common code: it uses OkHttp on the JVM and Android, and `URLSession` on iOS and macOS. Each
platform also has an `HttpBackend` class; on Android, `HttpBackend(url, client = okHttpClient)` reuses yours.

It asks for `locales/{{lng}}/{{ns}}.json` (see `loadPath`). Responses are cached as their headers allow, and the last
copy is used when the server can't be reached. Bundles passed in `resources` with `partialBundledLanguages` are not
read again by themselves: call `reloadResources()` to refresh them.

## Formatters

With the `formatters` module, templates can use i18next's built-in formatters:

```kotlin
val i18n =
    I18next {
        lng = "pt-BR"
        formats = BuiltInFormats.all // or i18n.addBuiltInFormats() on an existing instance
        resources = mapOf("pt-BR" to mapOf("translation" to ResourceJson.parse("""{"total":"{{v, currency(BRL)}}"}""")))
    }

i18n.t("total", "v" to 1234.5) // "R$ 1.234,50"
```

Numbers and dates are written by each platform: `java.text` and `java.time` on the JVM and Android, Foundation on iOS
and macOS. So those texts can differ a little between platforms and system versions (spaces, symbols, punctuation), and
not everything `Intl` does is available everywhere. Relative times and lists come from Unicode CLDR tables in the
library, so they read the same everywhere (the number inside a relative time is the platform's).

What can't be done leaves the value as it was:

| | JVM and Android | iOS and macOS |
| --- | --- | --- |
| `number`, `currency` | yes | yes |
| `notation: scientific` and `engineering` | plain numbers | plain numbers |
| `notation: compact`, `currencyDisplay: narrowSymbol` | no | no |
| `style: unit`, `currencyDisplay: name`, `currencySign: accounting` | no | yes |
| `datetime` with `dateStyle` and `timeStyle` | yes | yes |
| `datetime` with fields (`month: long`, `hour: numeric`, …) | Android, or JDK 19 and newer | yes |
| `relativetime`, `list` | yes | yes |

On JDK 19 and newer some sets of fields have no pattern (`dayPeriod`, `fractionalSecondDigits`, a weekday with only a
year, `timeZoneName: longOffset`) and keep the value. The JVM and Android write every date in the Gregorian calendar,
also in locales where Foundation uses another, such as `th-TH`, `fa-IR` or `ar-SA`, and the two group digits
differently in a few locales (`hi-IN`, `es`, `pl`).

On the JVM and Android, a formatter of your own registered with the same name fills a gap.

`i18n.events` is a `SharedFlow` of what happens: loading, language changes, missing keys.

## ICU MessageFormat

With the `icu` module, translations are ICU messages instead of `{{value}}` templates, as with `i18next-icu`:

```kotlin
val i18n =
    I18next {
        lng = "en"
        messageFormat = IcuMessageFormat()
        resources =
            mapOf("en" to mapOf("translation" to ResourceJson.parse(
                """{"files":"{count, plural, =0 {No files} one {# file} other {# files}}"}""",
            )))
    }

i18n.t("files", "count" to 1500) // "1,500 files"
```

Arguments are `{name}`, `{name, number}`, `{name, date}`, `{name, time}`, `plural`, `selectordinal` and `select`. A
message chooses its plural and context forms itself, so keys have no suffixes, and `$t(…)` and `returnObjects` don't
apply. Post-processors still run. Any other syntax can be plugged in by implementing `MessageFormat`, in `core`.

Numbers and dates are formatted by the platform (`java.text` and `java.time`, or Foundation), which covers less than
`Intl`:

| | JVM and Android | iOS and macOS |
| --- | --- | --- |
| Decimal, percent and currency, with digits, grouping, sign and rounding | yes | yes |
| Units, compact, scientific and engineering notation, currency names | no | no |
| `short`, `medium`, `long`, `full` dates and times | yes | yes |
| Any date skeleton | only those with the fields of a style, a single field, or the time | yes |

The JVM and Android write every date in the Gregorian calendar, also in locales where Foundation uses another, such as
`th-TH`, and the two group digits differently in a few locales (`hi-IN`, `es`, `pl`).

A message that asks for what isn't available is shown as written, or goes to the `errorHandler`. Formatters of your own
can be given in `IcuMessageFormat(formats = …)`, as `number` and `datetime`: they receive the `Intl` options of the
style or skeleton.

The `formatters` module has such a pair, and covers what its own table above says:
`IcuMessageFormat(formats = BuiltInFormats.all)`. It needs that module as a dependency of your own.

## Guides

- [Getting started](docs/getting-started.md)
- [Coming from i18next](docs/coming-from-i18next.md)
- [Keys and lookup](docs/keys-and-lookup.md)
- [Interpolation](docs/interpolation.md)
- [Plurals](docs/plurals.md)
- [Languages](docs/languages.md)
- [Loading resources](docs/loading-resources.md)
- [HTTP backend](docs/http.md)
- [Seeding and cloning instances](docs/instances.md)
- [Events and missing keys](docs/events-and-missing-keys.md)

## Scope of the first version

- Core: `t()`, plurals and interpolation.
- HTTP backend.
- Built-in formatters.
- ICU MessageFormat.

## Modules

| Module | Package | Targets |
| --- | --- | --- |
| `core` | `io.github.onnerb.i18next` | JVM (and Android), `iosArm64`, `iosSimulatorArm64`, `macosArm64` |
| `formatters` | `io.github.onnerb.i18next.formatters` | JVM (and Android), `iosArm64`, `iosSimulatorArm64`, `macosArm64` |
| `http` | `io.github.onnerb.i18next.http` | JVM (and Android), `iosArm64`, `iosSimulatorArm64`, `macosArm64` |
| `icu` | `io.github.onnerb.i18next.icu` | JVM (and Android), `iosArm64`, `iosSimulatorArm64`, `macosArm64` |

Gradle picks the right artifact of each target. Maven users depend on the `-jvm` artifacts.

## Building

Requires JDK 21, and a Mac with Xcode for the Apple targets. The tests are `./gradlew jvmTest` and
`./gradlew macosArm64Test iosSimulatorArm64Test`.

## Checking on Android

`android-check` runs the library on a device: an app shrunk by R8 that uses the published artifacts, and every i18next
scenario on Android's runtime. CI runs it on API 26 and 36. To run it here, with the Android SDK and an emulator:

```sh
./gradlew publishAllPublicationsToConsumerCheckRepository
./gradlew -p android-check assembleAndroidTest :app:assembleRelease
android-check/run.sh emulator-5554
```

## Compatibility

- Consumable from Kotlin 2.2.21 or newer, on every target. The library is built with that version, as Kotlin/Native
  can't read what a newer one writes.
- Java 11 bytecode. Android 8 (API 26) is the oldest Android target.
- `compileSdk` 36 or newer.

Dependencies have to be releases that Kotlin 2.2.21 can read. CI builds `consumer-check` and
`consumer-check-kmp` with that version. To run them locally:

```bash
./gradlew publishAllPublicationsToConsumerCheckRepository
```

```bash
./gradlew -p consumer-check compileKotlin
```

```bash
./gradlew -p consumer-check-kmp macosArm64Test iosSimulatorArm64Test
```

```bash
./gradlew build
```

## License

MIT. See [LICENSE](LICENSE).

## Documentation

[Dokka](https://github.com/Kotlin/dokka) builds the API reference from the KDoc comments: `./gradlew dokkaGenerate` writes it
to `build/dokka/html` of each module, and releases ship it in the javadoc jar.

## Data updates

The `Update CLDR data` workflow runs monthly and opens a pull request when a new CLDR release changes the plural rules
or their samples, or when the CLDR inside Node.js gives different BCP 47 aliases, relative times or list patterns
(`scripts/generate-formatter-data.js`).

## Releasing

Push a version tag without a `v` prefix, on a commit of `main`:

```bash
git tag -s 0.1.0 -m 0.1.0
git push origin 0.1.0
```

The `CI` workflow runs all its checks, then builds, signs and uploads `i18next-core`, `i18next-formatters`, `i18next-http` and
`i18next-icu` to the Central Portal. Nothing is
public until the deployment is published by hand at <https://central.sonatype.com/publishing/deployments>. A version
published on Maven Central can't be changed or removed.

## Third-party data

The plural rules, BCP 47 aliases, relative times and list patterns come from the Unicode CLDR
([Unicode-3.0](https://www.unicode.org/license.txt)). The conformance scenarios come from the i18next and i18next-icu test
suites (MIT).
