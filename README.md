# stansted
is a simple url-shortner service.  

## Backend
Written in kotlin using ktor.
The service is fully non-blocking all the way down to the database (r2dbc) and jooq.

## Frontend
The admin web frontend is written with Compose Multiplatform and compiled to WebAssembly (Kotlin/Wasm).

The detail page of a link shows its properties, a summary of who followed it (browsers, operating systems, devices, referrers, languages) and every hit with the request headers it arrived with. It updates live while it is open.

![link details](docs/detail-view.png)
![hits with their request headers](docs/detail-view-hits.png)

## testing locally
``` shell
./gradlew :backend:test --tests "dev.silas.AppTest.can start"
```
this will spin a local postgresql using [embedded-postgres](https://github.com/zonkyio/embedded-postgres)

the frontend resides at http://localhost:8080/admin/ 

the api resides in the root path (GET|POST)http://localhost:8080/

| request | result |
|---|---|
| `POST /` `{"fullUrl": "https://…", "shortUrl": "optional"}` | `202` with the created link, `400` if the request is invalid, `409` if the short url is taken |
| `GET /` | all links with their hits, newest first |
| `GET /{shortUrl}` | records the hit and answers `307` to the full url, `404` if unknown |
| `GET /metrics` | prometheus metrics |
| `WS /update` | a message whenever a link or hit changes (`{"type": "INSERT", "table": "hits", "id": "<link id>"}`) |

`fullUrl` has to be an absolute `http(s)` url, a custom `shortUrl` may be 1 to 20 characters of `a-z A-Z 0-9 - _`.
The request headers of every hit are stored, except `Cookie`, `Authorization` and `Proxy-Authorization`.

## configuration
the configuration uses [hoplite](https://github.com/sksamuel/hoplite) and resides in the [Config](backend/src/main/kotlin/dev/silas/Config.kt) class. 

All defaults there can be overridden using environment variables that match the properties path of this class separated by 2 underscores `__` (words inside a name may be separated by a single underscore, e.g. `POSTGRES__POOL_SIZE`).
e.g. enabling basic auth (by setting the password) would be `AUTH__PASSWORD=mypass`, the port is changed with `PORT=9090`


## building
``` shell
./gradlew build
```
compiles everything, runs ktlint and the tests. Dependency versions live in [gradle/libs.versions.toml](gradle/libs.versions.toml).

The container image is built with jib (`./gradlew jib`); the OpenTelemetry java agent is resolved at build time and placed at `/data/otel/opentelemetry-javaagent.jar`.
