$ErrorActionPreference = 'Stop'
$verificationRoot = Join-Path ((Resolve-Path (Join-Path $PSScriptRoot '../../../..')).Path) 'verification'
$fixtureRoot = Join-Path $verificationRoot ('qgq-launcher-' + [Guid]::NewGuid().ToString('N'))
$scripts = Join-Path $fixtureRoot 'backend/script/qgq-local'
$null = New-Item -ItemType Directory -Path $scripts -Force
$wrapper = Join-Path $scripts 'start-test.ps1'
Copy-Item -LiteralPath (Join-Path $PSScriptRoot '../start-test.ps1') -Destination $wrapper
$hostExe = (Get-Process -Id $PID).Path
try {
    $stub = @'
param([switch]$Restart,[switch]$SkipInstall,[switch]$SkipBackendBuild)
if(-not ($Restart -and $SkipInstall -and $SkipBackendBuild) -or $env:QGQ_SIMULATED_PAYMENT -ne 'true') { throw 'Incorrect local test flags.' }
Write-Output 'Fixture storage and HTTP checks passed.'
'@
    [IO.File]::WriteAllText((Join-Path $scripts 'start-local.ps1'),$stub,[Text.UTF8Encoding]::new($false))
    $output = & $hostExe -NoProfile -ExecutionPolicy RemoteSigned -File $wrapper
    if ($LASTEXITCODE -ne 0 -or ($output -join "`n") -notmatch 'READY:') { throw 'Successful startup was not reported.' }
    Write-Output 'PASS: one-click launcher streams output, saves logs and reports verified success.'
    [IO.File]::WriteAllText((Join-Path $scripts 'start-local.ps1'),"throw 'Fixture database failure.'",[Text.UTF8Encoding]::new($false))
    $priorPreference=$ErrorActionPreference; $ErrorActionPreference='Continue'
    try { $output = & $hostExe -NoProfile -ExecutionPolicy RemoteSigned -File $wrapper 2>&1; $exitCode=$LASTEXITCODE }
    finally { $ErrorActionPreference=$priorPreference }
    if ($exitCode -eq 0 -or ($output -join "`n") -match 'READY:') { throw 'Failed startup was reported as success.' }
    if ([IO.File]::ReadAllText((Join-Path $fixtureRoot 'local-run/local-test-start.log')) -notmatch 'FAILED: Fixture database failure') { throw 'The real failure reason was not saved.' }
    Write-Output 'PASS: launcher returns failure and preserves the actual reason without a success message.'
} finally {
    $resolved = [IO.Path]::GetFullPath($fixtureRoot)
    $allowedRoot = [IO.Path]::GetFullPath($verificationRoot).TrimEnd('\') + '\'
    if (-not $resolved.StartsWith($allowedRoot,[StringComparison]::OrdinalIgnoreCase) -or (Split-Path $resolved -Leaf) -notlike 'qgq-launcher-*') { throw 'Unsafe fixture cleanup path.' }
    Remove-Item -LiteralPath $resolved -Recurse -Force
}
