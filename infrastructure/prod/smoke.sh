#!/bin/sh
# Teste de fumaça das imagens da prévia (docs/architecture.md §10.10): sobe banco, backend e web com o Compose da
# VPS (mesmos limites, só leitura e sem capabilities) e confere o caminho todo pelo nginx: a página, o manifesto,
# os cabeçalhos, o cadastro, uma conta e o envio de um extrato.
# Uso: GESTOR_TAG=sha-xxxxxxx sh infrastructure/prod/smoke.sh   (precisa de docker, curl, jq e openssl)
set -eu
cd "$(dirname "$0")"
: "${GESTOR_TAG:?defina GESTOR_TAG}"

secret() { openssl rand -hex 24; }
export GESTOR_TAG
export PUBLIC_HOST=localhost
export POSTGRES_PASSWORD="$(secret)" DB_OWNER_PASSWORD="$(secret)" DB_APP_PASSWORD="$(secret)"
export JWT_SECRET="$(openssl rand -base64 32)"

compose() { docker compose -p gestor-fumaca -f docker-compose.vps.yml -f docker-compose.smoke.yml "$@"; }
cleanup() {
  status=$?
  if [ "$status" -ne 0 ]; then compose logs --no-color --tail=150 || true; fi
  compose down -v --remove-orphans >/dev/null 2>&1 || true
  exit "$status"
}
trap cleanup EXIT

fail() { echo "FALHOU: $1" >&2; exit 1; }

compose up -d --wait --wait-timeout 300
base=http://127.0.0.1:8080

echo "· página e manifesto"
curl -fsS "$base/" | grep -q '<div id="root">' || fail "a página inicial não veio"
curl -fsS "$base/movimentacoes/importar" | grep -q '<div id="root">' || fail "rota do app sem o index.html"
curl -fsS "$base/manifest.webmanifest" | jq -e '.short_name == "Gestor" and (.shortcuts | length) == 3' >/dev/null \
  || fail "manifesto"

echo "· cabeçalhos"
headers=$(curl -fsS -o /dev/null -D - "$base/" | tr -d '\r')
for header in content-security-policy strict-transport-security permissions-policy x-content-type-options; do
  echo "$headers" | grep -qi "^$header:" || fail "falta o cabeçalho $header"
done
echo "$headers" | grep -qi '^server: nginx$' || fail "o nginx mostra a versão"
script=$(curl -fsS "$base/" | grep -o '/assets/index-[^"]*\.js' | head -n 1)
gzip=$(curl -fsS -o /dev/null -D - -H 'Accept-Encoding: gzip' "$base$script" | tr -d '\r')
echo "$gzip" | grep -qi '^content-encoding: gzip' || fail "o JavaScript do app veio sem gzip"
echo "$gzip" | grep -qi '^cache-control: public, max-age=31536000, immutable' || fail "cache dos arquivos com hash"
curl -fsS "$base/actuator/health" | grep -q '"status"' && fail "o /actuator ficou exposto pelo nginx"

echo "· API"
status=$(curl -s -o /dev/null -w '%{http_code}' "$base/api/v1/accounts")
[ "$status" = 401 ] || fail "sem login, a API devia responder 401 (veio $status)"

token=$(curl -fsS -H 'Content-Type: application/json' \
  -d '{"name":"Fumaça","email":"fumaca@exemplo.com","password":"senha-da-fumaca-1"}' \
  "$base/api/v1/auth/register" | jq -er '.accessToken') || fail "cadastro"
auth="Authorization: Bearer $token"
tenant=$(curl -fsS -H "$auth" "$base/api/v1/me/tenants" | jq -er '.[0].tenantId') || fail "espaços do usuário"
account=$(curl -fsS -H "$auth" -H "X-Tenant-Id: $tenant" -H 'Content-Type: application/json' \
  -d '{"name":"Banco da fumaça","type":"BANK"}' "$base/api/v1/accounts" | jq -er '.id') || fail "nova conta"

echo "· envio de extrato (multipart pelo nginx, /tmp só em memória)"
extrato=$(mktemp)
printf 'Data;Descrição;Valor\n08/12/2026;Mercado;-45,90\n09/12/2026;Salário;3500,00\n' > "$extrato"
rows=$(curl -fsS -H "$auth" -H "X-Tenant-Id: $tenant" -F "accountId=$account" -F "file=@$extrato;type=text/csv;filename=extrato.csv" \
  "$base/api/v1/imports" | jq -er '.totalRows') || fail "envio do extrato"
rm -f "$extrato"
[ "$rows" -ge 2 ] || fail "o extrato devia ter as 2 linhas (veio $rows)"

echo "Fumaça ok: $GESTOR_TAG"
