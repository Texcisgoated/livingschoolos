$ErrorActionPreference = 'Stop'
$root = if ($env:MADHATTER_ROOT) { $env:MADHATTER_ROOT } else { 'C:\Users\Texc\Downloads\MadHatterAI' }
$llama = Join-Path $root 'runtime\llama.cpp-cuda-b13368\llama-server.exe'
$model = Join-Path $root 'models\llm\Qwen3-4B-Q4_K_M.gguf'
$log = Join-Path $root 'logs\llama-qwen3-4b.log'
$err = Join-Path $root 'logs\llama-qwen3-4b.err.log'
$py = Join-Path $root 'environments\voiceai\Scripts\python.exe'
$tokenFile = Join-Path $root 'config\worker.token'
$worker = Join-Path $PSScriptRoot 'madhatter_gpu_worker.py'
foreach ($required in @($llama, $model, $py, $tokenFile, $worker)) {
  if (-not (Test-Path -LiteralPath $required -PathType Leaf)) { throw "Required GPU worker file is missing: $required" }
}
$existing = Get-Process -Name 'llama-server' -ErrorAction SilentlyContinue
if (-not $existing) {
  $osMemory = Get-CimInstance Win32_OperatingSystem
  $freeRamGb = [math]::Round($osMemory.FreePhysicalMemory / 1MB, 1)
  if ($freeRamGb -lt 4.0) { throw "Only $freeRamGb GB RAM is free; close memory-heavy apps before starting the model." }
  $gpuBeforeMiB = $null
  try { $gpuBeforeMiB = [int]((& nvidia-smi --query-gpu=memory.used --format=csv,noheader,nounits 2>$null | Select-Object -First 1).Trim()) } catch { }
  # Bound memory growth: 1K context, quantized KV, small batches, and a 512 MiB prompt-cache cap.
  $p = Start-Process $llama -ArgumentList @('-m',$model,'--host','127.0.0.1','--port','9931','-ngl','all','-c','1024','-b','128','-ub','64','-ctk','q4_0','-ctv','q4_0','--cache-ram','512','-np','1','--jinja','--reasoning','off','--flash-attn','auto') -RedirectStandardOutput $log -RedirectStandardError $err -PassThru
  Set-Content (Join-Path $root 'runtime\llama-qwen3-4b.pid') $p.Id
  Start-Sleep 6
  $p.Refresh()
  if ($p.HasExited) { throw "llama-server exited during startup; inspect $err" }
  $p.PriorityClass = 'BelowNormal'
  $afterMemory = Get-CimInstance Win32_OperatingSystem
  $freeAfterGb = [math]::Round($afterMemory.FreePhysicalMemory / 1MB, 1)
  if ($freeAfterGb -lt 2.0) { Stop-Process -Id $p.Id -Force; throw "Model startup left only $freeAfterGb GB RAM free; stopped llama-server to protect PC responsiveness." }
  $processRamGb = [math]::Round((Get-Process -Id $p.Id).WorkingSet64 / 1GB, 2)
  Write-Host "llama-server RAM: $processRamGb GB; system RAM free: $freeAfterGb GB (context 1024, prompt cache 512 MiB)"
  if (Test-Path $err) {
    $offload = Select-String -Path @($err,$log) -Pattern 'offloaded\s+\d+/\d+\s+layers|offloaded.*CUDA|Vulkan.*offload' | Select-Object -Last 6
    if ($offload) { $offload | ForEach-Object { Write-Host $_.Line } }
  }
  $devices = & $llama --list-devices 2>&1
  $cudaDevice = $devices | Select-String 'CUDA\d+: NVIDIA GeForce RTX 5060'
  $gpuAfterMiB = $null
  try { $gpuAfterMiB = [int]((& nvidia-smi --query-gpu=memory.used --format=csv,noheader,nounits 2>$null | Select-Object -First 1).Trim()) } catch { }
  if ($cudaDevice) {
    if ($null -ne $gpuBeforeMiB -and $null -ne $gpuAfterMiB) { Write-Host "CUDA RTX 5060 detected; VRAM change since launch: $($gpuAfterMiB-$gpuBeforeMiB) MiB." }
    else { Write-Host 'CUDA RTX 5060 detected; layer count is not printed by this build.' }
  } else {
    Write-Warning 'CUDA RTX 5060 was not detected; check the CUDA runtime files and llama-server error log.'
  }
}
$wlog = Join-Path $root 'logs\gpu-worker.log'; $werr = Join-Path $root 'logs\gpu-worker.err.log'
$env:MADHATTER_TOKEN_FILE = $tokenFile
$env:MADHATTER_WORKER_BIND = '192.168.1.210'
$listening = Get-NetTCPConnection -State Listen -LocalPort 9940 -ErrorAction SilentlyContinue
if ($listening) { throw 'TCP port 9940 is already in use; refusing to launch a duplicate GPU worker.' }
$wp = Start-Process $py -ArgumentList @($worker) -WorkingDirectory (Split-Path -Parent $PSScriptRoot) -RedirectStandardOutput $wlog -RedirectStandardError $werr -PassThru
$wp.PriorityClass = 'BelowNormal'
Set-Content (Join-Path $root 'runtime\gpu-worker.pid') $wp.Id
Write-Host "GPU presentation worker started: llama=$((Get-Process -Name llama-server).Id) proxy=$($wp.Id)"
