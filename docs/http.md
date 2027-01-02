# HTTP backend

Load translation bundles from a server with the `i18next-http` module.

## Add the module

```kotlin
dependencies {
    implementation("io.github.o-nnerb:i18next-core:0.1.0")
    implementation("io.github.o-nnerb:i18next-http:0.1.0")
}
```

> [!IMPORTANT]
> The published `i18next-http`, 0.1.0, is for the JVM and Android only, and does not have `httpBackend`. With it, use
> the `HttpBackend` class. iOS, macOS and `httpBackend` are in the source, and not in a release yet.

## Use it

`httpBackend` works from common code. It uses OkHttp on the JVM and Android, and `URLSession` on iOS and macOS.

```kotlin
val i18n =
    I18next {
        lng = "pt"
        backend = httpBackend(baseUrl, headers = mapOf("X-Api-Key" to apiKey))
    }
i18n.initialize()
```

With a `baseUrl` of `https://cdn.example.com/app`, this asks for
`https://cdn.example.com/app/locales/pt/translation.json`. [Loading resources](loading-resources.md) describes what is
loaded and when.

| Parameter | Default | Meaning |
| --- | --- | --- |
| `baseUrl` | | An `http` or `https` URL, with an optional path and no query. |
| `loadPath` | `locales/{{lng}}/{{ns}}.json` | Where a bundle is, relative to `baseUrl`. |
| `addPath` | `locales/add/{{lng}}/{{ns}}` | Where missing keys are posted. Null turns that off. |
| `headers` | none | Sent with every request. |
| `cacheDirectory` | null | Where responses are kept. Null keeps none. |
| `timeoutMillis` | 30,000 | The longest one request may take. |
| `maximumResponseBytes` | 10 MiB | The largest bundle accepted. |

`{{lng}}` and `{{ns}}` are substituted in the path and in query values, and escaped, so they can't change which path
is asked for. `i18n/{{ns}}.json?lng={{lng}}` works too.

The `headers` are not sent along a redirect to another origin (scheme, host or port), so that a key doesn't reach a
server it wasn't meant for.

Apple platforms and Android block plain `http` by default. Use `https`, or declare the exception in the app.

## Platform classes

`httpBackend` returns a `Backend`. Each platform also has an `HttpBackend` class with the same parameters. On the JVM
and Android, its `cacheDirectory` is a `File`, and it can build on your own OkHttp client, with its interceptors and
connection pool:

```kotlin
val backend = HttpBackend(baseUrl, client = client, cacheDirectory = cacheDirectory)
```

## Cache

With a `cacheDirectory`, responses are kept as their `Cache-Control` and `ETag` headers allow. The last bundle that
could be read is also kept, and is used when the server can't be reached or answers with a transient status, however
old it is and even if `Cache-Control` asks to revalidate it. Only `no-store` keeps it from being written. A copy is
found by its URL alone, so use one directory per backend, and one per user when the answers differ between users.

```kotlin
backend = httpBackend(baseUrl, cacheDirectory = cachePath)
```

On Android, a directory inside `context.cacheDir` is a good place. On iOS and macOS, a response over about 2.5 MiB is not
kept by the HTTP cache, so it is asked for every time; the copy for when the server fails is kept all the same.

## Status codes

| Response | Result |
| --- | --- |
| 2xx | The body is read as JSON. |
| 404, 410 | `BackendNotFoundException` |
| 408, 425, 429, 5xx, network errors | `HttpTransientException`, which is retried. |
| any other | `HttpStatusException`, final. |

A 2xx body that isn't JSON is `HttpInvalidResponseException`, and one larger than `maximumResponseBytes` is
`HttpResponseTooLargeException`. Neither is retried. As with any backend, these don't throw out of `initialize`: they
are in `LoadReport.failures`.

## Saving missing keys

With `saveMissing` on and no `missingKeyHandler`, a key that `t` doesn't find is posted to `addPath`, once for each
language it is saved for:

```http
POST /locales/add/pt/translation
Content-Type: application/json

{"new.key":"Default text"}
```

The body holds the key and its default value. Without a default value it holds the key again, or an empty text with
`missingKeyNoValueFallbackToKey`. See [Events and missing keys](events-and-missing-keys.md).
