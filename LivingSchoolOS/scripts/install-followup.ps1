$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
adb -s REVIEW_DEVICE install -r app/build/outputs/apk/debug/app-debug.apk
if($LASTEXITCODE -ne 0){throw 'APK installation failed. Keep existing app and data.'}
adb -s REVIEW_DEVICE shell am force-stop com.livingschool.os
adb -s REVIEW_DEVICE shell am start -n com.livingschool.os/.MainActivity
Write-Host 'Tablet updated. Updating only conversation code on the existing AI server...'
scp live-context.js emivisian@192.0.2.174:living-school-ai/backend/live-context.next.js
if($LASTEXITCODE -ne 0){throw 'Tablet updated, but backend upload failed. Personality and internet changes are not active yet.'}
scp backend/apply_conversation_patch.py emivisian@192.0.2.174:living-school-ai/backend/apply_conversation_patch.py
if($LASTEXITCODE -ne 0){throw 'Backend patch upload failed'}
ssh emivisian@192.0.2.174 'python3 ~/living-school-ai/backend/apply_conversation_patch.py'
if($LASTEXITCODE -ne 0){throw 'Backend patch failed; see output above'}
Write-Host 'Done. Test: hey robot; how are you; smile; then a second question; weather in Jeddah.'
