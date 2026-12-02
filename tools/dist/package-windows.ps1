# 뉴스반도 Windows 배포판 만들기 (Windows PowerShell에서 실행)
#
# 결과 (target\dist\):
#   NewsBando-<버전>-windows-x64.zip  압축을 풀면 NewsBando 폴더 하나. 안의 NewsBando.exe를 실행한다.
#   NewsBando-<버전>.exe              설치 파일. 현재 사용자에게 설치하고(관리자 권한 없음) 시작 메뉴·바탕화면 바로가기를 만든다.
#   둘 다 Java 실행 환경·라이브러리·데이터·한반도 아이콘이 들어 있다. 받는 컴퓨터에는 MySQL과 같은 접속 계정이 있어야 한다 (secret.properties가 JAR에 들어감).
#
# 필요: JDK 25(jpackage 포함), Maven, 설치 파일용 WiX Toolset 3.14. 빌드하는 컴퓨터에만 필요하고, 받는 컴퓨터에는 필요 없다.
# 사용: powershell -ExecutionPolicy Bypass -File tools\dist\package-windows.ps1 [-Version 1.0.0]
param([string]$Version = "1.0.0")
$ErrorActionPreference = "Stop"

$Name = "NewsBando"
$MainClass = "com.newsbando.app.NewsBandoApp"
# jdeps로 찾은 모듈 + Gson이 쓰는 jdk.unsupported (package-mac.sh와 같게 유지)
$Modules = "java.base,java.compiler,java.desktop,java.instrument,java.management,java.naming,java.scripting,java.sql,jdk.net,jdk.unsupported"
# 설치 파일을 새 버전으로 다시 설치할 때 이전 버전을 바꿔 끼우도록 버전마다 같게 둔다 (바꾸지 않음).
$UpgradeUuid = "6f1c2a8e-4b7d-4e3a-9c51-2d8b0f7a3e19"

# JDK 25의 bin 폴더를 찾는다 (JAVA_HOME 우선, 없으면 PATH의 jpackage).
function Find-JdkBin {
    if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\jpackage.exe")) { return "$env:JAVA_HOME\bin" }
    $cmd = Get-Command jpackage -ErrorAction SilentlyContinue
    if ($cmd) { return Split-Path $cmd.Source }
    throw "JDK 25(jpackage 포함)가 필요합니다. JAVA_HOME을 지정하세요."
}

# 실행 JAR(라이브러리 포함)를 만들고 jpackage 입력 폴더에 넣는다.
function Build-Jar {
    mvn -q -B clean package
    if ($LASTEXITCODE -ne 0) { throw "Maven 빌드 실패" }
    New-Item -ItemType Directory -Force -Path target\dist\input | Out-Null
    Copy-Item target\newsbando.jar target\dist\input\
}

# 창 아이콘과 같은 한반도 그림(AppIcon)으로 앱 아이콘(.ico)을 만든다 (tools\dist\IconBuilder.java).
function New-Icon([string]$JdkBin) {
    & "$JdkBin\java.exe" -cp target\newsbando.jar tools\dist\IconBuilder.java target\dist\newsbando.ico
    if ($LASTEXITCODE -ne 0) { throw "아이콘 만들기 실패" }
}

# Java 실행 환경을 필요한 모듈만 골라 줄여 넣은 앱 폴더(NewsBando.exe 포함)를 만든다.
function New-AppImage([string]$JdkBin) {
    & "$JdkBin\jpackage.exe" --type app-image `
        --name $Name --app-version $Version `
        --input target\dist\input --main-jar newsbando.jar --main-class $MainClass `
        --icon target\dist\newsbando.ico `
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

# 앱 폴더로 설치 파일(.exe)을 만든다 (WiX Toolset 필요).
# tools\wix\에 WiX 공식 zip(wix314-binaries.zip)을 풀어 두었으면 그것을 쓴다 (설치·관리자 권한 없이).
function New-Installer([string]$JdkBin) {
    if (Test-Path tools\wix\candle.exe) { $env:PATH = "$(Resolve-Path tools\wix);$env:PATH" }
    & "$JdkBin\jpackage.exe" --type exe `
        --name $Name --app-version $Version `
        --app-image "target\dist\$Name" `
        --icon target\dist\newsbando.ico `
        --win-per-user-install --win-dir-chooser --win-menu --win-menu-group $Name --win-shortcut `
        --win-upgrade-uuid $UpgradeUuid `
        --dest target\dist
    if ($LASTEXITCODE -ne 0) { throw "설치 파일 만들기 실패 (WiX Toolset 3.14가 설치되어 있는지 확인하세요)" }
    Write-Host "완료: target\dist\$Name-$Version.exe"
}

Set-Location (Join-Path $PSScriptRoot "..\..")
$jdk = Find-JdkBin
Build-Jar
New-Icon $jdk
New-AppImage $jdk
New-Zip
New-Installer $jdk
