#!/usr/bin/env bash
# Existing installation only. Build first, back up in place, then replace api/web.
set -Eeuo pipefail
umask 077
revision=${1:?Pass the full reviewed Git commit SHA}
[[ "$revision" =~ ^[0-9a-f]{40}$ ]] || { echo INVALID_REVISION; exit 1; }
runtime=/opt/qianguqing/deploy/cloud
release=/opt/qianguqing-releases/$revision
state=/root/qianguqing-deploy/update-$revision
mkdir -p "$state"
chmod 700 "$state"
exec 9>/root/qianguqing-deploy/update.lock
flock -n 9 || { echo ANOTHER_UPDATE_IS_RUNNING; exit 1; }
step() { printf '%s %s\n' "$(date -Is)" "$*" | tee "$state/status"; }
cd "$runtime"
test -f .env
test -f application-cloud.yaml
test -f compose.yaml
docker compose config --quiet
old_api=$(docker compose ps -q api)
old_web=$(docker compose ps -q web)
test -n "$old_api" && test -n "$old_web"
active_files=$(docker inspect --format '{{index .Config.Labels "com.docker.compose.project.config_files"}}' "$old_api")
IFS=',' read -ra config_files <<< "$active_files"
test "${#config_files[@]}" -gt 0
old_compose=(docker compose)
for file in "${config_files[@]}"; do
  [[ "$file" == "$runtime/"* ]] && test -f "$file"
  old_compose+=(-f "$file")
done
printf '%s\n' "$active_files" > "$state/active-compose-files"
captcha=$(docker inspect --format '{{range .Config.Env}}{{println .}}{{end}}' "$old_api" | sed -n 's/^YUDAO_CAPTCHA_ENABLE=//p')
[[ "$captcha" == false ]] || captcha=true
docker inspect --format '{{.Image}}' "$old_api" > "$state/old-api-image"
docker inspect --format '{{.Image}}' "$old_web" > "$state/old-web-image"
docker compose config --services > "$state/services-before"
cp -p .env application-cloud.yaml "$state/"
if test -f compose.release.yaml; then cp -p compose.release.yaml "$state/previous-compose.release.yaml"; fi

step FETCHING_REVIEWED_SOURCE
git -C /opt/qianguqing fetch origin main
git -C /opt/qianguqing cat-file -e "$revision^{commit}"
if test ! -d "$release"; then
  mkdir -p /opt/qianguqing-releases
  git -C /opt/qianguqing worktree add --detach "$release" "$revision"
fi
test "$(git -C "$release" rev-parse HEAD)" = "$revision"
api_image=qianguqing-api:release-${revision:0:12}
web_image=qianguqing-web:release-${revision:0:12}
step BUILDING_API_OLD_SERVICE_STILL_RUNNING
docker build --label org.opencontainers.image.revision="$revision" -t "$api_image" -f "$release/deploy/cloud/Dockerfile.api" "$release" > "$state/build-api.log" 2>&1
step BUILDING_WEB_OLD_SERVICE_STILL_RUNNING
docker build --label org.opencontainers.image.revision="$revision" --build-arg CAPTCHA_ENABLE="$captcha" -t "$web_image" -f "$release/deploy/cloud/Dockerfile.web" "$release" > "$state/build-web.log" 2>&1
docker run --rm --network none --user nginx --entrypoint sh "$web_image" -c 'test -r /usr/share/nginx/html/index.html && find /usr/share/nginx/html -type f | while IFS= read -r file; do test -r "$file" || exit 1; done'

