# CLAUDE.md

이 저장소에서 작업하는 AI 에이전트와 개발자를 위한 프로젝트 설명과 개발 규칙이다.

> 이 문서는 **`java-swing-mac` 브랜치** 기준이다 (macOS용 Swing 버전, 이 컴퓨터에서 작업하는 브랜치). 같은 프로그램에서 macOS 트랙패드 코드만 뺀 Windows용은 `java-swing-windows`(GitHub에만 둠), 웹 버전은 `java-web-version`, iOS 앱(React Native) + Spring Boot는 `main` 브랜치이고 규칙도 다르다 (D-041).

## 프로젝트 설명

**뉴스반도 (NewsBando) — Java Swing 버전** — 지도에서 지역을 고르면 그 지역의 뉴스 헤드라인 목록을 보여주는 PC용 Swing 프로그램. Java 과목 기말고사 대체 과제용 학습 프로젝트.

- 과제 요건: **Swing GUI + 이벤트 처리로 만든 PC 프로그램, 스레드 사용, DB 연동**. 평가: 기능 완성도, UI/UX, 코드 품질, 결과보고서, 3분 시연 영상, 스레드, DB (D-019). 언어(Java)와 꼭 넣을 기능은 **채점기준표로 정해져 있다**. 과제 공지·제출물·결과보고서 요령은 `docs/DECISION.md` 0절 (D-022)
- **이 PC의 로컬 DB에 의존** (D-024): 그 컴퓨터에 설치된 MySQL에 JDBC로 연결한다. 웹 서버·원격 DB·외부 API는 쓰지 않는다. Windows와 macOS는 배포 방식만 다르고 프로그램은 같다
- **JDBC 필수** (D-022, 채점기준표): DB 연동은 반드시 JDBC로 한다 (ORM 등으로 바꾸지 않음)
- **가볍고 빠르게** (D-022): 시작 시간·메모리·배포판 크기를 작게 유지한다

- **Java와 SQL로만** 만든다 (D-024): 최소·단순·명확한 분할·정확한 주석·명료한 이름이 절대 규칙. 프로그램 밖의 개발 도구(지도 가공·배포 스크립트)와 정보 탭 HTML은 예외
- **화면 부하는 최소, 프레임률은 최대** (D-024): 움직일 때만 그리고, 무거운 그림은 이미지로 미리 그려 붙인다
- **이 컴퓨터 안에서만** 동작: Swing 프로그램(실행 JAR) + 로컬 MySQL(`localhost`, DB `newsbando`). 접속 정보는 `secret.properties`
- Java 25 LTS, Maven(실행 JAR, maven-shade-plugin), JDBC(MySQL Connector/J), Gson, FlatLaf. 배포판은 jpackage(`tools/dist/`)
- 화면: **3D 지도** (D-028, D-030, D-031). 라이브러리 없이 순수 Java 렌더러(`map.Terrain`·`Camera`·`TerrainRenderer`)로 고도 지형 메시를 그리고, GeoJSON 지역(메르카토르 투영)은 프레임마다 모형 위로 투영해 화면 해상도로 그린다. 모형은 시작할 때 한 번 만들고 카메라만 움직인다(D-036). 고도는 NOAA ETOPO 2022(CC0)를 `tools/map/TerrainBuilder.java`로 다듬은 `resources/data/map/terrain.bin`. 조작은 Google Maps식: Shift+드래그·Shift+화살표로 기울이기(최대 60°)·회전, 휠 위로 = 확대(D-029). 모형은 고정된 덩어리 하나: 동고서저의 큰 흐름만 30배 과장, 해안에서 둥글게 솟고 섬은 둥근 언덕, 독도 포함(D-034). macOS 트랙패드 조작은 `java-swing-mac` 브랜치에만 있다(D-034). 색·테마·레이아웃은 사용자 요청에 따라 다시 구성할 수 있게 한다
- 스레드: `StartupWorker`(시작 불러오기 + 진행 막대), `NewsSearchWorker`(뉴스 조회·검색), 둘 다 `SwingWorker`
- **외부 API를 기본으로 부르지 않음**: 뉴스는 피드 파일, LLM 기본값은 로컬. DB·LLM은 연결 설정 창으로 꽂는 플러그 형태로 바꿀 예정 (D-028, 주소 자유·기본 localhost)
- **외부 데이터는 뉴스 헤드라인뿐**: 별도 폴더(`external-data/news/`, 예정)에 두고 외부 데이터임을 문서·화면에 표시한다 (D-028)
- DB: 테이블 14개(ERD `docs/erd.png`). `src/main/resources/db/schema.sql`(테이블) + `data.sql`(시드: 헤드라인 2,310건 등)이 원본이고, 처음 연결할 때 `Database.install()`이 넣는다. 화면은 DB에서 조회만 한다
- 뉴스 데이터: 대부분 지어낸 문장 + 가상 언론사, 일부 실제 기사 제목 + 실제 언론사
- 로컬 LLM(이 Mac의 llama-server + Qwen3-4B, localhost)으로 지역 뉴스를 한 문장으로 요약해 DB에 저장 (D-026, 구현 예정)
- **셋업 데이터는 내장, 인스턴스 데이터는 DB, 테이블 14개 모두 기능에 쓰기, 시연은 사용자 Mac** (D-026, 구현 예정): 헤드라인 관리(추가·수정·삭제)와 요약 저장은 DB에 쓴다
- **뉴스 출처는 API를 상정하고 같은 모양의 JSON 피드 파일로 대신함** (D-027, 구현 예정): 프로그램의 "뉴스 가져오기"가 피드를 읽어 DB에 넣는다. 헤드라인마다 출처(`data_source`)를 남긴다
- 지역: 시·도 → 시·군·구 → (특례시만) 일반구, 북한은 단일 지역

