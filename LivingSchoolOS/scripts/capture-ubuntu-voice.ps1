$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$destination=Join-Path (Get-Location) 'private/live-voice-snapshot'
New-Item -ItemType Directory -Force $destination | Out-Null
scp emivisian@192.0.2.174:living-school-ai/backend/server.js (Join-Path $destination 'server.js')
if($LASTEXITCODE -ne 0){throw 'Could not copy live server.js'}
scp emivisian@192.0.2.174:living-school-ai/backend/gateway.js (Join-Path $destination 'gateway.js')
if($LASTEXITCODE -ne 0){throw 'Could not copy live gateway.js'}
ssh emivisian@192.0.2.174 'uname -m; lscpu | head -25; free -m; python3 --version; systemctl --user is-active living-school-ai.service; systemctl --user is-active omnivoice.service; loginctl show-user emivisian -p Linger' | Set-Content (Join-Path $destination 'environment.txt') -Encoding utf8
Write-Host 'Snapshot saved. No server files or services were changed. Tell me: snapshot ready.'
