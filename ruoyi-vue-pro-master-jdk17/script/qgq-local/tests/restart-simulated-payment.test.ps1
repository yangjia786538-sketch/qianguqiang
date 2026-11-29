$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '../runtime-checks.ps1')
. (Join-Path $PSScriptRoot 'backend-fixtures.ps1')
$source = [IO.File]::ReadAllText((Join-Path $PSScriptRoot '../restart-simulated-payment.ps1'))
$tokens = $null; $errors = $null
$ast = [Management.Automation.Language.Parser]::ParseInput($source, [ref]$tokens, [ref]$errors)
if ($errors.Count) { throw ($errors -join "`n") }
foreach ($name in @('Assert-CurrentTicketPackage', 'Assert-SameBackend')) {
    $fn = $ast.Find({ param($n) $n -is [Management.Automation.Language.FunctionDefinitionAst] -and $n.Name -eq $name }, $true)
    . ([scriptblock]::Create($fn.Extent.Text))
}

$fixtureRoot = Join-Path ([IO.Path]::GetTempPath()) ('qgq-restart-' + [Guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $fixtureRoot
$module = Join-Path $fixtureRoot 'ticket.jar'
$package = Join-Path $fixtureRoot 'server.jar'
Add-Type -AssemblyName System.IO.Compression.FileSystem
Add-Type -AssemblyName System.IO.Compression
function New-Package([string[]]$Contents) {
    if (Test-Path -LiteralPath $package) { Remove-Item -LiteralPath $package }
    New-QGQTestBackend -Path $package -Modules $Contents
}
function Expect-Rejection([string]$Name, [scriptblock]$Action) {
    $rejected = $false
    try { & $Action } catch { $rejected = $true }
    if (-not $rejected) { throw "Expected rejection: $Name" }
    Write-Output "PASS: $Name"
}
try {
    [IO.File]::WriteAllText($module, 'current-module', [Text.UTF8Encoding]::new($false))
    New-Package @('current-module')
    Assert-CurrentTicketPackage $package $module
    Write-Output 'PASS: accepts the package containing the current ticket module'
    New-Package @('old-module')
    Expect-Rejection 'rejects a stale simulation package' { Assert-CurrentTicketPackage $package $module }
    New-Package @('current-module', 'current-module')
    Expect-Rejection 'rejects ambiguous duplicate ticket modules' { Assert-CurrentTicketPackage $package $module }
    New-Package @()
    Expect-Rejection 'rejects a package without a ticket module' { Assert-CurrentTicketPackage $package $module }
    Expect-Rejection 'rejects a missing current build' { Assert-CurrentTicketPackage $package (Join-Path $fixtureRoot 'missing.jar') }
} finally {
    foreach ($path in @($module, $package)) { if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path } }
    Remove-Item -LiteralPath $fixtureRoot
}

# Exercise the production preflight with simulated processes/storage. No real process or database is touched.
$start = $source.IndexOf('    $prefix = ')
$end = $source.IndexOf('    Stop-Process -Id $server.ProcessId', $start)
if ($start -lt 0 -or $end -le $start) { throw 'Production preflight was not found.' }
$preflight = $source.Substring($start, $end - $start).Replace("& (Join-Path `$PSScriptRoot 'initialize-ticket-schema.ps1')", 'Invoke-FixtureSchema')
$preflight = [scriptblock]::Create($preflight + "`nStop-Process -Id `$server.ProcessId")
function Test-Preflight([string]$Case, [bool]$ShouldReject) {
    $runRoot = 'D:\qgq-fixture\local-run'
    $command = 'java -jar D:\qgq-fixture\local-run\backend-runtime\yudao-server.jar --spring.profiles.active=local,ticket,qgq-local'
    $process = [pscustomobject]@{ ProcessId=701; CreationDate=[datetime]'2026-11-25T05:00:00Z'; CommandLine=$command; ExecutablePath='D:\fixture\java.exe' }
    $stopped = [Collections.Generic.List[int]]::new()
    $steps = [Collections.Generic.List[string]]::new()
    function Get-CimInstance {
        param($ClassName, $Filter)
        if ($Filter -eq "name='java.exe'") {
            if ($Case -eq 'ambiguous backends') { return @($process, $process) }
            return $process
        }
        if ($Filter -ne 'ProcessId=701') { throw 'Unexpected process lookup.' }
        $steps.Add('recheck')
        $after = $process.PSObject.Copy()
        switch ($Case) {
            'reused PID' { $after.CreationDate = $after.CreationDate.AddMinutes(1) }
            'changed command' { $after.CommandLine = 'java -jar D:\other\server.jar' }
            'process disappeared' { return $null }
        }
        return $after
    }
    function Test-Path { param($LiteralPath) return ($Case -ne 'missing process record' -or $LiteralPath -notlike '*processes.json') }
    function Get-Content {
        param($LiteralPath, [switch]$Raw, $Encoding)
        if ($Case -eq 'wrong saved PID') { return '[{"Id":999,"ProcessName":"java"}]' }
        return '[{"Id":701,"ProcessName":"java"},{"Id":702,"ProcessName":"node"}]'
    }
    function ConvertFrom-Json {
        param([Parameter(ValueFromPipeline=$true)]$InputObject)
        process {
            $parsed = Microsoft.PowerShell.Utility\ConvertFrom-Json -InputObject $InputObject
            # Reproduce Windows PowerShell 5's non-enumerating JSON-array output on both hosts.
            return ,$parsed
        }
    }
    function Invoke-FixtureSchema {
        $steps.Add('schema')
        if ($Case -eq 'schema failure') { throw 'Fixture schema unavailable.' }
    }
    function Copy-Item { param($LiteralPath, $Destination, [switch]$Force) $steps.Add('preserve log') }
    function Stop-Process { param([int]$Id) $steps.Add('stop'); $stopped.Add($Id) }
    $failed = $false
    try { & $preflight } catch { $failed = $true }
    if ($failed -ne $ShouldReject) { throw "Unexpected result: $Case" }
    if ($ShouldReject -and $stopped.Count) { throw "Unsafe process stop: $Case" }
    if (-not $ShouldReject) {
        if (($stopped -join ',') -ne '701') { throw 'Stopped an unexpected process.' }
        if (($steps -join ',') -ne 'schema,preserve log,preserve log,recheck,stop') { throw 'Preflight order was violated.' }
    }
    Write-Output "PASS: $Case"
}
Test-Preflight 'schema and identity are checked before the only backend is stopped' $false
foreach ($case in @('ambiguous backends', 'missing process record', 'wrong saved PID', 'schema failure', 'reused PID', 'changed command', 'process disappeared')) {
    Test-Preflight $case $true
}
Write-Output '13 simulation-restart checks passed. No real process was stopped or database changed.'
