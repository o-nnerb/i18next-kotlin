# Keys and lookup

How a key is found: languages, namespaces and context, and what can be returned besides a text.

The examples use these two namespaces, in English:

```json
{
  "friend": "A friend",
  "friend_male": "A boyfriend",
  "steps": ["Open {{app}}", "Sign in"],
  "settings": { "title": "Settings", "language": "Language" }
}
```

```json
{ "ok": "OK" }
```

The first is `translation`, the default namespace, and the second is `common`.

## Languages

`t` looks in the active language, then in the shorter forms of its tag (`zh-Hant-TW`, `zh-Hant`, `zh`), then in the
fallbacks. There is no fallback until you set one:

```kotlin
fallbackLng = FallbackLanguages.of("en")
```

A list per language is also possible, where `default` applies to every language not named:

```kotlin
fallbackLng = FallbackLanguages.PerLanguage(mapOf("pt" to listOf("es", "en"), "default" to listOf("en")))
```

`load` narrows which forms of a tag are searched and loaded (`LoadStrategy.CURRENT_ONLY` or `LANGUAGE_ONLY`), and
`supportedLngs` restricts which languages are used at all.

## Missing keys

A key that isn't found comes back as it is, or as the `defaultValue` of the call. Give several keys to use the first
one that resolves, and use `exists` to ask without translating:

```kotlin
i18n.t("missing") // "missing"
i18n.t("missing", "defaultValue" to "Not found") // "Not found"
i18n.t(listOf("error.404", "settings.title")) // "Settings"
i18n.exists("settings.title") // true
```

An empty text counts as missing unless `returnEmptyString` is on. To be told which keys are missing, see
[Events and missing keys](events-and-missing-keys.md).

## Nested keys and namespaces

A dot walks into nested objects, and `ns:key` names a namespace:

```kotlin
i18n.t("settings.title") // "Settings"
i18n.t("common:ok") // "OK"
i18n.t("ok", "ns" to "common") // "OK"
```

Without either, `t` searches `defaultNS`, and then `fallbackNS`. `setDefaultNamespace` changes the first one later.

The separators are `keySeparator` and `nsSeparator`. If your keys are whole sentences, set both to null.

## Context

`context` picks the `key_context` variant, and falls back to the plain key:

```kotlin
i18n.t("friend", "context" to "male") // "A boyfriend"
i18n.t("friend", "context" to "female") // "A friend"
```

## Arrays and objects

`t` returns text. `translate` returns what the resource holds, as a `JsonElement`, with every text in it translated:

```kotlin
val steps = i18n.translate("steps", TranslationOptions(variables = mapOf("app" to JsonPrimitive("Mail"))))
steps.jsonArray.map { it.jsonPrimitive.content } // listOf("Open Mail", "Sign in")
```

`joinArrays` makes `t` join an array into one text:

```kotlin
val options =
    TranslationOptions(
        variables = mapOf("app" to JsonPrimitive("Mail")),
        joinArrays = " > ",
    )
i18n.t("steps", options) // "Open Mail > Sign in"
```

`details` tells where a text came from:

```kotlin
val details = i18n.details("friend", TranslationOptions(context = "male"))
details.usedNS // "translation"
details.usedLng // "en"
details.exactUsedKey // "friend_male"
```

When `t` reaches an object or array and `returnObjects` is off, it returns the key, or what your
`returnedObjectHandler` gives. A `null` in the resources counts as missing unless `returnNull` is on.

## A function for one screen

`getFixedT` binds a language, namespaces or a key prefix, so that a screen can write short keys:

```kotlin
val settings = i18n.getFixedT(keyPrefix = "settings")
settings("title") // "Settings"
```

A call can still override what is bound, and `TranslationOptions(keyPrefix = "")` switches the prefix off for one call.
