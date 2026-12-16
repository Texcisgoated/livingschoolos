$ErrorActionPreference = 'Stop'
$root = 'X:\MadHatterAI'
$llama = Join-Path $root 'runtime\llama.cpp\llama-server.exe'
$model = Join-Path $root 'models\llm\Qwen3-4B-Q4_K_M.gguf'
$log = Join-Path $root 'logs\llama-qwen3-4b.log'
$err = Join-Path $root 'logs\llama-qwen3-4b.err.log'
$existing = Get-Process -Name 'llama-server' -ErrorAction SilentlyContinue
if (-not $existing) {
  $p = Start-Process $llama -ArgumentList @('-m',$model,'--host','127.0.0.1','--port','9931','-ngl','99','-c','8192','-np','1','--jinja','--reasoning','off','--flash-attn','auto') -RedirectStandardOutput $log -RedirectStandardError $err -PassThru
  Set-Content (Join-Path $root 'runtime\llama-qwen3-4b.pid') $p.Id
  Start-Sleep 8
}
$py = 'X:\MadHatterAI\environments\voiceai\Scripts\python.exe'
$wlog = Join-Path $root 'logs\gpu-worker.log'; $werr = Join-Path $root 'logs\gpu-worker.err.log'
$env:MADHATTER_TOKEN_FILE = Join-Path $root 'config\worker.token'
$wp = Start-Process $py -ArgumentList @('scripts\madhatter_gpu_worker.py') -WorkingDirectory (Get-Location) -RedirectStandardOutput $wlog -RedirectStandardError $werr -PassThru
Set-Content (Join-Path $root 'runtime\gpu-worker.pid') $wp.Id
Write-Host "GPU presentation worker started: llama=$((Get-Process -Name llama-server).Id) proxy=$($wp.Id)"
