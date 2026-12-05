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
