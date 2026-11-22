#!/bin/sh
set -eu
umask 077

TZ="${TZ:-UTC}"
export TZ

# Container-aware defaults. Override JAVA_OPTS to replace them.
# MaxRAMPercentage follows the Compose/Docker memory limit, so the JVM does not
# reserve heap based on the host's total memory.
JAVA_OPTS="${JAVA_OPTS:--XX:MaxRAMPercentage=70 -XX:InitialRAMPercentage=20 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError -Dfile.encoding=UTF-8 -Djava.awt.headless=true -Duser.timezone=${TZ}}"

run_as_app() {
  if [ "$(id -u)" = "0" ]; then
    su-exec o365:o365 "$@"
  else
    "$@"
  fi
}

# Keep existing named volumes and bind mounts usable after upgrading from the
# root-running image. Errors are ignored so a read-only or NFS volume can still
# be used when permissions are already correct.
if [ "$(id -u)" = "0" ]; then
  mkdir -p /data
  chown -R o365:o365 /data 2>/dev/null || true
fi

if [ "${TLS_ENABLED:-false}" = "true" ]; then
  TLS_MODE="${TLS_MODE:-self-signed}"
  TLS_KEY_STORE="${TLS_KEY_STORE:-/data/tls/o365.p12}"
  if [ -z "${TLS_KEY_STORE_PASSWORD:-}" ]; then
    echo "TLS_ENABLED=true requires TLS_KEY_STORE_PASSWORD (set a strong value in compose)." >&2
    exit 1
  fi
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
        run_as_app mkdir -p "$TLS_DIR"
        run_as_app chmod 700 "$TLS_DIR" 2>/dev/null || true

        echo "Generating self-signed TLS certificate for CN=$TLS_CN"
        run_as_app openssl req -x509 -newkey rsa:2048 -nodes \
          -keyout /tmp/o365-tls.key \
          -out /tmp/o365-tls.crt \
          -days "$TLS_DAYS" \
          -subj "/CN=$TLS_CN" \
          -addext "subjectAltName=DNS:$TLS_CN"

        run_as_app openssl pkcs12 -export \
          -in /tmp/o365-tls.crt \
          -inkey /tmp/o365-tls.key \
          -out "$TLS_KEY_STORE" \
          -name "$TLS_KEY_ALIAS" \
          -passout env:TLS_KEY_STORE_PASSWORD

        rm -f /tmp/o365-tls.key /tmp/o365-tls.crt
        run_as_app chmod 600 "$TLS_KEY_STORE" 2>/dev/null || true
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

if [ "$(id -u)" = "0" ]; then
  exec su-exec o365:o365 java $JAVA_OPTS -jar /app/app.jar
fi

exec java $JAVA_OPTS -jar /app/app.jar
