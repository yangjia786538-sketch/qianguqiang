param(
    [Parameter(Mandatory = $true)][string]$DockerExe,
    [switch]$Shared
)
$ErrorActionPreference = 'Stop'
$database = 'qgq_ticket_dev'
$taskRoot = Split-Path (Split-Path (Split-Path $PSScriptRoot -Parent) -Parent) -Parent
$priorEncoding = $OutputEncoding
$priorPassword = $env:MYSQL_PWD
$priorPreference = $ErrorActionPreference

function Docker-Call([string[]]$Arguments, [string]$InputText) {
    $oldPreference = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        if ($PSBoundParameters.ContainsKey('InputText')) {
            $result = $InputText | & $DockerExe @Arguments 2>&1
        } else { $result = & $DockerExe @Arguments 2>&1 }
        $exitCode = $LASTEXITCODE
    } finally { $ErrorActionPreference = $oldPreference }
    # Do not echo native output: configuration fields can contain file storage credentials.
    if ($exitCode -ne 0) { throw "File storage schema Docker operation failed (exit $exitCode). Existing data was not cleared." }
    return (($result | ForEach-Object { [string]$_ }) -join "`n").Trim()
}
function MySql-Call([string]$Sql) {
    return Docker-Call -Arguments @('exec', '-i', '-e', 'MYSQL_PWD', $containerId, 'mysql',
        '-u', $dbUser, "--database=$database", '--default-character-set=utf8mb4',
        '--batch', '--skip-column-names') -InputText $Sql
}

try {
    $OutputEncoding = [Text.UTF8Encoding]::new($false)
    if ($Shared) {
        $state = Get-Content -LiteralPath (Join-Path $taskRoot 'local-run/shared-services/state.json') -Raw -Encoding utf8 | ConvertFrom-Json
        if ($state.Phase -ne 'ready' -or $state.Database -ne $database -or $state.User -notmatch '^qgq_') {
            throw 'Shared file storage bootstrap requires a ready, owned QGQ database and scoped user.'
        }
        $containerId = [string]$state.MySqlContainer
        $dbUser = [string]$state.User
        $env:MYSQL_PWD = [string]$state.Password
        $owner = MySql-Call 'SELECT owner FROM _qgq_storage_owner WHERE id=1;'
        if ($owner -ne $state.Owner) { throw 'Shared QGQ database ownership check failed.' }
    } else {
        $inspectRecords = (Docker-Call -Arguments @('inspect', 'qgq-ticket-local-mysql-1')) | ConvertFrom-Json
        if (@($inspectRecords).Count -ne 1) { throw 'File storage bootstrap expected exactly one QGQ MySQL container.' }
        $info = @($inspectRecords)[0]
        if ($info.Config.Labels.'com.docker.compose.project' -ne 'qgq-ticket-local' -or
            $info.Config.Labels.'com.docker.compose.service' -ne 'mysql') {
            throw 'File storage bootstrap refused a container outside the QGQ Compose project.'
        }
        $containerId = [string]$info.Id
        $dbUser = 'qgqdev'
        $env:MYSQL_PWD = 'qgq_local_dev'
    }
    if ((MySql-Call 'SELECT DATABASE();') -ne $database) { throw 'File storage schema target database mismatch.' }

    # Change only the upstream demonstration master, never a configured real storage service.
    $master = MySql-Call "SELECT CONCAT(id,'|',storage,'|',COALESCE(JSON_UNQUOTE(JSON_EXTRACT(config,'$.domain')),'')) FROM infra_file_config WHERE master=TRUE AND deleted=FALSE;"
    if ($master -eq '4|1|http://127.0.0.1:48080') {
        Write-Host 'QGQ local file storage ready.'
        return
    }
    if ($master -notmatch '^([0-9]+)\|20\|http://test\.yudao\.iocoder\.cn$') {
        Write-Host 'Existing custom file storage preserved; no demo storage switch required.'
        return
    }
    $demoId = [long]$Matches[1]
    if ((MySql-Call "SELECT COUNT(*) FROM infra_file_config WHERE id=4 AND storage=1 AND deleted=FALSE AND JSON_UNQUOTE(JSON_EXTRACT(config,'$.domain'))='http://127.0.0.1:48080';") -ne '1') {
        throw 'Expected local database file storage is missing. No configuration was changed.'
    }
    if ((MySql-Call "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='infra_file_content';") -ne '1') { throw 'File content table is missing.' }
    $null = MySql-Call "START TRANSACTION; SELECT id FROM infra_file_config WHERE id IN (4,$demoId) FOR UPDATE; UPDATE infra_file_config SET master=IF(id=4,TRUE,FALSE) WHERE id IN (4,$demoId); COMMIT;"
    if ((MySql-Call 'SELECT id FROM infra_file_config WHERE master=TRUE AND deleted=FALSE;') -ne '4') { throw 'Local file storage verification failed.' }
    Write-Host 'QGQ local file storage ready; upstream demo storage replaced, existing files preserved.'
} finally {
    $OutputEncoding = $priorEncoding
    $env:MYSQL_PWD = $priorPassword
    $ErrorActionPreference = $priorPreference
}
