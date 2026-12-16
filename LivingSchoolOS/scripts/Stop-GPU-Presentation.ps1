$ErrorActionPreference = 'SilentlyContinue'
$root = 'X:\MadHatterAI'
$pidFile = Join-Path $root 'runtime\gpu-worker.pid'
if (Test-Path $pidFile) { $id = [int](Get-Content $pidFile); Stop-Process -Id $id -Force; Remove-Item $pidFile -Force }
$llama = Get-Process -Name 'llama-server' -ErrorAction SilentlyContinue
if ($llama) { $llama | Stop-Process -Force }
Write-Host 'Stopped Mad Hatter GPU presentation processes.'
