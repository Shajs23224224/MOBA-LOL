#!/usr/bin/env bash
set -euo pipefail
umask 077

repo=Shajs23224224/MOBA-LOL
backup="${XDG_DATA_HOME:-$HOME/.local/share}/aion-signing"
key="$backup/aion.p12"
password="$backup/password"
cert_var=AION_SIGNING_CERT_SHA256

for tool in gh keytool openssl sha256sum base64; do
    command -v "$tool" >/dev/null || { echo "Falta instalar $tool." >&2; exit 1; }
done
gh auth status --hostname github.com
registered="$(gh variable list --repo "$repo" --json name,value \
    --jq '.[] | select(.name == "AION_SIGNING_CERT_SHA256") | .value')"
secrets="$(gh secret list --repo "$repo" --json name --jq '.[].name')"

if [[ ! -f "$key" || ! -f "$password" ]]; then
    if [[ -e "$key" || -e "$password" || -n "$registered" ]] ||
        grep -Eq '^AION_SIGNING_(KEY_B64|PASSWORD)$' <<< "$secrets"; then
        echo "Restaura la copia de la clave y su contraseña en $backup para continuar." >&2
        exit 1
    fi
    mkdir -p -- "$backup"
    chmod 700 -- "$backup"
    openssl rand -hex 32 > "$password"
    keytool -genkeypair -storetype PKCS12 -keystore "$key" -storepass:file "$password" \
        -alias aion -keyalg RSA -keysize 3072 -validity 36500 -dname 'CN=AION Android'
fi

fingerprint="$(keytool -exportcert -storetype PKCS12 -keystore "$key" \
    -storepass:file "$password" -alias aion | sha256sum)"
fingerprint="${fingerprint%% *}"
if [[ -n "$registered" && "$registered" != "$fingerprint" ]]; then
    echo "El certificado local difiere del registrado. Usa la copia original de la clave." >&2
    exit 1
fi
if [[ -z "$registered" ]] && grep -Eq '^AION_SIGNING_(KEY_B64|PASSWORD)$' <<< "$secrets"; then
    echo "Hay secretos de firma existentes sin certificado registrado. Revísalos antes de continuar." >&2
    exit 1
fi

if [[ -z "$registered" ]]; then
    gh variable set "$cert_var" --repo "$repo" --body "$fingerprint"
fi
base64 -w0 "$key" | gh secret set AION_SIGNING_KEY_B64 --repo "$repo"
tr -d '\n' < "$password" | gh secret set AION_SIGNING_PASSWORD --repo "$repo"
echo "Firma registrada. Guarda una copia privada de $backup."
gh workflow run android.yml --repo "$repo" --ref aion-cals-0440
