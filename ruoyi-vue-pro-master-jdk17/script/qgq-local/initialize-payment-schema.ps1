param(
    [Parameter(Mandatory = $true)][string]$DockerExe,
    [switch]$Shared
)
$ErrorActionPreference = 'Stop'
$database = 'qgq_ticket_dev'
$taskRoot = Split-Path (Split-Path (Split-Path $PSScriptRoot -Parent) -Parent) -Parent
$sqlPath = Join-Path (Split-Path (Split-Path $PSScriptRoot -Parent) -Parent) 'sql/mysql/qgq-pay.sql'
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
    # Do not echo native output: configuration fields can contain payment credentials.
    if ($exitCode -ne 0) { throw "Payment schema Docker operation failed (exit $exitCode). Existing data was not cleared." }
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
            throw 'Shared payment bootstrap requires a ready, owned QGQ database and scoped user.'
        }
        $containerId = [string]$state.MySqlContainer
        $dbUser = [string]$state.User
        $env:MYSQL_PWD = [string]$state.Password
        $owner = MySql-Call 'SELECT owner FROM _qgq_storage_owner WHERE id=1;'
        if ($owner -ne $state.Owner) { throw 'Shared QGQ database ownership check failed.' }
    } else {
        $inspectRecords = (Docker-Call -Arguments @('inspect', 'qgq-ticket-local-mysql-1')) | ConvertFrom-Json
        if (@($inspectRecords).Count -ne 1) { throw 'Payment bootstrap expected exactly one QGQ MySQL container.' }
        $info = @($inspectRecords)[0]
        if ($info.Config.Labels.'com.docker.compose.project' -ne 'qgq-ticket-local' -or
            $info.Config.Labels.'com.docker.compose.service' -ne 'mysql') {
            throw 'Payment bootstrap refused a container outside the QGQ Compose project.'
        }
        $containerId = [string]$info.Id
        $dbUser = 'qgqdev'
        $env:MYSQL_PWD = 'qgq_local_dev'
    }
    if ((MySql-Call 'SELECT DATABASE();') -ne $database) { throw 'Payment schema target database mismatch.' }

    $source = Get-Content -LiteralPath $sqlPath -Raw -Encoding utf8
    $definitions = [regex]::Matches($source, '(?s)CREATE TABLE IF NOT EXISTS `(pay_[a-z_]+)` \((.*?)\) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;')
    if ($definitions.Count -ne 7) { throw 'Expected seven reviewed QGQ payment table definitions.' }
    $remaining = [regex]::Replace($source, '(?m)^--.*$', '')
    $remaining = $remaining.Replace('SET NAMES utf8mb4;', '')
    foreach ($definition in $definitions) { $remaining = $remaining.Replace($definition.Value, '') }
    if (-not [string]::IsNullOrWhiteSpace($remaining)) { throw 'Payment schema contains an unreviewed statement.' }

    # Check existing tables before adding anything. Never overwrite or alter their data.
    foreach ($definition in $definitions) {
        $table = $definition.Groups[1].Value
        $existing = MySql-Call "SELECT COLUMN_NAME FROM information_schema.columns WHERE TABLE_SCHEMA='$database' AND TABLE_NAME='$table';"
        if ($existing) {
            $columns = @($existing -split '\r?\n')
            foreach ($column in [regex]::Matches($definition.Groups[2].Value, '(?m)^  `([a-z_]+)` ')) {
                if ($columns -notcontains $column.Groups[1].Value) {
                    throw "Existing $table lacks $($column.Groups[1].Value). A reviewed migration is required; no existing table was modified."
                }
            }
        }
    }
    $null = MySql-Call $source
    $names = ($definitions | ForEach-Object { "'" + $_.Groups[1].Value + "'" }) -join ','
    $count = MySql-Call "SELECT COUNT(*) FROM information_schema.tables WHERE TABLE_SCHEMA='$database' AND TABLE_NAME IN ($names) AND TABLE_TYPE='BASE TABLE';"
    if ($count -ne '7') { throw 'Payment schema verification failed. Existing data was not cleared.' }
    Write-Host 'QGQ payment schema ready (seven tables; existing data preserved).'
} finally {
    $OutputEncoding = $priorEncoding
    $env:MYSQL_PWD = $priorPassword
    $ErrorActionPreference = $priorPreference
}
