$desktop = [Environment]::GetFolderPath("Desktop")
$targetDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$ico = Join-Path $targetDir "web\brand.ico"
$shell = New-Object -ComObject WScript.Shell

$sc1 = $shell.CreateShortcut((Join-Path $desktop "Semestra Desktop.lnk"))
$sc1.TargetPath = Join-Path $targetDir "Launch Semestra Desktop.bat"
$sc1.WorkingDirectory = $targetDir
if (Test-Path $ico) { $sc1.IconLocation = "$ico,0" }
$sc1.Description = "Semestra Laptop App — Cloud Sync & Auto Schedule Wallpaper"
$sc1.Save()

$sc2 = $shell.CreateShortcut((Join-Path $desktop "Semestra Task Widget.lnk"))
$sc2.TargetPath = Join-Path $targetDir "Launch Semestra Widget.bat"
$sc2.WorkingDirectory = $targetDir
if (Test-Path $ico) { $sc2.IconLocation = "$ico,0" }
$sc2.Description = "Semestra Floating Desktop Task Widget — Live Wallpaper Sync"
$sc2.Save()

Write-Output "Created shortcuts: Semestra Desktop.lnk & Semestra Task Widget.lnk"
