param([switch]$TestOnly)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
$sharedTools = Join-Path (Split-Path $projectRoot -Parent) 'app-timeline/.tools'
$oldJava = $env:JAVA_HOME
$oldGradle = $env:GRADLE_USER_HOME
$oldAndroid = $env:ANDROID_USER_HOME
$oldJavaOptions = $env:JAVA_TOOL_OPTIONS
Push-Location $projectRoot
try {
    if (!$env:JAVA_HOME -or !(Test-Path (Join-Path $env:JAVA_HOME 'bin/java.exe'))) {
        $java = Get-ChildItem (Join-Path $sharedTools 'java') -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
        if (!$java) { throw '需要 JDK 17 或更新版本，请通过 Android Studio 配置 JAVA_HOME。' }
        $env:JAVA_HOME = $java.FullName
    }
    if (Test-Path (Join-Path $sharedTools 'gradle-cache')) { $env:GRADLE_USER_HOME = Join-Path $sharedTools 'gradle-cache' }
    $env:ANDROID_USER_HOME = Join-Path $projectRoot '.tools/android-user'
    New-Item -ItemType Directory -Force -Path $env:ANDROID_USER_HOME | Out-Null
    $taskTmp = Join-Path $projectRoot '.tools/tmp'
    New-Item -ItemType Directory -Force -Path $taskTmp | Out-Null
    $env:JAVA_TOOL_OPTIONS = '-Djava.io.tmpdir=' + $taskTmp
    if (!(Test-Path 'local.properties')) {
        $sdkPath = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif (Test-Path (Join-Path $sharedTools 'sdk')) { Join-Path $sharedTools 'sdk' } else { $null }
        if (!$sdkPath) { throw '需要 Android SDK，请先用 Android Studio 打开项目。' }
        Set-Content -LiteralPath 'local.properties' -Value ('sdk.dir=' + $sdkPath.Replace('\','/').Replace(':','\:')) -Encoding utf8
    }
    $gradle = if (Test-Path (Join-Path $sharedTools 'gradle-8.11.1/bin/gradle.bat')) { Join-Path $sharedTools 'gradle-8.11.1/bin/gradle.bat' } else { './gradlew.bat' }
    [string[]]$tasks = if ($TestOnly) { @(':app:testDebugUnitTest') } else { @(':app:testDebugUnitTest', ':app:lintDebug', ':app:assembleDebug') }
    & $gradle --no-daemon @tasks
    if ($LASTEXITCODE -ne 0) { throw '构建或验证未通过，请查看上方错误。' }
    if (!$TestOnly) {
        New-Item -ItemType Directory -Force -Path 'dist' | Out-Null
        $metadata = Get-Content -LiteralPath 'app/build/outputs/apk/debug/output-metadata.json' -Raw | ConvertFrom-Json
        $apkOutput = 'dist/jianji-' + $metadata.elements[0].versionName + '-debug.apk'
        Copy-Item -LiteralPath 'app/build/outputs/apk/debug/app-debug.apk' -Destination $apkOutput -Force
        Get-FileHash -LiteralPath $apkOutput -Algorithm SHA256
    }
} finally {
    $env:JAVA_HOME = $oldJava
    $env:GRADLE_USER_HOME = $oldGradle
    $env:ANDROID_USER_HOME = $oldAndroid
    $env:JAVA_TOOL_OPTIONS = $oldJavaOptions
    Pop-Location
}
