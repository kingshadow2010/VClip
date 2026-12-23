# Run after gradlew.bat clean build windowsJar with Java 21 on PATH.
$ErrorActionPreference = "Stop"
$jar = (Resolve-Path "dist/vclip-2.1.2-windows-x64.jar").Path
$cache = if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { "$HOME/.gradle" }
$gson = (Get-ChildItem "$cache/caches/modules-2/files-2.1/com.google.code.gson/gson" -Recurse -Filter "gson-2.13.2.jar" | Select-Object -First 1).FullName
if (!$gson) { throw "Build the mod first to populate Gradle's dependency cache" }
$work = (New-Item -ItemType Directory "build/smoke-$([guid]::NewGuid())").FullName
$cp = "$jar;$gson;$work"
javac -cp $cp -d $work native/BundleSmoke.java
if ($LASTEXITCODE) { throw 'Failed to compile the smoke test' }
function Test-BundledRuntime {
    java "-Duser.home=$work" -cp $cp dev.vclip.encoder.BundleSmoke
    if ($LASTEXITCODE) { throw 'Bundled runtime failed verification' }
}
Test-BundledRuntime
# Modify only the disposable home created by this script.
$probe = (Resolve-Path "$work/.vclip/runtime/*/ffprobe.exe").Path
[IO.File]::WriteAllText($probe, 'damaged')
Test-BundledRuntime
