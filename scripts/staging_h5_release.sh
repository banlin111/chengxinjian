#!/bin/sh
# Run on the isolated Linux staging host with a trusted, extracted Vite build.
set -eu
if [ "$#" -ne 2 ]; then
    echo 'Usage: staging_h5_release.sh <H5 dist> <release id>' >&2
    exit 2
fi
dist=$(realpath "$1")
release=$2
case "$release" in ''|*[!a-zA-Z0-9_-]*) echo 'Invalid release id' >&2; exit 2 ;; esac
site=/opt/cxj-h5/site
src=$(CDPATH= cd -- "$(dirname -- "$0")/../infra/staging-h5" && pwd)
test -f "$dist/index.html" && test -d "$dist/assets" && test -d "$dist/static"
if [ -n "$(find "$dist" ! -type d ! -type f -print -quit)" ]; then
    echo 'Unexpected links or special files in build' >&2; exit 1
fi
install -d -m 0755 "$site/releases" /opt/cxj-h5/configs
exec 9>/opt/cxj-h5/deploy.lock
flock -x 9
stage=$(mktemp -d "$site/releases/.incoming.XXXXXXXX")
trap 'rm -rf -- "$stage"' EXIT
chmod 0755 "$stage"
cp -R "$dist/index.html" "$dist/assets" "$dist/static" "$stage/"
chmod -R a+rX "$stage"
if [ -d "$site/releases/$release" ]; then
    diff -qr "$stage" "$site/releases/$release" >/dev/null || { echo 'Release id already used with different contents' >&2; exit 1; }
else
    mv "$stage" "$site/releases/$release"
fi
# Compose compares the immutable bind path when deciding if nginx needs a restart.
config_id=$(cd "$src" && sha256sum compose.yaml nginx.conf | sha256sum | cut -d' ' -f1)
config="/opt/cxj-h5/configs/$config_id"
install -d -m 0755 "$config"
install -m 0644 "$src/compose.yaml" "$src/nginx.conf" "$config/"
docker compose -f "$config/compose.yaml" run --rm --no-deps web -t
old_site=$(readlink "$site/current" || true)
old_config=$(readlink /opt/cxj-h5/current-config || true)

switch_site() {
    ln -sfnT "$1" "$site/.next"
    mv -Tf "$site/.next" "$site/current"
}
verify() {
    curl --noproxy '*' -fsS --retry 8 --retry-connrefused --max-time 3 -o /dev/null http://127.0.0.1:18082/ &&
    curl --noproxy '*' -fsS --max-time 5 -o /dev/null http://127.0.0.1:18082/api/v1/home
}
switch_site "releases/$release"
if docker compose -f "$config/compose.yaml" up -d --no-deps web && verify; then
    ln -sfnT "$config" /opt/cxj-h5/current-config
else
    echo 'H5 health check failed' >&2
    if [ -n "$old_site" ]; then switch_site "$old_site"; fi
    if [ -n "$old_config" ]; then docker compose -f "$old_config/compose.yaml" up -d --no-deps web; fi
    exit 1
fi
