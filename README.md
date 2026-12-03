# 뉴스반도 (NewsBando) — Java Swing 버전

지도에서 지역을 고르면 그 지역의 뉴스 헤드라인 목록을 보여주는 PC용 Swing 프로그램 (로컬 MySQL + JDBC, Java 과목 기말고사 대체 과제)

- **이 PC의 로컬 DB**: 그 컴퓨터에 설치된 MySQL에 JDBC로 연결합니다. 웹 서버·원격 DB·외부 API는 쓰지 않습니다. Windows와 macOS는 배포 방식만 다르고 프로그램은 같습니다.
- **테이블 14개 ERD**: 지역·지도 레이어·언론사·분야·헤드라인·키워드·LLM 요약까지 관계로 묶었습니다 ([ERD 그림](docs/erd.png)).
- **Java와 SQL만**: 프로그램은 Java와 SQL로만 만들었습니다.
- **가볍고 빠르게**: 움직일 때만 그리고, 무거운 그림은 이미지로 미리 그려 붙이며, 오래 걸리는 일은 백그라운드 스레드에서 합니다.

> 이 README는 `java-swing-windows` 브랜치(Windows용) 기준입니다. 같은 프로그램에 macOS 트랙패드 조작을 더한 Mac용은 `java-swing-mac`, 웹 버전(Tomcat + 서블릿 + D3)은 `java-web-version`, iOS 앱 버전은 `main` 브랜치에 있습니다.

## 목차

