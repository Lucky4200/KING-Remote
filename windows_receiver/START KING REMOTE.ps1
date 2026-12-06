$ErrorActionPreference = "Stop"
Set-Location -LiteralPath $PSScriptRoot
Write-Host ""
Write-Host "KING REMOTE - EASY START" -ForegroundColor Cyan
Write-Host "Searching for installed Python..." -ForegroundColor Yellow

$python = $null
$launcher = $false
foreach ($name in @("python.exe","python")) {
  $cmds = Get-Command $name -All -ErrorAction SilentlyContinue
  foreach ($c in $cmds) {
    if ($c.Source -and $c.Source -notmatch "\\WindowsApps\\") {
      try {
        $v = & $c.Source --version 2>&1
        if ($LASTEXITCODE -eq 0 -and "$v" -match "Python") { $python=$c.Source; break }
      } catch {}
    }
  }
  if ($python) { break }
}
if (-not $python) {
  $py = Get-Command py.exe -ErrorAction SilentlyContinue
  if ($py) {
    try {
      $v = & $py.Source -3 --version 2>&1
      if ($LASTEXITCODE -eq 0 -and "$v" -match "Python") { $python=$py.Source; $launcher=$true }
    } catch {}
  }
}
if (-not $python) {
  $roots = @("$env:LOCALAPPDATA\Programs\Python","$env:ProgramFiles\Python","C:\Python314","C:\Python313","C:\Python312","C:\Python311","C:\Python310")
  foreach ($root in $roots) {
    if (Test-Path $root) {
      $found = Get-ChildItem $root -Filter python.exe -File -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName
      if ($found) { $python=$found; break }
    }
  }
}
if (-not $python) {
  Write-Host "Python detect nahi hua. Python installed hai to usay PATH mein add karein." -ForegroundColor Red
  Read-Host "Enter dabayein"
  exit 1
}
Write-Host "Python mil gaya: $python" -ForegroundColor Green

# Install official Android Platform Tools automatically if ADB is missing.
$adbCommand = Get-Command adb.exe -ErrorAction SilentlyContinue
if (-not $adbCommand) {
  $toolsDir = Join-Path $env:LOCALAPPDATA "KINGRemote\platform-tools"
  $adbExe = Join-Path $toolsDir "platform-tools\adb.exe"
  if (-not (Test-Path $adbExe)) {
    Write-Host "Android TV support ke liye official ADB download ho raha hai..." -ForegroundColor Yellow
    $zip = Join-Path $env:TEMP "king-remote-platform-tools.zip"
    New-Item -ItemType Directory -Force -Path $toolsDir | Out-Null
    try {
      Invoke-WebRequest "https://dl.google.com/android/repository/platform-tools-latest-windows.zip" -OutFile $zip
      Expand-Archive -LiteralPath $zip -DestinationPath $toolsDir -Force
      Remove-Item $zip -Force
    } catch {
      Write-Host "ADB download fail hua. PC remote phir bhi chalega; Android TV ke liye internet ke sath launcher dobara chalayein." -ForegroundColor Yellow
    }
  }
  if (Test-Path $adbExe) {
    $env:PATH = (Split-Path $adbExe) + ";" + $env:PATH
    Write-Host "ADB ready." -ForegroundColor Green
  } else {
    Write-Host "ADB download nahi hua. Android TV features available nahi honge." -ForegroundColor Red
  }
} else {
  Write-Host "ADB mil gaya: $($adbCommand.Source)" -ForegroundColor Green
}

Write-Host "Required components tayyar ho rahe hain..." -ForegroundColor Yellow
if ($launcher) { & $python -3 -m pip install -r requirements.txt }
else { & $python -m pip install -r requirements.txt }
if ($LASTEXITCODE -ne 0) {
  Write-Host "Package install error. Internet connection aur Python version check karein." -ForegroundColor Red
  Read-Host "Enter dabayein"
  exit 1
}
Write-Host ""
Write-Host "KING Remote Receiver start ho raha hai." -ForegroundColor Green
Write-Host "Neeche Phone URL aur Access token nazar aayega. Is window ko khula rakhein."
Write-Host ""
if ($launcher) { & $python -3 king_remote_receiver.py }
else { & $python king_remote_receiver.py }
