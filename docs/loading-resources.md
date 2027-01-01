# Loading resources

Read translations from files, a server or anything else through a `Backend`.

## With a backend

Set `backend` and call `initialize` once. It loads the active language, its fallbacks and the `preload` languages, for
every configured namespace:

```kotlin
val i18n =
    I18next {
        lng = "pt-BR"
        fallbackLng = FallbackLanguages.of("en")
        ns = listOf("translation", "common")
        backend = FileSystemBackend(localesPath)
    }
val report = i18n.initialize()
i18n.t("common:ok") // "OK"
```

`initialize`, `changeLanguage` and the other loading calls are `suspend` functions. `t` is not: it answers from what is
loaded, and returns the key before that.

The library has three backends, and [a module for HTTP](http.md):

- `FileSystemBackend(directory)` reads `{{lng}}/{{ns}}.json` from a directory (see `loadPath`).
- `InMemoryBackend(resources)` serves a map, which is handy in tests and previews.
- `httpBackend(url)`, in `i18next-http`, asks a server.

## Resources and a backend together

When `resources` are given, the backend is ignored unless `partialBundledLanguages` is true. Then the backend loads
only what `resources` don't have. What they do have is not read again by itself: call `reloadResources` to replace it
with what the backend gives.

## How loading behaves

- **Failures don't throw.** They are listed in `LoadReport.failures`, and `t` goes on to the next language. A missing
  `pt-BR` file is normal when only `pt` exists:

```kotlin
report.isComplete // false
report.failures.map { it.key.toString() }.first() // "pt-BR/common"
```

- **One read per bundle.** Calls that want the same language and namespace share a read, and what is already stored is
  not read again.
- **Failed bundles aren't asked for again** until `reloadResources`. Each load that wants one still reports it.
- **Transient errors are retried.** An exception that implements `RetryableBackendError` is retried with exponential
  back-off.
- **Reads have a deadline.** One that takes too long fails with `BackendTimeoutException`, and is not retried.

The limits are in `BackendOptions`:

```kotlin
backendOptions = BackendOptions(maxParallelReads = 4, maxRetries = 2, readTimeoutMillis = 10_000)
```

The languages `dev` and `cimode` are not asked of a backend.

## Loading more

`loadNamespaces` adds namespaces and loads them, `loadLanguages` loads languages without activating them, and
`hasLoadedNamespace` says whether a namespace is ready.

## Changing the language

`changeLanguage` loads the new language, then makes it active. The change asked for last wins, whatever order the loads
finish in, and a `t` call that is running finishes in the language it started in.

Cancelling the coroutine gives the change up: the latest change that wasn't cancelled is the one made. A cancelled
`initialize` leaves the instance uninitialized. Reads already under way go on, since other calls may be waiting for
them.

## Writing a backend

Return one bundle per call, and throw when it can't be read. This one takes a function that gives the text of a file,
which on Android can open an asset:

```kotlin
class TextBackend(
    private val readText: suspend (String) -> String?,
) : Backend {
    override suspend fun read(
        language: String,
        namespace: String,
    ): JsonElement {
        val text = readText("$language/$namespace.json") ?: throw BackendNotFoundException(language, namespace)
        return ResourceJson.parse(text)
    }
}
```

Move blocking work off the calling dispatcher, for example with `Dispatchers.IO`. If you build paths from `language`
or `namespace`, reject values that hold `/`, `\` or `..`, as `FileSystemBackend` does.

To start from resources produced elsewhere, without loading anything, see [Instances](instances.md).
