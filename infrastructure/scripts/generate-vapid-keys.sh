#!/usr/bin/env bash
# Genera las claves VAPID (P-256) de Web Push y las AÑADE a infrastructure/.env sin mostrarlas.
# Uso (desde infrastructure/):  bash scripts/generate-vapid-keys.sh
# Si ya existen en .env no hace nada: cambiarlas obliga a todos a reactivar el push en sus dispositivos.
set -euo pipefail
ENV_FILE="${1:-.env}"
[ -f "$ENV_FILE" ] || { echo "No existe $ENV_FILE (copia .env.example primero)"; exit 1; }
if grep -q '^VAPID_PRIVATE_KEY=.\+' "$ENV_FILE"; then
  echo "Las claves VAPID ya están en $ENV_FILE; no se cambian."
  exit 0
fi
command -v openssl >/dev/null || { echo "Hace falta openssl"; exit 1; }
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
b64url() { base64 | tr -d '\n=' | tr '/+' '_-'; }
openssl ecparam -name prime256v1 -genkey -noout -out "$tmp/k.pem" 2>/dev/null
# Privada: los 32 bytes tras la cabecera DER (30 77 02 01 01 04 20); pública: los últimos 65 bytes (0x04 || X || Y)
priv="$(openssl ec -in "$tmp/k.pem" -outform DER 2>/dev/null | tail -c +8 | head -c 32 | b64url)"
pub="$(openssl ec -in "$tmp/k.pem" -pubout -outform DER 2>/dev/null | tail -c 65 | b64url)"
[ "${#priv}" -eq 43 ] && [ "${#pub}" -eq 87 ] || { echo "No se pudieron generar las claves"; exit 1; }
sed -i '/^VAPID_PUBLIC_KEY=/d;/^VAPID_PRIVATE_KEY=/d' "$ENV_FILE"
printf '\n# Web Push (generadas por scripts/generate-vapid-keys.sh)\nVAPID_PUBLIC_KEY=%s\nVAPID_PRIVATE_KEY=%s\n' "$pub" "$priv" >> "$ENV_FILE"
echo "Claves VAPID añadidas a $ENV_FILE. Reinicia el backend: docker compose up -d backend"
