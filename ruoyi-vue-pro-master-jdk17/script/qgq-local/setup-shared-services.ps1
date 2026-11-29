param(
    [string]$DockerExe = 'D:\Docker\resources\bin\docker.exe',
    [int]$MySqlPort = 13306,
    [int]$RedisPort = 16379,
    [ValidatePattern('^[a-zA-Z0-9_]+$')][string]$OriginalDatabase = 'changan_dev',
    [Security.SecureString]$MySqlRootPassword,
    [Security.SecureString]$RedisPassword
)
$ErrorActionPreference = 'Stop'
$OutputEncoding = [Console]::OutputEncoding = [Text.UTF8Encoding]::new()
$backendRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$runRoot = Join-Path (Split-Path $backendRoot) 'local-run/shared-services'
$statePath = Join-Path $runRoot 'state.json'
$database = 'qgq_ticket_dev'
$marker = 'qgq:storage-owner'

function Docker-Call([string[]]$Arguments, [string]$InputText) {
    # Capture errors without leaking credentials from docker inspect or SQL.
    $oldPreference = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        if ($PSBoundParameters.ContainsKey('InputText')) {
            $result = $InputText | & $DockerExe @Arguments 2>&1
        } else { $result = & $DockerExe @Arguments 2>&1 }
        $code = $LASTEXITCODE
    } finally { $ErrorActionPreference = $oldPreference }
    if ($code -ne 0) { throw "Docker operation '$($Arguments[0])' failed (exit $code). Existing project data was not cleared." }
    return (($result | ForEach-Object { [string]$_ }) -join "`n").Trim()
}
function Inspect-Container([string]$Container) {
    $result = Docker-Call -Arguments @('inspect', $Container)
    $inspectRecords = $result | ConvertFrom-Json
    if (@($inspectRecords).Count -ne 1) { throw 'Expected exactly one inspected container. No container was changed.' }
    return @($inspectRecords)[0]
}
function Find-Service([int]$Port, [string]$ContainerPort) {
    $ids = Docker-Call -Arguments @('ps', '-q', '--filter', "publish=$Port")
    $matches = @()
    foreach ($containerId in ($ids -split '\s+' | Where-Object { $_ })) {
        $info = Inspect-Container $containerId
        if ($info.Config.Labels.'com.docker.compose.project' -eq 'qgq-ticket-local') { continue }
        $bindings = $info.NetworkSettings.Ports.$ContainerPort
        if (@($bindings | Where-Object { [int]$_.HostPort -eq $Port }).Count -gt 0) { $matches += $info }
    }
    if ($matches.Count -ne 1) { throw "Expected one existing service on host port $Port, found $($matches.Count). No other container was changed." }
    return $matches[0]
}
function Container-Env($Info, [string]$Name) {
    foreach ($entry in $Info.Config.Env) {
        if ($entry.StartsWith($Name + '=')) { return $entry.Substring($Name.Length + 1) }
    }
    return ''
}
function Plain-Secret([Security.SecureString]$Value) {
    return [Net.NetworkCredential]::new('', $Value).Password
}
function MySql-Call([string]$Container, [string]$Password, [string]$Sql, [string]$User = 'root') {
    $prior = $env:MYSQL_PWD
    try {
        $env:MYSQL_PWD = $Password
        return Docker-Call -Arguments @('exec', '-i', '-e', 'MYSQL_PWD', $Container, 'mysql', '-u', $User, '--default-character-set=utf8mb4', '--batch', '--skip-column-names') -InputText $Sql
    } finally { $env:MYSQL_PWD = $prior }
}
function Redis-Call([string[]]$Arguments) {
    $prior = $env:REDISCLI_AUTH
    try {
        $env:REDISCLI_AUTH = $redisSecret
        $reply = Docker-Call -Arguments (@('exec', '-e', 'REDISCLI_AUTH', $redisInfo.Id, 'redis-cli', '--raw', '--no-auth-warning') + $Arguments)
        # redis-cli can return a server error with a successful process exit.
        if ($reply -match '(?m)^(?:\(error\) |ERR |NOAUTH |WRONGPASS |NOPERM |AUTH failed)') { throw 'Redis authentication or command failed; the existing Redis configuration was not changed.' }
        return $reply
    } finally { $env:REDISCLI_AUTH = $prior }
}
function Save-State($State) {
    $tempPath = Join-Path $runRoot 'state.pending.json'
    [IO.File]::WriteAllText($tempPath, ($State | ConvertTo-Json -Depth 8), [Text.UTF8Encoding]::new($false))
    Move-Item -LiteralPath $tempPath -Destination $statePath -Force
}
function Table-Snapshot([string]$Container, [string]$Password) {
    # Count every base table in a single session, not approximate information_schema rows.
    $sql = @"
SET SESSION group_concat_max_len=1000000;
SELECT GROUP_CONCAT(CONCAT('SELECT ', CHAR(39), TABLE_NAME, CHAR(39), ' AS table_name, COUNT(*) AS row_count FROM ``$database``.``', TABLE_NAME, '``') ORDER BY TABLE_NAME SEPARATOR ' UNION ALL ') INTO @qgq_counts
FROM information_schema.tables WHERE table_schema='$database' AND table_type='BASE TABLE' AND table_name <> '_qgq_storage_owner';
PREPARE qgq_stmt FROM @qgq_counts; EXECUTE qgq_stmt; DEALLOCATE PREPARE qgq_stmt;
"@
    return MySql-Call $Container $Password $sql
}

