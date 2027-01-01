# i18next-kotlin

A Kotlin/JVM port of [i18next](https://github.com/i18next/i18next), and the sibling of
[i18next-swift](https://github.com/o-nnerb/i18next-swift).

> [!NOTE]
> Work in progress and not published yet.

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
        backend = FileSystemBackend(File("locales"))
    }
i18n.initialize()
i18n.changeLanguage("es-AR")
```

Over HTTP, with the `http` module:

```kotlin
backend = HttpBackend("https://cdn.example.com/app", cacheDirectory = File(context.cacheDir, "i18n"))
```

It asks for `locales/{{lng}}/{{ns}}.json` (see `loadPath`). Responses are cached as their headers allow, and the last
copy is used when the server can't be reached. Bundles passed in `resources` with `partialBundledLanguages` are not
read again by themselves: call `reloadResources()` to refresh them.

`i18n.events` is a `SharedFlow` of what happens: loading, language changes, missing keys.

## Scope of the first version

- Core: `t()`, plurals and interpolation.
- HTTP backend.

Formatters and ICU come later. Kotlin Multiplatform is not a goal of this version.

## Modules

| Module | Package |
| --- | --- |
| `core` | `io.github.onnerb.i18next` |
| `http` | `io.github.onnerb.i18next.http` |

## Building

Requires JDK 21.

## Checking on Android

`android-check` runs the library on a device: an app shrunk by R8 that uses the published artifacts, and every i18next
scenario on Android's runtime. CI runs it on API 26 and 36. To run it here, with the Android SDK and an emulator:

```sh
./gradlew publishAllPublicationsToConsumerCheckRepository
./gradlew -p android-check assembleAndroidTest :app:assembleRelease
android-check/run.sh emulator-5554
```

## Compatibility

- Consumable from Kotlin 2.2.21 or newer.
- Java 11 bytecode. Android 8 (API 26) is the oldest Android target.
- `compileSdk` 36 or newer.

Dependencies have to be releases that Kotlin 2.2.21 can read. CI builds `consumer-check` with that version.
To run it locally:

```bash
./gradlew publishAllPublicationsToConsumerCheckRepository
```

```bash
./gradlew -p consumer-check compileKotlin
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
or their samples, or when the CLDR inside Node.js gives different BCP 47 aliases.

## Releasing

Push a version tag without a `v` prefix, on a commit of `main`:

```bash
git tag -s 0.1.0 -m 0.1.0
git push origin 0.1.0
```

The `CI` workflow runs all its checks, then builds, signs and uploads `i18next-core` and `i18next-http` to the Central Portal. Nothing is
public until the deployment is published by hand at <https://central.sonatype.com/publishing/deployments>. A version
published on Maven Central can't be changed or removed.

## Third-party data

The plural rules and BCP 47 aliases come from the Unicode CLDR ([Unicode-3.0](https://www.unicode.org/license.txt)). The conformance
scenarios come from the i18next test suite (MIT).
