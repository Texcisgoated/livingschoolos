param(
    [switch]$ReviewOnly,
    [switch]$PackageOnly,
    [switch]$InteractiveSsh,
    [ValidateRange(1,20)][double]$MaxFirstAudioSeconds=5,
    [ValidateRange(1024,65535)][int]$BackendPort=8765,
    [string]$RollbackRun
)
$ErrorActionPreference='Stop'
$projectRoot=Split-Path $PSScriptRoot -Parent
Set-Location $projectRoot
$serverTarget='emivisian@192.0.2.174'
$connectionOptions=@('-o','ConnectTimeout=10','-o','ConnectionAttempts=1','-o','ServerAliveInterval=15','-o','ServerAliveCountMax=3')
if(!$InteractiveSsh){$connectionOptions+=@('-o','BatchMode=yes')}
if($RollbackRun){
    if($RollbackRun -notmatch '^[a-z0-9-]{6,70}$'){throw 'Invalid rollback identifier'}
    ssh @connectionOptions $serverTarget "python3 living-school-ai/voice-upgrades/$RollbackRun/deploy/run_voice_upgrade.py --rollback $RollbackRun --backend-port $BackendPort"
    if($LASTEXITCODE -ne 0){throw 'Rollback did not complete; keep the output for review'}
    Write-Host 'Rollback completed and backend health checked.'
    exit 0
}
$manifestPath=Join-Path $projectRoot 'deploy/voice-upgrade-manifest.json'
$manifest=Get-Content -LiteralPath $manifestPath -Raw | ConvertFrom-Json
foreach($entry in $manifest.payload.PSObject.Properties){
    $file=Join-Path $projectRoot $entry.Name
    $actual=(Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash.ToLowerInvariant()
    if($actual -ne $entry.Value){throw "Reviewed file changed: $($entry.Name). Re-review before deployment."}
}
Write-Host "Verified $(@($manifest.payload.PSObject.Properties).Count) reviewed payload files."
if($ReviewOnly){Write-Host 'Review completed. No SSH, downloads, inference or server changes were performed.';exit 0}
$runId='commentator-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+([guid]::NewGuid().ToString('N').Substring(0,6))
$work=Join-Path $projectRoot "build/voice-deploy/$runId"
$stage=Join-Path $work 'payload'
New-Item -ItemType Directory -Force $stage | Out-Null
foreach($entry in $manifest.payload.PSObject.Properties){
    $destination=Join-Path $stage $entry.Name
    New-Item -ItemType Directory -Force (Split-Path $destination -Parent) | Out-Null
    Copy-Item -LiteralPath (Join-Path $projectRoot $entry.Name) -Destination $destination
}
Copy-Item -LiteralPath $manifestPath -Destination (Join-Path $stage 'deploy/voice-upgrade-manifest.json')
. (Join-Path $PSScriptRoot 'New-VoicePayload.ps1')
$archive=Join-Path $work 'payload.zip'
New-VoicePayloadArchive -PayloadDirectory $stage -ArchivePath $archive
$zip=[System.IO.Compression.ZipFile]::OpenRead($archive)
try {
    foreach($entry in $zip.Entries){if($entry.FullName.Contains('\')){throw 'Windows path separator found in payload ZIP'}}
    foreach($item in $manifest.payload.PSObject.Properties){
        $entry=$zip.GetEntry($item.Name)
        if($null -eq $entry){throw "Missing archive entry: $($item.Name)"}
        $content=$entry.Open();$hasher=[System.Security.Cryptography.SHA256]::Create()
        try{$actual=([System.BitConverter]::ToString($hasher.ComputeHash($content))).Replace('-','').ToLowerInvariant()}
        finally{$content.Dispose();$hasher.Dispose()}
        if($actual -ne $item.Value){throw "Archive checksum mismatch: $($item.Name)"}
    }
} finally {$zip.Dispose()}
Write-Host "Validated portable ZIP entries and checksums: $archive"
if($PackageOnly){Write-Host 'Package test complete. No SSH or server changes were performed.';exit 0}
Write-Host 'Connecting to Ubuntu (10-second connection timeout)...'
$remoteUpload="living-school-ai/voice-upload-$runId"
ssh @connectionOptions $serverTarget "mkdir -p $remoteUpload"
if($LASTEXITCODE -ne 0){throw 'Ubuntu SSH connection or key authentication failed. No installer started. If your SSH uses a password, rerun with -InteractiveSsh to show the login prompt.'}
scp @connectionOptions $archive "${serverTarget}:$remoteUpload/payload.zip"
if($LASTEXITCODE -ne 0){throw 'Deployment archive upload failed'}
scp @connectionOptions (Join-Path $projectRoot 'deploy/run_voice_upgrade.py') "${serverTarget}:$remoteUpload/run_voice_upgrade.py"
if($LASTEXITCODE -ne 0){throw 'Deployment runner upload failed'}
$budget=$MaxFirstAudioSeconds.ToString([System.Globalization.CultureInfo]::InvariantCulture)
Write-Host 'Ubuntu will now install CPU-only packages and generate real samples. Benchmarks may take a while; the current backend stays running until the guarded switch.'
ssh @connectionOptions $serverTarget "python3 $remoteUpload/run_voice_upgrade.py --archive $remoteUpload/payload.zip --run-id $runId --budget $budget --backend-port $BackendPort"
$deployExit=$LASTEXITCODE
$resultsRoot=Join-Path $projectRoot 'performance/ubuntu-commentator'
New-Item -ItemType Directory -Force $resultsRoot | Out-Null
ssh @connectionOptions $serverTarget "test -d living-school-ai/voice-upgrades/$runId/results"
if($LASTEXITCODE -eq 0){
    scp @connectionOptions -r "${serverTarget}:living-school-ai/voice-upgrades/$runId/results" (Join-Path $resultsRoot $runId)
    if($LASTEXITCODE -ne 0){Write-Host "Results exist on Ubuntu but could not be copied: living-school-ai/voice-upgrades/$runId/results"}
}else{
    Write-Host 'No results directory is available. The runner may have stopped before benchmark/report creation.'
}
if($deployExit -ne 0){throw "Deployment did not complete (run $runId). Check the copied report/log; no successful deployment is being claimed."}
Write-Host "Completed run: $runId"
Write-Host "Actual report and playable WAV samples: performance/ubuntu-commentator/$runId"
Write-Host "Rollback: powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\scripts\deploy-commentator.ps1 -RollbackRun $runId"
