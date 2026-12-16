param(
    [ValidateSet('Start','Status','Pause','Resume','Repair','Collect')][string]$Action='Start',
    [string]$RunId,
    [switch]$InteractiveSsh,
    [switch]$ReviewOnly
)
$ErrorActionPreference='Stop'
$projectRoot=Split-Path $PSScriptRoot -Parent
$runner=Join-Path $projectRoot 'deploy/run_pocket_trial.py'
$manifest=Get-Content -LiteralPath (Join-Path $projectRoot 'deploy/pocket-trial-manifest.json') -Raw | ConvertFrom-Json
if((Get-FileHash -LiteralPath $runner -Algorithm SHA256).Hash.ToLowerInvariant() -ne $manifest.runner_sha256){throw 'Pocket trial runner changed after review'}
if($ReviewOnly){Write-Host 'Reviewed runner checksum verified. Ubuntu-only inference; isolated venv/cache; no backend, authentication, Cloudflare or Android changes.';exit 0}
$options=@('-o','ConnectTimeout=10','-o','ConnectionAttempts=1','-o','ServerAliveInterval=15','-o','ServerAliveCountMax=3')
if(!$InteractiveSsh){$options+=@('-o','BatchMode=yes')}
$server='emivisian@192.0.2.174'
$localState=Join-Path $projectRoot 'build/pocket-trial-current.json'
if(!$RunId){
    if($Action -eq 'Start'){$RunId='pocket-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+[guid]::NewGuid().ToString('N').Substring(0,6)}
    elseif(Test-Path -LiteralPath $localState){$RunId=(Get-Content -LiteralPath $localState -Raw | ConvertFrom-Json).run_id}
    else{throw 'Supply -RunId from the original Start output'}
}
if($RunId -notmatch '^pocket-[a-z0-9-]{6,60}$'){throw 'Invalid trial identifier'}
$remote="living-school-ai/pocket-trials/$RunId"
$absolute="/home/emivisian/$remote"
$unit="livingschool-$RunId.service"
if($Action -eq 'Start'){
    Write-Host 'Connecting to Ubuntu; live backend stays operational...'
    ssh @options $server "test ! -e $remote && mkdir -p $remote/results"
    if($LASTEXITCODE -ne 0){throw 'SSH failed or trial directory already exists. No trial started.'}
    $work=Join-Path $projectRoot "build/pocket-trials/$RunId"
    New-Item -ItemType Directory -Force $work | Out-Null
    $unitText=@"
[Unit]
Description=LivingSchoolOS isolated Pocket TTS benchmark $RunId
[Service]
Type=exec
WorkingDirectory=$absolute
ExecStart=/usr/bin/python3 -u $absolute/run_pocket_trial.py --root $absolute
Environment=CUDA_VISIBLE_DEVICES=
Environment=OMP_NUM_THREADS=2
Environment=MKL_NUM_THREADS=2
Nice=15
CPUQuota=200%
MemoryMax=4G
UMask=0077
KillMode=control-group
TimeoutStopSec=10
StandardOutput=append:$absolute/results/trial.log
StandardError=append:$absolute/results/trial.log
"@
    $unitPath=Join-Path $work $unit
    [System.IO.File]::WriteAllText($unitPath,$unitText.Replace("`r`n","`n"),(New-Object System.Text.UTF8Encoding($false)))
    scp @options $runner $unitPath "${server}:$remote/"
    if($LASTEXITCODE -ne 0){throw 'Trial upload failed; no job started'}
    $hash=$manifest.runner_sha256
    ssh @options $server "cd $remote && echo '$hash  run_pocket_trial.py' | sha256sum -c - && mkdir -p ~/.config/systemd/user && install -m 600 $unit ~/.config/systemd/user/$unit && systemctl --user daemon-reload && systemctl --user start $unit"
    if($LASTEXITCODE -ne 0){throw 'Trial could not start. No backend switch was attempted.'}
    New-Item -ItemType Directory -Force (Split-Path $localState -Parent) | Out-Null
    @{run_id=$RunId;unit=$unit} | ConvertTo-Json | Set-Content -LiteralPath $localState
    Write-Host "Started Ubuntu job: $RunId"
    Write-Host 'It continues if this PC restarts. No model or voice terms are accepted automatically.'
    Write-Host 'Check:  powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\scripts\test-pocket-tts.ps1 -Action Status'
    Write-Host 'Pause:  same command with -Action Pause (frees CPU and RAM; saves completed cases)'
    Write-Host 'Resume: same command with -Action Resume (reloads model and repeats interrupted case)'
} elseif($Action -eq 'Pause'){
    ssh @options $server "systemctl --user stop $unit"
    if($LASTEXITCODE -ne 0){throw 'Could not stop isolated trial'}
    Write-Host 'Trial stopped. Completed cases stay saved; the interrupted case restarts on Resume.'
} elseif($Action -eq 'Repair'){
    ssh @options $server "if systemctl --user is-active --quiet $unit; then exit 1; fi; test -f $remote/results/status.json"
    if($LASTEXITCODE -ne 0){throw 'Repair requires an existing stopped/failed trial; no files changed'}
    scp @options $runner "${server}:$remote/run_pocket_trial.py.new"
    if($LASTEXITCODE -ne 0){throw 'Updated runner upload failed'}
    $hash=$manifest.runner_sha256
    ssh @options $server "cd $remote && echo '$hash  run_pocket_trial.py.new' | sha256sum -c - && cp -n run_pocket_trial.py run_pocket_trial.py.before-repair && mv run_pocket_trial.py.new run_pocket_trial.py && systemctl --user reset-failed $unit && systemctl --user start $unit"
    if($LASTEXITCODE -ne 0){throw 'Trial repair/restart did not complete; inspect status'}
    Write-Host 'Verified updated runner installed in the same trial. Dependencies and completed cases are reused; live backend unchanged.'
} elseif($Action -eq 'Resume'){
    ssh @options $server "systemctl --user reset-failed $unit; systemctl --user start $unit"
    if($LASTEXITCODE -ne 0){throw 'Could not resume isolated trial'}
    Write-Host 'Trial resumed independently on Ubuntu.'
} elseif($Action -eq 'Status'){
    ssh @options $server "systemctl --user show $unit -p ActiveState -p SubState -p Result; cat $remote/results/status.json; tail -n 12 $remote/results/trial.log"
    if($LASTEXITCODE -ne 0){throw 'Could not retrieve trial status'}
} elseif($Action -eq 'Collect'){
    $destination=Join-Path $projectRoot "performance/ubuntu-pocket/$RunId"
    New-Item -ItemType Directory -Force $destination | Out-Null
    scp @options -r "${server}:$remote/results/." $destination
    if($LASTEXITCODE -ne 0){throw 'Could not collect results'}
    scp @options "${server}:$remote/assets.json" $destination
    if($LASTEXITCODE -ne 0){Write-Host 'Asset evidence not available; installation may not have reached asset verification.'}
    Write-Host "Collected reports, logs and real WAVs when available: $destination"
}
