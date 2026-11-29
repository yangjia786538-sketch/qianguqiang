param([string]$DockerExe = 'D:\Docker\resources\bin\docker.exe', [switch]$Shared,
    [ValidatePattern('^$|^wx[0-9a-f]{16}$')][string]$LocalAppid = '', [switch]$EnableLocalSimulation,
    [switch]$RegisterEggMallMenu)
$ErrorActionPreference = 'Stop'
if ($LocalAppid -and -not $EnableLocalSimulation) { throw 'A local test channel requires explicit simulation mode.' }
$backendRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$taskRoot = Split-Path $backendRoot
$database = 'qgq_ticket_dev'
$priorEncoding = $OutputEncoding
$priorPassword = $env:MYSQL_PWD

function Docker-Call([string[]]$Arguments, [string]$InputText) {
    $oldPreference = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        if ($PSBoundParameters.ContainsKey('InputText')) { $result = $InputText | & $DockerExe @Arguments 2>&1 }
        else { $result = & $DockerExe @Arguments 2>&1 }
        $exitCode = $LASTEXITCODE
    } finally { $ErrorActionPreference = $oldPreference }
    if ($exitCode -ne 0) { throw "Ticket schema operation failed (exit $exitCode). Inspect the scoped QGQ database; do not reimport or clear it." }
    return (($result | ForEach-Object { [string]$_ }) -join "`n").Trim()
}
function MySql-Call([string]$Sql) {
    return Docker-Call -Arguments @('exec','-i','-e','MYSQL_PWD',$containerId,'mysql','-u',$dbUser,
        "--database=$database",'--default-character-set=utf8mb4','--batch','--skip-column-names') -InputText $Sql
}
function Read-Columns([string]$Table) {
    return @((MySql-Call "SELECT COLUMN_NAME FROM information_schema.columns WHERE TABLE_SCHEMA='$database' AND TABLE_NAME='$Table';") -split '\r?\n' | Where-Object { $_ })
}
try {
    $OutputEncoding = [Text.UTF8Encoding]::new($false)
    $statePath = Join-Path $taskRoot 'local-run/shared-services/state.json'
    $useShared = $Shared.IsPresent
    if (-not $PSBoundParameters.ContainsKey('Shared')) { $useShared = Test-Path -LiteralPath $statePath }
    if ($useShared) {
        $state = Get-Content -LiteralPath $statePath -Raw -Encoding utf8 | ConvertFrom-Json
        if ($state.Phase -ne 'ready' -or $state.Database -ne $database -or $state.User -notmatch '^qgq_') { throw 'A ready, scoped QGQ storage record is required.' }
        $containerId = [string]$state.MySqlContainer
        $dbUser = [string]$state.User
        $env:MYSQL_PWD = [string]$state.Password
        if ((MySql-Call 'SELECT owner FROM _qgq_storage_owner WHERE id=1;') -ne $state.Owner) { throw 'QGQ database ownership mismatch.' }
    } else {
        $records = (Docker-Call -Arguments @('inspect','qgq-ticket-local-mysql-1')) | ConvertFrom-Json
        if (@($records).Count -ne 1) { throw 'Expected one dedicated QGQ MySQL container.' }
        $info = @($records)[0]
        if ($info.Config.Labels.'com.docker.compose.project' -ne 'qgq-ticket-local' -or $info.Config.Labels.'com.docker.compose.service' -ne 'mysql') { throw 'Refused a container outside the QGQ Compose project.' }
        $containerId = [string]$info.Id
        $dbUser = 'qgqdev'
        $env:MYSQL_PWD = 'qgq_local_dev'
    }
    if ((MySql-Call 'SELECT DATABASE();') -ne $database) { throw 'Ticket schema database mismatch.' }
    $source = [IO.File]::ReadAllText((Join-Path $backendRoot 'sql/mysql/qgq-ticket.sql'))
    $definitions = [regex]::Matches($source,'(?s)CREATE TABLE IF NOT EXISTS (ticket_[a-z_]+) \((.*?)\) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;')
    $reviewedTables = @('ticket_channel','ticket_identity','ticket_product','ticket_schedule','ticket_support','ticket_order','ticket_pickup_log','ticket_goods','ticket_goods_variant','ticket_refund_rule','ticket_refund','ticket_refund_log','ticket_guest_access_log','ticket_home')
    $actualTables = @($definitions | ForEach-Object { $_.Groups[1].Value })
    if ($actualTables.Count -ne $reviewedTables.Count -or @(Compare-Object $reviewedTables $actualTables).Count) { throw 'Ticket table definitions differ from the reviewed schema.' }
    $remaining = [regex]::Replace($source,'(?m)^--.*$','')
    foreach ($definition in $definitions) { $remaining = $remaining.Replace($definition.Value,'') }
    if (-not [string]::IsNullOrWhiteSpace($remaining)) { throw 'Unreviewed statement found in ticket schema.' }
    $allowedAdditions = @{
        ticket_identity = @('mobile','country_code','phone_verified_at')
        ticket_product = @('scheduled','area_name','unit','adult_count','discount_count','eligibility','experience')
        ticket_order = @('guest_cipher','guest_name_masked','guest_mobile_masked','guest_id_masked','refund_enabled','refund_before_minutes','refund_fee_bps','refund_rule_text','refund_status','refund_id','refund_amount','channel_name','simulated_payment','schedule_id','performance_date','session_time','unit','adult_count','discount_count','eligibility','experience')
    }
    $plan = [Collections.Generic.List[string]]::new()
    $expected = @{}
    # Build and validate the complete plan before making any schema changes.
    foreach ($definition in $definitions) {
        $table = $definition.Groups[1].Value
        $body = $definition.Groups[2].Value
        $names = @([regex]::Matches($body,'(?m)(?:^|,)\s*([a-z][a-z0-9_]*)\s+(?:BIGINT|INT|BOOLEAN|VARCHAR|CHAR|DATETIME|DATE|TEXT)\b') | ForEach-Object { $_.Groups[1].Value })
        if (-not $names.Count) { throw "No reviewed columns found for $table." }
        $expected[$table] = $names
        $existing = @(Read-Columns $table)
        if (-not $existing.Count) { $plan.Add($definition.Value); continue }
        foreach ($name in $names) {
            if ($existing -contains $name) { continue }
            if ($allowedAdditions[$table] -notcontains $name) { throw "Existing $table lacks baseline column $name. No schema changes were applied." }
            $column = [regex]::Match($body,('(?m)(?:^|,)\s*' + [regex]::Escape($name) + '\s+([^,]+)'))
            if (-not $column.Success) { throw "Missing reviewed definition for $table.$name." }
            $plan.Add(('ALTER TABLE `{0}` ADD COLUMN `{1}` {2};' -f $table,$name,$column.Groups[1].Value.Trim()))
        }
    }
    foreach ($statement in $plan) { $null = MySql-Call $statement }
    foreach ($table in $expected.Keys) {
        $actual = @(Read-Columns $table)
        foreach ($name in $expected[$table]) { if ($actual -notcontains $name) { throw "Schema verification failed: $table.$name is missing." } }
    }
    # Register permissions only; existing role grants are preserved.
    $ticketMenuSql = [IO.File]::ReadAllText((Join-Path $backendRoot 'sql/mysql/qgq-ticket-menu.sql'))
    $null = MySql-Call $ticketMenuSql
    if ($LocalAppid) {
        $secretEnvironment = 'QGQ_WX_SECRET_' + $LocalAppid.ToUpperInvariant()
        if ((MySql-Call "SELECT COUNT(*) FROM ticket_channel WHERE appid='$LocalAppid' AND tenant_id<>1;") -ne '0') {
            throw 'This AppID belongs to another tenant. No local channel was changed.'
        }
        # AppID was validated above. Preserve existing names, tickets and payment associations.
        $localSql = @"
START TRANSACTION;
INSERT IGNORE INTO ticket_channel(tenant_id,name,appid,secret_env,pay_app_key,banner_url,theme_color,enabled)
VALUES(1,CONVERT(0xe58d83e58fa4e68385e8b4ade7a5a8efbc88e69cace59cb0e6b58be8af95efbc89 USING utf8mb4),'$LocalAppid','$secretEnvironment','qgq_$LocalAppid','','#3266F5',TRUE);
UPDATE ticket_channel SET secret_env='$secretEnvironment',enabled=TRUE WHERE tenant_id=1 AND appid='$LocalAppid';
COMMIT;
SELECT CONCAT(appid,'|',secret_env,'|',enabled) FROM ticket_channel WHERE tenant_id=1 AND appid='$LocalAppid';
"@
        if ((MySql-Call $localSql) -ne "$LocalAppid|$secretEnvironment|1") { throw 'The local channel could not be verified.' }
        Write-Output ('Local simulation channel ready: ' + $LocalAppid)
    }
    if ($RegisterEggMallMenu) {
        $menuSql = [IO.File]::ReadAllText((Join-Path $backendRoot 'sql/mysql/qgq-egg-mall-menu.sql'))
        $null = MySql-Call $menuSql
        if ((MySql-Call "SELECT COUNT(*) FROM system_menu p JOIN system_menu c ON c.parent_id=p.id WHERE p.path='/egg-mall' AND p.parent_id=0 AND p.deleted=FALSE AND c.deleted=FALSE AND c.component IN ('egg-mall/goods/index','egg-mall/orders/index');") -ne '2') {
            throw 'Egg mall menu registration could not be verified.'
        }
        Write-Output 'Egg mall menu ready: goods and sales orders.'
    }
    Write-Output ("QGQ ticket schema ready. Applied {0} additive statements; existing business rows were not cleared." -f $plan.Count)
} finally {
    $OutputEncoding = $priorEncoding
    $env:MYSQL_PWD = $priorPassword
}
