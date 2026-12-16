$ErrorActionPreference = 'Stop'
$pidFile = 'X:\MadHatterAI\runtime\presentation-worker.pid'
if (Test-Path $pidFile) {
  $workerPid = [int](Get-Content $pidFile -Raw)
  $p = Get-Process -Id $workerPid -ErrorAction SilentlyContinue
  if ($p) { Stop-Process -Id $workerPid -Force; Write-Host "Stopped presentation worker $workerPid" }
  Remove-Item -LiteralPath $pidFile -Force
} else { Write-Host 'Presentation worker is not running.' }
