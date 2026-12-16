$ErrorActionPreference='Stop'
$projectRoot=Split-Path $PSScriptRoot -Parent
Set-Location $projectRoot
$env:GRADLE_USER_HOME=Join-Path $projectRoot '.gradle'
$env:ANDROID_USER_HOME=Join-Path $projectRoot '.android'
$java=Join-Path $projectRoot 'tools/jdk17/jdk-17.0.21.1+2/bin/java.exe'
$javac=Join-Path $projectRoot 'tools/jdk17/jdk-17.0.21.1+2/bin/javac.exe'
$gradleArgs=@('-Xmx2048m','-Dorg.gradle.internal.instrumentation.agent=false','-Dorg.gradle.jvmargs=-Xmx2048m','-Dfile.encoding=UTF-8','-Duser.country=US','-Duser.language=en','-Duser.variant=','-cp','tools/gradle/gradle-8.13/lib/gradle-gradle-cli-main-8.13.jar','org.gradle.launcher.GradleMain')
& $java @gradleArgs ':app:processDebugResources' '--offline' '--no-daemon'
if($LASTEXITCODE -ne 0){throw 'Debug resource build failed'}
$sdkLine=Get-Content local.properties | Where-Object {$_ -like 'sdk.dir=*'}
$sdkRoot=$sdkLine.Substring(8)
$jars=Get-ChildItem .gradle/caches -Recurse -Filter '*.jar' | ForEach-Object FullName
$cp=(@((Join-Path $sdkRoot 'platforms/android-35/android.jar'),'app/build/intermediates/compile_and_runtime_not_namespaced_r_class_jar/debug/processDebugResources/R.jar')+$jars)-join ';'
$output='app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes'
New-Item -ItemType Directory -Force $output,build/source-check | Out-Null
$sources=Get-ChildItem app/src/main/java -Recurse -Filter '*.java' | ForEach-Object {'"'+$_.FullName.Replace('\','/')+'"'}
$compilerArgs=@('-encoding','UTF-8','-source','8','-target','8','-d',$output,'-classpath',('"'+$cp.Replace('\','/')+'"'))+$sources+@('app/build/generated/source/buildConfig/debug/com/livingschool/os/BuildConfig.java')
Set-Content build/source-check/javac.args $compilerArgs -Encoding utf8
& $javac '@build/source-check/javac.args'
if($LASTEXITCODE -ne 0){throw 'Java compilation failed'}
& $java @gradleArgs ':app:assembleDebug' '-x' ':app:compileDebugJavaWithJavac' '--offline' '--no-daemon'
if($LASTEXITCODE -ne 0){throw 'Debug packaging failed'}
