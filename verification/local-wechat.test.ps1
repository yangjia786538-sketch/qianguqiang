$ErrorActionPreference = 'Stop'
$taskRoot = Split-Path $PSScriptRoot
. (Join-Path $taskRoot 'ruoyi-vue-pro-master-jdk17/script/qgq-local/local-wechat.ps1')
$fixturePath = Join-Path $env:TEMP ('qgq-wechat-' + [guid]::NewGuid().ToString('N') + '.clixml')
$key = 'QGQ_WX_SECRET_WX0000000000000000'
$prior = [Environment]::GetEnvironmentVariable($key, 'Process')
try {
    $credential = [PSCredential]::new('wx0000000000000000', (ConvertTo-SecureString ('a' * 32) -AsPlainText -Force))
    $credential | Export-Clixml -LiteralPath $fixturePath
    $loaded = Read-LocalWechatCredential $fixturePath
    if ($loaded.UserName -ne $credential.UserName -or $loaded.GetNetworkCredential().Password -ne ('a' * 32)) { throw 'Encrypted credential roundtrip failed.' }
    if ([IO.File]::ReadAllText($fixturePath).Contains('a' * 32)) { throw 'Plaintext credential was saved.' }
    Write-Output 'PASS: encrypted credential roundtrip; no plaintext stored.'
    function Start-Process {
        param($FilePath)
        if ([Environment]::GetEnvironmentVariable($key,'Process') -ne ('a' * 32)) { throw 'Java did not receive the credential.' }
        if ($failChild) { throw 'Fixture child failure.' }
        return [pscustomobject]@{ Id=123 }
    }
    [Environment]::SetEnvironmentVariable($key,'prior-value','Process')
    $failChild=$false
    $child=Start-LocalWechatBackend @{FilePath='fixture-java'} $loaded
    if ($child.Id -ne 123 -or [Environment]::GetEnvironmentVariable($key,'Process') -ne 'prior-value') { throw 'Environment restoration failed.' }
    Write-Output 'PASS: only the Java child receives the configured secret; prior environment restored.'
    [Environment]::SetEnvironmentVariable($key,$null,'Process')
    $failChild=$true; $failed=$false
    try { $null=Start-LocalWechatBackend @{FilePath='fixture-java'} $loaded } catch { $failed=$true }
    if (-not $failed -or [Environment]::GetEnvironmentVariable($key,'Process')) { throw 'Failure leaked the credential environment.' }
    Write-Output 'PASS: failed Java startup restores an absent credential environment.'
    [PSCredential]::new('invalid', $credential.Password) | Export-Clixml -LiteralPath $fixturePath
    $failed=$false
    try { $null=Read-LocalWechatCredential $fixturePath } catch { $failed=$true }
    if (-not $failed) { throw 'Invalid credential was accepted.' }
    Write-Output 'PASS: invalid AppID is rejected before startup.'
    Remove-Item -LiteralPath $fixturePath
    if ($null -ne (Read-LocalWechatCredential $fixturePath)) { throw 'Missing credentials must leave normal startup unchanged.' }
    Write-Output 'PASS: normal startup supports absent local credentials.'
} finally {
    [Environment]::SetEnvironmentVariable($key,$prior,'Process')
    if (Test-Path -LiteralPath $fixturePath) { Remove-Item -LiteralPath $fixturePath }
}
