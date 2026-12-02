#!/usr/bin/env bash
# 뉴스반도 macOS 배포판 만들기
#
# 결과: target/dist/NewsBando-<버전>-mac-<arm64|x64>.zip
#   압축을 풀면 NewsBando.app 하나. Java 실행 환경·라이브러리·데이터가 들어 있다. 받는 컴퓨터에는 MySQL과 같은 접속 계정이 있어야 한다 (secret.properties가 JAR에 들어감).
#   이 맥과 같은 CPU(Apple Silicon이면 arm64)의 맥에서만 실행된다.
#
# 필요: JDK 25(jpackage 포함), Maven. 빌드하는 컴퓨터에만 필요하고, 받는 컴퓨터에는 필요 없다.
# 사용: tools/dist/package-mac.sh [버전]      (버전 기본값 1.0.0)
set -euo pipefail

VERSION="${1:-1.0.0}"
NAME="NewsBando"
MAIN_CLASS="com.newsbando.app.NewsBandoApp"
# jdeps로 찾은 모듈 + Gson이 쓰는 jdk.unsupported
MODULES="java.base,java.compiler,java.desktop,java.instrument,java.management,java.naming,java.scripting,java.sql,jdk.net,jdk.unsupported"

# 저장소 맨 위 폴더로 옮긴다.
go_to_root() {
    cd "$(dirname "$0")/../.."
}

# JDK 25의 jpackage를 찾는다. JAVA_HOME이 있으면 그것을, 없으면 Homebrew openjdk@25를 쓴다.
find_jdk() {
    if [[ -z "${JAVA_HOME:-}" && -d /opt/homebrew/opt/openjdk@25 ]]; then
        export JAVA_HOME=/opt/homebrew/opt/openjdk@25
    fi
    if [[ ! -x "${JAVA_HOME:-}/bin/jpackage" ]]; then
        echo "JDK 25(jpackage 포함)가 필요합니다. JAVA_HOME을 지정하세요." >&2
        exit 1
    fi
}

# 실행 JAR(라이브러리 포함)를 만들고 jpackage 입력 폴더에 넣는다.
build_jar() {
    mvn -q -B clean package
    mkdir -p target/dist/input
    cp target/newsbando.jar target/dist/input/
}

# Java 실행 환경을 필요한 모듈만 골라 줄여 넣은 .app을 만든다.
make_app() {
    "$JAVA_HOME/bin/jpackage" --type app-image \
        --name "$NAME" --app-version "$VERSION" \
        --input target/dist/input --main-jar newsbando.jar --main-class "$MAIN_CLASS" \
        --add-modules "$MODULES" \
        --jlink-options "--strip-debug --no-man-pages --no-header-files --compress=zip-6" \
        --java-options "-Xmx512m --enable-native-access=ALL-UNNAMED --add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED" \
        --dest target/dist
}

# .app을 zip으로 묶는다 (ditto: macOS 파일 속성을 지켜 묶음).
make_zip() {
    local arch zip
    arch="$(uname -m)"
    [[ "$arch" == "x86_64" ]] && arch="x64"
    zip="target/dist/${NAME}-${VERSION}-mac-${arch}.zip"
    ditto -c -k --keepParent "target/dist/${NAME}.app" "$zip"
    echo "완료: $zip ($(du -h "$zip" | cut -f1))"
}

go_to_root
find_jdk
build_jar
make_app
make_zip
