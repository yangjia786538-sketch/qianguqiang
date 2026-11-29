$ErrorActionPreference = 'Stop'
$workspace = Split-Path $PSScriptRoot
$fixtureBackend = Join-Path $workspace 'ruoyi-vue-pro-master-jdk17'
$sourcePath = Join-Path $fixtureBackend 'script/qgq-local/setup-shared-services.ps1'
$source = [IO.File]::ReadAllText($sourcePath)
$source = $source.Replace('$backendRoot = (Resolve-Path (Join-Path $PSScriptRoot ''../..'')).Path', '$backendRoot = $fixtureBackend')
$source = $source.Replace('$runRoot = Join-Path (Split-Path $backendRoot) ''local-run/shared-services''', '$runRoot = $fixtureRoot')
$mock = @'
function Docker-Call([string[]]$Arguments, [string]$InputText) {
    if ($Arguments[0] -eq 'info') { return '29.8.2' }
    if ($Arguments[0] -eq 'ps') {
        if ($Arguments[-1] -eq 'publish=13306') { return 'mysql-original' }
        return 'redis-original'
    }
    if ($Arguments[0] -eq 'inspect') {
        $containerName = $Arguments[1]
        $isSource = $containerName -eq 'qgq-ticket-local-mysql-1'
        $isRedis = $containerName -eq 'redis-original'
        $project = 'changan'; if ($isSource) { $project = 'qgq-ticket-local' }
        $port = '3306/tcp'; $hostPort = '13306'
        if ($isRedis) { $port = '6379/tcp'; $hostPort = '16379' }
        $ports = @{}; $ports[$port] = @(@{HostIp='127.0.0.1';HostPort=$hostPort})
        return ('[' + (@{Id=$containerName;Config=@{Env=@('MYSQL_ROOT_PASSWORD=fake');Cmd=@('redis-server');Labels=@{'com.docker.compose.project'=$project}};State=@{Running=$true};NetworkSettings=@{Ports=$ports}} | ConvertTo-Json -Depth 10 -Compress) + ']')
    }
    if ($Arguments[0] -eq 'cp') {
        if ($Arguments[1] -match '^[^:]+:/tmp/') { [IO.File]::WriteAllText($Arguments[2], ('-- fake backup only' * 20)) }
        return ''
    }
    if ($Arguments -contains 'mysqldump' -or $Arguments -contains 'sh') { return '' }
    $mysqlIndex = [Array]::IndexOf($Arguments, 'mysql')
    if ($mysqlIndex -ge 0) {
        $containerName = $Arguments[$mysqlIndex - 1]
        if ($InputText -eq 'SELECT 1;') { return '1' }
        if ($InputText -match "schemata WHERE schema_name='changan_dev'") { return '1' }
        if ($InputText -match "tables WHERE table_schema='changan_dev'") { return '42' }
        if ($InputText -match "schemata WHERE schema_name='qgq_ticket_dev'") {
            if ($fixtureScenario -eq 'existing') { return '1' }; return '0'
        }
        if ($InputText -match 'group_concat_max_len') {
            if ($fixtureScenario -eq 'mismatch' -and $containerName -eq 'mysql-original') { return "ticket_order`t2" }
            return "ticket_order`t3"
        }
        if ($InputText -match "tables WHERE table_schema='qgq_ticket_dev'") { return '6' }
        if ($InputText -match 'SELECT owner FROM') { return (Get-Content (Join-Path $fixtureRoot 'state.json') -Raw | ConvertFrom-Json).Owner }
        if ($InputText -eq 'SHOW GRANTS;') { return 'GRANT USAGE ON *.*; GRANT ALL PRIVILEGES ON `qgq_ticket_dev`.*;' }
        if ($InputText -match 'SELECT COUNT\(\*\) FROM ticket_order') { return '3' }
        $fixtureCommands.Add($InputText)
        return ''
    }
    if ($Arguments -contains 'redis-cli') {
        if ($Arguments -contains 'PING') { return 'PONG' }
        if ($Arguments -contains 'CONFIG') { return "databases`n16" }
        if ($Arguments -contains 'DBSIZE') {
            $index = [Array]::IndexOf($Arguments, '-n')
            if ($Arguments[$index+1] -eq '1') { return '8' }; return '0'
        }
        if ($Arguments -contains 'EVAL') { if ($fixtureScenario -eq 'race') { return 'BUSY' }; return 'OK' }
        if ($Arguments -contains 'GET') { return (Get-Content (Join-Path $fixtureRoot 'state.json') -Raw | ConvertFrom-Json).Owner }
    }
    throw 'Unexpected mock operation'
}
'@
$source = $source.Replace("if (-not (Test-Path -LiteralPath `$DockerExe))", $mock + "`nif (-not (Test-Path -LiteralPath `$DockerExe))")
$script = [scriptblock]::Create($source)
function Assert([bool]$Condition, [string]$Message) { if (-not $Condition) { throw $Message } }
$testRoot = Join-Path $PSScriptRoot ('shared-storage/' + [Guid]::NewGuid().ToString('N'))
$fixtureRoot = Join-Path $testRoot 'success'
$fixtureScenario = 'success'
$fixtureCommands = [Collections.Generic.List[string]]::new()
$result = & $script -DockerExe "$env:SystemRoot\System32\cmd.exe"
$state = Get-Content (Join-Path $fixtureRoot 'state.json') -Raw | ConvertFrom-Json
Assert ($state.Phase -eq 'ready' -and $state.RedisDatabase -eq 2) 'Expected the first empty Redis DB, skipping occupied DB 1.'
Assert (Test-Path -LiteralPath $state.Backup) 'The source backup was not retained.'
$config = Get-Content -LiteralPath $result -Raw | ConvertFrom-Json
$redisson = Get-Content (Join-Path $fixtureRoot 'redisson.yaml') -Raw | ConvertFrom-Json
Assert ($config.spring.data.redis.database -eq 2 -and $redisson.singleServerConfig.database -eq 2) 'Redis client databases differ.'
Assert ($null -eq $redisson.singleServerConfig.password) 'Authless shared Redis must not inherit a dedicated password.'
Assert ($config.yudao.redis.'channel-prefix' -eq 'qgq:') 'Pub/Sub project prefix missing.'
Assert (($fixtureCommands -join '') -match 'GRANT ALL PRIVILEGES ON `qgq_ticket_dev`\.\*') 'Database-specific grant missing.'
Assert (-not (($fixtureCommands -join '') -match 'DROP |changan_dev|ON \*\.\*')) 'Original database or global privileges were modified.'
Write-Output 'PASS: migration retains backup, separates credentials and skips occupied Redis DBs.'
$fixtureCommands.Clear()
$null = & $script -DockerExe "$env:SystemRoot\System32\cmd.exe"
Assert ($fixtureCommands.Count -eq 0) 'A repeated run imported or recreated storage.'
Write-Output 'PASS: repeated setup verifies ownership without importing again.'
foreach ($fixtureScenario in @('existing', 'mismatch', 'race')) {
    $fixtureRoot = Join-Path $testRoot $fixtureScenario
    $fixtureCommands.Clear()
    $thrown = $false
    try { $null = & $script -DockerExe "$env:SystemRoot\System32\cmd.exe" } catch { $thrown = $true }
    Assert $thrown ("Expected fail-closed behavior for $fixtureScenario")
    Assert (-not (($fixtureCommands -join '') -match 'CREATE USER|GRANT |DROP ')) 'An unsafe failure path changed application users.'
    if ($fixtureScenario -in @('existing', 'race')) { Assert ($fixtureCommands.Count -eq 0) 'A conflict created a database.' }
    if ($fixtureScenario -eq 'mismatch') {
        $state = Get-Content (Join-Path $fixtureRoot 'state.json') -Raw | ConvertFrom-Json
        Assert ($state.Phase -eq 'importing' -and (Test-Path -LiteralPath $state.Backup)) 'Failed import lost its recovery record.'
    }
    Write-Output ("PASS: $fixtureScenario stops safely.")
}
Write-Output '5 storage workflow simulations passed. No Docker or database connection was made.'
