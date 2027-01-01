# Plurals

How a count selects a plural form.

## Keys

Give one key per CLDR category, with the i18next v4 suffixes:

```json
{
  "item_zero": "No items",
  "item_one": "{{count}} item",
  "item_other": "{{count}} items",
  "place_ordinal_one": "{{count}}st",
  "place_ordinal_two": "{{count}}nd",
  "place_ordinal_few": "{{count}}rd",
  "place_ordinal_other": "{{count}}th"
}
```

Then pass `count`, which is also available as `{{count}}`:

```kotlin
i18n.t("item", "count" to 0) // "No items"
i18n.t("item", "count" to 1) // "1 item"
i18n.t("item", "count" to 1.5) // "1.5 items"
i18n.t("place", "count" to 2, "ordinal" to true) // "2nd"
i18n.t("place", "count" to 11, "ordinal" to true) // "11th"
```

The category comes from the rules of the language being searched, so a Russian count of 3 takes `_few`. A `_zero` key
wins when the count is 0, in every language, and the plain key is the last resort.

`count` picks a plural only when it is a number.

## Asking for the category

`PluralResolver` answers without an instance:

```kotlin
val plurals = PluralResolver()
plurals.category(3.0, "ru") // PluralCategory.FEW
plurals.category(0.0, "ar") // PluralCategory.ZERO
plurals.suffix(2.0, "en", ordinal = true) // "_ordinal_two"
```

## Where the rules come from

The rules are generated from the [Unicode CLDR](https://cldr.unicode.org), release 49, and tested against the samples
that CLDR publishes with them. They are part of the library, so every platform gives the same answer.

A language is looked up by its exact tag (`pt-PT`), then by its language part (`pt`). An unknown language gets the
English cardinal rules and no ordinal rules, which is what `Intl.PluralRules` does in JavaScript.

A count is a number, so `1.0` counts as `1`, as it does in JavaScript.
