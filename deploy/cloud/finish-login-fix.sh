#!/usr/bin/env bash
# Manual owner operation: reset admin, apply prepared simple login, verify real login.
set -euo pipefail
umask 077
cd "$(dirname "$0")"
: "${QGQ_NEW_PASSWORD:?Set the requested password before execution}"
export QGQ_NEW_PASSWORD
docker image inspect qianguqing-web:simple-login >/dev/null
bash ./reset-admin-password.sh
grep -q '^COMPOSE_FILE=' .env || printf '\nCOMPOSE_FILE=compose.yaml:compose.simple-login.yaml\n' >> .env
docker compose -f compose.yaml -f compose.simple-login.yaml up -d --no-build api web
python3 - <<'PY'
import json,os,time,urllib.request,urllib.error
payload=json.dumps({'username':'admin','password':os.environ['QGQ_NEW_PASSWORD']}).encode()
for attempt in range(45):
    try:
        req=urllib.request.Request('http://127.0.0.1:18080/admin-api/system/auth/login',data=payload,headers={'Content-Type':'application/json','tenant-id':'1'})
        with urllib.request.urlopen(req,timeout=5) as response: result=json.load(response)
        if result.get('code')==0 and result.get('data',{}).get('accessToken'):
            print('LOGIN_VERIFIED_OK; CAPTCHA_DISABLED')
            break
        if result.get('code') not in (500,502,503):
            raise SystemExit('Login check failed: '+str(result.get('code'))+' '+str(result.get('msg')))
    except (urllib.error.URLError,TimeoutError,ConnectionError,json.JSONDecodeError):
        pass
    time.sleep(2)
else:
    raise SystemExit('Server readiness timed out; inspect API logs')
PY
unset QGQ_NEW_PASSWORD
