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

On a narrow window (below 760dp, so phones and small tablets in portrait) the console switches to a phone layout: the list of links first, then a link as a screen of its own with *Overview*, *Visitors* and *Hits* tabs, and a single hit in a sheet. The back button or gesture of the browser returns to the list.

<img src="docs/phone-list.png" width="240" alt="list of links on a phone"> <img src="docs/phone-hits.png" width="240" alt="hits of a link on a phone"> <img src="docs/phone-hit.png" width="240" alt="one hit in a sheet">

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
| `GET /admin/session` | who is signed in and where to sign in / out |
| `WS /update` | a message whenever a link or hit changes (`{"type": "INSERT", "table": "hits", "id": "<link id>"}`) |

`fullUrl` has to be an absolute `http(s)` url, a custom `shortUrl` may be 1 to 20 characters of `a-z A-Z 0-9 - _`.
The request headers of every hit are stored, except `Cookie`, `Authorization` and `Proxy-Authorization`.

## configuration
the configuration uses [hoplite](https://github.com/sksamuel/hoplite) and resides in the [Config](backend/src/main/kotlin/dev/silas/Config.kt) class. 

All defaults there can be overridden using environment variables that match the properties path of this class separated by 2 underscores `__` (words inside a name may be separated by a single underscore, e.g. `POSTGRES__POOL_SIZE`).
e.g. enabling basic auth (by setting the password) would be `AUTH__PASSWORD=mypass`, the port is changed with `PORT=9090`. See [sign in](#sign-in) for OpenID Connect


## where visitors come from

Every hit is located by the address the reverse proxy reports (`X-Forwarded-For`, then `X-Real-Ip`): country with its flag, region, city, approximate coordinates and the network (provider) the address belongs to.
Nothing is sent anywhere for this, the lookup happens in two [MaxMind DB](https://maxmind.github.io/MaxMind-DB/) files inside the container, and it is done when the hits are listed, so hits recorded earlier are located as well.

There are two images per release:

| tag | |
|---|---|
| `<version>`, `latest` | without databases: no locations, unless you mount your own files |
| `<version>-geo`, `latest-geo` | about 135 MB larger, with the free [DB-IP](https://db-ip.com) Lite databases of the month it was built in |

The DB-IP databases are licensed under CC BY 4.0, which is why the console shows "IP Geolocation by DB-IP". Country level is reliable, the city is an estimate. `./gradlew jib -Pgeo` builds the `-geo` variant.

| variable | default | |
|---|---|---|
| `GEO__DATABASE` | `/data/geo/city.mmdb` | country / region / city: DB-IP City or Country Lite, GeoLite2 City or Country |
| `GEO__ASN_DATABASE` | `/data/geo/asn.mmdb` | network: DB-IP ASN Lite, GeoLite2 ASN |

To use newer or other databases, or to add locations to the image without them, mount the files at these paths or point the variables elsewhere. Without the files the console simply shows no locations.

The flags are the 3x2 set of [country-flag-icons](https://gitlab.com/catamphetamine/country-flag-icons) (MIT).

## sign in

Three ways to protect the admin console and the api (`GET /`, `POST /`); short links (`GET /{shortUrl}`) and `/metrics` always stay public.

| configured | console (`/admin`) | api |
|---|---|---|
| nothing | open | open |
| `AUTH__PASSWORD` | open, the browser asks for the password on the first api call | basic auth |
| `AUTH__OIDC__…` | sign in through the OpenID Connect provider | session of the signed in user |
| both | sign in through the provider | session, or basic auth for scripts |

### OpenID Connect (Authelia, Keycloak, …)

| variable | |
|---|---|
| `AUTH__OIDC__ISSUER` | base url of the provider, `<issuer>/.well-known/openid-configuration` has to exist, e.g. `https://auth.example.org` |
| `AUTH__OIDC__CLIENT_ID` | |
| `AUTH__OIDC__CLIENT_SECRET` | |
| `AUTH__OIDC__PUBLIC_URL` | url browsers reach this service at, e.g. `https://l.example.org` |
| `AUTH__OIDC__ALLOWED_USERS` | optional, comma separated `preferred_username`s; default: everybody the provider lets through |
| `AUTH__OIDC__SCOPES` | optional, default `openid,profile,email` |
| `AUTH__OIDC__SESSION_HOURS` | optional, default `12` |

The redirect uri to register at the provider is `<public url>/admin/login/callback`.
It is an authorization code flow with PKCE (`S256`), the client authenticates at the token endpoint with `client_secret_basic`.
The session lives in a signed cookie, so nothing is stored on the server; changing the client secret signs everybody out.

A matching client for Authelia (the entry under `identity_providers.oidc.clients`):

``` yaml
- client_id: stansted
  client_name: stansted
  client_secret: '<digest of the client secret>'
  public: false
  authorization_policy: two_factor
  require_pkce: true
  pkce_challenge_method: S256
  redirect_uris:
    - https://l.example.org/admin/login/callback
  scopes: [openid, profile, email]
  response_types: [code]
  grant_types: [authorization_code]
  token_endpoint_auth_method: client_secret_basic
  consent_mode: pre-configured
  pre_configured_consent_duration: 1y
```

## building
``` shell
./gradlew build
```
compiles everything, runs ktlint and the tests. Dependency versions live in [gradle/libs.versions.toml](gradle/libs.versions.toml).

The container image is built with jib (`./gradlew jib`); the OpenTelemetry java agent is resolved at build time and placed at `/data/otel/opentelemetry-javaagent.jar`.