changed=false
api_stopped=false
rollback() {
  rc=$?
  if "$changed" || "$api_stopped"; then
    step ROLLING_BACK_APPLICATION_IMAGES
    cp -p "$state/.env" .env
    if test -f "$state/previous-compose.release.yaml"; then
      cp -p "$state/previous-compose.release.yaml" compose.release.yaml
    fi
    "${old_compose[@]}" up -d --no-build api web >> "$state/rollback.log" 2>&1 || true
  fi
  step "UPDATE_FAILED exit=$rc; previous database and keys retained"
  exit "$rc"
}
trap rollback ERR
step BACKING_UP_DATABASE_AND_KEYS
docker compose stop api > "$state/stop-api.log" 2>&1
api_stopped=true
docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --routines --triggers --events --no-tablespaces --set-gtid-purged=OFF qianguqing' | gzip > "$state/database.sql.gz"
gzip -t "$state/database.sql.gz"
test -s "$state/database.sql.gz"
docker run --rm --network none --read-only -v qianguqing_keys:/keys:ro -v "$state:/backup" redis:7.4-alpine sh -c 'umask 077; tar -czf /backup/keys.tar.gz -C /keys .; tar -tzf /backup/keys.tar.gz >/dev/null'
test -s "$state/keys.tar.gz"
sha256sum "$state/database.sql.gz" "$state/keys.tar.gz" > "$state/backup.sha256"

# Additive permissions only; business data and existing role grants are preserved.
if test -f "$release/ruoyi-vue-pro-master-jdk17/sql/mysql/qgq-payment-settings.sql"; then
  step ADDING_PAYMENT_CONFIGURATION_PERMISSIONS
  docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --default-character-set=utf8mb4 qianguqing' \
    < "$release/ruoyi-vue-pro-master-jdk17/sql/mysql/qgq-payment-settings.sql"
fi

cat > compose.release.yaml <<YAML
services:
  api:
    image: $api_image
  web:
    image: $web_image
YAML
python3 - <<'PY'
from pathlib import Path
import subprocess
api=subprocess.check_output(['docker','compose','ps','-q','api'],text=True).strip()
if not api:
    # The API is stopped for the consistent database/key backup.
    api=subprocess.check_output(['docker','compose','ps','-aq','api'],text=True).strip()
active=subprocess.check_output(['docker','inspect','--format','{{index .Config.Labels "com.docker.compose.project.config_files"}}',api],text=True).strip()
runtime=Path.cwd().resolve(); files=[]
for name in active.split(','):
    path=Path(name).resolve()
    if path.parent != runtime or not path.is_file(): raise SystemExit('Unexpected active Compose file')
    files.append(path.name)
if 'compose.release.yaml' not in files: files.append('compose.release.yaml')
p=Path('.env'); lines=p.read_text().splitlines(); found=False
for i,line in enumerate(lines):
    if line.startswith('COMPOSE_FILE='):
        lines[i]='COMPOSE_FILE='+':'.join(files); found=True
if not found: lines.append('COMPOSE_FILE='+':'.join(files))
p.write_text('\n'.join(lines)+'\n'); p.chmod(0o600)
PY
changed=true
docker compose config --quiet
step STARTING_NEW_APPLICATION
docker compose up -d --no-build api web > "$state/start.log" 2>&1
python3 - <<'PY'
import json,time,urllib.request
for attempt in range(90):
    try:
        req=urllib.request.Request('http://127.0.0.1:18080/app-api/ticket/payment-mode',headers={'tenant-id':'1'})
        with urllib.request.urlopen(req,timeout=3) as r: body=json.load(r)
        if body.get('code')==0:
            print('API_HEALTH=PASS; simulated=',body.get('data',{}).get('simulated')); break
    except Exception: pass
    time.sleep(2)
else: raise SystemExit('API_READINESS_TIMEOUT')
PY
test "$(docker inspect --format '{{.Config.Image}}' "$(docker compose ps -q api)")" = "$api_image"
test "$(docker inspect --format '{{.Config.Image}}' "$(docker compose ps -q web)")" = "$web_image"
curl --fail --silent --output /dev/null http://127.0.0.1:18080/
docker compose ps --format json > "$state/containers-after.json"
printf '%s\n' "$revision" > "$runtime/deployed-revision.txt"
trap - ERR
step "DEPLOYED revision=$revision; database, uploads, keys and payment settings preserved"
