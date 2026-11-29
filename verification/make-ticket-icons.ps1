param([switch]$NavigationOnly)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$iconRoot = Join-Path $PSScriptRoot '../yudao-mall-uniapp-master/static/ticket/icons'
New-Item -ItemType Directory -Force -Path $iconRoot | Out-Null
$names = @('home','ticket','support','mine','wallet','check','close','document','shield','search','phone')
if ($NavigationOnly) { $names = @('home','ticket','support','mine') }
foreach ($variant in @('', '-active', '-light')) {
  $color = switch ($variant) { '-active' { '#963F37' } '-light' { '#F7E8D0' } default { '#968774' } }
  if ($NavigationOnly) { $color = if ($variant -eq '-active') { '#873B32' } else { '#AA9B88' } }
  foreach ($name in $names) {
    $canvasSize = if ($NavigationOnly) { 81 } else { 72 }
    $bitmap = [Drawing.Bitmap]::new($canvasSize,$canvasSize)
    $g = [Drawing.Graphics]::FromImage($bitmap)
    $g.Clear([Drawing.Color]::Transparent)
    $g.SmoothingMode = [Drawing.Drawing2D.SmoothingMode]::AntiAlias
    if ($NavigationOnly) { $g.TranslateTransform(4.5,4.5) }
    $g.ScaleTransform(3,3)
    $stroke = if ($NavigationOnly) { 1.35 } else { 1.55 }
    $pen = [Drawing.Pen]::new([Drawing.ColorTranslator]::FromHtml($color),$stroke)
    $pen.StartCap = $pen.EndCap = [Drawing.Drawing2D.LineCap]::Round
    $pen.LineJoin = [Drawing.Drawing2D.LineJoin]::Round
    switch ($name) {
      home { $g.DrawLines($pen,[Drawing.PointF[]]@([Drawing.PointF]::new(3,10),[Drawing.PointF]::new(12,3),[Drawing.PointF]::new(21,10))); $g.DrawLines($pen,[Drawing.PointF[]]@([Drawing.PointF]::new(5,9),[Drawing.PointF]::new(5,21),[Drawing.PointF]::new(10,21),[Drawing.PointF]::new(10,15),[Drawing.PointF]::new(14,15),[Drawing.PointF]::new(14,21),[Drawing.PointF]::new(19,21),[Drawing.PointF]::new(19,9))) }
      ticket { $g.DrawLines($pen,[Drawing.PointF[]]@([Drawing.PointF]::new(3,5),[Drawing.PointF]::new(21,5),[Drawing.PointF]::new(21,9))); $g.DrawArc($pen,18,9,6,6,90,180); $g.DrawLines($pen,[Drawing.PointF[]]@([Drawing.PointF]::new(21,15),[Drawing.PointF]::new(21,19),[Drawing.PointF]::new(3,19),[Drawing.PointF]::new(3,15))); $g.DrawArc($pen,0,9,6,6,270,180); $g.DrawLine($pen,3,5,3,9); foreach ($y in @(7,11,15)) { $g.DrawLine($pen,15,$y,15,($y+1)) } }
      support { $g.DrawArc($pen,4,3,16,18,180,180); $g.DrawRectangle($pen,3,11,3,7); $g.DrawRectangle($pen,18,11,3,7); $g.DrawArc($pen,12,14,7,7,0,90); $g.DrawLine($pen,12,21,15,21) }
      mine { $g.DrawEllipse($pen,8,3,8,8); $g.DrawArc($pen,4,14,16,13,180,180); $g.DrawLine($pen,4,20.5,20,20.5) }
      wallet { $g.DrawRectangle($pen,3,5,18,15); $g.DrawLine($pen,3,9,21,9); $g.DrawLine($pen,7,16,11,16) }
      check { $g.DrawEllipse($pen,3,3,18,18); $g.DrawLines($pen,[Drawing.PointF[]]@([Drawing.PointF]::new(7,12),[Drawing.PointF]::new(10,15),[Drawing.PointF]::new(17,8))) }
      close { $g.DrawRectangle($pen,4,4,16,16); $g.DrawLine($pen,9,9,15,15); $g.DrawLine($pen,9,15,15,9) }
      document { $g.DrawRectangle($pen,5,3,14,18); foreach ($y in @(8,12,16)) { $g.DrawLine($pen,9,$y,15,$y) } }
      shield { $g.DrawLines($pen,[Drawing.PointF[]]@([Drawing.PointF]::new(12,3),[Drawing.PointF]::new(20,6),[Drawing.PointF]::new(19,15),[Drawing.PointF]::new(12,21),[Drawing.PointF]::new(5,15),[Drawing.PointF]::new(4,6),[Drawing.PointF]::new(12,3))); $g.DrawLines($pen,[Drawing.PointF[]]@([Drawing.PointF]::new(8,11),[Drawing.PointF]::new(11,14),[Drawing.PointF]::new(16,9))) }
      search { $g.DrawEllipse($pen,3,3,13,13); $g.DrawLine($pen,14,14,21,21) }
      phone { $g.DrawLines($pen,[Drawing.PointF[]]@([Drawing.PointF]::new(6,3),[Drawing.PointF]::new(3,6),[Drawing.PointF]::new(5,12),[Drawing.PointF]::new(12,19),[Drawing.PointF]::new(18,21),[Drawing.PointF]::new(21,18),[Drawing.PointF]::new(16,14),[Drawing.PointF]::new(13,16),[Drawing.PointF]::new(8,11),[Drawing.PointF]::new(10,8),[Drawing.PointF]::new(6,3))) }
    }
    $prefix = if ($NavigationOnly) { 'nav-' } else { '' }
    $bitmap.Save((Join-Path $iconRoot ($prefix+$name+$variant+'.png')),[Drawing.Imaging.ImageFormat]::Png)
    $pen.Dispose(); $g.Dispose(); $bitmap.Dispose()
  }
}
Write-Output 'Created local PNG UI icons.'