자세한 내용은 아래 문서가 기준이다.

| 문서 | 내용 |
|---|---|
| [docs/DECISION.md](docs/DECISION.md) | **현재 유효한 결정**, 미결정 항목 |
| [docs/DECISION_LOG.md](docs/DECISION_LOG.md) | 과거 결정과 변경 이유 (추가만 함) |
| [docs/DATA_SOURCE.md](docs/DATA_SOURCE.md) | **모든 외부 자료**(지도·고도·뉴스·LLM·라이브러리·참고 문서)의 출처·라이선스, 지도 가공 방법 |
| [README.md](README.md) | 실행 방법, 디렉토리 구조 |

## ⚠️ 현재 단계

- 지도 데이터(트랙 1)는 완료. 웹 버전의 지도 동작을 Swing으로 옮겼고 (D-019), 3D 지도로 바꿨다 (D-031). 높이 과장·기울기·조작 감도 등은 데모를 보며 조정한다 (`docs/DECISION.md` 10절). 색·선 스타일은 사용자의 참고 이미지를 받은 뒤 맞춘다.
- **함부로 코드를 짜지 않는다.** 사용자가 특정 작업을 명시적으로 요청한 경우에만 코드를 작성·수정한다.
  - "어떻게 만들지", "설계해 줘" 같은 요청은 코드가 아니라 문서·설명으로 답한다.
  - 코드가 필요해 보이면 먼저 사용자에게 묻는다.
- `docs/DECISION.md`의 **미결정 항목**에 걸린 기능은 결정 전까지 구현하지 않는다.
- Java 패키지는 기능별 `app`·`db`·`region`·`map`·`news`·`info` (`docs/DECISION.md` 6절). 데이터를 고치면 `data.sql`을 고치고 DB에 다시 설치한다 (`docs/DECISION.md` 5절).
- 지도 데이터는 화면 단계마다 단순화 비율이 다르다. 한 화면에는 한 단계의 레이어만 그린다 (경계가 조금씩 어긋나므로).
- GeoJSON 바깥 고리는 시계 방향으로 만든다 (`smooth_topojson.py`가 맞춤, 웹 버전 d3-geo용). Swing 버전은 짝홀 규칙으로 채워 방향과 상관없다.
- 경계선은 TopoJSON arc 단위로 둥글게 다듬는다. 지역마다 따로 다듬으면 이웃 사이에 틈이 생긴다.

