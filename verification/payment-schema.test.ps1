$ErrorActionPreference = 'Stop'
$backend = Join-Path (Split-Path $PSScriptRoot) 'ruoyi-vue-pro-master-jdk17'
$source = [IO.File]::ReadAllText((Join-Path $backend 'script/qgq-local/initialize-payment-schema.ps1'))
$tokens = $null; $errors = $null
$ast = [Management.Automation.Language.Parser]::ParseInput($source, [ref]$tokens, [ref]$errors)
if ($errors.Count) { throw ($errors -join "`n") }
$function = $ast.Find({param($node) $node -is [Management.Automation.Language.FunctionDefinitionAst] -and $node.Name -eq 'Docker-Call'}, $true)
$mock = @'
function Docker-Call([string[]]$Arguments, [string]$InputText) {
    if ($Arguments[0] -eq 'inspect') {
        $project = 'qgq-ticket-local'; if ($scenario -eq 'wrong-project') { $project = 'another-project' }
        return ('[' + (@{Id='qgq-mysql';Config=@{Labels=@{'com.docker.compose.project'=$project;'com.docker.compose.service'='mysql'}}} | ConvertTo-Json -Depth 6 -Compress) + ']')
    }
    if ($Arguments[0] -ne 'exec' -or $Arguments -notcontains '--database=qgq_ticket_dev') { throw 'Unscoped database command' }
    if ($Arguments -contains 'root') { throw 'Root account must not be used' }
    if ($InputText -eq 'SELECT DATABASE();') { return 'qgq_ticket_dev' }
    if ($InputText -eq 'SELECT owner FROM _qgq_storage_owner WHERE id=1;') {
        if ($scenario -eq 'wrong-owner') { return 'another-project' }
        return 'qgq-owner'
    }
    if ($InputText -like 'SELECT COLUMN_NAME*') {
        if ($scenario -eq 'incompatible') { return "id`napp_key" }
        if ($scenario -eq 'existing') {
            return (([regex]::Matches($schema, '(?m)^  `([a-z_]+)` ') | ForEach-Object { $_.Groups[1].Value }) -join "`n")
        }
        return ''
    }
    if ($InputText -like 'SELECT COUNT(*)*') { return '7' }
    if ($InputText -match 'CREATE TABLE') { $calls.Add($InputText); return '' }
    throw 'Unexpected SQL'
}
'@
$source = $source.Remove($function.Extent.StartOffset, $function.Extent.EndOffset - $function.Extent.StartOffset).Insert($function.Extent.StartOffset, $mock)
$scriptRoot = Join-Path $backend 'script/qgq-local'
$source = $source.Replace('$PSScriptRoot', ("'" + $scriptRoot.Replace("'", "''") + "'"))
$script = [scriptblock]::Create($source)
$schema = [IO.File]::ReadAllText((Join-Path $backend 'sql/mysql/qgq-pay.sql'))
foreach ($scenario in @('missing', 'existing', 'incompatible', 'wrong-project')) {
    $calls = [Collections.Generic.List[string]]::new()
    $failed = $false
    try { & $script -DockerExe 'mock-docker' } catch { $failed = $true }
    $shouldFail = $scenario -in @('incompatible', 'wrong-project')
    if ($failed -ne $shouldFail) { throw "Unexpected outcome: $scenario" }
    if ($shouldFail -and $calls.Count -ne 0) { throw "Unsafe mutation in $scenario" }
    if (-not $shouldFail -and $calls.Count -ne 1) { throw "Bootstrap not applied in $scenario" }
    Write-Output "PASS: $scenario database bootstrap."
}
$sharedSource = $source.Replace('$state = Get-Content -LiteralPath (Join-Path $taskRoot ''local-run/shared-services/state.json'') -Raw -Encoding utf8 | ConvertFrom-Json', '$state = $fixtureState')
$sharedScript = [scriptblock]::Create($sharedSource)
$fixtureState = [pscustomobject]@{Phase='ready';Database='qgq_ticket_dev';User='qgq_test';Password='fixture';MySqlContainer='shared-mysql';Owner='qgq-owner'}
foreach ($scenario in @('shared', 'wrong-owner')) {
    $calls = [Collections.Generic.List[string]]::new()
    $failed = $false
    try { & $sharedScript -DockerExe 'mock-docker' -Shared } catch { $failed = $true }
    if ($failed -ne ($scenario -eq 'wrong-owner')) { throw "Unexpected shared outcome: $scenario" }
    if ($scenario -eq 'wrong-owner' -and $calls.Count) { throw 'Changed storage with wrong owner' }
    if ($scenario -eq 'shared' -and $calls.Count -ne 1) { throw 'Shared bootstrap did not apply' }
    Write-Output "PASS: $scenario database bootstrap."
}
