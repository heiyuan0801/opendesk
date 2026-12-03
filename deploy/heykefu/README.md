# HeyKefu on one domain

## Start from a release

Download the deployment archive and the matching Linux image archive for your
machine. Verify them against the release's `SHA256SUMS`, then extract the
deployment archive and load the two app images. The archive includes the built
marketing site and documentation.

```sh
tag=heykefu-v0.1.1
arch=amd64
sha256sum --ignore-missing -c SHA256SUMS
tar -xzf "$tag-deployment.tar.gz"
docker load -i "$tag-linux-$arch-images.tar.gz"
cd "$tag"
sh deploy/self-host/gen-env.sh .env heykefu.com
OPENDESK_IMAGE=heykefu/opendesk REALTIME_IMAGE=heykefu/realtime OPENDESK_VERSION="$tag" \
  docker compose -f docker-compose.yml -f deploy/heykefu/compose.yml up -d --no-build --wait
```

Keep `OPENDESK_IMAGE`, `REALTIME_IMAGE` and `OPENDESK_VERSION` in `.env` to
use the same images on later runs. Compose pulls PostgreSQL and Caddy separately.

## Build from source

The HeyKefu Compose overlay uses the current checkout and the regular OpenDesk
services. From the repository root, install the `site` and `docs` dependencies
with Node 24 and pnpm, generate the instance settings, and build the two static
sites:

```sh
(cd site && pnpm install --frozen-lockfile)
(cd docs && pnpm install --frozen-lockfile)
sh deploy/self-host/gen-env.sh .env heykefu.com
node deploy/heykefu/build-static.mjs
docker compose -f docker-compose.yml -f deploy/heykefu/compose.yml up -d --build --wait
```

`gen-env.sh` preserves an existing `.env`. A fresh overlay uses the Compose
project `heykefu` with its own database and data volumes. Keep the generated
credentials and data backed up before operating the service. Set DNS for
`heykefu.com` and make TCP ports 80 and 443 available for Caddy to issue and renew
TLS certificates. Set `CADDY_GLOBAL_OPTIONS` to `email you@example.com` in `.env`
to supply the ACME account address.

| Address | Service |
| --- | --- |
| `/` and the language pages | Marketing site |
| `/app/`, `/login`, `/register`, and existing workspace links | Embedded Web workspace |
| `/admin/` | Instance administration |
| `/docs/` | Documentation and its static assets |
| `/v1/` and `/v1/docs` | REST API and interactive reference |
| `/socket` | Realtime gateway |
| `/config.json` and `/config.js` | Same-origin client runtime configuration |

The API, admin and Web work on the same HTTPS origin. The separate docs root
avoids asset collisions, and the marketing `robots.txt` advertises both sitemap
indexes. The static build configures the HeyKefu favicon for marketing and docs,
and the instance uses it as the default brand icon. For iPhone Universal Links
and passkeys, set `APPLE_APP_IDS` to the signed app's real `TEAMID.bundle.id`
before the static build. The associated hostname in the signed app is
`heykefu.com`.

For an isolated preview or a different hostname, export `HEYKEFU_URL`,
`HEYKEFU_DOMAIN` and `HEYKEFU_GATEWAY_URL` before building and running Compose.
For example, a local HTTPS preview uses `https://localhost:18443`, `localhost`
and `wss://localhost:18443/socket` with `HTTP_PORT=18080` and `HTTPS_PORT=18443`.
Set `PUBLIC_OPENDESK_SITE_NAME` before the static build or `APP_BRAND_NAME` in
the instance settings if you want a different display name.

## Redis cache

Put `REDIS_URL=redis://redis:6379/0` in `.env` and enable the `cache` profile
on startup:

```sh
docker compose -f docker-compose.yml -f deploy/heykefu/compose.yml \
  --profile cache up -d --build --wait
```

Add `cache` to `COMPOSE_PROFILES` in `.env` to include it on subsequent runs.
The existing `translation-cache` profile is an alias. The bundled Redis runs on
the private Compose network with no published port, stores up to 64 MiB of cached entries, and
keeps them in memory. To use an external Redis, set `REDIS_URL` to its private
connection URL (`rediss://` for TLS) and start with the normal Compose command.
The app can reuse encrypted entries for incoming customer message translations
for 30 minutes, public help center homepages for 60 seconds, and eligible
helpdesk overview aggregates for 30 seconds. On a miss or an unavailable cache,
the app fetches data from PostgreSQL or the configured translation provider.

## Updating the static site

To publish a later website or docs build, run `node deploy/heykefu/build-static.mjs`
again and reload Caddy so it reads the new redirects and CSP hashes:

```sh
docker compose -f docker-compose.yml -f deploy/heykefu/compose.yml exec caddy \
  caddy reload --config /etc/caddy/Caddyfile --adapter caddyfile
```
