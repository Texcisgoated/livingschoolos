param([ValidateSet('build','install','launch','screenshot','logs','specs','all')][string]$Action='all')
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent; Set-Location $root
$adb=Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'; $serial='REVIEW_DEVICE'
$env:JAVA_HOME=(Join-Path $root 'tools\jdk17\jdk-17.0.21.1+2'); $env:GRADLE_USER_HOME=(Join-Path $root '.gradle')
function Invoke-Adb([string[]]$Args){ if(!(Test-Path $adb)){throw "adb not found: $adb"}; & $adb '-s' $serial @Args; if($LASTEXITCODE -ne 0){throw "adb failed ($LASTEXITCODE)"} }
function Build-App { & (Join-Path $root 'tools\gradle\gradle-8.13\bin\gradle.bat') ':app:assembleDebug' '--no-daemon'; if($LASTEXITCODE -ne 0){throw 'Gradle build failed'} }
switch($Action){
  'build' { Build-App }
  'specs' { Invoke-Adb @('get-state'); Invoke-Adb @('shell','getprop','ro.product.model'); Invoke-Adb @('shell','getprop','ro.build.version.release'); Invoke-Adb @('shell','wm','size'); Invoke-Adb @('shell','wm','density') }
  'install' { Build-App; Invoke-Adb @('install','-r',(Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk')) }
  'launch' { Invoke-Adb @('shell','am','force-stop','com.livingschool.os'); Invoke-Adb @('shell','monkey','-p','com.livingschool.os','1') }
  'screenshot' { New-Item -ItemType Directory -Force (Join-Path $root 'screenshots\device') | Out-Null; Invoke-Adb @('exec-out','screencap','-p') | Set-Content -Encoding Byte (Join-Path $root 'screenshots\device\latest.png') }
  'logs' { New-Item -ItemType Directory -Force (Join-Path $root 'diagnostics') | Out-Null; Invoke-Adb @('logcat','-c'); Invoke-Adb @('logcat','-d','-v','threadtime','-s','LivingSchoolOS','AndroidRuntime') | Set-Content (Join-Path $root 'diagnostics\logcat.txt') }
  'all' { Build-App; Invoke-Adb @('install','-r',(Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk')); Invoke-Adb @('shell','am','force-stop','com.livingschool.os'); Invoke-Adb @('shell','monkey','-p','com.livingschool.os','1') }
}
