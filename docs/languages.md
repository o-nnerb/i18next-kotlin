# Languages

Detect the language of the system, change it, and find out which one is in use.

## Detection

Set `languageDetector` and leave `lng` unset. `initialize` asks the detector:

```kotlin
val i18n =
    I18next {
        fallbackLng = FallbackLanguages.of("en")
        supportedLngs = listOf("en", "pt")
        languageDetector = SystemLanguageDetector()
        backend = FileSystemBackend(localesPath)
    }
i18n.initialize()
```

The detector gives candidates, the most wanted first. The first one that `supportedLngs` allows wins. If none is
allowed, the closest supported language is used (`pt-BR` gives `pt`), and then the first fallback.

`SystemLanguageDetector` reads the default locale on the JVM and Android, and the preferred languages of the user on
iOS and macOS.

## A detector of your own

Implement `LanguageDetector` to read the language from somewhere else, such as a setting of your app.
`cacheUserLanguage` is called with each language that becomes active, so that you can save it:

```kotlin
class SavedLanguage(
    private var saved: String?,
) : LanguageDetector {
    override suspend fun detect(): List<String> = listOfNotNull(saved)

    override suspend fun cacheUserLanguage(language: String) {
        saved = language
    }
}
```

An Android app that wants the whole list of languages of the user can return it from `detect`, using `LocaleList`.

## Changing the language

`changeLanguage` loads the new language and then makes it active. `setLanguage` switches at once and loads nothing,
which is enough when all the resources are already there. `changeLanguage(null)` asks the detector again, and changes
nothing without one.

```kotlin
i18n.changeLanguage("pt-BR")
i18n.language // "pt-BR"
```

See [Loading resources](loading-resources.md#changing-the-language) for what happens when several changes overlap.

Codes are normalized, so `pt-br` becomes `pt-BR`. `lng` in a call uses another language once, without changing
anything:

```kotlin
i18n.t("hello", "lng" to "en") // "Hello"
```

## Resolved language and direction

`resolvedLanguage` is the first language of the search order that has translations. It is the one to mark in a
language picker: with `pt-BR` active and only `pt` available, it is `pt`. `dir` tells which way a language is written:

```kotlin
i18n.resolvedLanguage // "pt"
i18n.dir() // LanguageDirection.LTR
i18n.dir("ar-EG") // LanguageDirection.RTL
```

`languages` is the whole search order for the active language.
