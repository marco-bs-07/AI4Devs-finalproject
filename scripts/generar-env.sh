#!/usr/bin/env bash
# Genera el archivo .env local a partir de .env.example, con claves aleatorias SOLO para desarrollo.
# No sobrescribe un .env existente. Uso: ./scripts/generar-env.sh
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ -f .env ]]; then
  echo "Ya existe .env; no se modifica. Bórralo si quieres regenerarlo (y luego: docker compose down -v)." >&2
  exit 1
fi

aleatorio() { openssl rand -base64 "$1" | tr -d '\n/+=' ; }

while IFS= read -r linea; do
  if [[ "$linea" =~ ^([A-Z0-9_]+)=$ ]]; then
    var="${BASH_REMATCH[1]}"
    case "$var" in
      TOTP_CIPHER_KEY) valor=$(openssl rand -base64 32) ;;  # 32 bytes exactos para AES-256
      JWT_*)           valor=$(aleatorio 48) ;;
      *)               valor=$(aleatorio 24) ;;
    esac
    echo "${var}=${valor}"
  else
    echo "$linea"
  fi
done < .env.example > .env

chmod 600 .env
echo "Creado .env con claves aleatorias de desarrollo."
