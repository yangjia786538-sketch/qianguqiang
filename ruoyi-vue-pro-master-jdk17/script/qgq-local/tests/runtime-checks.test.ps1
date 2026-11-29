$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '../runtime-checks.ps1')
. (Join-Path $PSScriptRoot 'backend-fixtures.ps1')
$fixtureRoot = Join-Path ([IO.Path]::GetTempPath()) ('qgq-runtime-' + [Guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $fixtureRoot
$package = Join-Path $fixtureRoot 'server.jar'
function Reject([scriptblock]$Action) {
    $failed=$false
    try { & $Action } catch { $failed=$true }
    if (-not $failed) { throw 'Expected failure.' }
}
try {
    New-QGQTestBackend -Path $package
    Assert-CompleteQGQBackend -Package $package
    Write-Output 'PASS: complete package accepted.'
    Remove-Item -LiteralPath $package
    foreach ($omitted in @('META-INF/MANIFEST.MF','org/springframework/boot/loader/launch/JarLauncher.class','BOOT-INF/classes/cn/iocoder/yudao/server/YudaoServerApplication.class','BOOT-INF/lib/logback-classic-test.jar','BOOT-INF/lib/mysql-connector-j-test.jar')) {
        New-QGQTestBackend -Path $package -Omit $omitted
        Reject { Assert-CompleteQGQBackend -Package $package }
        Write-Output ('PASS: rejects missing ' + $omitted)
        Remove-Item -LiteralPath $package
    }
} finally {
    if (Test-Path -LiteralPath $package) { Remove-Item -LiteralPath $package }
    Remove-Item -LiteralPath $fixtureRoot
}
function Invoke-RestMethod { param($Uri,$Headers,$TimeoutSec) if ($scenario -eq 'network') { throw 'fixture network failure' }; return $response }
$response = [pscustomobject]@{code=0;data=[pscustomobject]@{simulated=$true}}
$scenario='ok'
if ((Get-QGQPublicHealth).simulated -ne $true) { throw 'Valid service rejected.' }
Write-Output 'PASS: accepts the actual ticket HTTP response contract.'
foreach ($invalid in @([pscustomobject]@{code=401;data=$null},[pscustomobject]@{code=0;data=[pscustomobject]@{simulated='true'}},[pscustomobject]@{code=0;data=$null})) {
    $response=$invalid; Reject { Get-QGQPublicHealth }; Write-Output 'PASS: rejects an unhealthy or wrong HTTP response.'
}
$scenario='network'; Reject { Get-QGQPublicHealth }; Write-Output 'PASS: network failure cannot report ready.'
$null = Invoke-QGQNative -File $env:ComSpec -Arguments @('/d','/c','echo fixture progress 1>&2') -Label 'fixture progress' 2>&1
Write-Output 'PASS: native progress on stderr does not fail a successful command.'
Reject { Invoke-QGQNative -File $env:ComSpec -Arguments @('/d','/c','exit /b 7') -Label 'fixture failure' }
Write-Output 'PASS: nonzero native exit fails startup.'
$source=[IO.File]::ReadAllText((Join-Path $PSScriptRoot '../start-local.ps1'))
$tokens=$null;$errors=$null
[void][Management.Automation.Language.Parser]::ParseInput($source,[ref]$tokens,[ref]$errors)
if($errors.Count){throw ($errors -join "`n")}
if($source.IndexOf('initialize-payment-schema.ps1') -ge $source.IndexOf('if ($Restart) {')) { throw 'Processes can be stopped before storage preflight.' }
if($source -notmatch "backend-build-.*Guid" -or $source -notmatch 'Get-QGQPublicHealth') { throw 'Immutable build or HTTP health check missing.' }
Write-Output 'PASS: build/storage preflight precedes process stops; builds use fresh directories and HTTP readiness.'
Write-Output '14 runtime checks passed without touching live services.'
