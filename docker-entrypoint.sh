#!/bin/sh
set -eu

JAVA_OPTS="${JAVA_OPTS:-}"

if [ "${TLS_ENABLED:-false}" = "true" ]; then
  TLS_MODE="${TLS_MODE:-self-signed}"
  TLS_KEY_STORE="${TLS_KEY_STORE:-/data/tls/o365.p12}"
  TLS_KEY_STORE_PASSWORD="${TLS_KEY_STORE_PASSWORD:-CHANGE_ME}"
  TLS_KEY_ALIAS="${TLS_KEY_ALIAS:-o365}"
  TLS_CN="${TLS_CN:-o365.local}"
  TLS_DAYS="${TLS_DAYS:-825}"

  export TLS_KEY_STORE
  export TLS_KEY_STORE_PASSWORD
  export TLS_KEY_ALIAS

  case "$TLS_MODE" in
    self-signed)
      if [ ! -f "$TLS_KEY_STORE" ]; then
        TLS_DIR="$(dirname "$TLS_KEY_STORE")"
        mkdir -p "$TLS_DIR"
        chmod 700 "$TLS_DIR" 2>/dev/null || true

        echo "Generating self-signed TLS certificate for CN=$TLS_CN"
        openssl req -x509 -newkey rsa:2048 -nodes \
          -keyout /tmp/o365-tls.key \
          -out /tmp/o365-tls.crt \
          -days "$TLS_DAYS" \
          -subj "/CN=$TLS_CN"

        openssl pkcs12 -export \
          -in /tmp/o365-tls.crt \
          -inkey /tmp/o365-tls.key \
          -out "$TLS_KEY_STORE" \
          -name "$TLS_KEY_ALIAS" \
          -passout env:TLS_KEY_STORE_PASSWORD

        rm -f /tmp/o365-tls.key /tmp/o365-tls.crt
        chmod 600 "$TLS_KEY_STORE" 2>/dev/null || true
      fi
      ;;
    provided)
      if [ ! -f "$TLS_KEY_STORE" ]; then
        echo "TLS_MODE=provided but TLS_KEY_STORE does not exist: $TLS_KEY_STORE" >&2
        exit 1
      fi
      ;;
    *)
      echo "Unsupported TLS_MODE: $TLS_MODE (expected self-signed or provided)" >&2
      exit 1
      ;;
  esac

  case ",${SPRING_PROFILES_ACTIVE:-}," in
    *,tls,*) ;;
    *) export SPRING_PROFILES_ACTIVE="${SPRING_PROFILES_ACTIVE:+$SPRING_PROFILES_ACTIVE,}tls" ;;
  esac
fi

exec java $JAVA_OPTS -jar /usr/local/lib/1.jar
