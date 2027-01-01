# i18next-kotlin

A Kotlin/JVM port of [i18next](https://github.com/i18next/i18next), and the sibling of
[i18next-swift](https://github.com/o-nnerb/i18next-swift).

> [!NOTE]
> This is a skeleton. No library feature exists yet and nothing is published.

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

## Compatibility

- Consumable from Kotlin 2.2.21 or newer.
- Java 11 bytecode. Android 8 (API 26) is the oldest Android target.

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
