#!/usr/bin/env bash
# Verificación reproducible de la Fase 1. NO inventa resultados: ejecuta cada paso y registra PASS/FAIL/SKIP
# con la salida real en documentation/verification-results/phase1-<fecha>.log
#
# Uso:  infrastructure/scripts/verify-phase1.sh [all|prereqs|backend|web|mobile|compose]
# Variables opcionales:
#   MAVEN_VERSION=3.9.x   versión de Maven que fijará el wrapper (por defecto, la del Maven instalado)
#   EXPO_SDK=58           actualiza Expo a esa SDK antes de probar la app móvil (npx expo install expo@^58)
#   KEEP_UP=1             no destruye el entorno de Docker Compose al terminar
set -u
MODE="${1:-all}"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
OUT="$ROOT/documentation/verification-results"
mkdir -p "$OUT"
LOG="$OUT/phase1-$(date +%Y%m%d-%H%M%S).log"
exec > >(tee -a "$LOG") 2>&1

RESULTS=()
have()   { command -v "$1" >/dev/null 2>&1; }
record() { RESULTS+=("$1|$2"); }
skip()   { echo "SKIP: $2"; record SKIP "$1 — $2"; }
step() {
  local name="$1"; shift
  echo; echo "=================== $name ==================="
  if "$@"; then record PASS "$name"; else record FAIL "$name (código $?)"; fi
}

# ---------------------------------------------------------------- prerrequisitos
do_prereqs() {
  local ok=0
  echo "Fecha: $(date -Is)   SO: $(uname -sr)"
  for t in java mvn node npm docker git curl; do
    if have "$t"; then
      case $t in
        java)   printf '%-7s' $t; java -version 2>&1 | head -1 ;;
        docker) printf '%-7s' $t; docker --version ;;
        *)      printf '%-7s' $t; "$t" --version 2>&1 | head -1 ;;
      esac
    else echo "$t     NO INSTALADO"; ok=1; fi
  done
  have docker && { docker compose version 2>&1 | head -1 || ok=1; docker info >/dev/null 2>&1 || { echo "docker: el daemon no responde"; ok=1; }; }
  have java && ! java -version 2>&1 | grep -q 'version "21' && { echo "Se requiere Java 21"; ok=1; }
  curl -fsS -m 8 -o /dev/null -I https://repo.maven.apache.org/maven2/ && echo "red: Maven Central OK" || { echo "red: Maven Central NO accesible"; ok=1; }
  curl -fsS -m 8 -o /dev/null -I https://registry.npmjs.org/ && echo "red: npm registry OK" || { echo "red: npm registry NO accesible"; ok=1; }
  return $ok
}

