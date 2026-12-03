#!/usr/bin/env bash
set -euo pipefail

if [[ $# != 2 || ! $1 =~ ^heykefu-v[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]]; then
  echo "Usage: bash deploy/heykefu/package-server.sh heykefu-v1.2.3 OUTPUT_DIR" >&2
  exit 2
fi

tag=$1
mkdir -p "$2"
output=$(cd "$2" && pwd)
cd "$(dirname "$0")/../.."
commit=$(git rev-parse --verify "refs/tags/$tag^{commit}")
if [[ $(git rev-parse HEAD) != "$commit" || -n $(git status --porcelain) ]]; then
  echo "Build the static sites and images from the release tag's checkout." >&2
  exit 1
fi

test -f site/dist/headers.caddy
test -f site/dist/redirects.caddy
test -f docs/dist/headers.caddy

app_image="heykefu/opendesk:$tag"
realtime_image="heykefu/realtime:$tag"
platform=$(docker image inspect --format '{{.Os}}/{{.Architecture}}' "$app_image")
if [[ ! $platform =~ ^linux/(amd64|arm64)$ || $(docker image inspect --format '{{.Os}}/{{.Architecture}}' "$realtime_image") != "$platform" ]]; then
  echo "Both release images must use the same supported Linux architecture." >&2
  exit 1
fi
for image in "$app_image" "$realtime_image"; do
  if [[ $(docker image inspect --format '{{index .Config.Labels "org.opencontainers.image.revision"}}' "$image") != "$commit" ]]; then
    echo "The image $image must be built with COMMIT=$commit." >&2
    exit 1
  fi
done

work=$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/heykefu-package.XXXXXX")
trap 'rm -r -- "$work"' EXIT
mkdir "$work/$tag"
git archive --format=tar "$commit" | tar -xf - -C "$work/$tag"
test ! -e "$work/$tag/.env"
cp -a site/dist "$work/$tag/site/"
cp -a docs/dist "$work/$tag/docs/"
tar -czf "$work/$tag-deployment.tar.gz" -C "$work" "$tag"

images="$tag-linux-${platform#linux/}-images.tar.gz"
docker save "$app_image" "$realtime_image" | gzip -1 > "$work/$images"
mv "$work/$tag-deployment.tar.gz" "$work/$images" "$output/"