## 개발 규칙

### 1. 결정은 사용자가 한다

- "결정해야 할 사항"(버전, 라이브러리, 스키마, 데이터 형식, 구조, 화면 동작 등)은 반드시 사용자 확인 후 진행한다. 임의로 정하지 않는다.
- 작업 전에 `docs/DECISION.md`를 먼저 읽는다. 요청이 문서와 충돌하거나 결정되지 않은 내용에 기대면, 진행하지 말고 충돌 내용과 선택지·추천안을 제시해 묻는다.
- 결정이 확정되면 두 문서를 함께 갱신한다.
  - `docs/DECISION.md`: 현재 상태로 고친다 (현재 결정만 남긴다).
  - `docs/DECISION_LOG.md`: 새 ID(D-00N)로 항목을 **추가**한다. 기존 항목은 고치지 않는다.

### 2. 코드 작성 원칙 (사용자가 요청한 경우)

- **코드는 최소한으로, 가장 단순하게, 필요한 것만** 만든다. 당장 쓰지 않는 추상화·설정·라이브러리·파일을 미리 넣지 않는다.
- **Java 파일은 모두 기능별로** 나눈다: `src/main/java/com/newsbando/<기능>/` (계층별 controller/service/dao로 나누지 않는다)
- **Java 외의 파일은 종류별로** 나눈다: `resources/data/map/`, `resources/db/`, `resources/info/`
- **모든 메소드(함수)에 설명 주석을 단다.** Java는 Javadoc, JavaScript는 JSDoc, 스크립트도 같다.
- Swing 화면은 화면 스레드(EDT)에서만 고친다. DB·파일 같은 오래 걸리는 일은 `SwingWorker`로 백그라운드에서 한다.
- DB 연결은 조회마다 새로 연다 (스레드끼리 `Connection`을 같이 쓰지 않음). SQL 값은 `PreparedStatement`로 넘긴다.
- 외부 API를 부르지 않는다. 라이브러리는 무료·오픈소스만 쓰고 Maven으로 받아 실행 JAR에 묶는다.
- 서버가 필요한 구성, JDBC를 감추는 라이브러리, 무거운 라이브러리를 넣지 않는다. OS별로 다르게 동작하는 코드를 넣지 않는다 (OS 차이는 `tools/dist/` 배포 스크립트에만). 예외: 이 브랜치(`java-swing-mac`)의 macOS 트랙패드 조작(`map.TrackpadGestures`, D-034) 기능을 더할 때 시작 시간·메모리·배포판 크기에 주는 영향을 함께 본다 (D-022)
- 지역 코드(`code`)는 GeoJSON, DB(`region`), `tools/map/regions.csv`에서 모두 같은 값을 쓴다.
- 비밀 값이 생기면 `src/main/resources/secret.properties`에만 둔다 (`.gitignore` 대상). 절대 커밋하지 않는다. (지금은 MySQL 접속 정보. 예시는 `secret.properties.example`)
- 변경 후 빌드(`mvn clean package`)해서 확인한다.

### 3. 저작권·법률 준수

- 모든 작업은 저작권·법률에 근거한 범위 안에서 한다.
- 지어낸 헤드라인은 언론사 이름을 가상으로 만들고 "(가상)"을 붙인다. 실제 기사 제목은 실제 언론사·게재일을 출처로 화면에 보이고 기사 링크는 화면에 넣지 않는다 (D-018). 샘플 데이터임은 정보 탭 "데이터 출처"에 표시한다 (D-039: 창 아래쪽 문구는 지도 출처만). 크롤링하지 않는다.
- **모든 외부 자료(데이터·모델·라이브러리·참고 문서)는 출처를 밝혀 `docs/DATA_SOURCE.md`에 기록한다** (D-028). 출처를 확인하지 못한 자료는 근거로 쓰지 않는다.
- 지도 데이터 출처(admdongkor·SGIS, CC BY 4.0 + 공공누리 1유형)를 보고서와 화면 하단에 반드시 표기한다. 문구는 `docs/DATA_SOURCE.md`.
- 위키백과 문장, 언론사 로고 등 제3자 저작물·상표를 허락 없이 쓰지 않는다.

