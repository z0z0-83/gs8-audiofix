param([switch]$TestsOnly,[string]$Jdk=$env:JAVA_HOME,[string]$Sdk=$env:ANDROID_SDK_ROOT,[string]$Contract=$env:OEM_AIDL)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
function Invoke-Step([string]$tool){
 & $tool @args
 if($LASTEXITCODE){throw "Ошибка шага $tool"}
}
$w=Join-Path $PWD ("build/"+[guid]::NewGuid().ToString("N"))
foreach($d in 'test','gen','classes','dex','tmp'){[void][IO.Directory]::CreateDirectory("$w/$d")}
$javac="$Jdk/bin/javac.exe"
$java="$Jdk/bin/java.exe"
$tests=@('-encoding','UTF-8','-d',"$w/test")
$vm=@("-Djava.io.tmpdir=$w/tmp","-Duser.home=$w",'-XX:-UsePerfData')
Invoke-Step $javac @tests src/Gate.java src/LogWindow.java src/Engine.java src/Observation.java src/Diagnostics.java src/Journal.java src/PausePolicy.java tests/EngineTest.java tests/MediaTest.java tests/ApiCheck.java
Invoke-Step $java @vm -cp "$w/test" org.example.gs8.audiofix.EngineTest "$w/tmp"
Invoke-Step $java @vm -cp "$w/test" org.example.gs8.audiofix.MediaTest
& ./tests/HostTest.ps1 -Work $w -Jdk $Jdk
if($TestsOnly){return}
$bt="$Sdk/build-tools/36.0.0"
$platform="$Sdk/platforms/android-37.0"
$android="$platform/android.jar"
if(!$Contract){throw 'Для APK требуется локальный OEM_AIDL'}
$Contract=(Resolve-Path -LiteralPath $Contract).Path
foreach($type in 'ILogicCallback','ILogicInterface'){
 Invoke-Step "$bt/aidl.exe" "-I$Contract" "-o$w/gen" "$Contract\com\logic\common\aidl\$type.aidl"
}
Invoke-Step "$bt/aapt2.exe" compile --dir res -o "$w/res.zip"
Invoke-Step "$bt/aapt2.exe" link -I $android --manifest AndroidManifest.xml --java "$w/gen" -o "$w/base.apk" "$w/res.zip"
$sources=(Get-ChildItem src,"$w/gen" -Recurse -Filter *.java).FullName
Invoke-Step $javac -encoding UTF-8 -source 8 -target 8 '-Xlint:-options' -bootclasspath "$android;$bt/core-lambda-stubs.jar" -d "$w/classes" @sources
Invoke-Step "$Jdk/bin/jar.exe" --create --file "$w/app.jar" -C "$w/classes" .
Invoke-Step $java @vm -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --min-api 28 --release --lib $android --output "$w/dex" "$w/app.jar"
Invoke-Step "$Jdk/bin/jar.exe" --update --file "$w/base.apk" -C "$w/dex" classes.dex
Invoke-Step "$bt/zipalign.exe" -f 4 "$w/base.apk" "$w/unsigned.apk"
Invoke-Step "$bt/zipalign.exe" -c 4 "$w/unsigned.apk"
Invoke-Step $java @vm -cp "$w/test" ApiCheck "$platform/data/api-versions.xml" "$w/unsigned.apk"
Invoke-Step "$bt/aapt2.exe" dump badging "$w/unsigned.apk" | Select-String "^package:|^minSdkVersion|^targetSdkVersion"
Write-Output "build/$(Split-Path $w -Leaf)/unsigned.apk"
