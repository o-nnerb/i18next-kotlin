# Getting started

Add the dependency, create an instance, and translate.

## Add the dependency

The library is on Maven Central. In a Kotlin Multiplatform or Android project:

```kotlin
dependencies {
    implementation("io.github.o-nnerb:i18next-core:0.1.0")
}
```

It runs on the JVM, Android (API 26 or newer), iOS (`iosArm64`, `iosSimulatorArm64`) and macOS (`macosArm64`), and
needs Kotlin 2.2.21 or newer. Translations over HTTP are a [separate module](http.md).

## Create an instance

Resources are JSON in the [i18next format](https://www.i18next.com/misc/json-format), by language and then namespace.
The default namespace is `translation`. `ResourceJson.parse` reads the JSON text:

```kotlin
import io.github.onnerb.i18next.FallbackLanguages
import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.ResourceJson
```

```kotlin
val english =
    ResourceJson.parse(
        """
        {
          "hello": "Hello",
          "greeting": "Hi {{name}}!",
          "item_one": "{{count}} item",
          "item_other": "{{count}} items"
        }
        """,
    )
val portuguese = ResourceJson.parse("""{ "hello": "Olá" }""")

val i18n =
    I18next {
        lng = "pt-BR"
        fallbackLng = FallbackLanguages.of("en")
        resources =
            mapOf(
                "en" to mapOf("translation" to english),
                "pt" to mapOf("translation" to portuguese),
            )
    }
```

## Translate

```kotlin
i18n.t("hello") // "Olá"
i18n.t("greeting", "name" to "Ana") // "Hi Ana!"
i18n.t("item", "count" to 3) // "3 items"
```

`pt-BR` has no resources, so `hello` comes from `pt`. The other two are not there either and come from `en`, the
fallback.

`t` is not a `suspend` function, and an instance is safe to use from several threads.

> [!TIP]
> Values are HTML-escaped by default, as in i18next. In an app that shows plain text, such as Compose or SwiftUI, turn
> that off with `interpolation { escapeValue = false }`. See [Interpolation](interpolation.md#escaping).

## Next steps

- [Keys and lookup](keys-and-lookup.md): fallbacks, namespaces, context, arrays.
- [Plurals](plurals.md): one key per CLDR category.
- [Interpolation](interpolation.md): variables, nesting, formats.
- [Loading resources](loading-resources.md): read translations from files or a server.
