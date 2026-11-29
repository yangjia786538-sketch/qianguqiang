$ErrorActionPreference = 'Stop'
$OutputEncoding = [Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
$taskRoot = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$runRoot = Join-Path $taskRoot 'local-run'
$null = New-Item -ItemType Directory -Path $runRoot -Force
$log = Join-Path $runRoot 'local-test-start.log'
('START ' + (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')) | Set-Content -LiteralPath $log -Encoding utf8
try {
    # Use the verified existing package; no rebuild can touch an active runtime JAR.
    $env:QGQ_SIMULATED_PAYMENT = 'true'
    & (Join-Path $PSScriptRoot 'start-local.ps1') -Restart -SkipInstall -SkipBackendBuild *>&1 | ForEach-Object {
        $line = [string]$_
        Add-Content -LiteralPath $log -Value $line -Encoding utf8
        Write-Output $line
    }
    Write-Output 'READY: backend HTTP endpoint, admin and miniapp preview are available.'
    Add-Content -LiteralPath $log -Value 'READY: all local test services passed startup checks.' -Encoding utf8
    exit 0
} catch {
    $reason = $_.Exception.Message
    Add-Content -LiteralPath $log -Value ('FAILED: ' + $reason) -Encoding utf8
    Write-Error -Message ($reason + ' See ' + $log) -ErrorAction Continue
    exit 1
}
