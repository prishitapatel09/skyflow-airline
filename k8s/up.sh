#!/usr/bin/env bash
# Starts Skyflow on Kubernetes, on your own computer. Run it again after changing code:
# only the parts that changed are replaced, one copy at a time.
#
#   ./k8s/up.sh                    -> http://localhost:3100, emails: http://mail.localhost:3100
#   k3d cluster stop skyflow       pause it (the data stays)
#   k3d cluster delete skyflow     remove it, with its data
set -euo pipefail
cd "$(dirname "$0")/.."

# Always this cluster, whatever other cluster kubectl is set to
kube() { kubectl --context k3d-skyflow --namespace skyflow "$@"; }

echo "1. The cluster"
if k3d cluster list skyflow >/dev/null 2>&1; then
  k3d cluster start skyflow
else
  k3d cluster create --config k8s/cluster.yaml
fi

echo "2. Our images"
# Docker normally adds the build time to an image, which would give the same code a new
# fingerprint every time. This leaves it out.
BUILDX_NO_DEFAULT_ATTESTATIONS=1 docker compose build
# The version is the image's own fingerprint: unchanged code = same version = nothing restarts
version() { docker image inspect "skyflow-$1" --format '{{.Id}}' | cut -d: -f2 | cut -c1-12; }
backend="skyflow-backend:$(version backend)"
email="skyflow-email-service:$(version email-service)"
frontend="skyflow-frontend:$(version frontend)"
docker tag skyflow-backend "$backend"
docker tag skyflow-email-service "$email"
docker tag skyflow-frontend "$frontend"
k3d image import --cluster skyflow "$backend" "$email" "$frontend"

echo "3. Passwords and keys (never in a file that git sees)"
kube apply -f k8s/namespace.yaml
if ! kube get secret skyflow-passwords >/dev/null 2>&1; then
  # Random, made once. They stay in the cluster, next to the database that uses them.
  kube create secret generic skyflow-passwords --from-env-file=/dev/stdin <<SECRETS
postgres=$(openssl rand -hex 24)
rabbitmq=$(openssl rand -hex 24)
jwt=$(openssl rand -hex 32)
SECRETS
fi
keys_changed=no
if [ -f backend/.env ]; then
  result=$(kube create secret generic stripe-keys --from-env-file=backend/.env --dry-run=client -o yaml |
    kube apply -f - 2>&1)
  echo "$result"
  if [[ "$result" == *configured* ]]; then keys_changed=yes; fi
fi

echo "4. Tell Kubernetes what we want"
kubectl kustomize k8s |
  sed -e "s|skyflow-backend:dev|$backend|" -e "s|skyflow-email-service:dev|$email|" -e "s|skyflow-frontend:dev|$frontend|" |
  kube apply -f -
# Running programs don't notice changed keys by themselves
if [ "$keys_changed" = yes ]; then kube rollout restart statefulset/backend deployment/stripe; fi

echo "5. Wait until everything is ready"
for part in statefulset/postgres statefulset/rabbitmq statefulset/backend \
            deployment/redis deployment/mailpit deployment/email-service deployment/frontend deployment/stripe; do
  kube rollout status "$part" --timeout=5m
done
# The front door is Kubernetes' own program and starts separately
for _ in $(seq 60); do
  if curl -fsS -o /dev/null http://localhost:3100/api/health 2>/dev/null; then
    echo "Skyflow runs on Kubernetes: http://localhost:3100 (emails: http://mail.localhost:3100)"
    exit 0
  fi
  sleep 2
done
echo "Everything started, but http://localhost:3100 doesn't answer" >&2
exit 1
