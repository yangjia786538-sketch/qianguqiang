$ErrorActionPreference = 'Stop'
$taskRoot = Split-Path $PSScriptRoot
. (Join-Path $taskRoot 'ruoyi-vue-pro-master-jdk17/script/qgq-local/runtime-checks.ps1')
. (Join-Path $taskRoot 'ruoyi-vue-pro-master-jdk17/script/qgq-local/tests/backend-fixtures.ps1')
$source = [IO.File]::ReadAllText((Join-Path $taskRoot 'ruoyi-vue-pro-master-jdk17/script/qgq-local/start-local.ps1'))
$tokens = $null; $errors = $null
$ast = [Management.Automation.Language.Parser]::ParseInput($source,[ref]$tokens,[ref]$errors)
if ($errors.Count) { throw ($errors -join "`n") }
$selector = $ast.Find({param($node) $node -is [Management.Automation.Language.FunctionDefinitionAst] -and $node.Name -eq 'Select-CompatibleBackendJar'},$true)
if (-not $selector) { throw 'Backend selector was not found.' }
. ([scriptblock]::Create($selector.Extent.Text))
$fixtureRoot = Join-Path $PSScriptRoot ('artifact-selection-' + [Guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $fixtureRoot
Add-Type -AssemblyName System.IO.Compression.FileSystem
$moduleFile = Join-Path $fixtureRoot 'ticket.jar'
$oldFile = Join-Path $fixtureRoot 'old.jar'
$newFile = Join-Path $fixtureRoot 'new.jar'
function New-FixtureBootJar([string]$Path,[string]$ModuleText) {
    New-QGQTestBackend -Path $Path -Modules @($ModuleText)
}
try {
    [IO.File]::WriteAllText($moduleFile,'current-module',[Text.UTF8Encoding]::new($false))
    New-FixtureBootJar $oldFile 'old-module'
    New-FixtureBootJar $newFile 'current-module'
    # A stale JAR can have a newer timestamp. Compare its nested module bytes, not its name or date.
    (Get-Item -LiteralPath $oldFile).LastWriteTime = (Get-Date).AddHours(1)
    $selected = Select-CompatibleBackendJar -Candidates @($oldFile,$newFile) -TicketModulePath $moduleFile
    if ($selected.FullName -ne $newFile) { throw 'Selected an old module.' }
    Write-Output 'PASS: a matching module wins over a newer stale boot JAR.'
    $rejected = $false
    try { Select-CompatibleBackendJar -Candidates @($oldFile) -TicketModulePath $moduleFile | Out-Null } catch { $rejected = $true }
    if (-not $rejected) { throw 'Stale module was accepted.' }
    Write-Output 'PASS: refuses to launch when only an outdated package exists.'
} finally {
    foreach ($fixture in @($moduleFile,$oldFile,$newFile)) { if (Test-Path -LiteralPath $fixture) { Remove-Item -LiteralPath $fixture } }
    Remove-Item -LiteralPath $fixtureRoot
}
# Read-only verification of the actual packages prepared for this project.
$candidates = @(Get-ChildItem (Join-Path $taskRoot 'local-run') -Directory -Filter 'backend-*' | ForEach-Object { Join-Path $_.FullName 'yudao-server.jar' })
$module = Get-ChildItem (Join-Path $taskRoot 'ruoyi-vue-pro-master-jdk17/yudao-module-ticket/target') -Filter 'yudao-module-ticket-*.jar' | Sort-Object LastWriteTime -Descending | Select-Object -First 1
$actual = Select-CompatibleBackendJar -Candidates $candidates -TicketModulePath $module.FullName
Write-Output ('PASS: current project package selected: ' + $actual.FullName)
