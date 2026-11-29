$ErrorActionPreference = 'Stop'
$taskRoot = Split-Path $PSScriptRoot
$backendRoot = Join-Path $taskRoot 'ruoyi-vue-pro-master-jdk17'
$adminRoot = Join-Path $taskRoot 'yudao-ui-admin-vue3-master'
$miniRoot = Join-Path $taskRoot 'yudao-mall-uniapp-master'
$runRoot = Join-Path $taskRoot 'local-run'
$runtimeBuildRoot = Join-Path $runRoot 'backend-runtime'
$backendArtifactPaths = @((Join-Path $runtimeBuildRoot 'yudao-server.jar'))
$source = [IO.File]::ReadAllText((Join-Path $backendRoot 'script/qgq-local/start-local.ps1'))
$begin = $source.IndexOf('if ($Restart) {')
$end = $source.IndexOf('foreach ($port in @(48080, 5173, 5178))', $begin)
if ($begin -lt 0 -or $end -le $begin) { throw 'Restart block not found.' }
$restartBlock = [scriptblock]::Create($source.Substring($begin, $end - $begin))

function Invoke-RestartCase([string]$Name, [string]$Json, [hashtable]$Processes, [int[]]$ExpectedStops, [bool]$ShouldFail = $false) {
    $Restart = $true
    $queries = [Collections.Generic.List[string]]::new()
    $stopped = [Collections.Generic.List[int]]::new()
    function Test-Path { param($LiteralPath) return $true }
    function Get-Content { param($LiteralPath, [switch]$Raw, $Encoding) return $Json }
    function Get-CimInstance {
        param($ClassName, [string]$Filter)
        if ($ClassName -ne 'Win32_Process' -or $Filter -notmatch '^ProcessId=[1-9][0-9]*$') { throw 'Invalid process lookup.' }
        $queries.Add($Filter)
        return $Processes[$Filter]
    }
    function Stop-Process { param([int]$Id, $ErrorAction) $stopped.Add($Id) }
    function Wait-Process { param([int]$Id, $Timeout, $ErrorAction) }
    $failed = $false
    try { & $restartBlock } catch { $failed = $true }
    if ($failed -ne $ShouldFail) { throw "Unexpected failure state: $Name" }
    if (($stopped -join ',') -ne ($ExpectedStops -join ',')) { throw "Unexpected stopped processes: $Name" }
    if ($Name -like 'invalid-*' -and $queries.Count -ne 0) { throw 'Invalid record reached process lookup.' }
    Write-Output "PASS: $Name"
}

$owned = @{
    'ProcessId=701' = [pscustomobject]@{ CreationDate=[datetime]'2026-11-25T01:00:00Z'; CommandLine = 'java -jar "' + (Join-Path $runtimeBuildRoot 'yudao-server.jar') + '"' }
    'ProcessId=702' = [pscustomobject]@{ CreationDate=[datetime]'2026-11-25T01:00:00Z'; CommandLine = 'node "' + (Join-Path $adminRoot 'node_modules/vite/bin/vite.js') + '"' }
    'ProcessId=703' = [pscustomobject]@{ CreationDate=[datetime]'2026-11-25T01:00:00Z'; CommandLine = 'node "' + (Join-Path $miniRoot 'node_modules/@dcloudio/vite-plugin-uni/bin/uni.js') + '"' }
}
Invoke-RestartCase -Name 'JSON array with three process records' -Json '[{"Id":701},{"Id":702},{"Id":703}]' -Processes $owned -ExpectedStops @(701,702,703)
Invoke-RestartCase -Name 'legacy single JSON object' -Json '{"Id":701}' -Processes $owned -ExpectedStops @(701)
Invoke-RestartCase -Name 'missing process is skipped' -Json '[{"Id":704},{"Id":701}]' -Processes $owned -ExpectedStops @(701)
Invoke-RestartCase -Name 'empty record list' -Json '[]' -Processes $owned -ExpectedStops @()
Invoke-RestartCase -Name 'reused PID for unrelated app is rejected' -Json '[{"Id":701}]' -Processes @{ 'ProcessId=701' = [pscustomobject]@{CommandLine='java -jar D:\another-project\server.jar'} } -ExpectedStops @() -ShouldFail $true
Invoke-RestartCase -Name 'invalid-array-id' -Json '[{"Id":[701,702]}]' -Processes $owned -ExpectedStops @() -ShouldFail $true
Invoke-RestartCase -Name 'invalid-negative-id' -Json '[{"Id":-1}]' -Processes $owned -ExpectedStops @() -ShouldFail $true
Invoke-RestartCase -Name 'invalid-missing-id' -Json '[{"ProcessName":"java"}]' -Processes $owned -ExpectedStops @() -ShouldFail $true
Invoke-RestartCase -Name 'later unrelated process prevents earlier valid stop' -Json '[{"Id":701},{"Id":704}]' -Processes ($owned + @{ 'ProcessId=704' = [pscustomobject]@{CommandLine='node D:\other-project\server.js'} }) -ExpectedStops @() -ShouldFail $true
Write-Output ('9 restart simulations passed on PowerShell ' + $PSVersionTable.PSVersion + '. No real process was stopped.')
