$ErrorActionPreference = 'Stop'
$OutputEncoding = [Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
$backendRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$taskRoot = Split-Path $backendRoot
$runRoot = Join-Path $taskRoot 'local-run'
. (Join-Path $PSScriptRoot 'local-wechat.ps1')
$localWechat = Read-LocalWechatCredential (Join-Path $backendRoot '.local/wechat-login.clixml')
$newJar = Join-Path $runRoot 'backend-simulated-build/yudao-server.jar'
$resultLog = Join-Path $runRoot 'simulated-payment-restart.log'
. (Join-Path $PSScriptRoot 'runtime-checks.ps1')
Set-Content -LiteralPath $resultLog -Value ('START ' + (Get-Date -Format 'yyyy-MM-dd HH:mm:ss') + ': checking the built local backend.') -Encoding utf8

function Assert-CurrentTicketPackage([string]$Package, [string]$Module) {
    if (-not (Test-Path -LiteralPath $Module)) { throw 'Build the current ticket module before restarting.' }
    Assert-CompleteQGQBackend -Package $Package
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::OpenRead($Package)
    try {
        $entries = @($zip.Entries | Where-Object { $_.FullName -like 'BOOT-INF/lib/yudao-module-ticket-*.jar' })
        if ($entries.Count -ne 1) { throw 'The new backend must contain exactly one ticket module.' }
        $stream = $entries[0].Open()
        $sha = [Security.Cryptography.SHA256]::Create()
        try { $actual = [BitConverter]::ToString($sha.ComputeHash($stream)).Replace('-', '') }
        finally { $stream.Dispose(); $sha.Dispose() }
        if ($actual -ne (Get-FileHash -LiteralPath $Module -Algorithm SHA256).Hash) {
            throw 'The simulation package is outdated. Rebuild it before restarting; the running backend was kept.'
        }
    } finally { $zip.Dispose() }
}

function Assert-SameBackend($Before, $After) {
    if (-not $After -or $Before.ProcessId -ne $After.ProcessId -or
        -not $Before.CreationDate -or $Before.CreationDate -ne $After.CreationDate -or
        $Before.ExecutablePath -ne $After.ExecutablePath -or $Before.CommandLine -ne $After.CommandLine) {
        throw 'The backend process changed during preflight. No process was stopped.'
    }
}

try {
    Write-Output '[1/5] Verifying the complete backend package.'
    $modules = @(Get-ChildItem -LiteralPath (Join-Path $backendRoot 'yudao-module-ticket/target') -Filter 'yudao-module-ticket-*.jar' |
        Where-Object { $_.Name -notmatch '-(?:sources|javadoc|tests)\.jar$' })
    if ($modules.Count -ne 1) { throw 'Expected exactly one built ticket module. No process was stopped.' }
    $module = $modules[0].FullName
    $newJar = $null
    foreach ($candidate in (Get-ChildItem -LiteralPath $runRoot -Directory -Filter 'backend-*' |
        ForEach-Object { Join-Path $_.FullName 'yudao-server.jar' } |
        Where-Object { Test-Path -LiteralPath $_ } | Get-Item | Sort-Object LastWriteTime -Descending)) {
        try { Assert-CurrentTicketPackage -Package $candidate.FullName -Module $module; $newJar=$candidate.FullName; break }
        catch { continue }
    }
    if (-not $newJar) { throw 'Build a complete backend containing the current ticket module before restarting. No process was stopped.' }
    Add-Content -LiteralPath $resultLog -Value ('Verified backend package: ' + $newJar) -Encoding utf8
    Write-Output '[2/5] Verifying the saved local backend process.'
    # Stop only the one verified local ticket server; keep both frontends and storage running.
    $prefix = (Join-Path $runRoot 'backend-').Replace('/', '\')
    $servers = @(Get-CimInstance Win32_Process -Filter "name='java.exe'" | Where-Object {
        $line = ([string]$_.CommandLine).Replace('/', '\')
        $line.Contains($prefix) -and $line.Contains('yudao-server.jar') -and $line.Contains('qgq-local')
    })
    if ($servers.Count -ne 1) { throw 'Expected exactly one running QGQ local backend. No process was stopped.' }
    $server = $servers[0]
    $record = Join-Path $runRoot 'processes.json'
    if (-not (Test-Path -LiteralPath $record)) { throw 'The local process record is missing. No process was stopped.' }
    # Windows PowerShell 5 emits a parsed JSON array as one pipeline item.
    # Assign first, then enumerate the value; @(... | ConvertFrom-Json) can nest it.
    $decodedRecords = Get-Content -LiteralPath $record -Raw -Encoding utf8 | ConvertFrom-Json
    $records = @($decodedRecords)
    $matchingRecords = @($records | Where-Object { $_.Id -is [ValueType] -and [long]$_.Id -eq $server.ProcessId -and $_.ProcessName -eq 'java' })
    if ($matchingRecords.Count -ne 1) { throw ('The backend PID {0} does not match the saved local process record ({1}). No process was stopped.' -f $server.ProcessId,(($records | ForEach-Object { $_.Id }) -join ',')) }
    if ($server.CommandLine -notmatch '(?s)-jar\s+(?:"[^"]+"|\S+)\s+(?<appArgs>.*)$') {
        throw 'The local backend launch arguments could not be verified.'
    }
    $appArgs = $Matches.appArgs -replace '--qgq\.ticket\.simulated-payment(?:=|\s+)\S+', ''
    $javaExe = $server.ExecutablePath
    if (-not $javaExe -or -not (Test-Path -LiteralPath $javaExe)) { throw 'The existing Java runtime could not be verified.' }
    # Upgrade old ticket fields before stopping a healthy backend. A failed preflight leaves it running.
    Write-Output '[3/5] Checking the existing ticket database schema.'
    & (Join-Path $PSScriptRoot 'initialize-ticket-schema.ps1')
    # Preserve the previous startup/error logs for diagnosis.
    foreach ($name in @('backend.stdout.log', 'backend.stderr.log')) {
        $logPath = Join-Path $runRoot $name
        if (Test-Path -LiteralPath $logPath) { Copy-Item -LiteralPath $logPath -Destination ($logPath + '.before-simulation') -Force }
    }
    Assert-SameBackend -Before $server -After (Get-CimInstance Win32_Process -Filter ('ProcessId=' + $server.ProcessId))
    Write-Output '[4/5] Restarting only the verified ticket backend.'
    Stop-Process -Id $server.ProcessId -ErrorAction Stop
    Wait-Process -Id $server.ProcessId -Timeout 15 -ErrorAction SilentlyContinue
    $arguments = '-Dfile.encoding=UTF-8 -jar "' + $newJar + '" ' + $appArgs + ' --qgq.ticket.simulated-payment=true'
    $backendStart = @{ FilePath=$javaExe; ArgumentList=$arguments; WorkingDirectory=$backendRoot; WindowStyle='Hidden'; PassThru=$true; RedirectStandardOutput=(Join-Path $runRoot 'backend.stdout.log'); RedirectStandardError=(Join-Path $runRoot 'backend.stderr.log') }
    $started = Start-LocalWechatBackend -StartParameters $backendStart -Credential $localWechat
    foreach ($entry in $records) { if ([int]$entry.Id -eq $server.ProcessId) { $entry.Id = $started.Id } }
    ConvertTo-Json -InputObject $records | Set-Content -LiteralPath $record -Encoding utf8
    Add-Content -LiteralPath $resultLog -Value ('Backend restarted. PID=' + $started.Id) -Encoding utf8
    Write-Output '[5/5] Waiting for the ticket HTTP endpoint to respond.'
    for ($attempt = 0; $attempt -lt 90; $attempt++) {
        if ($started.HasExited) { throw 'The restarted backend exited. Inspect backend logs.' }
        try {
            $mode = Get-QGQPublicHealth
            if ($mode.simulated -eq $true) {
                Add-Content -LiteralPath $resultLog -Value 'READY: simulated payment is enabled; no real gateway is used for new test orders.' -Encoding utf8
                Write-Output 'READY: ticket backend responded successfully in simulation mode.'
                exit 0
            }
        } catch { }
        Start-Sleep -Seconds 1
    }
    throw 'The new backend did not confirm simulation mode within the startup timeout.'
} catch {
    Add-Content -LiteralPath $resultLog -Value ('FAILED: ' + $_.Exception.Message) -Encoding utf8
    Write-Error -Message ($_.Exception.Message + ' See ' + $resultLog) -ErrorAction Continue
    exit 1
}
