param(
    [ValidateSet('Start','Status','Retry','Collect','Rollback')][string]$Action='Start',
    [string]$RunId,
    [switch]$InteractiveSsh,
    [switch]$ReviewOnly
)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$manifestPath=Join-Path $root 'deploy/pocket-integration-manifest.json'
$manifest=Get-Content -LiteralPath $manifestPath -Raw | ConvertFrom-Json
foreach($entry in $manifest.files.PSObject.Properties){
    $source=Join-Path $root $manifest.sources.($entry.Name)
    if((Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash.ToLowerInvariant() -ne $entry.Value){throw "Integration payload changed: $($entry.Name)"}
}
if($ReviewOnly){Write-Host 'Integration checksums verified. No inference, network access or server changes performed.';exit 0}
if(!$RunId){$RunId=(Get-Content -LiteralPath (Join-Path $root 'build/pocket-trial-current.json') -Raw | ConvertFrom-Json).run_id}
if($RunId -notmatch '^pocket-[a-z0-9-]{6,60}$'){throw 'Invalid trial identifier'}
$server='emivisian@192.0.2.174'
$options=@('-o','ConnectTimeout=10','-o','ConnectionAttempts=1','-o','ServerAliveInterval=15','-o','ServerAliveCountMax=3')
if(!$InteractiveSsh){$options+=@('-o','BatchMode=yes')}
$remote="living-school-ai/pocket-trials/$RunId/integration"
$job="living-school-activate-$RunId"
if($Action -eq 'Start'){
    ssh @options $server "test ! -e $remote && mkdir -p $remote"
    if($LASTEXITCODE -ne 0){throw 'SSH failed or integration already exists; use -Action Status'}
    foreach($entry in $manifest.sources.PSObject.Properties){
        scp @options (Join-Path $root $entry.Value) "${server}:$remote/$($entry.Name)"
        if($LASTEXITCODE -ne 0){throw 'Integration upload failed; no activation started'}
    }
    scp @options $manifestPath "${server}:$remote/pocket-integration-manifest.json"
    if($LASTEXITCODE -ne 0){throw 'Manifest upload failed'}
    $checksumPath=Join-Path $root "build/pocket-trials/$RunId/integration.sha256"
    New-Item -ItemType Directory -Force (Split-Path $checksumPath -Parent) | Out-Null
    $lines=@($manifest.files.PSObject.Properties | ForEach-Object { "$($_.Value)  $($_.Name)" })
    [System.IO.File]::WriteAllText($checksumPath,($lines -join "`n")+"`n",(New-Object System.Text.UTF8Encoding($false)))
    scp @options $checksumPath "${server}:$remote/payload.sha256"
    if($LASTEXITCODE -ne 0){throw 'Checksum upload failed'}
    ssh @options $server "cd $remote && sha256sum -c payload.sha256 && systemd-run --user --unit=$job --property=Type=exec --property=WorkingDirectory=/home/emivisian/$remote --property=StandardOutput=append:/home/emivisian/$remote/activation.log --property=StandardError=append:/home/emivisian/$remote/activation.log /usr/bin/python3 -u /home/emivisian/$remote/install_pocket_voice.py --trial $RunId"
    if($LASTEXITCODE -ne 0){throw 'Activation job could not start'}
    Write-Host 'Ubuntu activation job queued. It waits for benchmarks, checks real audio/latency, then activates Pocket only if the gates pass.'
    Write-Host 'PC may disconnect. Check with this script -Action Status. If checks fail, Piper stays active or previous configuration is restored.'
} elseif($Action -eq 'Retry'){
    ssh @options $server "test ! -f $remote/activation.json && systemctl --user restart $job.service"
    if($LASTEXITCODE -ne 0){throw 'Retry requires the existing waiting job to have failed before activation. Inspect -Action Status.'}
    Write-Host 'Existing activation job restarted; it waits for the repaired benchmark and retains all checks.'
} elseif($Action -eq 'Status'){
    ssh @options $server "systemctl --user show $job.service -p ActiveState -p SubState -p Result; tail -n 20 $remote/activation.log; if test -f $remote/activation.json; then cat $remote/activation.json; fi"
    if($LASTEXITCODE -ne 0){throw 'Could not read activation status'}
} elseif($Action -eq 'Rollback'){
    ssh @options $server "python3 $remote/install_pocket_voice.py --trial $RunId --rollback"
    if($LASTEXITCODE -ne 0){throw 'Rollback did not complete; inspect output'}
} elseif($Action -eq 'Collect'){
    $destination=Join-Path $root "performance/ubuntu-pocket/$RunId/integration"
    New-Item -ItemType Directory -Force $destination | Out-Null
    scp @options -r "${server}:$remote/." $destination
    if($LASTEXITCODE -ne 0){throw 'Could not collect activation report and audio'}
    Write-Host "Collected activation evidence and samples: $destination"
}
