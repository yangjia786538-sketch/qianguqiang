#!/usr/bin/env bash
# Fresh installation only. Never run against an existing business database.
set -euo pipefail
umask 077
cd "$(dirname "$0")"
test "$(id -u)" = 0 || { echo 'Run as root'; exit 1; }
test ! -e .env || { echo 'Already initialized: existing credentials preserved'; exit 1; }
test ! -d init || { echo 'Existing init directory requires inspection'; exit 1; }
test -z "$(docker volume ls -q --filter label=com.docker.compose.project=qianguqing)" || { echo 'Existing project volumes require inspection'; exit 1; }
export DEBIAN_FRONTEND=noninteractive
apt-get install -y apache2-utils
mkdir -m 755 init
MYSQL_PASSWORD=$(openssl rand -hex 24)
MYSQL_ROOT_PASSWORD=$(openssl rand -hex 24)
REDIS_PASSWORD=$(openssl rand -hex 24)
ADMIN_PASSWORD=$(openssl rand -hex 12)
ADMIN_HASH=$(htpasswd -bnBC 12 admin "$ADMIN_PASSWORD" | cut -d: -f2)
printf 'MYSQL_PASSWORD=%s\nMYSQL_ROOT_PASSWORD=%s\nREDIS_PASSWORD=%s\n' "$MYSQL_PASSWORD" "$MYSQL_ROOT_PASSWORD" "$REDIS_PASSWORD" > .env
printf 'Initial admin account: admin\nInitial password: %s\nTenant: 1\n' "$ADMIN_PASSWORD" > credentials.txt
S=../../ruoyi-vue-pro-master-jdk17/sql/mysql
cp "$S/ruoyi-vue-pro.sql" init/00-base.sql
cp "$S/qgq-pay.sql" init/05-pay.sql
cp "$S/qgq-member.sql" init/06-member.sql
cp "$S/qgq-ticket.sql" init/10-ticket.sql
cp "$S/qgq-ticket-menu.sql" init/20-menu.sql
cp "$S/qgq-ticket-staff.sql" init/25-staff.sql
cp "$S/quartz.sql" init/30-quartz.sql
cat > init/99-cloud.sql <<SQL
SET NAMES utf8mb4;
UPDATE system_users SET status=1;
UPDATE system_users SET password='$ADMIN_HASH',nickname='千古情',email='',mobile='',avatar='',status=0 WHERE id=1 AND tenant_id=1 AND username='admin';
UPDATE infra_file_config SET master=FALSE;
UPDATE infra_file_config SET master=TRUE,config=JSON_SET(config,'$.domain','http://127.0.0.1:18080') WHERE id=4 AND storage=1;
UPDATE system_menu SET visible=FALSE WHERE parent_id=0 AND component<>'ticket/index' AND path NOT IN ('/system','/infra','/pay');
INSERT INTO ticket_channel(tenant_id,name,appid,secret_env,pay_app_key,banner_url,theme_color,enabled)
VALUES(1,'西安千古情','wx875e001ba10831c8','QGQ_WX_SECRET_WX875E001BA10831C8','qgq_wx875e001ba10831c8','','#A52A2A',FALSE);
SQL
chmod 600 .env credentials.txt
chmod 644 init/*
docker compose config --quiet
echo 'FRESH_CONFIGURATION_READY; credentials stored locally with mode 600'
