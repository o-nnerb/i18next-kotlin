# Interpolation

Put values into a translation, nest one translation in another, and transform the result.

To write translations as ICU MessageFormat instead, which replaces everything on this page but post-processing, see
[ICU MessageFormat](../README.md#icu-messageformat).

The examples use these resources:

```json
{
  "greeting": "Hi {{name}}!",
  "raw": "Hi {{- name}}!",
  "author": "By {{user.name}}",
  "see": "$t(greeting, {\"name\": \"Ann\"}) Welcome to $t(product).",
  "product": "Mail",
  "shout": "{{word, uppercase}}",
  "cheer": "{{word, repeat(times: 3)}}",
  "hello": "Hello"
}
```

## Variables

Write variables inline in `t`. A dot reaches into a map:

```kotlin
i18n.t("greeting", "name" to "Ana") // "Hi Ana!"
i18n.t("author", "user" to mapOf("name" to "Ana")) // "By Ana"
```

Strings, numbers, booleans, maps, lists and `JsonElement`s are accepted. Anything else is inserted as its `toString()`.

Variables that every translation has go in `interpolation.defaultVariables`.

## Escaping

Values are HTML-escaped by default (`& < > " '`). `{{- name}}` in the text, or `escapeValue = false`, inserts a value
as it is:

```kotlin
i18n.t("greeting", "name" to "<Ana>") // "Hi &lt;Ana&gt;!"
i18n.t("raw", "name" to "<Ana>") // "Hi <Ana>!"
```

An app that shows plain text, such as Compose or SwiftUI, has no use for escaping. Turn it off for the instance:

```kotlin
val plain =
    I18next {
        lng = "en"
        resources = mapOf("en" to mapOf("translation" to translations))
        interpolation { escapeValue = false }
    }
```

## Nested keys

`$t(key)` inserts another translation, optionally with options written as JSON:

```kotlin
i18n.t("see") // "Hi Ann! Welcome to Mail."
```

A value is never read again: a variable that holds `{{x}}` or `$t(y)` is inserted literally.

In Kotlin code, `$` starts a template, so write `${'$'}t(key)` in a raw string and `\$t(key)` in a normal one.

## Variables you didn't pass

A variable without a value stays as `{{name}}`. A `missingInterpolationHandler`, on the instance or on one call,
decides what goes there:

```kotlin
val handler = MissingInterpolationHandler { missing -> "[${missing.expression}]" }
i18n.t("greeting") // "Hi {{name}}!"
i18n.t("greeting", TranslationOptions(missingInterpolationHandler = handler)) // "Hi [name]!"
```

## Formats

`{{value, name}}` runs a format that you register. It gets the value as a `JsonElement`, and a context with the
language and the options written in the text:

```kotlin
i18n.addFormat("uppercase") { value, _ ->
    JsonPrimitive(value.jsonPrimitive.content.uppercase())
}
i18n.addFormat("repeat") { value, context ->
    val times = context.options["times"]?.jsonPrimitive?.int ?: 1
    JsonPrimitive(value.jsonPrimitive.content.repeat(times))
}
i18n.t("shout", "word" to "go") // "GO"
i18n.t("cheer", "word" to "go") // "gogogo"
```

A format that isn't registered, or that throws, leaves the value as it was.

## Built-in formats

The `number`, `currency`, `datetime`, `relativetime` and `list` formats of i18next are in the `formatters` module
(`i18next-formatters`), which is in the source and not in a release yet. With these resources:

```json
{ "total": "{{value, number}}", "people": "{{names, list}}" }
```

Register them all with `addBuiltInFormats`, or with `formats = BuiltInFormats.all` in the options:

```kotlin
i18n.addBuiltInFormats()
i18n.t("total", "value" to 1234.5) // "1,234.5"
i18n.t("people", "names" to listOf("Ana", "Bia", "Caio")) // "Ana, Bia, and Caio"
```

What each platform can do differs: see [Formatters](../README.md#formatters).

## Post-processors

A post-processor transforms a finished translation, after interpolation and nesting. Register it by name, and name the
ones to apply in the call or, for every translation, in the `postProcess` option of the instance:

```kotlin
i18n.addPostProcessor("uppercase") { value, _ -> value.uppercase() }
i18n.addPostProcessor("tag") { value, context -> "$value (${context.language})" }
i18n.t("hello", TranslationOptions(postProcess = listOf("uppercase", "tag"))) // "HELLO (en)"
```

The context has the keys, the language, the options of the call and where the text was found. Returning null keeps
the text, and a name that isn't registered is skipped. The list of a call replaces the one of the instance.
