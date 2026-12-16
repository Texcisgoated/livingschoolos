$ErrorActionPreference = 'Stop'
$aiRoot = 'X:\MadHatterAI'
$python = Join-Path $aiRoot 'environments\voiceai\Scripts\python.exe'
$env:HF_HOME = Join-Path $aiRoot 'cache\huggingface'
$env:HF_HUB_CACHE = $env:HF_HOME
$env:TRANSFORMERS_CACHE = $env:HF_HOME
$env:TORCH_HOME = Join-Path $aiRoot 'cache\torch'
$env:PIP_CACHE_DIR = Join-Path $aiRoot 'cache\pip'
if (!(Test-Path $python)) { throw "GPU environment is missing: $python" }
$gpu = & $python -c "import torch; print(torch.cuda.is_available()); print(torch.cuda.get_device_name(0) if torch.cuda.is_available() else 'none')"
if ($LASTEXITCODE -ne 0 -or $gpu[0] -ne 'True') { throw "CUDA validation failed: $($gpu -join ' ')" }
$pidFile = Join-Path $aiRoot 'runtime\presentation-worker.pid'
if (Test-Path $pidFile) {
  $old = [int](Get-Content $pidFile -Raw)
  if (Get-Process -Id $old -ErrorAction SilentlyContinue) { Write-Host "Presentation worker already running (PID $old)"; exit 0 }
  Remove-Item -LiteralPath $pidFile -Force
}
$log = Join-Path $aiRoot 'logs\presentation-worker.log'
$errLog = Join-Path $aiRoot 'logs\presentation-worker.err.log'
$p = Start-Process -FilePath $python -ArgumentList (Join-Path $PSScriptRoot 'madhatter_gpu_worker.py') -WorkingDirectory $aiRoot -RedirectStandardOutput $log -RedirectStandardError $errLog -PassThru -WindowStyle Hidden
$p.Id | Set-Content -LiteralPath $pidFile
Write-Host "Presentation GPU worker started: PID $($p.Id)"
Write-Host ($gpu -join ' / ')
