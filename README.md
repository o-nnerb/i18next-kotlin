# i18next-kotlin

A Kotlin Multiplatform port of [i18next](https://github.com/i18next/i18next), and the sibling of
[i18next-swift](https://github.com/o-nnerb/i18next-swift).

## Installation

From Maven Central:

```kotlin
dependencies {
    implementation("io.github.o-nnerb:i18next-core:0.1.0")
    // Optional: number, currency, datetime, relativetime and list formatters.
    implementation("io.github.o-nnerb:i18next-formatters:0.1.0")
    // Optional: translations over HTTP, on the JVM and Android.
    implementation("io.github.o-nnerb:i18next-http:0.1.0")
}
```

In a multiplatform project, `i18next-core` and `i18next-formatters` go in `commonMain` and `i18next-http` in `androidMain` or `jvmMain`.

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

Over HTTP, with the `http` module, on the JVM and Android:

```kotlin
backend = HttpBackend("https://cdn.example.com/app", cacheDirectory = File(context.cacheDir, "i18n"))
```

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

On the JVM and Android, a formatter of your own registered with the same name fills a gap.

`i18n.events` is a `SharedFlow` of what happens: loading, language changes, missing keys.

## Scope of the first version

- Core: `t()`, plurals and interpolation.
- HTTP backend.
- Built-in formatters.

ICU comes later, as does the `http` module for iOS and macOS. There, write a `Backend` or use
`FileSystemBackend` and `InMemoryBackend`.

## Modules

| Module | Package | Targets |
| --- | --- | --- |
| `core` | `io.github.onnerb.i18next` | JVM (and Android), `iosArm64`, `iosSimulatorArm64`, `macosArm64` |
| `formatters` | `io.github.onnerb.i18next.formatters` | JVM (and Android), `iosArm64`, `iosSimulatorArm64`, `macosArm64` |
| `http` | `io.github.onnerb.i18next.http` | JVM (and Android) |

Gradle picks the right artifact of each target. Maven users of `core` and `formatters` depend on `i18next-core-jvm` and `i18next-formatters-jvm`.

## Building

Requires JDK 21, and a Mac with Xcode for the Apple targets. The tests are `./gradlew jvmTest test` and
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

The `CI` workflow runs all its checks, then builds, signs and uploads `i18next-core`, `i18next-formatters` and `i18next-http` to the Central Portal. Nothing is
public until the deployment is published by hand at <https://central.sonatype.com/publishing/deployments>. A version
published on Maven Central can't be changed or removed.

## Third-party data

The plural rules, BCP 47 aliases, relative times and list patterns come from the Unicode CLDR ([Unicode-3.0](https://www.unicode.org/license.txt)). The conformance
scenarios come from the i18next test suite (MIT).
