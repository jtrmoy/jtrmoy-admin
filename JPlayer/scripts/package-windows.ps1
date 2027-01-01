$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
if (-not (Test-Path "desktop/natives/windows/libmpv-2.dll")) {
  New-Item -ItemType Directory -Force -Path "desktop/natives/windows" | Out-Null
  Invoke-WebRequest -Uri "https://github.com/URUWorks/UW_libmpv/releases/download/v20261111/libmpv2_win64.zip" -OutFile "$env:TEMP/libmpv2_win64.zip"
  Expand-Archive -Force "$env:TEMP/libmpv2_win64.zip" "desktop/natives/windows"
}
./gradlew.bat :desktop:packageExe :desktop:packageMsi :desktop:createDistributable
$out = "desktop/build/compose/binaries/main"
New-Item -ItemType Directory -Force -Path "dist" | Out-Null
$app = Get-ChildItem -Path "$out/app" -Directory | Select-Object -First 1
if (-not $app) { $app = Get-ChildItem -Path "$out" -Directory -Filter "JPlayer*" | Select-Object -First 1 }
Compress-Archive -Force -Path "$($app.FullName)/*" -DestinationPath "dist/JPlayer-1.1.1-windows-x64-portable.zip"
Get-ChildItem -Recurse "$out" -Include *.exe,*.msi | ForEach-Object {
  $name = $_.Name
  if ($name -like "*.msi") { Copy-Item $_.FullName "dist/JPlayer-1.1.1-windows-x64.msi" }
  elseif ($name -like "*JPlayer*.exe" -and $_.DirectoryName -match "exe|msi") { Copy-Item $_.FullName "dist/JPlayer-1.1.1-windows-x64.exe" }
  else { Copy-Item $_.FullName "dist/$name" }
}
Get-ChildItem dist