# ---------------------------------------------------------------- backend
do_wrapper() {
  cd "$ROOT/backend" || return 1
  if [ -f mvnw ]; then echo "mvnw ya existe"; else
    mvn -B -N org.apache.maven.plugins:maven-wrapper-plugin:3.3.4:wrapper -Dtype=only-script ${MAVEN_VERSION:+-Dmaven=$MAVEN_VERSION} || return 1
  fi
  chmod +x mvnw && ./mvnw -v
}
do_backend() {
  cd "$ROOT/backend" || return 1
  docker info >/dev/null 2>&1 || { echo "Sin Docker: los tests de integración (*IT) se OMITIRÍAN en silencio; se considera FAIL"; return 1; }
  ./mvnw -B verify; local rc=$?
  echo "--- resumen de informes (surefire = unitarias, failsafe = integración) ---"
  grep -h "Tests run" target/surefire-reports/*.txt target/failsafe-reports/*.txt 2>/dev/null
  grep -h "Tests run:.*Skipped: [1-9]" target/failsafe-reports/*.txt 2>/dev/null && { echo "Hay tests de integración OMITIDOS"; rc=1; }
  return $rc
}

# ---------------------------------------------------------------- panel web
do_web() {
  cd "$ROOT/admin-web" || return 1
  npm install --no-audit --no-fund || return 1
  echo "--- typecheck ---"; npm run typecheck || return 1
  echo "--- tests ---";     npm test || return 1
  echo "--- build ---";     npm run build
}

# ---------------------------------------------------------------- móvil
do_mobile() {
  cd "$ROOT/mobile-app" || return 1
  npm install --no-audit --no-fund || return 1
  [ -n "${EXPO_SDK:-}" ] && { npx expo install "expo@^${EXPO_SDK}.0.0" || return 1; }
  npx expo install --fix || return 1
  echo "--- versiones resultantes ---"; npx expo --version; node -e "const p=require('./package.json');console.log(p.dependencies.expo,p.dependencies['expo-router'],p.dependencies['react-native'])"
  echo "--- typecheck ---"; npm run typecheck || return 1
  echo "--- tests ---";     CI=1 npm test || return 1
  echo "--- bundle Android (Metro, sin dispositivo) ---"; CI=1 npx expo export --platform android
}

# ---------------------------------------------------------------- compose + endpoint + Flyway
COMPOSE_UP=0
compose() { (cd "$ROOT/infrastructure" && docker compose "$@"); }
cleanup() { [ "$COMPOSE_UP" = 1 ] && [ "${KEEP_UP:-0}" != 1 ] && { echo "--- limpiando Compose ---"; compose down -v >/dev/null 2>&1; }; }
trap cleanup EXIT
rand() { head -c 36 /dev/urandom | base64 | tr -d '/+=\n' | head -c 32; }

do_compose() {
  cd "$ROOT/infrastructure" || return 1
  if [ ! -f .env ]; then
    echo "Creando infrastructure/.env con secretos aleatorios (ignorado por Git)"
    { echo "POSTGRES_DB=somos_cuidadores_pv"; echo "POSTGRES_USER=pv_app"; echo "POSTGRES_PASSWORD=$(rand)"
      echo "POSTGRES_PORT=5432"; echo "JWT_SECRET=$(rand)$(rand)"; } > .env
  fi
  compose config -q || return 1
  COMPOSE_UP=1
  compose up -d --build --wait --wait-timeout 600 || { compose ps; compose logs --tail=80; return 1; }
  compose ps
  local rc=0 body code
  echo "--- GET /api/v1/system/ping (backend :8080) ---"
  body=$(curl -fsS -m 10 http://localhost:8080/api/v1/system/ping) && echo "$body" || { rc=1; echo "ping falló"; }
  echo "$body" | grep -q '"timezone":"Europe/Madrid"' && echo "OK timezone Europe/Madrid" || { echo "FALLO: timezone"; rc=1; }
  echo "--- ruta protegida sin token (esperado 401) ---"
  code=$(curl -s -o /dev/null -w '%{http_code}' http://localhost:8080/api/v1/workers); echo "HTTP $code"; [ "$code" = 401 ] || rc=1
  echo "--- /actuator/health ---"; curl -fsS -m 10 http://localhost:8080/actuator/health || rc=1; echo
  echo "--- panel web :5173 y proxy /api ---"
  curl -fsS -m 10 -o /dev/null -w 'index HTTP %{http_code}\n' http://localhost:5173/ || rc=1
  curl -fsS -m 10 http://localhost:5173/api/v1/system/ping || rc=1; echo
  echo "--- Flyway contra PostgreSQL real ---"
  # shellcheck disable=SC1091
  . ./.env
  compose exec -T postgres psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c \
    "select installed_rank, version, description, success from flyway_schema_history order by installed_rank;" || rc=1
  n=$(compose exec -T postgres psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -tAc "select count(*) from flyway_schema_history where success") || rc=1
  [ "${n//[[:space:]]/}" = 2 ] && echo "OK: 2 migraciones aplicadas" || { echo "FALLO: se esperaban 2 migraciones, hay '$n'"; rc=1; }
  echo "--- audit_log es append-only ---"
  compose exec -T postgres psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=0 -c \
    "insert into audit_log(action,entity_type) values ('CREATE','verify'); update audit_log set action=action;" 2>&1 | tee /tmp/audit.out
  grep -q "append-only" /tmp/audit.out && echo "OK: UPDATE bloqueado por trigger" || { echo "FALLO: el UPDATE no fue bloqueado"; rc=1; }
  return $rc
}

# ---------------------------------------------------------------- ejecución
case "$MODE" in
  prereqs) step "Prerrequisitos" do_prereqs ;;
  backend) step "Backend: Maven Wrapper" do_wrapper; step "Backend: mvn verify (unitarias + integración)" do_backend ;;
  web)     step "Panel web: install, typecheck, test, build" do_web ;;
  mobile)  step "App móvil: install, typecheck, test, bundle" do_mobile ;;
  compose) step "Compose: arranque, endpoint, Flyway" do_compose ;;
  all)
    step "Prerrequisitos" do_prereqs
    step "Backend: Maven Wrapper" do_wrapper
    step "Backend: mvn verify (unitarias + integración)" do_backend
    step "Panel web: install, typecheck, test, build" do_web
    step "App móvil: install, typecheck, test, bundle" do_mobile
    step "Compose: arranque, endpoint, Flyway" do_compose ;;
  *) echo "Modo desconocido: $MODE"; exit 2 ;;
esac

echo; echo "=================== RESUMEN ==================="
fail=0
for r in "${RESULTS[@]}"; do printf '%-5s %s\n' "${r%%|*}" "${r#*|}"; [ "${r%%|*}" = FAIL ] && fail=1; done
echo; echo "Archivos modificados/generados (git status):"; (cd "$ROOT" && git status --short | head -30)
echo; echo "Log completo: $LOG"
exit $fail