- [기술 스택](#기술-스택)
- [기능](#기능)
- [필수 요구사항 대응표](#필수-요구사항-대응표)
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
| 화면 | Swing + Java2D, FlatLaf (테마), 3D 지형은 순수 Java 렌더러 (라이브러리 없음) |
| DB | 로컬 MySQL 8 이상 + JDBC (MySQL Connector/J 9.6) |
| 지도 파일 읽기 | Gson (GeoJSON) |
| 빌드 | Maven, 실행 JAR 하나 (maven-shade-plugin) |
| 배포 | jpackage (Java 실행 환경을 함께 묶은 앱, zip. Windows는 설치 파일 .exe도) |
| 지도 데이터 가공 | mapshaper, Python 스크립트 |

빌드와 실행은 모두 **JDK 25**(Java 25 LTS)로 합니다.

결정 사항과 미결정 항목은 [docs/DECISION.md](docs/DECISION.md), 결정 이력은 [docs/DECISION_LOG.md](docs/DECISION_LOG.md), DB 구조(ERD, 테이블 14개)는 [docs/erd.png](docs/erd.png), 지도 데이터 출처는 [docs/DATA_SOURCE.md](docs/DATA_SOURCE.md).

## 기능

1. **시작 불러오기**: MySQL에 연결하고(처음이면 테이블과 시드 데이터를 넣음) 지역·분야·지도 레이어 목록을 DB에서 읽은 뒤, 지도 데이터 4단계를 읽습니다. 백그라운드 스레드에서 하고 진행 막대로 보여 줍니다. 실패하면 이유와 "다시 시도" 버튼이 나옵니다.
2. **지도**: 첫 화면은 남한 시·도. 클릭하거나 휠로 확대하면 시·도 → 시·군·구 → (특례시) 일반구로 들어가고, 축소하면 한반도 전체까지 나옵니다.
3. **뉴스 패널**: 들어간 지역(하위 지역 포함)의 헤드라인을 최신순으로 보여 줍니다. 더 나뉘지 않는 지역을 누르면 그 지역으로 좁힙니다.
4. **검색·분야 필터**: 지금 범위 안에서 제목 검색, 분야(관광·문화·생활·경제·교통·날씨·교육) 선택.
5. **정보 탭**: 데이터 출처, 기술 스택, 사용한 API·라이브러리 설명, 실행 중인 DB에서 읽어 그린 ERD. 글은 `src/main/resources/info/`에 있어 코드를 고치지 않고 바꿀 수 있습니다 ([쓰는 법](src/main/resources/info/README.md)).

### 지도 조작

| 동작 | 결과 |
| --- | --- |
| 휠 / 두 손가락 스크롤 위로 | 확대 → 멈추면 마우스 아래 지역으로 들어가 가운데에 맞춤 |
| 휠 / 두 손가락 스크롤 아래로 | 축소 → 멈추면 위 단계로, 끝까지 줄이면 한반도 전체(0단계) |
| 드래그 | 이동 → 놓으면 화면 가운데 지역에 맞춤 (옆 지역으로 옮겼으면 그 지역으로) |
| 오른쪽 아래 구체를 위아래로 끌기 | 3D 기울이기 (위로 끌면 더 기울어짐, 0~60°). 구체도 지도와 같이 기운다 |
| 오른쪽 아래 구체를 좌우로 끌기 | 3D 돌리기 (방향, 북쪽 0°에서 시계 방향). 구체의 빨간 선이 북쪽 |
| Shift + ↑ ↓ / Shift + ← → | 기울이기 / 돌리기 (한 번에 5°) |
| 클릭 | 하위 지역이 있으면 그 지역으로 확대, 없으면 그 지역 뉴스로 좁힘 |
| 뒤로 버튼 / Esc | 한 단계 위로 |
| Tab · Enter · 스페이스 | 키보드로 지역 고르기 · 들어가기 (마우스 클릭과 같음) |

## 필수 요구사항 대응표

| 요구사항 | 클래스 · 메서드 |
| --- | --- |
| Swing GUI | `app.MainFrame` (JFrame, JTabbedPane, JSplitPane), `map.MapPanel`, `news.NewsPanel`, `info.InfoPanel`, `app.LoadingPanel` |
| 이벤트 처리 | `MapPanel.MouseHandler` (`mousePressed`·`mouseDragged`·`mouseReleased`·`mouseMoved`·`mouseWheelMoved`), `MapPanel.onKey`, `MapPanel.FocusHandler`, `MainFrame.showMain` (PropertyChangeListener), `MainFrame.bindEscape` (키 바인딩), `NewsPanel.createHeader` (DocumentListener·ActionListener) |
| 스레드 | `app.StartupWorker` (SwingWorker: `doInBackground`·`process`·`done`, 진행률 `setProgress`), `news.NewsSearchWorker` (SwingWorker), `NewsPanel.reload` (늦게 끝난 조회 버리기), `MapPanel.animateTo`·`settleTimer` (javax.swing.Timer), `TerrainRenderer.rasterize` (3D 지형 병렬 칠하기) |
| DB 연동 | `db.Database` (`fromSecretFile`·`open`·`isInstalled`·`install`: 트랜잭션), `news.NewsDao` (`find`: WITH RECURSIVE·JOIN·PreparedStatement, `findCategories`), `region.RegionDao.findAll`, `map.MapLayerDao.findFileNames`, `db.SchemaReader.read` (DatabaseMetaData) |

## 디렉토리 구조

Java 파일은 **기능별**, 그 밖의 파일은 **종류별**로 나눕니다.

```
news-bando/
├── pom.xml
├── src/main/
│   ├── java/com/newsbando/
│   │   ├── app/      # 시작점, 창, 시작 불러오기(스레드), 리소스 읽기
│   │   ├── db/       # MySQL 연결·처음 설치, 테이블 구조 읽기(ERD)
│   │   ├── region/   # 지역 목록 읽기·DB 저장·이름 찾기
│   │   ├── map/      # GeoJSON·고도 읽기, 3D 지형 그리기(카메라·z-버퍼), 지도 이벤트, 이름 겹침 처리
│   │   ├── news/     # 헤드라인 읽기·DB 조회, 뉴스 패널, 조회 스레드
│   │   └── info/     # 정보 탭, ERD 그림
│   └── resources/
│       ├── data/map/*.geojson            # 지도 4단계 (peninsula, sido, sigungu, gu)
│       ├── data/map/terrain.bin          # 3D 지형 고도 (NOAA ETOPO 2022 가공, 30초 간격, 동경 124~132°)
│       ├── db/schema.sql                 # 테이블 14개 정의
│       ├── db/data.sql                   # 시드 데이터 (지역·언론사·헤드라인 등)
│       ├── secret.properties.example     # MySQL 접속 정보 예시 (복사해 secret.properties로)
│       └── info/                         # 정보 탭 메뉴(sections.txt)·글(*.html)·쓰는 법(README.md)
├── tools/map/                            # 지도 GeoJSON(독도 넣기 포함)·regions.csv·terrain.bin 생성 도구 (개발 도구)
├── tools/dist/                           # 배포판 만들기 (macOS·Windows)
├── docs/                                 # 결정 문서, 명세, ERD 그림, 데이터 출처, 헤드라인 원본
├── CLAUDE.md
└── README.md
```

## How to Run

### 요구 사항

| 도구 | 버전 | 비고 |
| --- | --- | --- |
| JDK | **25** (Java 25 LTS) | 빌드·실행·배포판 모두 JDK 25. 배포판을 만들 때는 jpackage가 들어 있는 JDK |
| Maven | 3.9 이상 | macOS: `brew install maven` |
| MySQL | 8 이상 | macOS: `brew install mysql` 후 `brew services start mysql` |
| Node.js | 24 이상 | 지도 데이터를 다시 만들 때만 필요 |
| WiX Toolset | 3.14 | Windows 설치 파일(.exe)을 만들 때만 필요. 공식 [wix314-binaries.zip](https://github.com/wixtoolset/wix3/releases/tag/wix3141rtm)을 `tools\wix\`에 풀면 스크립트가 찾아 씀(관리자 권한 불필요). 또는 관리자 권한으로 `winget install WiXToolset.WiXToolset` |

### MySQL 준비 (처음 한 번)

MySQL에 뉴스반도용 사용자를 만들고 `newsbando` DB 권한을 줍니다.

```sql
CREATE USER 'newsbando'@'localhost' IDENTIFIED BY '비밀번호';
GRANT ALL PRIVILEGES ON newsbando.* TO 'newsbando'@'localhost';
```

`src/main/resources/secret.properties.example`을 같은 폴더에 `secret.properties`로 복사하고 비밀번호를 적습니다 (git에 올라가지 않음).

### 빌드와 실행

JDK 25로 빌드하고 JDK 25의 `java`로 실행합니다. 다른 버전의 `java`(예: 17)로 실행하면 `UnsupportedClassVersionError`가 납니다 (Java 25 클래스 파일, 버전 69).

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@25   # macOS(Homebrew) 예. 다른 환경은 JDK 25 설치 경로
mvn clean package
"$JAVA_HOME/bin/java" -jar target/newsbando.jar
```

Windows(PowerShell)에서는 `$env:JAVA_HOME = "<JDK 25 설치 경로>"`로 지정한 뒤 `mvn clean package`로 빌드하고 `& "$env:JAVA_HOME\bin\java" -jar target\newsbando.jar`로 실행합니다.

- 처음 연결할 때 `newsbando` DB와 테이블 14개를 만들고(`schema.sql`) 시드 데이터를 넣습니다(`data.sql`, 한 트랜잭션). 다음부터는 조회만 합니다.
- MySQL이 꺼져 있거나 접속 정보가 틀리면 불러오기 화면에 이유와 "다시 시도" 버튼이 나옵니다.
- 시드를 다시 넣으려면 `map_layer` 테이블을 비우고 다시 실행합니다 (모든 테이블을 지우고 새로 만듭니다).

### .exe로 실행 (Windows)

Java·Maven 없이 만들어 둔 `.exe`만으로 실행합니다. 받는 컴퓨터에 필요한 것은 **MySQL 8 이상**과 [MySQL 준비](#mysql-준비-처음-한-번)에서 만든 것과 같은 접속 계정(사용자·비밀번호)뿐입니다. 접속 정보는 빌드 때 JAR 안에 들어가므로 프로그램에서 따로 입력하지 않습니다.

방법은 둘 중 하나입니다. 파일은 `tools\dist\package-windows.ps1`로 만듭니다 ([배포판 만들기](#배포판-만들기-설치-없이-실행)).

| 방법 | 순서 |
| --- | --- |
| 설치 파일 `NewsBando-1.0.0.exe` | 더블클릭 → 설치 경로 선택 → 설치 끝. 관리자 권한은 필요 없고 현재 사용자에게만 설치됩니다. 시작 메뉴 또는 바탕화면의 "NewsBando" 바로가기로 실행합니다. |
| 압축 파일 `NewsBando-1.0.0-windows-x64.zip` | 원하는 폴더에 압축을 풀고 안의 `NewsBando\NewsBando.exe`를 더블클릭합니다. 설치 없이 폴더째 옮기거나 지울 수 있습니다. |

1. MySQL을 켭니다 (Windows 서비스 `MySQL80` 등이 실행 중이어야 함).
2. `NewsBando.exe`를 실행합니다. 처음 한 번은 `newsbando` DB와 테이블 14개, 시드 데이터를 넣느라 불러오기 화면이 조금 더 걸립니다. 다음부터는 조회만 합니다.
3. 접속에 실패하면 불러오기 화면에 이유와 "다시 시도" 버튼이 나옵니다. MySQL을 켠 뒤 눌러 주세요.

- 설치한 프로그램은 Windows 설정의 "앱"에서 제거합니다. DB(`newsbando`)는 지워지지 않습니다.
- 서명하지 않은 파일이라 Windows SmartScreen 경고가 뜰 수 있습니다. "추가 정보" → "실행"으로 진행합니다.
- 설치 파일과 압축 파일 모두 Java 실행 환경이 들어 있어 크기가 큽니다. 빌드한 컴퓨터와 같은 OS·CPU(x64)에서만 실행됩니다.

### 배포판 만들기 (설치 없이 실행)

Java 실행 환경을 함께 묶은 앱을 zip으로 만듭니다. 받는 컴퓨터에 Java는 필요 없지만 MySQL과 같은 접속 계정은 있어야 합니다 (접속 정보가 빌드 때 JAR에 들어감). 빌드한 컴퓨터와 같은 OS·CPU에서만 실행됩니다.

```bash
tools/dist/package-mac.sh 1.0.0
```

결과는 `target/dist/NewsBando-1.0.0-mac-<arm64|x64>.zip`이고, 압축을 풀면 `NewsBando.app`이 나옵니다.

Windows에서는 PowerShell로 실행합니다. 결과는 두 가지이고, 둘 다 한반도 모양 아이콘을 씁니다.

- `target\dist\NewsBando-1.0.0-windows-x64.zip`: 압축을 푼 폴더의 `NewsBando.exe`를 실행합니다.
- `target\dist\NewsBando-1.0.0.exe`: 설치 파일입니다. 관리자 권한 없이 현재 사용자에게 설치하고(경로 선택 가능), 시작 메뉴와 바탕화면에 바로가기를 만듭니다. 제거는 Windows 설정의 "앱"에서 합니다. 만들 때 WiX Toolset 3.14가 필요합니다.

```powershell
powershell -ExecutionPolicy Bypass -File tools\dist\package-windows.ps1 -Version 1.0.0
```

## 헤드라인 넣기

헤드라인은 `src/main/resources/db/data.sql`의 `headline` INSERT 문에 있습니다. 언론사(`press`)·분야(`category`)·지역(`region`)은 id·코드로 가리킵니다.

```sql
INSERT INTO headline (id, region_code, press_id, category_id, news_date, title) VALUES
(2311, '41111', 1, 6, '2026-11-20', '장안구 주민센터에서 가을 음악회 열려');
```

- 같은 날짜는 `id`가 작은 것이 위에 보입니다.
- 고친 뒤에는 `map_layer`를 비우고 다시 실행하면 시드 전체를 다시 넣습니다.

## 지도 데이터 다시 만들기

원본 파일(경계 두 개, 고도 하나)을 `tools/map/source/`에 받은 뒤 실행합니다. 받는 주소는 [docs/DATA_SOURCE.md](docs/DATA_SOURCE.md)에 있습니다.

```bash
tools/map/build-map-data.sh                  # src/main/resources/data/map/*.geojson (마지막에 add_dokdo.py로 독도를 넣음)
python3 -I tools/map/make_regions_csv.py     # tools/map/regions.csv (지도 도구용, data.sql의 region과 같은 목록)
java tools/map/TerrainBuilder.java           # src/main/resources/data/map/terrain.bin (3D 지형 고도, Java 25)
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
- 뉴스 헤드라인은 **샘플 데이터**입니다. 언론사에 "(가상)"이 붙은 것은 지어낸 문장이고, 나머지 85건은 실제 기사 제목으로 화면에 언론사·게재일을 출처로 표시합니다 (기사 주소는 DB `headline_source`에만 있고 화면에 넣지 않음).
- 외부 API와 크롤링을 쓰지 않습니다. 유료·저작권 문제가 있는 서비스를 쓰지 않습니다.
- 특정 정치색을 드러내지 않습니다.

## License

이 프로젝트의 소스 코드는 [MIT License](LICENSE)를 따릅니다. 지도 데이터는 각 출처의 라이선스를 따릅니다 ([docs/DATA_SOURCE.md](docs/DATA_SOURCE.md)).

## Author

**Jiyong Kim** — [GitHub](https://github.com/ZYONGE)
