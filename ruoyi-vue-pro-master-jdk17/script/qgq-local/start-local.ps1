param([switch]$SkipInstall, [switch]$SkipBackendBuild, [switch]$CheckTools,
    [switch]$UseSharedServices, [switch]$DedicatedServices, [switch]$Restart, [switch]$SkipWechatCredential, [switch]$UseBuiltFrontends)
$ErrorActionPreference = 'Stop'
$OutputEncoding = [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new()
$backendRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$taskRoot = Split-Path $backendRoot
$adminRoot = Join-Path $taskRoot 'yudao-ui-admin-vue3-master'
$miniRoot = Join-Path $taskRoot 'yudao-mall-uniapp-master'
$runRoot = Join-Path $taskRoot 'local-run'
# Prefer the current reviewed frontends when starting previously built local previews.
$builtAdminRoot = Join-Path $runRoot 'admin-login-simple-build'
foreach ($candidate in @('admin-app-list-final-build','admin-app-list-build','admin-simple-header-build','admin-home-build-v2','admin-home-build','admin-guest-final-build','admin-refund-final-build','admin-green-final-build')) {
    $path = Join-Path $runRoot $candidate
    if (Test-Path -LiteralPath (Join-Path $path 'index.html')) { $builtAdminRoot = $path; break }
}
$builtMiniRoot = Join-Path $taskRoot 'verification/h5-ticket-theme'
if (Test-Path -LiteralPath (Join-Path $taskRoot 'verification/h5-changan-theme/index.html')) { $builtMiniRoot = Join-Path $taskRoot 'verification/h5-changan-theme' }
# A running Spring Boot JAR must remain immutable. Every build gets a new directory.
$runtimeBuildRoot = Join-Path $runRoot ('backend-build-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0,8))
. (Join-Path $PSScriptRoot 'runtime-checks.ps1')
New-Item -ItemType Directory -Force -Path $runRoot | Out-Null
$backendArtifactPaths = @((Join-Path $runtimeBuildRoot 'yudao-server.jar'))
foreach ($artifactDirectory in (Get-ChildItem -LiteralPath $runRoot -Directory -Filter 'backend-*')) {
    $artifactPath = Join-Path $artifactDirectory.FullName 'yudao-server.jar'
    if (Test-Path -LiteralPath $artifactPath) { $backendArtifactPaths += $artifactPath }
}
$backendArtifactPaths = @($backendArtifactPaths | Select-Object -Unique)

function Select-CompatibleBackendJar([string[]]$Candidates, [string]$TicketModulePath) {
    if (-not (Test-Path -LiteralPath $TicketModulePath)) { throw 'The current ticket module is not built. Run without -SkipBackendBuild.' }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $expectedHash = (Get-FileHash -LiteralPath $TicketModulePath -Algorithm SHA256).Hash
    $candidateFiles = @($Candidates | Where-Object { Test-Path -LiteralPath $_ } | ForEach-Object { Get-Item -LiteralPath $_ } | Sort-Object LastWriteTime -Descending)
    foreach ($candidateFile in $candidateFiles) {
        $archive = $null
        try {
            Assert-CompleteQGQBackend -Package $candidateFile.FullName
            $archive = [IO.Compression.ZipFile]::OpenRead($candidateFile.FullName)
            $entry = $archive.Entries | Where-Object { $_.FullName -like 'BOOT-INF/lib/yudao-module-ticket-*.jar' } | Select-Object -First 1
            if (-not $entry) { continue }
            $stream = $entry.Open()
            $sha = [Security.Cryptography.SHA256]::Create()
            try { $actualHash = [BitConverter]::ToString($sha.ComputeHash($stream)).Replace('-', '') }
            finally { $stream.Dispose(); $sha.Dispose() }
            if ($actualHash -eq $expectedHash) { return $candidateFile }
        } catch { continue }
        finally { if ($archive) { $archive.Dispose() } }
    }
    throw 'No backend package contains the current ticket module. Run without -SkipBackendBuild; an outdated backend was not launched.'
}

function Require-Success([string]$Label) {
    if ($LASTEXITCODE -ne 0) { throw "$Label failed (exit $LASTEXITCODE)." }
}
function Test-LocalPort([int]$Port) {
    $client = [System.Net.Sockets.TcpClient]::new()
    try { return $client.ConnectAsync('127.0.0.1', $Port).Wait(500) -and $client.Connected }
    catch { return $false }
    finally { $client.Dispose() }
}
function Find-FreeLocalPort([int]$PreferredPort) {
    # Check bind availability; never stop the process or container holding a port.
    $candidates = @($PreferredPort..($PreferredPort + 30)) + @(0)
    foreach ($candidatePort in $candidates) {
        $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, $candidatePort)
        try {
            $listener.ExclusiveAddressUse = $true
            $listener.Start()
            return ([System.Net.IPEndPoint]$listener.LocalEndpoint).Port
        } catch [System.Net.Sockets.SocketException] {
            continue
        } finally { $listener.Stop() }
    }
    throw 'No available loopback port was found for the local database containers.'
}

$toolCache = 'D:\work\woek-1\changan\nomix-changanshanjuan\.changan\tools'
$nodeCommand = Get-Command node.exe -ErrorAction SilentlyContinue
if ($nodeCommand) { $nodeExe = $nodeCommand.Source }
else { $nodeExe = Join-Path $toolCache 'node-v22.22.2-win-x64/node.exe' }
if (-not (Test-Path -LiteralPath $nodeExe)) { throw 'Node.js was not found in PATH or the existing local tool cache.' }
# Child tools (including npm lifecycle scripts) must also find the same Node executable.
$nodeDirectory = Split-Path $nodeExe
$env:PATH = $nodeDirectory + ';' + $env:PATH
if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    $jdk = Join-Path $toolCache 'jdk-17.0.20.1+1'
    if (-not (Test-Path (Join-Path $jdk 'bin/java.exe'))) { throw 'Install JDK 17 or set JAVA_HOME and PATH.' }
    $env:JAVA_HOME = $jdk
    $env:PATH = (Join-Path $jdk 'bin') + ';' + $env:PATH
}
$javaExe = (Get-Command java -ErrorAction Stop).Source
$maven = Get-Command mvn -ErrorAction SilentlyContinue
if ($maven) { $mavenExe = $maven.Source }
else { $mavenExe = Join-Path $toolCache 'apache-maven-3.9.9/bin/mvn.cmd' }
if (-not (Test-Path $mavenExe)) { throw 'Install Maven 3.9 or add mvn to PATH.' }
$pnpm = Get-Command pnpm.cmd -ErrorAction SilentlyContinue
$pnpmScript = $null
$pnpmCandidates = @(
    (Join-Path $nodeDirectory 'node_modules/pnpm/bin/pnpm.cjs'),
    (Join-Path (Split-Path $nodeDirectory) 'node_modules/pnpm/bin/pnpm.cjs')
)
$cachedPnpmRoot = Join-Path $toolCache 'corepack/v1/pnpm'
if (Test-Path -LiteralPath $cachedPnpmRoot) {
    foreach ($versionDirectory in (Get-ChildItem -LiteralPath $cachedPnpmRoot -Directory | Sort-Object Name -Descending)) {
        $pnpmCandidates += Join-Path $versionDirectory.FullName 'bin/pnpm.cjs'
    }
}
foreach ($candidate in $pnpmCandidates) {
    if (Test-Path -LiteralPath $candidate) { $pnpmScript = $candidate; break }
}
if (-not $pnpm -and -not $pnpmScript) { throw 'Install pnpm before starting the admin project.' }
$npm = Get-Command npm.cmd -ErrorAction SilentlyContinue
$npmScript = Join-Path $nodeDirectory 'node_modules/npm/bin/npm-cli.js'
if (-not (Test-Path -LiteralPath $npmScript)) {
    $npmScript = Join-Path $toolCache 'node-v22.22.2-win-x64/node_modules/npm/bin/npm-cli.js'
}
if (-not $npm -and -not (Test-Path $npmScript)) { throw 'Install npm before starting the uni-app project.' }
$dockerCommand = Get-Command docker.exe -ErrorAction SilentlyContinue
if ($dockerCommand) { $dockerExe = $dockerCommand.Source }
else { $dockerExe = 'D:\Docker\resources\bin\docker.exe' }
if (-not (Test-Path -LiteralPath $dockerExe)) { throw 'Docker Desktop was not found. Install or start Docker Desktop first.' }
Write-Host ('Node: ' + $nodeExe)
Write-Host ('Java: ' + $javaExe)
Write-Host ('Maven: ' + $mavenExe)
Write-Host ('Docker: ' + $dockerExe)
if ($CheckTools) {
    & $nodeExe --version
    Require-Success 'Node runtime'
    if ($pnpm) { & $pnpm.Source --version } else { & $nodeExe $pnpmScript --version }
    Require-Success 'pnpm runtime'
    if ($npm) { & $npm.Source --version } else { & $nodeExe $npmScript --version }
    Require-Success 'npm runtime'
    Write-Host 'Tool discovery passed. No services were started.'
    return
}
. (Join-Path $PSScriptRoot 'local-wechat.ps1')
$localWechat = $null
if (-not $SkipWechatCredential) {
    try { $localWechat = Read-LocalWechatCredential (Join-Path $backendRoot '.local/wechat-login.clixml') }
    catch {
        if ($_.Exception.Message -notlike 'Cannot decrypt the local WeChat credential.*') { throw }
        Write-Warning 'Legacy local WeChat credential cannot be decrypted. Using backend-managed WeChat configuration instead; the legacy file is preserved.'
    }
}
if ($localWechat) { Write-Host ('Local WeChat AppID: ' + $localWechat.UserName) }
Invoke-QGQNative -File $dockerExe -Arguments @('info','--format','{{.ServerVersion}}') -Label 'Docker access; start Docker Desktop and use your own PowerShell session'
if ($UseSharedServices -and $DedicatedServices) { throw 'Choose either shared or dedicated services.' }
if (-not $SkipInstall) {
    Push-Location $adminRoot
    try {
        if ($pnpm) { & $pnpm.Source install --frozen-lockfile }
        else { & $nodeExe $pnpmScript install --frozen-lockfile }
        Require-Success 'Admin dependencies'
    } finally { Pop-Location }
    Push-Location $miniRoot
    try {
        if ($npm) { & $npm.Source install }
        else { & $nodeExe $npmScript install }
        Require-Success 'Miniapp dependencies'
    } finally { Pop-Location }
}
if (-not $SkipBackendBuild) {
    Push-Location $backendRoot
    try {
        Invoke-QGQNative -File $mavenExe -Arguments @("-Dmaven.repo.local=$taskRoot/.maven-cache", "-Dqgq.server.buildDir=$runtimeBuildRoot", '-pl','yudao-server','-am','package','-DskipTests') -Label 'Backend build'
    } finally { Pop-Location }
}
$ticketModuleJar = Get-ChildItem -LiteralPath (Join-Path $backendRoot 'yudao-module-ticket/target') -Filter 'yudao-module-ticket-*.jar' | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $ticketModuleJar) { throw 'No current ticket module was found. Run without -SkipBackendBuild.' }
$jar = Select-CompatibleBackendJar -Candidates $backendArtifactPaths -TicketModulePath $ticketModuleJar.FullName
Write-Host ('Verified backend package: ' + $jar.FullName)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$runtimeArchive = [IO.Compression.ZipFile]::OpenRead($jar.FullName)
try {
    if (-not ($runtimeArchive.Entries | Where-Object { $_.FullName -like 'BOOT-INF/lib/*.jar' } | Select-Object -First 1)) {
        throw 'The backend JAR is not a complete Spring Boot package. Run again without -SkipBackendBuild.'
    }
} finally { $runtimeArchive.Dispose() }
$compose = Join-Path $PSScriptRoot 'compose.yaml'
$sharedState = Join-Path $runRoot 'shared-services/state.json'
$shared = $UseSharedServices -or ((Test-Path -LiteralPath $sharedState) -and -not $DedicatedServices)
if ($shared) {
    # A previously built JAR lacks the Pub/Sub prefix even if its Redis DB is overridden.
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $outerZip = [IO.Compression.ZipFile]::OpenRead($jar.FullName)
    $mqBytes = [IO.MemoryStream]::new()
    $mqZip = $null
    try {
        $mqEntry = $outerZip.Entries | Where-Object { $_.FullName -like 'BOOT-INF/lib/yudao-spring-boot-starter-mq-*.jar' } | Select-Object -First 1
        if (-not $mqEntry) { throw 'The backend JAR does not contain the Redis MQ module.' }
        $stream = $mqEntry.Open()
        try { $stream.CopyTo($mqBytes) } finally { $stream.Dispose() }
        $mqBytes.Position = 0
        $mqZip = [IO.Compression.ZipArchive]::new($mqBytes, [IO.Compression.ZipArchiveMode]::Read, $true)
        $entry = $mqZip.GetEntry('cn/iocoder/yudao/framework/mq/redis/config/YudaoRedisMQProducerAutoConfiguration.class')
        $reader = [IO.StreamReader]::new($entry.Open(), [Text.Encoding]::ASCII)
        try { $classText = $reader.ReadToEnd() } finally { $reader.Dispose() }
        if (-not $classText.Contains('yudao.redis.channel-prefix')) {
            throw 'Rebuild the backend before sharing Redis: run again without -SkipBackendBuild. No storage migration was attempted.'
        }
    } finally {
        if ($mqZip) { $mqZip.Dispose() }
        $mqBytes.Dispose()
        $outerZip.Dispose()
    }
    # Always recheck ownership, credentials and the original schema before launching.
    $sharedConfig = & (Join-Path $PSScriptRoot 'setup-shared-services.ps1') -DockerExe $dockerExe
    $sharedConfig = [string]$sharedConfig
    if (-not (Test-Path -LiteralPath $sharedConfig)) { throw 'Shared storage setup did not produce a configuration file.' }
} else {
    # Reuse the saved dedicated mappings instead of moving ports on every restart.
    $portRecord = Join-Path $runRoot 'service-ports.json'
    if (Test-Path -LiteralPath $portRecord) {
        $savedPorts = Get-Content -LiteralPath $portRecord -Raw -Encoding utf8 | ConvertFrom-Json
        $mysqlPort = [int]$savedPorts.mysql
        $redisPort = [int]$savedPorts.redis
    } else {
        $mysqlPort = Find-FreeLocalPort 13316
        $redisPort = Find-FreeLocalPort 16389
    }
    $env:QGQ_MYSQL_PORT = [string]$mysqlPort
    $env:QGQ_REDIS_PORT = [string]$redisPort
    Write-Host ('QGQ MySQL: 127.0.0.1:' + $mysqlPort)
    Write-Host ('QGQ Redis: 127.0.0.1:' + $redisPort)
    @{ mysql = $mysqlPort; redis = $redisPort } | ConvertTo-Json | Set-Content $portRecord -Encoding utf8
    Invoke-QGQNative -File $dockerExe -Arguments @('compose','-f',$compose,'up','-d','--wait') -Label 'Local MySQL/Redis containers'
}

