param(
  [string]$ProjectPath = (Join-Path $PSScriptRoot 'mp-weixin'),
  [string]$CompilerPath = 'E:/toos/微信开发者工具/微信web开发者工具/resources/app.asar.unpacked/node_modules/wcc-exec/wcsc.exe'
)
$ErrorActionPreference='Stop'
if(-not(Test-Path -LiteralPath $CompilerPath)){throw 'Set CompilerPath to the WeChat native wcsc.exe.'}
$root=(Resolve-Path -LiteralPath $ProjectPath).Path
$files=@(Get-ChildItem -LiteralPath $root -Recurse -File -Filter '*.wxss')
if(-not $files.Count){throw 'No compiled WXSS files were found.'}
$tempOutput=Join-Path ([IO.Path]::GetTempPath()) ('qgq-wxss-'+[guid]::NewGuid().ToString('N')+'.js')
try {
  Push-Location -LiteralPath $root
  try {
    foreach($file in $files){
      $relative=[IO.Path]::GetRelativePath($root,$file.FullName)
      $diagnostics=& $CompilerPath -o $tempOutput $relative 2>&1
      if($LASTEXITCODE -ne 0){throw ('WXSS failed: '+$relative+[Environment]::NewLine+($diagnostics -join [Environment]::NewLine))}
    }
  } finally {Pop-Location}
  Write-Output ('PASS: '+$files.Count+' files compiled with the native WeChat WXSS compiler.')
} finally {if(Test-Path -LiteralPath $tempOutput){Remove-Item -LiteralPath $tempOutput}}
