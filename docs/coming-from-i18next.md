# Coming from i18next

What the calls you know are named here, and where the port behaves differently.

## The same files

Translation files in the i18next JSON format (v4) work unchanged: plural and context suffixes, nested objects,
`ns:key`, `{{variables}}` and `$t()`.

## Calls

| i18next | Here |
| --- | --- |
| `i18next.init(options)` | `I18next { ... }`, then `initialize()` if there is a backend |
| `t("key", { count: 2, name: "Ana" })` | `t("key", "count" to 2, "name" to "Ana")` |
| `t(["a", "b"])` | `t(listOf("a", "b"))` |
| `t("key", { returnObjects: true })` | `translate("key")` |
| `t("key", { returnDetails: true })` | `details("key")` |
| `exists` | `exists` |
| `changeLanguage` | `changeLanguage` (suspends), `setLanguage` (loads nothing) |
| `loadNamespaces`, `loadLanguages`, `reloadResources` | the same names (all suspend) |
| `on("languageChanged", ...)` and the other events | `events`, a `SharedFlow` |
| `getFixedT` | `getFixedT` |
| `dir` | `dir` |
| `cloneInstance` | `cloneInstance` |
| `i18next.services.formatter.add` | `addFormat` |
| `use(postProcessor)` | `addPostProcessor`, or the `postProcessors` option |
| `use(backend)` | the `backend` option |
| `use(languageDetector)` | the `languageDetector` option |
| `use(ICU)` (`i18next-icu`) | `messageFormat = IcuMessageFormat()` |

Options that go inline in `t` are `count`, `context`, `ordinal`, `defaultValue`, `lng` and `ns`; every other name is a
variable. The rest of the options of a call are properties of `TranslationOptions`:

```kotlin
i18n.t("missing", "defaultValue" to "Not found") // "Not found"
i18n.t("missing", TranslationOptions(defaultValue = "Not found")) // "Not found"
```

A value only counts as an option when it has the right type. A `count` that is a text, for example, is shown in the
translation but picks no plural.

## What is different

- `t` always returns a `String`. Use `translate` to get an array or an object.
- Loading never throws: what failed comes back in a `LoadReport`.
- There are no `t("key", "default value")` arguments, nor `overloadTranslationOptionHandler`: write
  `"defaultValue" to "..."`.
- `usedKey`, `usedLng` and `usedNS` are always passed to post-processors, so there is no `postProcessPassResolved`.
- A clone starts in the language the original is in now, and the language settings it is given apply to it. See
  [Instances](instances.md).
- The values of the `-u-` keywords of a BCP 47 tag are left as written.

## Formatters and ICU

The formatters that come with i18next are in the `formatters` module: see
[built-in formats](interpolation.md#built-in-formats). ICU MessageFormat, as `i18next-icu`, is in the `icu` module: see
[ICU MessageFormat](../README.md#icu-messageformat). Neither module is in a release yet.

## Conformance

The tests run 2,226 scenarios with the answer that i18next 27.2.2 itself gives for each. Four answers are deliberately
different, and are listed with their reasons in
[Conformance.kt](../core/src/conformance/kotlin/io/github/onnerb/i18next/Conformance.kt).
