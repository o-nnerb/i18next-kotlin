# Seeding and cloning instances

Start an instance from resources you already have, or make a second one that shares them.

## Seeding

`hydrate` starts an instance from resources produced elsewhere, such as a snapshot your app saved, without loading
anything:

```kotlin
val i18n = I18next { lng = "en" }
i18n.hydrate(snapshot, lng = "pt")
i18n.t("hello") // "Olá"
```

The resources replace what the store holds, an instance with a backend counts as initialized, and the language is
switched to `lng`. Each part works once, so calling it again does nothing. `getDataByLanguage` reads back what a
language holds.

To add to what is there instead, use `addResourceBundle`.

## Cloning

`cloneInstance` makes a second instance, for a screen, a request or a test. It starts in the language the original is
in, shares its resources, and takes the options you change in the block:

```kotlin
val german = i18n.cloneInstance { lng = "de" }
german.language // "de"
i18n.language // "pt"
```

With `forkResourceStore = true` the clone gets a copy of the resources, and what it adds stays with it:

```kotlin
val sandbox = i18n.cloneInstance(forkResourceStore = true)
sandbox.addResourceBundle("pt", "translation", ResourceJson.parse("""{ "only": "here" }"""))
sandbox.t("only") // "here"
i18n.exists("only") // false
```

After the clone is made:

- **Language** is its own. Changing it doesn't change the original's, and the other way round.
- **Options** such as `fallbackLng`, `supportedLngs`, interpolation and separators follow the clone's.
- **Resources** are shared unless forked, and loading is shared with them: a bundle is read once, through the backend of
  the original. A forked store loads through the backend of the clone's options.
- **Formats and post-processors** of the original work in the clone. What the clone registers stays with it.
- **Events** are its own.
- `hydrate` does nothing on a clone (`isClone`).

i18next differs in some of these: its clone starts in the language the original was configured with, keeps the
original's language settings, and adds its formats to the original too.
