# 뉴스반도 Windows 배포판 만들기 (Windows PowerShell에서 실행)
#
# 결과: target\dist\NewsBando-<버전>-windows-x64.zip
#   압축을 풀면 NewsBando 폴더 하나. 안의 NewsBando.exe를 실행한다.
#   Java 실행 환경·라이브러리·데이터가 들어 있다. 받는 컴퓨터에는 MySQL과 같은 접속 계정이 있어야 한다 (secret.properties가 JAR에 들어감).
#
# 필요: JDK 25 이상(jpackage 포함), Maven. 빌드하는 컴퓨터에만 필요하고, 받는 컴퓨터에는 필요 없다.
# 사용: powershell -ExecutionPolicy Bypass -File tools\dist\package-windows.ps1 [-Version 1.0.0]
param([string]$Version = "1.0.0")
$ErrorActionPreference = "Stop"

$Name = "NewsBando"
$MainClass = "com.newsbando.app.NewsBandoApp"
# jdeps로 찾은 모듈 + Gson이 쓰는 jdk.unsupported (package-mac.sh와 같게 유지)
$Modules = "java.base,java.compiler,java.desktop,java.instrument,java.management,java.naming,java.scripting,java.sql,jdk.net,jdk.unsupported"

# JDK 25 이상의 jpackage 경로를 찾는다 (JAVA_HOME 우선, 없으면 PATH).
function Find-JPackage {
    if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\jpackage.exe")) { return "$env:JAVA_HOME\bin\jpackage.exe" }
    $cmd = Get-Command jpackage -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw "JDK 25 이상(jpackage 포함)이 필요합니다. JAVA_HOME을 지정하세요."
}

# 실행 JAR(라이브러리 포함)를 만들고 jpackage 입력 폴더에 넣는다.
function Build-Jar {
    mvn -q -B clean package
    if ($LASTEXITCODE -ne 0) { throw "Maven 빌드 실패" }
    New-Item -ItemType Directory -Force -Path target\dist\input | Out-Null
    Copy-Item target\newsbando.jar target\dist\input\
}

# Java 실행 환경을 필요한 모듈만 골라 줄여 넣은 앱 폴더(NewsBando.exe 포함)를 만든다.
function New-AppImage([string]$JPackage) {
    & $JPackage --type app-image `
        --name $Name --app-version $Version `
        --input target\dist\input --main-jar newsbando.jar --main-class $MainClass `
        --add-modules $Modules `
        --jlink-options "--strip-debug --no-man-pages --no-header-files --compress=zip-6" `
        --java-options "-Xmx512m --enable-native-access=ALL-UNNAMED" `
        --dest target\dist
    if ($LASTEXITCODE -ne 0) { throw "jpackage 실패" }
}

# 앱 폴더를 zip으로 묶는다.
function New-Zip {
    $zip = "target\dist\$Name-$Version-windows-x64.zip"
    Compress-Archive -Path "target\dist\$Name" -DestinationPath $zip -Force
    Write-Host "완료: $zip"
}

Set-Location (Join-Path $PSScriptRoot "..\..")
$jp = Find-JPackage
Build-Jar
New-AppImage $jp
New-Zip
