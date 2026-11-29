# Shared startup checks. Compatible with Windows PowerShell 5.1 and PowerShell 7.
function Invoke-QGQNative([string]$File, [string[]]$Arguments, [string]$Label) {
    $priorPreference = $ErrorActionPreference
    try {
        # Docker/Maven can write normal progress to stderr on Windows PowerShell 5.
        # Their exit code decides success; stderr must not abort a successful command.
        $ErrorActionPreference = 'Continue'
        & $File @Arguments
        $nativeExit = $LASTEXITCODE
    } finally { $ErrorActionPreference = $priorPreference }
    if ($nativeExit -ne 0) { throw ($Label + ' failed (exit ' + $nativeExit + '). Inspect the preceding output.') }
}

function Assert-CompleteQGQBackend([string]$Package) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archive = [IO.Compression.ZipFile]::OpenRead($Package)
    try {
        $manifest = $archive.GetEntry('META-INF/MANIFEST.MF')
        if (-not $manifest) { throw 'Backend manifest is missing.' }
        $reader = [IO.StreamReader]::new($manifest.Open())
        try { $text = $reader.ReadToEnd() } finally { $reader.Dispose() }
        if ($text -notmatch '(?m)^Main-Class: org\.springframework\.boot\.loader\.launch\.JarLauncher\r?$' -or
            -not $archive.GetEntry('org/springframework/boot/loader/launch/JarLauncher.class') -or
            -not $archive.GetEntry('BOOT-INF/classes/cn/iocoder/yudao/server/YudaoServerApplication.class')) {
            throw 'Backend is not an executable Spring Boot package. A thin build was not launched.'
        }
        foreach ($pattern in @('yudao-module-ticket-*', 'logback-classic-*', 'spring-boot-*', 'spring-webmvc-*', 'spring-jdbc-*', 'mysql-connector-j-*')) {
            if (-not @($archive.Entries | Where-Object { $_.FullName -like ('BOOT-INF/lib/' + $pattern + '.jar') }).Count) {
                throw ('Backend dependency is missing: ' + $pattern)
            }
        }
    } finally { $archive.Dispose() }
}

function Get-QGQPublicHealth([string]$BaseUrl = 'http://127.0.0.1:48080') {
    $response = Invoke-RestMethod -Uri ($BaseUrl + '/app-api/ticket/payment-mode') -Headers @{ 'tenant-id' = '1' } -TimeoutSec 3
    if ($response.code -ne 0 -or $null -eq $response.data -or $response.data.simulated -isnot [bool]) {
        throw 'Backend HTTP response is not a healthy ticket service.'
    }
    return $response.data
}
