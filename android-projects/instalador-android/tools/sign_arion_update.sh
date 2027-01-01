#!/usr/bin/env bash
set -euo pipefail

: "${ARION_KEYSTORE_BASE64:?Falta el almacén de claves original de Arion.}"
: "${ARION_KEYSTORE_PASSWORD:?Falta la contraseña del almacén de claves.}"
: "${ARION_KEY_ALIAS:?Falta el alias de la clave de Arion.}"
: "${ARION_CERT_SHA256:?Falta la huella del certificado del APK instalado.}"
export ARION_KEY_PASSWORD="${ARION_KEY_PASSWORD:-$ARION_KEYSTORE_PASSWORD}"

apksigner=$1
unsigned_apk=$2
signed_apk=$3
expected=$(printf '%s' "$ARION_CERT_SHA256" | tr -d '[:space:]:' | tr '[:upper:]' '[:lower:]')
if [[ ! $expected =~ ^[a-f0-9]{64}$ ]]; then
    echo "ARION_CERT_SHA256 debe ser una huella SHA-256 de 64 caracteres hexadecimales." >&2
    exit 1
fi

umask 077
work_dir=$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/arion-firma.XXXXXXXX")
trap 'rm -rf -- "$work_dir"' EXIT
printf '%s' "$ARION_KEYSTORE_BASE64" | base64 --decode > "$work_dir/original.jks"
unset ARION_KEYSTORE_BASE64

"$apksigner" sign \
    --ks "$work_dir/original.jks" \
    --ks-key-alias "$ARION_KEY_ALIAS" \
    --ks-pass env:ARION_KEYSTORE_PASSWORD \
    --key-pass env:ARION_KEY_PASSWORD \
    --out "$work_dir/Arion.apk" \
    "$unsigned_apk"

certificates=$("$apksigner" verify --print-certs "$work_dir/Arion.apk")
actual=$(sed -nE 's/^.*certificate SHA-256 digest:[[:space:]]*([[:xdigit:]]{64})$/\1/p' <<< "$certificates" |
    tr '[:upper:]' '[:lower:]' | sort -u)
if [[ ${actual,,} != "$expected" ]]; then
    echo "El certificado del APK generado no coincide con el del APK instalado." >&2
    printf 'SHA-256 esperado: %s\nSHA-256 obtenido: %s\n' "$expected" "$actual" >&2
    exit 1
fi

printf 'Certificado de Arion verificado (SHA-256): %s\n' "$actual"
mkdir -p "$(dirname "$signed_apk")"
mv -- "$work_dir/Arion.apk" "$signed_apk"