$ticketSchemaOptions = @{ DockerExe=$dockerExe; Shared=$shared }
if ($localWechat) { $ticketSchemaOptions.LocalAppid=$localWechat.UserName; $ticketSchemaOptions.EnableLocalSimulation=$true }
& (Join-Path $PSScriptRoot 'initialize-ticket-schema.ps1') @ticketSchemaOptions
& (Join-Path $PSScriptRoot 'initialize-payment-schema.ps1') -DockerExe $dockerExe -Shared:$shared
& (Join-Path $PSScriptRoot 'initialize-member-schema.ps1') -DockerExe $dockerExe -Shared:$shared
& (Join-Path $PSScriptRoot 'initialize-file-storage.ps1') -DockerExe $dockerExe -Shared:$shared

if ($Restart) {
    $verifiedStops = @()
    $processRecord = Join-Path $runRoot 'processes.json'
    if (Test-Path -LiteralPath $processRecord) {
        # Windows PowerShell 5.1 emits a JSON array as one pipeline object. Assign it
        # first so foreach enumerates individual records instead of an Object[].
        $savedProcesses = Get-Content -LiteralPath $processRecord -Raw -Encoding utf8 | ConvertFrom-Json
        foreach ($saved in $savedProcesses) {
            $recordedProcessId = 0
            if (-not [int]::TryParse([string]$saved.Id, [ref]$recordedProcessId) -or $recordedProcessId -le 0) {
                throw 'The saved process record has an invalid process ID. No process was selected from this record.'
            }
            $running = Get-CimInstance Win32_Process -Filter ("ProcessId=" + $recordedProcessId)
            if (-not $running) { continue }
            # Verify PID ownership against the exact entry point; IDs may have been reused.
            $entries = @(
                (Join-Path $backendRoot 'yudao-server\target\yudao-server.jar'),
                (Join-Path $runtimeBuildRoot 'yudao-server.jar'),
                (Join-Path $adminRoot 'node_modules\vite\bin\vite.js'),
                (Join-Path $miniRoot 'node_modules\@dcloudio\vite-plugin-uni\bin\uni.js'), (Join-Path $runRoot 'static-preview.cjs')
            ) + @($backendArtifactPaths)
            $commandLine = ([string]$running.CommandLine).Replace('/', '\')
            $owned = @($entries | Where-Object { $commandLine.IndexOf($_, [StringComparison]::OrdinalIgnoreCase) -ge 0 }).Count -gt 0
            if (-not $owned) { throw "Saved PID $($saved.Id) is not a verified QGQ process. It was not stopped." }
            $verifiedStops += [pscustomobject]@{ Id=$recordedProcessId; Process=$running }
        }
    }
    # Validate every record before stopping the first process.
    foreach ($entry in $verifiedStops) {
        $current = Get-CimInstance Win32_Process -Filter ('ProcessId=' + $entry.Id)
        if (-not $current) { continue }
        if (-not $entry.Process.CreationDate -or $current.CreationDate -ne $entry.Process.CreationDate -or $current.CommandLine -ne $entry.Process.CommandLine) {
            throw 'A saved process changed during restart preflight. It was not stopped.'
        }
        Stop-Process -Id $entry.Id -ErrorAction Stop
        Wait-Process -Id $entry.Id -Timeout 10 -ErrorAction SilentlyContinue
    }
}
foreach ($port in @(48080, 5173, 5178)) {
    if (Test-LocalPort $port) { throw "Port $port is already in use. No existing process was stopped." }
}

$processes = @()
try {
    # CLI overrides also work when reusing a JAR built before the port settings changed.
    $javaArgs = @('-Dfile.encoding=UTF-8', '-jar', ('"' + $jar.FullName + '"'), '--spring.profiles.active=local,ticket,qgq-local', '--yudao.pay.wechat-only=true', ('--logging.file.name=' + (Join-Path $runRoot 'yudao-server.log')))
    if ($localWechat) { $javaArgs += '--qgq.ticket.simulated-payment=true' }
    if ($shared) {
        $javaArgs += '--spring.config.additional-location=' + ([Uri]$sharedConfig).AbsoluteUri
    } else {
        $databaseUrl = 'jdbc:mysql://127.0.0.1:' + $mysqlPort + '/qgq_ticket_dev?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&nullCatalogMeansCurrent=true'
        $javaArgs += @(('--spring.datasource.dynamic.datasource.master.url=' + $databaseUrl),
            ('--spring.datasource.dynamic.datasource.slave.url=' + $databaseUrl),
            ('--spring.data.redis.port=' + $redisPort), '--spring.data.redis.password=qgq_local_redis',
            '--yudao.redis.channel-prefix=qgq:')
    }
    $backendStart = @{ FilePath=$javaExe; ArgumentList=$javaArgs; WorkingDirectory=$backendRoot; WindowStyle='Hidden'; RedirectStandardOutput=(Join-Path $runRoot 'backend.stdout.log'); RedirectStandardError=(Join-Path $runRoot 'backend.stderr.log'); PassThru=$true }
    $processes += Start-LocalWechatBackend -StartParameters $backendStart -Credential $localWechat
    $env:VITE_OPEN = 'false'
    $env:VITE_BASE_URL = 'http://127.0.0.1:48080'
    $adminVite = Join-Path $adminRoot 'node_modules/vite/bin/vite.js'
    if ($UseBuiltFrontends) { $processes += Start-Process -FilePath $nodeExe -ArgumentList @((Join-Path $runRoot 'static-preview.cjs'), $builtAdminRoot, '5173') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runRoot 'admin.stdout.log') -RedirectStandardError (Join-Path $runRoot 'admin.stderr.log') -PassThru } else {
    $processes += Start-Process -FilePath $nodeExe -ArgumentList @(('"' + $adminVite + '"'), '--mode', 'env.local', '--host', '127.0.0.1', '--port', '5173', '--strictPort') -WorkingDirectory $adminRoot -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runRoot 'admin.stdout.log') -RedirectStandardError (Join-Path $runRoot 'admin.stderr.log') -PassThru
    }
    $env:UNI_INPUT_DIR = $miniRoot
    if ($localWechat) { $env:VITE_QGQ_PREVIEW_APPID = $localWechat.UserName }
    $env:UNI_OUTPUT_DIR = Join-Path $runRoot 'h5'
    $uniCli = Join-Path $miniRoot 'node_modules/@dcloudio/vite-plugin-uni/bin/uni.js'
    if ($UseBuiltFrontends) { $processes += Start-Process -FilePath $nodeExe -ArgumentList @((Join-Path $runRoot 'static-preview.cjs'), $builtMiniRoot, '5178') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runRoot 'mini.stdout.log') -RedirectStandardError (Join-Path $runRoot 'mini.stderr.log') -PassThru } else {
    $processes += Start-Process -FilePath $nodeExe -ArgumentList @(('"' + $uniCli + '"'), '--host', '127.0.0.1', '--port', '5178', '--strictPort') -WorkingDirectory $miniRoot -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runRoot 'mini.stdout.log') -RedirectStandardError (Join-Path $runRoot 'mini.stderr.log') -PassThru
    }
    $processes | Select-Object Id,ProcessName | ConvertTo-Json | Set-Content (Join-Path $runRoot 'processes.json') -Encoding utf8
    $ready = $false
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        $componentNames = @('backend', 'admin', 'mini')
        for ($index = 0; $index -lt $processes.Count; $index++) {
            $process = $processes[$index]
            if ($process.HasExited) {
                $component = $componentNames[$index]
                Write-Host ("The $component process exited. Recent logs:") -ForegroundColor Red
                foreach ($streamName in @('stdout', 'stderr')) {
                    $componentLog = Join-Path $runRoot ($component + '.' + $streamName + '.log')
                    if (Test-Path -LiteralPath $componentLog) {
                        Get-Content -LiteralPath $componentLog -Tail 25 | ForEach-Object { Write-Host $_ }
                    }
                }
                throw "$component process $($process.Id) exited. Inspect logs in $runRoot."
            }
        }
        $backendHealthy = $false
        try { $null = Get-QGQPublicHealth; $backendHealthy = $true } catch { }
        if ($backendHealthy -and (Test-LocalPort 5173) -and (Test-LocalPort 5178)) { $ready = $true; break }
        Start-Sleep -Seconds 1
    }
    if (-not $ready) { throw "Startup timed out. Inspect logs in $runRoot." }
    if ($shared) {
        # Stop only QGQ's now-unused dedicated containers, retaining the volume for rollback.
        Invoke-QGQNative -File $dockerExe -Arguments @('compose','-f',$compose,'stop','mysql','redis') -Label 'Stopping the unused QGQ dedicated containers'
    }
    Write-Host 'Admin: http://127.0.0.1:5173/'
    Write-Host 'Miniapp H5: http://127.0.0.1:5178/'
    Write-Host 'Backend: http://127.0.0.1:48080/'
    Write-Host 'Configure a real channel and its AppID before loading the ticket catalog. H5 cannot use WeChat miniapp payment.'
} catch {
    # Only stop the exact child processes created by this invocation.
    foreach ($process in $processes) { if (-not $process.HasExited) { Stop-Process -Id $process.Id -ErrorAction SilentlyContinue } }
    throw
}
