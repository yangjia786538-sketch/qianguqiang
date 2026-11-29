#!/usr/bin/env bash
# Run manually by the server owner. Supply QGQ_NEW_PASSWORD at execution time.
set -euo pipefail
umask 077
cd "$(dirname "$0")"
test "$(id -u)" = 0 || { echo 'Run as root'; exit 1; }
test -f .env && test -f credentials.txt
P=${QGQ_NEW_PASSWORD:?Set QGQ_NEW_PASSWORD before executing this command}
test "${#P}" -ge 4 && test "${#P}" -le 16 || { echo 'Password must be 4-16 characters'; exit 1; }
sql() {
  docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --database=qianguqing --batch --skip-column-names'
}
test "$(printf "SELECT COUNT(*) FROM system_users WHERE id=1 AND tenant_id=1 AND username='admin' AND deleted=0;" | sql)" = 1
backup="/root/qianguqing-deploy/admin-password-before-$(date +%Y%m%d%H%M%S).sql"
printf "SELECT CONCAT('UPDATE system_users SET password=',QUOTE(password),' WHERE id=1 AND tenant_id=1 AND username=',QUOTE(username),';') FROM system_users WHERE id=1 AND tenant_id=1 AND username='admin';" | sql > "$backup"
H=$(htpasswd -bnBC 12 admin "$P" | cut -d: -f2)
[[ "$H" =~ ^\$2[aby]\$[0-9]{2}\$[./A-Za-z0-9]{53}$ ]] || { echo 'Unexpected password hash'; exit 1; }
printf "UPDATE system_users SET password='%s',update_time=NOW() WHERE id=1 AND tenant_id=1 AND username='admin' AND deleted=0; SELECT ROW_COUNT();" "$H" | sql | tail -n 1 | grep -qx 1
printf 'Initial admin account: admin\nInitial password: %s\nTenant: 1\n' "$P" > credentials.txt
chmod 600 credentials.txt "$backup"
unset P H QGQ_NEW_PASSWORD
echo 'ADMIN_PASSWORD_RESET_OK'