if (-not (Test-Path -LiteralPath $DockerExe)) { throw 'Docker executable was not found.' }
$null = Docker-Call -Arguments @('info', '--format', '{{.ServerVersion}}')
New-Item -ItemType Directory -Force -Path $runRoot | Out-Null
# Dump files and app credentials stay local and are accessible to this Windows user only.
$acl = Get-Acl -LiteralPath $runRoot
$acl.SetAccessRuleProtection($true, $false)
$sid = [Security.Principal.WindowsIdentity]::GetCurrent().User
$acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($sid, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow'))
$acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new([Security.Principal.SecurityIdentifier]::new('S-1-5-18'), 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow'))
Set-Acl -LiteralPath $runRoot -AclObject $acl

if (Test-Path -LiteralPath $statePath) {
    $savedSettings = Get-Content -LiteralPath $statePath -Raw -Encoding utf8 | ConvertFrom-Json
    if (-not $PSBoundParameters.ContainsKey('MySqlPort')) { $MySqlPort = [int]$savedSettings.MySqlPort }
    if (-not $PSBoundParameters.ContainsKey('RedisPort')) { $RedisPort = [int]$savedSettings.RedisPort }
    if (-not $PSBoundParameters.ContainsKey('OriginalDatabase')) { $OriginalDatabase = [string]$savedSettings.OriginalDatabase }
    if ($OriginalDatabase -notmatch '^[a-zA-Z0-9_]+$') { throw 'Saved original database name is invalid.' }
}
$mysqlInfo = Find-Service $MySqlPort '3306/tcp'
$redisInfo = Find-Service $RedisPort '6379/tcp'
$mysqlSecret = Container-Env $mysqlInfo 'MYSQL_ROOT_PASSWORD'
if ($MySqlRootPassword) { $mysqlSecret = Plain-Secret $MySqlRootPassword }
$passwordFile = Container-Env $mysqlInfo 'MYSQL_ROOT_PASSWORD_FILE'
if (-not $mysqlSecret -and $passwordFile) { $mysqlSecret = Docker-Call -Arguments @('exec', $mysqlInfo.Id, 'cat', $passwordFile) }
$redisSecret = Container-Env $redisInfo 'REDIS_PASSWORD'
$redisCommand = @($redisInfo.Config.Cmd)
for ($i = 0; $i -lt $redisCommand.Count; $i++) {
    if ($redisCommand[$i] -eq '--requirepass' -and $i + 1 -lt $redisCommand.Count) { $redisSecret = $redisCommand[$i + 1] }
    elseif ($redisCommand[$i] -like '--requirepass=*') { $redisSecret = $redisCommand[$i].Substring(14) }
}
if ($RedisPassword) { $redisSecret = Plain-Secret $RedisPassword }
if ((MySql-Call $mysqlInfo.Id $mysqlSecret 'SELECT 1;') -ne '1') { throw 'MySQL authentication check failed.' }
if ((Redis-Call @('PING')) -ne 'PONG') { throw 'Redis authentication check failed.' }
$originalExists = MySql-Call $mysqlInfo.Id $mysqlSecret "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name='$OriginalDatabase';"
if ($originalExists -ne '1') { throw "The original database '$OriginalDatabase' was not found on port $MySqlPort. Refusing to choose a different project automatically." }
$originalTables = MySql-Call $mysqlInfo.Id $mysqlSecret "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$OriginalDatabase';"

$state = $null
if (Test-Path -LiteralPath $statePath) {
    $state = Get-Content -LiteralPath $statePath -Raw -Encoding utf8 | ConvertFrom-Json
    if ($state.MySqlContainer -ne $mysqlInfo.Id -or $state.RedisContainer -ne $redisInfo.Id) { throw 'The saved shared-service container IDs have changed. Refusing an automatic switch to different storage.' }
    if ($state.Phase -ne 'ready') { throw "An earlier migration stopped at '$($state.Phase)'. The backup is preserved in $runRoot; refusing to overwrite the partially imported database." }
    $owner = MySql-Call $mysqlInfo.Id $mysqlSecret "SELECT owner FROM ``$database``._qgq_storage_owner WHERE id=1;"
    if ($owner -ne $state.Owner) { throw 'MySQL ownership marker does not match this project.' }
    if ((Redis-Call @('-n', [string]$state.RedisDatabase, 'GET', $marker)) -ne $state.Owner) { throw 'Redis database ownership marker does not match this project.' }
} else {
    $source = Inspect-Container 'qgq-ticket-local-mysql-1'
    if ($source.Config.Labels.'com.docker.compose.project' -ne 'qgq-ticket-local' -or -not $source.State.Running) { throw 'The dedicated QGQ MySQL container must be running for the initial data-preserving migration.' }
    $sourceSecret = Container-Env $source 'MYSQL_ROOT_PASSWORD'
    $sourceTables = MySql-Call $source.Id $sourceSecret "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$database';"
    if ([int]$sourceTables -lt 1) { throw 'The source QGQ database is empty or missing. No target schema was changed.' }
    $targetExists = MySql-Call $mysqlInfo.Id $mysqlSecret "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name='$database';"
    if ($targetExists -ne '0') { throw "Database '$database' already exists without a matching migration record. Refusing to overwrite it." }
    $databaseCountReply = Redis-Call @('CONFIG', 'GET', 'databases')
    $databaseCount = [int]($databaseCountReply -split '\r?\n')[-1]
    $redisDatabase = -1
    for ($candidate = 1; $candidate -lt $databaseCount; $candidate++) {
        if ((Redis-Call @('-n', [string]$candidate, 'DBSIZE')) -eq '0') { $redisDatabase = $candidate; break }
    }
    if ($redisDatabase -lt 1) { throw 'No empty nonzero Redis logical database is available.' }

    $ownerToken = [Guid]::NewGuid().ToString('N')
    $appPassword = [Guid]::NewGuid().ToString('N') + [Guid]::NewGuid().ToString('N')
    $appUser = 'qgq_' + $ownerToken.Substring(0, 12)
    $dumpName = 'qgq-' + $ownerToken + '.sql'
    $containerDump = '/tmp/' + $dumpName
    $backup = Join-Path $runRoot $dumpName
    Write-Host 'Backing up the dedicated QGQ database before migration...'
    $prior = $env:MYSQL_PWD
    try {
        $env:MYSQL_PWD = $sourceSecret
        $null = Docker-Call -Arguments @('exec', '-e', 'MYSQL_PWD', $source.Id, 'mysqldump', '-u', 'root', '--default-character-set=utf8mb4', '--single-transaction', '--no-tablespaces', '--set-gtid-purged=OFF', '--column-statistics=0', '--hex-blob', '--skip-add-drop-table', "--result-file=$containerDump", $database)
    } finally { $env:MYSQL_PWD = $prior }
    $null = Docker-Call -Arguments @('cp', ($source.Id + ':' + $containerDump), $backup)
    if ((Get-Item -LiteralPath $backup).Length -lt 100) { throw 'The SQL backup is unexpectedly small. No migration was attempted.' }
    $sourceSnapshot = Table-Snapshot $source.Id $sourceSecret
    [IO.File]::WriteAllText((Join-Path $runRoot 'source-row-counts.tsv'), $sourceSnapshot, [Text.UTF8Encoding]::new($false))
    $state = [pscustomobject]@{
        Phase = 'backed-up'; Owner = $ownerToken; MySqlContainer = $mysqlInfo.Id; RedisContainer = $redisInfo.Id
        MySqlPort = $MySqlPort; RedisPort = $RedisPort; RedisDatabase = $redisDatabase
        Database = $database; OriginalDatabase = $OriginalDatabase; User = $appUser; Password = $appPassword
        Backup = $backup; CreatedAt = [DateTime]::UtcNow.ToString('o')
    }
    Save-State $state
    # Atomic emptiness check prevents claiming a database that received keys since discovery.
    $claim = "if redis.call('DBSIZE') == 0 then return redis.call('SET', KEYS[1], ARGV[1], 'NX') else return 'BUSY' end"
    if ((Redis-Call @('-n', [string]$redisDatabase, 'EVAL', $claim, '1', $marker, $ownerToken)) -ne 'OK') { throw 'Redis logical database was no longer empty; stopped without clearing any keys.' }
    $state.Phase = 'importing'; Save-State $state
    $null = MySql-Call $mysqlInfo.Id $mysqlSecret "CREATE DATABASE ``$database`` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
    $null = Docker-Call -Arguments @('cp', $backup, ($mysqlInfo.Id + ':' + $containerDump))
    $prior = $env:MYSQL_PWD
    try {
        $env:MYSQL_PWD = $mysqlSecret
        $null = Docker-Call -Arguments @('exec', '-e', 'MYSQL_PWD', $mysqlInfo.Id, 'sh', '-c', 'exec mysql -u root --default-character-set=utf8mb4 --database="$1" < "$2"', 'qgq-import', $database, $containerDump)
    } finally { $env:MYSQL_PWD = $prior }
    $targetSnapshot = Table-Snapshot $mysqlInfo.Id $mysqlSecret
    if ($targetSnapshot -ne $sourceSnapshot) { throw 'Source and target table row counts differ. Original storage and backup were retained; switching was stopped.' }
    $null = MySql-Call $mysqlInfo.Id $mysqlSecret @"
CREATE USER '$appUser'@'%' IDENTIFIED BY '$appPassword';
GRANT ALL PRIVILEGES ON ``$database``.* TO '$appUser'@'%';
CREATE TABLE ``$database``._qgq_storage_owner (id INT PRIMARY KEY, owner VARCHAR(32) NOT NULL);
INSERT INTO ``$database``._qgq_storage_owner VALUES (1, '$ownerToken');
"@
    $state.Phase = 'ready'; Save-State $state
}

# Verify the application's own credentials and database-scoped grant before switching.
$null = MySql-Call $mysqlInfo.Id $state.Password "USE ``$database``; SELECT COUNT(*) FROM ticket_order;" $state.User
$grants = MySql-Call $mysqlInfo.Id $state.Password 'SHOW GRANTS;' $state.User
if ($grants -match 'GRANT ALL PRIVILEGES ON \*\.\*') { throw 'The application user unexpectedly has global privileges.' }
$afterOriginalTables = MySql-Call $mysqlInfo.Id $mysqlSecret "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$OriginalDatabase';"
if ($originalTables -ne $afterOriginalTables) { throw 'Original schema table count changed during migration; review before starting.' }
$redissonPath = Join-Path $runRoot 'redisson.yaml'
$redissonSecret = $null
if ($redisSecret) { $redissonSecret = $redisSecret }
@{ singleServerConfig = @{ address = "redis://127.0.0.1:$RedisPort"; database = [int]$state.RedisDatabase; password = $redissonSecret } } |
    ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $redissonPath -Encoding utf8
$url = "jdbc:mysql://127.0.0.1:$MySqlPort/${database}?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&nullCatalogMeansCurrent=true"
$connection = @{ url = $url; username = $state.User; password = $state.Password }
$config = @{
    spring = @{
        datasource = @{ dynamic = @{ datasource = @{ master = $connection; slave = $connection } } }
        data = @{ redis = @{ host = '127.0.0.1'; port = $RedisPort; database = [int]$state.RedisDatabase; password = $redisSecret } }
        redis = @{ redisson = @{ file = ([Uri]$redissonPath).AbsoluteUri } }
    }
    yudao = @{ redis = @{ 'channel-prefix' = 'qgq:' } }
}
$configPath = Join-Path $runRoot 'application-shared-services.yaml'
$config | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath $configPath -Encoding utf8
Write-Host "Original project: MySQL $OriginalDatabase; Redis DB 0 (unchanged)."
Write-Host "QGQ: MySQL $database on $MySqlPort; Redis DB $($state.RedisDatabase) on $RedisPort; Pub/Sub prefix qgq:."
Write-Host "Backup preserved: $($state.Backup)"
return $configPath
