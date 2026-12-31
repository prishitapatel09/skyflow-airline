#!/usr/bin/env bash
# Creates Skyflow in Azure. Run it once, from any folder: ./azure/setup.sh
# Safe to run again: it keeps the secrets it already has (NEW_SECRETS=1 asks for them again).
#
# Before: az login, gh auth login, and your Stripe TEST keys in backend/.env.
# It asks for: the Neon address, the CloudAMQP address and Stripe's webhook secret. They stay
# hidden while you paste them, and go only to Azure.
set -euo pipefail
cd "$(dirname "$0")/.."

GROUP=skyflow-airline                 # everything lives in here, apart from your other projects
LOCATION=${LOCATION:-eastus}         # student accounts may only use a few regions; this is one of them
REPO=prishitapatel09/skyflow-airline
[ "$(git branch --show-current)" = main ] || { echo "Please switch to the main branch first."; exit 1; }

# --- Your keys: only Stripe TEST keys are accepted ---
from_env_file() { sed -n "s/^$1=//p" backend/.env | tail -1 | tr -d "\"' \r"; }
export STRIPE_SECRET_KEY STRIPE_PUBLISHABLE_KEY
STRIPE_SECRET_KEY=$(from_env_file STRIPE_SECRET_KEY)
STRIPE_PUBLISHABLE_KEY=$(from_env_file STRIPE_PUBLISHABLE_KEY)
[[ $STRIPE_SECRET_KEY == sk_test_* && $STRIPE_PUBLISHABLE_KEY == pk_test_* ]] ||
  { echo "backend/.env needs Stripe TEST keys (sk_test_... and pk_test_...)."; exit 1; }

echo "Azure subscription: $(az account show --query name -o tsv)"
read -rp "Create or update Skyflow there, in the group \"$GROUP\" ($LOCATION)? [y/N] " answer
[[ $answer == [yY]* ]] || exit 0

echo "1/4 Switching on the Azure services we use (the first time takes a few minutes)..."
for service in Microsoft.App Microsoft.OperationalInsights Microsoft.ManagedIdentity; do
  az provider register --namespace "$service" --wait
done

echo "2/4 Creating the environment..."
az group create --name "$GROUP" --location "$LOCATION" --output none
subject="$(gh api "repos/$REPO/actions/oidc/customization/sub" --jq .sub_claim_prefix):ref:refs/heads/main"
read -r host client_id < <(az deployment group create --resource-group "$GROUP" --name environment \
  --template-file azure/environment.bicep --parameters githubSubject="$subject" \
  --query '[properties.outputs.backendHost.value, properties.outputs.deployerClientId.value] | join(`" "`, @)' -o tsv)
[ -n "${client_id:-}" ] || { echo "Creating the environment failed, see the message above."; exit 1; }

echo "3/4 Secrets"
saved() {  # what Azure already has, or nothing
  [ -z "${NEW_SECRETS:-}" ] || return 0
  az containerapp secret show --resource-group "$GROUP" --name skyflow --secret-name "$1" --query value -o tsv 2>/dev/null || true
}
ask() { local value; read -rsp "  $1: " value; echo >&2; printf %s "$value"; }

export DATABASE_URL DATABASE_USER DATABASE_PASSWORD RABBITMQ_URL JWT_SECRET STRIPE_WEBHOOK_SECRET
DATABASE_URL=$(saved database-url)
DATABASE_USER=$(saved database-user)
DATABASE_PASSWORD=$(saved database-password)
if [ -z "$DATABASE_URL" ]; then
  parts=$(ask "Paste the Neon address (postgresql://...)" | python3 azure/neon_to_jdbc.py)
  { read -r DATABASE_URL; read -r DATABASE_USER; read -r DATABASE_PASSWORD; } <<< "$parts"
fi
RABBITMQ_URL=$(saved rabbitmq-url)
[ -n "$RABBITMQ_URL" ] || RABBITMQ_URL=$(ask "Paste the CloudAMQP address (amqps://...)")
[[ $RABBITMQ_URL == amqps://* ]] || { echo "It must start with amqps:// (the s means encrypted)."; exit 1; }
STRIPE_WEBHOOK_SECRET=$(saved stripe-webhook-secret)
if [ -z "$STRIPE_WEBHOOK_SECRET" ]; then
  echo "  In Stripe (test mode), add a webhook endpoint:"
  echo "    address: https://$host/api/stripe/webhook"
  echo "    event:   payment_intent.succeeded"
  STRIPE_WEBHOOK_SECRET=$(ask "Paste its signing secret (whsec_...)")
fi
[[ $STRIPE_WEBHOOK_SECRET == whsec_* ]] || { echo "It must start with whsec_."; exit 1; }
JWT_SECRET=$(saved jwt-secret)
[ -n "$JWT_SECRET" ] || JWT_SECRET=$(openssl rand -base64 48)   # random, nobody ever needs to see it

echo "4/4 Starting the app..."
az deployment group create --resource-group "$GROUP" --name app --parameters azure/app.bicepparam --output none

# Tell GitHub Actions where to deliver. IDs, not passwords (see environment.bicep).
gh secret set AZURE_CLIENT_ID --repo "$REPO" --body "$client_id"
gh secret set AZURE_TENANT_ID --repo "$REPO" --body "$(az account show --query tenantId -o tsv)"
gh secret set AZURE_SUBSCRIPTION_ID --repo "$REPO" --body "$(az account show --query id -o tsv)"
gh variable set BACKEND_HOST --repo "$REPO" --body "$host"

echo "Checking that it answers (it may need a minute)..."
curl --silent --show-error --fail --retry 20 --retry-delay 5 --retry-all-errors --max-time 120 "https://$host/api/health"
echo
echo "Done: the backend is online at https://$host"
