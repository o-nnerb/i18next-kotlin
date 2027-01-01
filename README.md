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

```bash
./gradlew build
```

## License

MIT. See [LICENSE](LICENSE).
