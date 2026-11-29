param([string]$Appid = 'wx875e001ba10831c8')
$ErrorActionPreference = 'Stop'
$backendRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$credentialDirectory = Join-Path $backendRoot '.local'
$credentialPath = Join-Path $credentialDirectory 'wechat-login.clixml'
if ($Appid -cnotmatch '^wx[0-9a-f]{16}$') { throw 'Invalid AppID.' }
Write-Host ('Configure local WeChat login for ' + $Appid)
Write-Host 'Enter the existing AppSecret from WeChat official platform. Input is hidden and is not sent to chat.'
$secret = Read-Host 'AppSecret' -AsSecureString
if ($secret.Length -ne 32) { throw 'AppSecret must contain 32 characters. No credential was changed.' }
$credential = [Management.Automation.PSCredential]::new($Appid, $secret)
$null = New-Item -ItemType Directory -Force -Path $credentialDirectory
$tempPath = Join-Path $credentialDirectory ('wechat-login-' + [Guid]::NewGuid().ToString('N') + '.clixml')
try {
    $credential | Export-Clixml -LiteralPath $tempPath
    $check = Import-Clixml -LiteralPath $tempPath
    if ($check.UserName -cne $Appid -or $check.Password.Length -ne 32) { throw 'Credential verification failed.' }
    if (Test-Path -LiteralPath $credentialPath) {
        Copy-Item -LiteralPath $credentialPath -Destination ($credentialPath + '.' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.backup')
    }
    Move-Item -LiteralPath $tempPath -Destination $credentialPath -Force
} finally {
    $secret.Dispose()
    if (Test-Path -LiteralPath $tempPath) { Remove-Item -LiteralPath $tempPath }
}
Write-Host 'Encrypted credential saved for the current Windows account. Restarting local services...'
# Resolve this machine's installed runtimes for the existing launcher.
$localJdk = 'C:\Users\欢欢\.jdks\ms-21.0.7'
$localMaven = 'E:\toos\idea\IntelliJ IDEA 2025.2.2\plugins\maven\lib\maven3\bin'
if (Test-Path -LiteralPath (Join-Path $localJdk 'bin/java.exe')) {
    $env:JAVA_HOME = $localJdk
    $env:PATH = (Join-Path $localJdk 'bin') + ';' + $env:PATH
}
if (Test-Path -LiteralPath (Join-Path $localMaven 'mvn.cmd')) { $env:PATH = $localMaven + ';' + $env:PATH }
$env:QGQ_SIMULATED_PAYMENT = 'true'
& (Join-Path $PSScriptRoot 'start-local.ps1') -Restart -SkipInstall -SkipBackendBuild -UseBuiltFrontends
Write-Host 'READY: Local WeChat credential loaded. Recompile in WeChat DevTools and retry login.'
Write-Host 'The phone-number authorization API still requires permission on the WeChat platform.'