### 4. 정치 중립

- 특정 정치색을 드러내지 않는다. 문구·샘플 헤드라인·LLM 요약 지시문·정렬 모두 해당된다.

### 5. Git

- 커밋·푸시는 사용자가 요청할 때만 한다.
- 작업은 이 컴퓨터의 `java-swing-mac`에서 한다. `java-swing-windows`는 GitHub에만 있고(커밋 `af31083`에서 멈춤), 사용자가 요청할 때 공통 변경을 옮긴다. 옮길 때는 macOS 전용 부분(`TrackpadGestures.java`, `MapPanel`의 트랙패드 연결, `pom.xml`의 add-exports와 source/target, `package-mac.sh`의 실행 옵션, README의 트랙패드 줄)을 빼고 옮긴다 (D-041)
- 커밋 메시지는 영어로 쓴다.
- 원격: `https://github.com/ZYONGE/news-bando` (비공개). 공개 범위가 정해지기 전까지 공개로 바꾸지 않는다.

### 6. 문서

- 문서는 한국어로 쓴다.
- 결정·제약이 바뀌면 README의 관련 부분(기술 스택, 실행 방법)도 함께 맞춘다.

## 명령어

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@25      # 빌드·실행은 JDK 25 기준
mvn clean package                                   # target/newsbando.jar 생성 (라이브러리 포함)
"$JAVA_HOME/bin/java" -jar target/newsbando.jar     # 프로그램 실행 (로컬 MySQL과 secret.properties 필요). 기본 java(17)로는 안 됨
tools/dist/package-mac.sh [버전]                    # macOS 배포판 zip (target/dist/, Java 실행 환경 포함)
tools/map/build-map-data.sh                         # 지도 GeoJSON 다시 만들기 (원본은 tools/map/source/, L0_SIMPLIFY~L3_SIMPLIFY로 단계별 비율 조정)
python3 -I tools/map/make_regions_csv.py            # tools/map/regions.csv 다시 만들기 (지도 도구용)
java tools/map/TerrainBuilder.java                  # 3D 지형 고도 terrain.bin 다시 만들기 (원본 ETOPO 타일은 tools/map/source/, Java 25)
```

## 로컬 환경 메모

- **JDK**: 이 Mac의 기본 `java`는 Homebrew OpenJDK 17이다. Homebrew로 openjdk@21, openjdk@25, openjdk 27(Maven 의존성)도 설치되어 있다. 이 프로젝트는 Java 25로 빌드·실행한다 (D-023).
- **Maven 3.10.2**: Homebrew로 설치함 (2026-11-24). 빌드할 때 `JAVA_HOME=/opt/homebrew/opt/openjdk@25`를 지정한다 (`tools/dist/package-mac.sh`는 자동으로 씀).
- **DB**: Homebrew MySQL(`brew services`로 실행 중), DB `newsbando`, 사용자 `newsbando`(그 DB에만 모든 권한). 접속 정보는 `src/main/resources/secret.properties` (비밀번호에 한글이 있어 UTF-8로 읽는다)
  - Claude가 mysql 클라이언트로 확인할 때는 비밀번호를 명령줄에 넣지 말고 scratchpad의 임시 옵션 파일(`--defaults-file`, 권한 600)을 쓰고, 끝나면 지운다.
  - 예전 H2 파일 `~/.newsbando/`는 더 쓰지 않는다.
- **Node.js 24**: mapshaper를 `npx -y mapshaper@0.8.7`로 실행한다 (전역 설치 안 함).
- **지도 원본 데이터**: `tools/map/source/`에 받아 둔다 (약 48MB, `.gitignore` 대상). 받는 주소는 `docs/DATA_SOURCE.md`.
