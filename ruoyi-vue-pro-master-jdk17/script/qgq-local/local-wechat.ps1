function Read-LocalWechatCredential([string]$Path) {
    if (-not (Test-Path -LiteralPath $Path)) { return $null }
    try { $credential = Import-Clixml -LiteralPath $Path }
    catch { throw 'Cannot decrypt the local WeChat credential. Save it again using the same Windows account that starts the project.' }
    if ($credential -isnot [Management.Automation.PSCredential] -or
        $credential.UserName -cnotmatch '^wx[0-9a-f]{16}$' -or $credential.Password.Length -ne 32) {
        throw 'Invalid local WeChat credential. No services were changed.'
    }
    return $credential
}

function Start-LocalWechatBackend([hashtable]$StartParameters, [Management.Automation.PSCredential]$Credential) {
    if (-not $Credential) { return Start-Process @StartParameters }
    $key = 'QGQ_WX_SECRET_' + $Credential.UserName.ToUpperInvariant()
    $previous = [Environment]::GetEnvironmentVariable($key, 'Process')
    try {
        [Environment]::SetEnvironmentVariable($key, $Credential.GetNetworkCredential().Password, 'Process')
        # Only Java inherits the secret. Frontend processes start after this function restores the environment.
        return Start-Process @StartParameters
    } finally {
        [Environment]::SetEnvironmentVariable($key, $previous, 'Process')
    }
}
