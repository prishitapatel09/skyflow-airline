#!/usr/bin/env bash
# Puts a new version online: ./azure/deploy.sh <commit id>. GitHub Actions runs this after all tests.
# Only the two image versions change; settings and secrets stay as they are.
set -euo pipefail
version=$1
images=ghcr.io/prishitapatel09/skyflow-airline
show() { az containerapp show --resource-group skyflow-airline --name skyflow "$@"; }

show --output json | jq --arg v "$version" --arg images "$images" '
  {properties: {template: (.properties.template
    | .revisionSuffix = "v-" + $v[:12]
    | .containers |= map(if .name == "redis" then . else .image = "\($images)/\(.name):\($v)" end))}}' > change.json
trap 'rm -f change.json' EXIT
id=$(show --query id --output tsv)
az rest --method patch --url "https://management.azure.com$id?api-version=2025-01-01" --body @change.json --output none

# The old version answers visitors until the new one is ready. If it never is, this fails and
# visitors keep the old version.
for _ in $(seq 60); do
  read -r newest ready < <(show --query '[properties.latestRevisionName, properties.latestReadyRevisionName] | join(`" "`, @)' --output tsv)
  if [[ $newest == *"v-${version:0:12}" && $newest == "$ready" ]]; then
    echo "Online: $newest"
    exit 0
  fi
  sleep 5
done
echo "The new version ($newest) did not become ready; visitors still get $ready" >&2
exit 1
