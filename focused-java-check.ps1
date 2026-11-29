param([Parameter(Mandatory=$true)][string]$JdkPath, [switch]$IncludeUpstreamPayment)
$ErrorActionPreference = 'Stop'
$OutputEncoding = [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new()
$taskRoot = $PSScriptRoot
$backendRoot = Join-Path $taskRoot 'ruoyi-vue-pro-master-jdk17'
$outputRoot = Join-Path $taskRoot 'verification\java'
New-Item -ItemType Directory -Force -Path $outputRoot | Out-Null
$sourceRoots = Get-ChildItem $backendRoot -Directory -Recurse | Where-Object { $_.FullName -match '\\src\\main\\java$' } | Select-Object -ExpandProperty FullName
$jars = Get-ChildItem (Join-Path $taskRoot '.maven-cache') -File -Recurse -Filter '*.jar' | Select-Object -ExpandProperty FullName | Sort-Object -Descending
$classpath = $jars -join ';'
$sources = Get-ChildItem (Join-Path $backendRoot 'yudao-module-ticket\src') -File -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
if (-not $IncludeUpstreamPayment) { $sources = $sources | Where-Object { $_ -notlike '*PayExpirySafetyTest.java' } }
$arguments = @('-verbose','-Xmaxerrs','1000','-encoding','UTF-8','-d',$outputRoot,'-classpath',$classpath,'-sourcepath',($sourceRoots -join ';')) + $sources
$argumentFile = Join-Path $outputRoot 'javac.args'
$arguments | ForEach-Object { '"' + $_.Replace('\','/').Replace('"','\"') + '"' } | Set-Content -LiteralPath $argumentFile -Encoding utf8NoBOM
& (Join-Path $JdkPath 'bin\javac.exe') '-J-Duser.language=en' '-J-Dfile.encoding=UTF-8' "@$argumentFile" *> (Join-Path $outputRoot 'discovery.log')
$loaded = Get-Content (Join-Path $outputRoot 'discovery.log') | ForEach-Object { if ($_ -match '\[loading (.+\.java)\]') { $matches[1] } }
# javac skips annotation processing for implicitly loaded source files. Make the discovered
# dependency closure explicit so Lombok processes the real upstream DTOs and enums as well.
$allSources = @($sources) + @($loaded) | Sort-Object -Unique
$arguments = @('-Xmaxerrs','100','-encoding','UTF-8','-d',$outputRoot,'-classpath',$classpath,'-sourcepath',($sourceRoots -join ';')) + $allSources
$arguments | ForEach-Object { '"' + $_.Replace('\','/').Replace('"','\"') + '"' } | Set-Content -LiteralPath $argumentFile -Encoding utf8NoBOM
& (Join-Path $JdkPath 'bin\javac.exe') '-J-Duser.language=en' '-J-Dfile.encoding=UTF-8' "@$argumentFile" *> (Join-Path $outputRoot 'compile.log')
if ($LASTEXITCODE -ne 0) { Get-Content (Join-Path $outputRoot 'compile.log') -Tail 55; throw 'Focused Java source compilation failed; see verification/java/compile.log' }
Copy-Item (Join-Path $backendRoot 'sql\mysql\qgq-ticket.sql') $outputRoot
Write-Output 'Focused compilation passed. It uses the downloaded source and cached dependency JARs, not the complete Maven reactor.'
$testClasspath = $outputRoot + ';' + $classpath
$runner = Join-Path $taskRoot 'verification\TestLauncher.java'
$runnerArgs = @('-encoding','UTF-8','-d',$outputRoot,'-classpath',$testClasspath,$runner)
$runnerArgFile = Join-Path $outputRoot 'runner-compile.args'
$runnerArgs | ForEach-Object { '"' + $_.Replace('\','/') + '"' } | Set-Content $runnerArgFile -Encoding utf8NoBOM
& (Join-Path $JdkPath 'bin\javac.exe') "@$runnerArgFile"
if ($LASTEXITCODE -ne 0) { throw 'Test launcher compilation failed' }
$agentJar = $jars | Where-Object { $_ -match 'byte-buddy-agent[^\\/]*\.jar$' } | Select-Object -First 1
$runArgs = @('-Dfile.encoding=UTF-8','-Duser.language=en',('-javaagent:' + $agentJar),'-classpath',$testClasspath,'TestLauncher')
if ($IncludeUpstreamPayment) { $runArgs += '--upstream' }
$runArgFile = Join-Path $outputRoot 'run.args'
$runArgs | ForEach-Object { '"' + $_.Replace('\','/') + '"' } | Set-Content $runArgFile -Encoding utf8NoBOM
& (Join-Path $JdkPath 'bin\java.exe') "@$runArgFile" *> (Join-Path $outputRoot 'tests.log')
Get-Content (Join-Path $outputRoot 'tests.log') -Tail 65
if ($LASTEXITCODE -ne 0) { throw 'Ticket database tests failed' }
