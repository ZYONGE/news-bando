# 뉴스반도 (NewsBando) — Java Swing 버전

지도에서 지역을 고르면 그 지역의 뉴스 헤드라인 목록을 보여주는 PC용 Swing 프로그램 (내장 DB H2 사용, 설치 없이 실행, Java 과목 기말고사 대체 과제)

- **완전 독립 프로그램**: 서버 없이 그 컴퓨터 안에서만 동작합니다. Windows와 macOS는 배포 방식만 다르고 프로그램은 같습니다.
- **JDBC로 DB 연동**: 프로그램 안에서 도는 내장 DB(H2)에 JDBC로 연결합니다.
- **가볍고 빠르게**: 꼭 필요한 라이브러리만 쓰고, 오래 걸리는 일은 백그라운드 스레드에서 합니다.

> 이 README는 `java-swing-version` 브랜치 기준입니다. 웹 버전(Tomcat + 서블릿 + D3)은 `java-web-version`, iOS 앱 버전은 `main` 브랜치에 있습니다.

## 목차

- [기술 스택](#기술-스택)
- [기능](#기능)
- [필수 요구사항 대응표](#필수-요구사항-대응표)
- [ERD](#erd)
- [디렉토리 구조](#디렉토리-구조)
- [How to Run](#how-to-run)
- [헤드라인 넣기](#헤드라인-넣기)
- [지도 데이터 다시 만들기](#지도-데이터-다시-만들기)
- [데이터 출처와 원칙](#데이터-출처와-원칙)
- [License](#license)
- [Author](#author)

## 기술 스택

| 영역 | 기술 |
| --- | --- |
| 언어 | Java 25 LTS |
| 화면 | Swing + Java2D, FlatLaf (테마) |
| DB | H2 2.5 (프로그램 안에서 도는 내장 파일 DB) + JDBC |
| 지도 파일 읽기 | Gson (GeoJSON) |
| 빌드 | Maven, 실행 JAR 하나 (maven-shade-plugin) |
| 배포 | jpackage (Java 실행 환경을 함께 묶은 앱, zip) |
| 지도 데이터 가공 | mapshaper, Python 스크립트 |

빌드와 실행은 모두 **JDK 25**(Java 25 LTS)로 합니다.

결정 사항과 미결정 항목은 [docs/DECISION.md](docs/DECISION.md), 결정 이력은 [docs/DECISION_LOG.md](docs/DECISION_LOG.md), DB 구조는 [docs/ERD.md](docs/ERD.md), 지도 데이터 출처는 [docs/DATA_SOURCE.md](docs/DATA_SOURCE.md).

## 기능

1. **시작 불러오기**: 헤드라인 txt와 지역 목록을 읽어 내장 DB(H2)에 넣고, 지도 데이터 4단계를 읽습니다. 백그라운드 스레드에서 하고 진행 막대로 보여 줍니다. 실패하면 이유와 "다시 시도" 버튼이 나옵니다.
2. **지도**: 첫 화면은 남한 시·도. 클릭하거나 휠로 확대하면 시·도 → 시·군·구 → (특례시) 일반구로 들어가고, 축소하면 한반도 전체까지 나옵니다.
3. **뉴스 패널**: 들어간 지역(하위 지역 포함)의 헤드라인을 최신순으로 보여 줍니다. 더 나뉘지 않는 지역을 누르면 그 지역으로 좁힙니다.
4. **검색·분야 필터**: 지금 범위 안에서 제목 검색, 분야(관광·문화·생활·경제·교통·날씨·교육) 선택.
5. **정보 탭**: 데이터 출처, 기술 스택, 사용한 API·라이브러리 설명, 실행 중인 DB에서 읽어 그린 ERD. 글은 `src/main/resources/info/`에 있어 코드를 고치지 않고 바꿀 수 있습니다 ([쓰는 법](src/main/resources/info/README.md)).

### 지도 조작

| 동작 | 결과 |
| --- | --- |
| 휠 / 두 손가락 스크롤 아래로 | 확대 → 멈추면 마우스 아래 지역으로 들어가 가운데에 맞춤 |
| 휠 / 두 손가락 스크롤 위로 | 축소 → 멈추면 위 단계로, 끝까지 줄이면 한반도 전체(0단계) |
| 드래그 | 이동 → 놓으면 화면 가운데 지역에 맞춤 (옆 지역으로 옮겼으면 그 지역으로) |
| 클릭 | 하위 지역이 있으면 그 지역으로 확대, 없으면 그 지역 뉴스로 좁힘 |
| 뒤로 버튼 / Esc | 한 단계 위로 |
| Tab · Enter · 스페이스 | 키보드로 지역 고르기 · 들어가기 (마우스 클릭과 같음) |

## 필수 요구사항 대응표

| 요구사항 | 클래스 · 메서드 |
| --- | --- |
| Swing GUI | `app.MainFrame` (JFrame, JTabbedPane, JSplitPane), `map.MapPanel`, `news.NewsPanel`, `info.InfoPanel`, `app.LoadingPanel` |
| 이벤트 처리 | `MapPanel.MouseHandler` (`mousePressed`·`mouseDragged`·`mouseReleased`·`mouseMoved`·`mouseWheelMoved`), `MapPanel.onKey`, `MapPanel.FocusHandler`, `MainFrame.showMain` (PropertyChangeListener), `MainFrame.bindEscape` (키 바인딩), `NewsPanel.createHeader` (DocumentListener·ActionListener) |
| 스레드 | `app.StartupWorker` (SwingWorker: `doInBackground`·`process`·`done`, 진행률 `setProgress`), `news.NewsSearchWorker` (SwingWorker), `NewsPanel.reload` (늦게 끝난 조회 버리기), `MapPanel.animateTo`·`settleTimer` (javax.swing.Timer) |
| DB 연동 | `db.Database` (`embedded`·`open`·`createSchema`), `news.NewsDao` (`find`: WITH RECURSIVE·PreparedStatement, `findCategories`, `replaceAll`: 배치), `region.RegionDao.upsertAll`, `StartupWorker.saveAll` (트랜잭션), `db.SchemaReader.read` (DatabaseMetaData) |

## ERD

내장 DB(H2)의 테이블 두 개와 관계입니다. **까마귀발(Crow's Foot) 표기**이고, 열마다의 설명·인덱스는 [docs/ERD.md](docs/ERD.md)에 있습니다. 프로그램 정보 탭에서는 실행 중인 DB 구조를 읽어 같은 표기로 그립니다.

```mermaid
erDiagram
    region |o--o{ region : "상위 지역 (parent_code)"
    region ||--o{ headline : "지역의 헤드라인 (region_code)"

    region {
        VARCHAR(10) code PK
        VARCHAR(40) name
        VARCHAR(10) level
        VARCHAR(10) parent_code FK
    }

    headline {
        INT id PK
        VARCHAR(10) region_code FK
        DATE news_date
        VARCHAR(60) press
        VARCHAR(20) category
        VARCHAR(300) title
        INT file_order
    }
```

| 관계 | 카디널리티 | 뜻 |
| --- | --- | --- |
| `region` → `region` (`parent_code`) | 상위 0..1 : 하위 0..N | 시·도 → 시·군·구 → (특례시만) 일반구. 시·도는 상위가 없음 |
| `region` → `headline` (`region_code`) | 지역 정확히 1 : 헤드라인 0..N | 헤드라인은 반드시 한 지역에 속함 |

## 디렉토리 구조

Java 파일은 **기능별**, 그 밖의 파일은 **종류별**로 나눕니다.

```
news-bando/
├── pom.xml
├── src/main/
│   ├── java/com/newsbando/
│   │   ├── app/      # 시작점, 창, 시작 불러오기(스레드), 리소스 읽기
│   │   ├── db/       # 내장 DB(H2) 연결, 스키마, 테이블 구조 읽기(ERD)
│   │   ├── region/   # 지역 목록 읽기·DB 저장·이름 찾기
│   │   ├── map/      # GeoJSON 읽기, 지도 그리기·이벤트, 이름 겹침 처리
│   │   ├── news/     # 헤드라인 읽기·DB 조회, 뉴스 패널, 조회 스레드
│   │   └── info/     # 정보 탭, ERD 그림
│   └── resources/
│       ├── data/regions.csv              # 지역 목록
│       ├── data/news/headlines.txt       # 헤드라인 (지역별 구역)
│       ├── data/map/*.geojson            # 지도 4단계 (peninsula, sido, sigungu, gu)
│       ├── db/schema.sql                 # 테이블 정의
│       └── info/                         # 정보 탭 메뉴(sections.txt)·글(*.html)·쓰는 법(README.md)
├── tools/map/                            # 지도 GeoJSON·regions.csv 생성 스크립트
├── tools/news/                           # 헤드라인 지역 분류 스크립트 (예정)
├── tools/dist/                           # 배포판 만들기 (macOS·Windows)
├── docs/                                 # 결정 문서, ERD, 데이터 출처, 헤드라인 원본
├── CLAUDE.md
└── README.md
```

## How to Run

### 요구 사항

| 도구 | 버전 | 비고 |
| --- | --- | --- |
| JDK | **25** (Java 25 LTS) | 빌드·실행·배포판 모두 JDK 25. 배포판을 만들 때는 jpackage가 들어 있는 JDK |
| Maven | 3.9 이상 | macOS: `brew install maven` |
| Node.js | 24 이상 | 지도 데이터를 다시 만들 때만 필요 |

DB 서버는 설치하지 않습니다. 내장 DB(H2)가 프로그램 안에서 함께 돌아갑니다.

### 빌드와 실행

JDK 25로 빌드하고 JDK 25의 `java`로 실행합니다. 다른 버전의 `java`(예: 17)로 실행하면 `UnsupportedClassVersionError`가 납니다 (Java 25 클래스 파일, 버전 69).

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@25   # macOS(Homebrew) 예. 다른 환경은 JDK 25 설치 경로
mvn clean package
"$JAVA_HOME/bin/java" -jar target/newsbando.jar
```

Windows(PowerShell)에서는 `$env:JAVA_HOME = "<JDK 25 설치 경로>"`로 지정한 뒤 `mvn clean package`로 빌드하고 `& "$env:JAVA_HOME\bin\java" -jar target\newsbando.jar`로 실행합니다.

- DB 파일은 사용자 홈의 `.newsbando` 폴더(`newsbando.mv.db`)에 생깁니다. 처음 실행할 때 만들어지고, 지워도 다음 실행 때 다시 만듭니다.
- 시작할 때마다 `headlines.txt`와 `regions.csv`를 DB에 다시 넣습니다 (헤드라인은 비우고 다시 넣음).
- 뉴스반도를 두 개 띄우면 DB 파일이 잠겨 두 번째 창에 "이미 실행 중" 안내가 나옵니다. 다른 창을 닫고 "다시 시도"를 누릅니다.
- DB 오류가 계속되면 프로그램을 닫고 `.newsbando` 폴더를 지운 뒤 다시 실행합니다.

### 배포판 만들기 (설치 없이 실행)

JDK 25의 jpackage로 Java 25 실행 환경을 함께 묶은 앱을 zip으로 만듭니다. 받는 컴퓨터에는 Java도 DB도 필요 없습니다. 빌드한 컴퓨터와 같은 OS·CPU에서만 실행됩니다.

```bash
tools/dist/package-mac.sh 1.0.0
```

결과는 `target/dist/NewsBando-1.0.0-mac-<arm64|x64>.zip`이고, 압축을 풀면 `NewsBando.app`이 나옵니다.

Windows에서는 PowerShell로 실행합니다. 결과는 `target\dist\NewsBando-1.0.0-windows-x64.zip`이고, 압축을 푼 폴더의 `NewsBando.exe`를 실행합니다.

```powershell
powershell -ExecutionPolicy Bypass -File tools\dist\package-windows.ps1 -Version 1.0.0
```

## 헤드라인 넣기

`src/main/resources/data/news/headlines.txt`에 지역별 구역을 나눠 적습니다. 지역 코드는 `src/main/resources/data/regions.csv`의 `code`입니다.

```
[41111 수원시 장안구]
2026-11-20 | 반도일보(가상) | 문화 | 장안구 주민센터에서 가을 음악회 열려
```

- 한 줄은 `날짜 | 언론사 | 분야 | 제목`이고, 날짜는 `YYYY-MM-DD`입니다.
- 지역을 정하지 않은 헤드라인은 `[미분류]` 구역에 적습니다. 화면에는 나오지 않고, 나중에 로컬 LLM 스크립트(`tools/news/`)가 지역 구역으로 옮깁니다.
- 잘못된 줄은 건너뛰고 콘솔(표준 오류)에 줄 번호가 남습니다.
- 파일을 고친 뒤에는 다시 빌드해 실행하면 반영됩니다.

## 지도 데이터 다시 만들기

원본 파일 두 개를 `tools/map/source/`에 받은 뒤 실행합니다. 받는 주소는 [docs/DATA_SOURCE.md](docs/DATA_SOURCE.md)에 있습니다.

```bash
tools/map/build-map-data.sh                  # src/main/resources/data/map/*.geojson
python3 -I tools/map/make_regions_csv.py     # src/main/resources/data/regions.csv
```

단순화 비율은 화면 단계마다 다르며, 환경 변수로 바꿀 수 있습니다. (낮을수록 단순)

| 변수 | 단계 | 기본값 |
| --- | --- | --- |
| `L0_SIMPLIFY` | 0단계 한반도 실루엣 | 0.05% |
| `L1_SIMPLIFY` | 1단계 시·도 | 0.3% |
| `L2_SIMPLIFY` | 2단계 시·군·구 | 1% |
| `L3_SIMPLIFY` | 3단계 특례시 구 (배경 시·군·구 포함) | 3% |
| `SMOOTH` | 경계선을 둥글게 다듬는 횟수 | 2 |
| `GAP_FILL_AREA` | 이보다 작은 육지 안의 빈칸을 이웃 지역으로 메움 | 100km2 |

```bash
L0_SIMPLIFY=0.03% L1_SIMPLIFY=0.5% tools/map/build-map-data.sh
```

## 데이터 출처와 원칙

- 행정구역 경계: 통계청 SGIS 행정동 경계(공공누리 제1유형)를 가공한 [vuski/admdongkor](https://github.com/vuski/admdongkor) (CC BY 4.0). 화면 하단·정보 탭과 보고서에 출처를 표기합니다.
- 북한 경계: [Natural Earth](https://www.naturalearthdata.com) (퍼블릭 도메인)
- 뉴스 헤드라인은 **샘플 데이터**입니다. 언론사에 "(가상)"이 붙은 것은 지어낸 문장이고, 나머지 85건은 실제 기사 제목으로 화면에 언론사·게재일을 출처로 표시합니다 (기사 링크는 화면에 넣지 않음).
- 외부 API와 크롤링을 쓰지 않습니다. 유료·저작권 문제가 있는 서비스를 쓰지 않습니다.
- 특정 정치색을 드러내지 않습니다.

## License

이 프로젝트의 소스 코드는 [MIT License](LICENSE)를 따릅니다. 지도 데이터는 각 출처의 라이선스를 따릅니다 ([docs/DATA_SOURCE.md](docs/DATA_SOURCE.md)).

## Author

**Jiyong Kim** — [GitHub](https://github.com/ZYONGE)
