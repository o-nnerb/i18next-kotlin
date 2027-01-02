# Events and missing keys

React to what happens inside an instance, and find the keys your translations lack.

## Events

`events` is a `SharedFlow` of `I18nextEvent`. A collector sees what happens from the moment it starts, so start it
before the calls you care about:

```kotlin
val collector =
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
        i18n.events.collect { event ->
            when (event) {
                is I18nextEvent.LanguageChanged -> log("language: ${event.language}")
                is I18nextEvent.FailedLoading -> log("failed: ${event.failure.key}")
                is I18nextEvent.Missing -> log("missing: ${event.missing.key}")
                else -> Unit
            }
        }
    }
```

The flow never completes: cancel the collector, or its scope, when you are done. A collector that falls behind keeps
the newest 1000 events.

The events are `Initialized`, `LanguageChanging`, `LanguageChanged`, `Loaded`, `FailedLoading`, `Missing`, `Added` and
`Removed`.

To redraw a UI when the language changes, collect `LanguageChanged` and call `t` again.

## Missing keys

With `saveMissing` on, a key that `t` can't find is reported to `missingKeyHandler`:

```kotlin
val i18n =
    I18next {
        lng = "en"
        saveMissing = true
        missingKeyHandler = { missing -> log("${missing.namespace}:${missing.key}=${missing.fallbackValue}") }
    }
i18n.t("title", "defaultValue" to "Welcome") // "Welcome"
```

Without a handler, the key goes to the `create` of the backend, if there is one, and is stored, so it resolves from
then on, as in i18next. It is skipped while its namespace isn't loaded, since the namespace may hold it. A handler is
called every time, and every report is also a `Missing` event.

- `saveMissingTo` picks the languages: the fallbacks (the current language when there are none), the current language,
  or all that are searched.
- With a count, `saveMissingPlurals` reports each plural form of the language (`key_one`, `key_other`).
- `updateMissing` also reports keys whose text differs from the `defaultValue` given.
- A key without a `defaultValue` is reported with the key as its value. `missingKeyNoValueFallbackToKey` reports it
  without one, so that a translation tool can tell the two apart.

## What `t` returns for a missing key

`appendNamespaceToMissingKey` makes it come back as `ns:key`, and `parseMissingKeyHandler` lets you choose the text:

```kotlin
parseMissingKeyHandler = { key, defaultValue, _ -> defaultValue ?: "?$key?" }
```
