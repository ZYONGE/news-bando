# 뉴스반도 프로그램 명세 (java-swing-version)

> 기준일: 2026-11-30 · D-024(로컬 MySQL, 테이블 14개, 화면 부하 줄이기) 반영
> 과제 공지의 평가 항목(기능 완성도 / UI·UX / 코드 품질 / 결과보고서 / 시연 영상 / 스레드 / DB)에 맞춰 이 프로그램이 **무엇이고, 어떻게 짜여 있고, 어떻게 동작하는지**를 정리한 문서다.
> 결정 사항의 기준은 [DECISION.md](DECISION.md)이고, 이 문서는 지금 코드가 실제로 하는 일을 설명한다. 결과보고서를 쓸 때 바탕 자료로 쓴다.

## 목차

1. [개요](#1-개요)
2. [과제 요건과 평가 항목 대응](#2-과제-요건과-평가-항목-대응)
3. [기능 목록](#3-기능-목록)
4. [화면 구성](#4-화면-구성)
5. [프로그램 구조](#5-프로그램-구조)
6. [동작 방식](#6-동작-방식)
7. [스레드](#7-스레드)
8. [DB](#8-db)
9. [데이터](#9-데이터)
10. [오류 처리](#10-오류-처리)
11. [빌드·실행·배포](#11-빌드실행배포)
12. [필수 요구사항 대응표 (보고서용)](#12-필수-요구사항-대응표-보고서용)
13. [평가 항목별 점검과 남은 일](#13-평가-항목별-점검과-남은-일)

---

## 1. 개요

| 항목 | 내용 |
|---|---|
| 이름 | 뉴스반도 (NewsBando) |
| 한 줄 설명 | 한반도 지도에서 지역을 고르면 그 지역의 뉴스 헤드라인 목록을 보여 주는 PC용 Swing 프로그램 |
| 형태 | 실행 JAR 하나 (배포판은 Java 실행 환경을 묶은 macOS 앱 / Windows exe, zip) |
| 실행 범위 | 그 컴퓨터 안에서만: Swing 프로그램 + 그 PC에 설치된 MySQL. 웹 서버·원격 DB·외부 API 없음 |
| 언어·도구 | Java 25 LTS + SQL, Maven, Swing + Java2D + 순수 Java 3D 렌더러, FlatLaf, Gson, MySQL 8 + JDBC(Connector/J) |
| 규모 | Java 클래스 23개 (패키지 6개), 모든 메서드에 Javadoc. DB 테이블 14개 |
| 데이터 | 지역 265곳(시·도 → 시·군·구 → 특례시 일반구), 헤드라인 2,310건(샘플), 언론사 38곳, 키워드 30개, 지도 GeoJSON 4단계 |

### 기획 의도

뉴스 포털은 지역 뉴스를 "지역" 메뉴의 글 목록으로만 보여 준다. 뉴스반도는 **지도를 직접 눌러 들어가며** 그 동네 소식을 보는 방식을 택했다. 시·도에서 시·군·구, 특례시의 구까지 확대해 들어가고, 들어간 범위에 맞춰 오른쪽 뉴스 목록이 바로 좁혀진다.

### 원칙

- **이 PC의 로컬 DB**: 그 컴퓨터에 설치된 MySQL에 연결한다. 처음 연결할 때 DB·테이블·시드 데이터를 스스로 넣는다.
- **Java와 SQL만**: 프로그램은 Java와 SQL로만 만든다. 최소·단순·명확한 분할·정확한 주석·명료한 이름.
- **JDBC로 DB 연동**: ORM 없이 `java.sql`(Connection·PreparedStatement·ResultSet·DatabaseMetaData)만 쓴다.
- **부하는 최소, 프레임률은 최대**: 움직일 때만 그리고, 무거운 그림(지역, 이름 글씨)은 이미지로 미리 그려 붙인다. 라이브러리는 3개(MySQL 드라이버, Gson, FlatLaf)뿐이고, 오래 걸리는 일은 모두 백그라운드 스레드에서 한다.
- **저작권·중립**: 헤드라인은 샘플 데이터(지어낸 문장 + 가상 언론사, 일부 실제 기사 제목 + 실제 언론사 출처 표시). 지도 출처를 화면 하단에 표기. 크롤링·외부 API 없음.

---

## 2. 과제 요건과 평가 항목 대응

| 과제 요건 / 평가 항목 | 이 프로그램에서 | 자세히 |
|---|---|---|
| Swing GUI | `JFrame` + `CardLayout`(불러오기↔본 화면) + `JTabbedPane`(지도·정보) + `JSplitPane`(지도·뉴스), 직접 그린 3D 지도(`JPanel.paintComponent` + 순수 Java z-버퍼 렌더러 + Java2D), 직접 그린 ERD | [4절](#4-화면-구성) |
| 이벤트 처리 | 마우스(누르기·끌기·놓기·움직이기·휠), 키보드(Tab·Enter·Space·Esc), 초점, 크기 변경, 문서 변경(검색어), 선택 상자, `PropertyChangeListener`로 지도 → 창 → 뉴스 패널 연결 | [6절](#6-동작-방식) |
| 스레드 (필수) | `SwingWorker` 2개(`StartupWorker`, `NewsSearchWorker`) + `javax.swing.Timer` 4종(애니메이션, 휠 멈춤 판단, 키 회전 멈춤 판단, 검색어 입력 지연) + 지형 병렬 칠하기(병렬 스트림) | [7절](#7-스레드) |
| DB 연동 (필수) | 로컬 MySQL + JDBC. 테이블 14개(1:N, N:M, 자기 참조, 1:0..1), SQL 시드 설치(트랜잭션), `WITH RECURSIVE` + JOIN 조회, `PreparedStatement`, `DatabaseMetaData`로 ERD | [8절](#8-db) |
| 기능 완성도 | 시작 불러오기, 4단계 지도 탐색, 지역별 뉴스, 검색·분야 필터, 정보 탭(출처·기술·ERD), 오류 복구 | [3절](#3-기능-목록) |
| UI/UX와 사용성 | 진행 막대, 부드러운 이동 애니메이션, 마우스 올림 강조·툴팁, 지역 이름 겹침 처리, 현재 위치 표시, 키보드만으로 조작 가능, 접근성 이름 | [4절](#4-화면-구성) |
| 코드 품질 | 기능별 패키지, 클래스·메서드마다 한 가지 일, 의미 있는 이름, 모든 메서드에 Javadoc | [5절](#5-프로그램-구조) |

---

## 3. 기능 목록

| # | 기능 | 설명 | 주요 클래스 |
|---|---|---|---|
| F1 | 시작 불러오기 | MySQL에 연결하고(처음이면 테이블·시드 설치) 지역·분야·지도 레이어 목록을 DB에서 읽은 뒤 지도 4단계를 읽는다. 진행 막대와 "지금 하는 일" 문구를 보여 준다 | `StartupWorker`, `LoadingPanel` |
| F2 | 실패 안내·다시 시도 | 불러오기(또는 화면 만들기)에 실패하면 이유와 해결 방법, "다시 시도" 버튼을 보여 준다. MySQL이 꺼진 경우와 로그인 실패를 따로 안내한다 | `LoadingPanel.describe`, `MainFrame.showStartupError` |
| F3 | 지도 단계 탐색 | 0 한반도 → 1 대한민국(시·도) → 2 시·도 안(시·군·구) → 3 특례시 안(일반구). 클릭·휠·드래그·키보드로 오간다 | `MapPanel`, `MapView`, `MapLayers` |
| F3-1 | 3D 지형·기울이기·돌리기 | 고정된 한반도 모형 하나(매끈한 겉면, 동고서저의 큰 흐름을 30배 과장, 해안에서 둥글게 솟고 섬은 둥근 언덕, 독도 포함)에 지역 그림을 입혀 그린다. Shift+드래그·Shift+화살표로 기울이고(0~60°) 돌린다 (Google Maps와 같음). 단계가 바뀌어도 기울기·방향은 그대로 | `Terrain`, `Camera`, `TerrainRenderer`, `MapPanel` |
| F4 | 자동 가운데 맞춤 | 휠·드래그를 멈추면 배율과 위치를 보고 들어갈지·나올지·옆 지역으로 옮길지 정해, 그 지역이 화면에 꽉 차도록 0.4초 동안 부드럽게 움직인다 | `MapPanel.settle`, `animateTo` |
| F5 | 흐린 배경 지역 | 2·3단계에서 들어간 지역 밖의 이웃 지역을 흐리게 보여 주고, 누르면 그 지역으로 바로 옮긴다 | `MapPanel.isContext`, `handleClick` |
| F6 | 지역 이름·강조·툴팁 | 지역마다 짧은 이름(경기, 수원시 등)을 적고, 겹치면 옆 빈자리로 옮기거나 숨긴다. 마우스를 올리면 강조 + 이름 툴팁 | `LabelPlacer`, `MapPanel.paintLabels`·`paintTooltip` |
| F7 | 지역별 뉴스 목록 | 들어간 지역(하위 지역 포함)의 헤드라인을 최신순으로 보여 준다. 더 나뉘지 않는 지역을 누르면 그 지역만 보여 준다 | `NewsPanel`, `NewsDao.find` |
| F8 | 제목 검색·분야 필터 | 지금 범위 안에서 제목 포함 검색(입력을 멈추고 0.3초 뒤 조회), 분야 7개 중 선택 | `NewsPanel.createHeader`, `reload` |
| F9 | 현재 위치·단계 표시 | 위쪽에 "한반도 › 대한민국 › 경기도 › 수원시", 뒤로 버튼, "N단계 · 단계 이름 · 배율" | `MainFrame.onViewChanged` |
| F10 | 정보 탭 | 데이터 출처, 기술 스택, 사용한 API·라이브러리, 실행 중인 DB 구조로 그린 ERD. 메뉴와 글은 리소스 파일이라 코드 수정 없이 바뀐다 | `InfoPanel`, `ErdPanel`, `SchemaReader` |
| F11 | 출처·샘플 데이터 표시 | 창 아래에 "샘플 데이터" 설명과 지도 출처를 항상 표시 | `MainFrame.createCredit` |

---

## 4. 화면 구성

### 4.1 창 전체 (`MainFrame`)

```
┌──────────────────────────────────────────────────────────────────────┐
│ [지도] [정보]                                         ← JTabbedPane    │
├──────────────────────────────────────────────────────────────────────┤
│ [← 뒤로]  한반도 › 대한민국 › 경기도          2단계 · 시·군·구 · 배율 3.10 │ ← 위쪽 줄
├───────────────────────────────────────────┬──────────────────────────┤
│                                           │ 경기도                    │
│                                           │ 경기도 전체               │
│            지도 (MapPanel)                │ [제목 검색      ][분야 ▼] │
│     - 들어간 지역: 진한 색 + 이름          │ 헤드라인 310건            │
│     - 이웃 지역: 흐린 배경                 │ ───────────────────────── │
│     - 상위 지역 바깥 경계: 굵은 선          │ 제목 (줄바꿈)             │
│     - 아래쪽: 조작 안내                    │ 경기 수원시 · 반도일보(가상)│
│                                           │   · 2026-11-20 · 문화     │
│                                           │  (NewsPanel)              │
├───────────────────────────────────────────┴──────────────────────────┤
│ 샘플 데이터 · …(가상)… / 지도: 통계청 SGIS … vuski/admdongkor (CC BY 4.0) │ ← 출처
└──────────────────────────────────────────────────────────────────────┘
```

- 가운데는 `CardLayout`으로 **불러오기 화면 ↔ 본 화면(탭)** 을 바꾼다.
- 지도와 뉴스 패널은 `JSplitPane`으로 나뉘고, 창을 키우면 지도가 넓어진다(`setResizeWeight(1)`).
- 테마는 FlatLaf Light, 모서리 둥글기 8.
- 탭에는 단축키(mnemonic) 1·2를 걸어 두었다 (`setMnemonicAt`).

### 4.2 불러오기 화면 (`LoadingPanel`)

제목 "뉴스반도", 부제, 진행 막대(0~100%), 지금 하는 일 문구("지도 데이터를 읽는 중… (3/4, sigungu)"). 실패하면 빨간 글씨의 이유와 "다시 시도" 버튼이 나타난다.

### 4.3 지도 (`MapPanel`)

| 요소 | 모양 |
|---|---|
| 바다 | 아주 옅은 회청색 배경 |
| 들어간 지역 | 베이지 채우기 + 얇은 갈색 경계 |
| 이웃(배경) 지역 | 더 옅은 채우기 + 옅은 경계 |
| 상위 지역 테두리 | 들어간 지역(대한민국·시·도·특례시)의 바깥 경계만 굵게 |
| 마우스 올림 | 노란 주황 강조 + 이름 툴팁(반투명 어두운 상자) |
| 고른 지역 | 진한 주황 |
| 키보드 초점 | 진한 테두리 + 툴팁 |
| 지역 이름 | 명암비 4.5:1 이상 진한 회색 + 흰 테두리, 확대해도 글씨 크기 그대로 |
| 조작 안내 | 아래쪽 반투명 흰 상자 두 줄: 마우스("휠 위로: 확대 · … · Shift+드래그: 기울이기·돌리기 · 클릭: …"), 키보드("Tab · Enter · Esc · Shift+화살표") |

### 4.4 뉴스 패널 (`NewsPanel`)

- 머리: 범위 이름(굵게), 경로, 검색칸(자리 표시 글 "제목 검색", 지우기 버튼), 분야 선택 상자, 개수
- 목록: 한 칸에 제목(패널 너비에 맞춰 줄바꿈) + `지역 · 언론사 · 날짜 · 분야`
- 전체 지역처럼 결과가 300건을 넘으면 최신 300건만 보이고 "지역을 고르거나 검색하세요" 안내

### 4.5 정보 탭 (`InfoPanel`, `ErdPanel`)

왼쪽 메뉴(데이터 출처 / 기술 스택 / API · 라이브러리 / ERD), 오른쪽 내용. 메뉴 이름·순서는 `resources/info/sections.txt`, 글은 같은 폴더의 HTML. ERD는 프로그램이 실제 DB에서 읽은 테이블·열·PK·FK·행 수로 그린다(까마귀발 표기, `region`의 자기 참조 포함).

### 4.6 사용성·접근성

- 오래 걸리는 일(시작, 조회) 중에도 화면이 멈추지 않는다.
- 키보드만으로 모든 지도 조작이 된다: Tab/Shift+Tab 지역 고르기, Enter/Space 들어가기·고르기, Esc 뒤로, Shift+화살표 기울이기·돌리기.
- 검색칸에 글자를 쓰는 중에는 Esc가 지도를 움직이지 않는다. 정보 탭에서도 마찬가지.
- 주요 구성 요소에 접근성 이름("한반도 지도", "헤드라인 제목 검색", "분야", "헤드라인 목록")을 붙였다.
- 레티나 화면에서도 선명하도록 화면 배율만큼 큰 이미지에 그린다.

---

## 5. 프로그램 구조

### 5.1 패키지 (기능별)

```
com.newsbando
├── app      시작점, 창, 시작 불러오기(스레드), 리소스 읽기
├── db       MySQL 연결·처음 설치, 테이블 구조 읽기(ERD)
├── region   지역 조회·이름 찾기
├── map      레이어 목록 조회, GeoJSON 읽기, 지도 데이터, 지도 그리기·이벤트, 이름 겹침 처리
├── news     헤드라인 조회, 뉴스 패널, 조회 스레드
└── info     정보 탭, ERD 그림
```

계층(controller/service/dao)이 아니라 **기능**으로 나눠, 한 기능을 고칠 때 한 폴더만 보면 되게 했다.

### 5.2 클래스

| 패키지 | 클래스 | 종류 | 하는 일 |
|---|---|---|---|
| app | `NewsBandoApp` | 시작점 | FlatLaf 테마를 켜고 화면 스레드(EDT)에서 `MainFrame`을 연다 |
| app | `MainFrame` | `JFrame` | 불러오기 ↔ 본 화면 전환, 위쪽 줄·출처, 지도 이벤트를 받아 뉴스 범위를 바꿈, Esc 단축키 |
| app | `LoadingPanel` | `JPanel` | 진행 막대, 진행 문구, 오류 설명, 다시 시도 |
| app | `StartupWorker` | `SwingWorker` | 시작 준비 전체를 백그라운드에서 하고 결과(`Result` record)를 넘김 |
| app | `Resources` | 유틸 | JAR 안 텍스트 파일을 UTF-8로 열기(BOM 건너뜀) |
| db | `Database` | JDBC | `secret.properties` 읽기, 연결 열기, 설치 여부 확인, `schema.sql`·`data.sql` 실행 |
| db | `SchemaReader` | JDBC | `DatabaseMetaData`로 DB의 모든 테이블·열·PK·FK·행 수 읽기 |
| region | `Region` | record | 지역 한 개(코드, 이름, 단계, 상위 코드) |
| region | `RegionDao` | JDBC | 지역 목록 조회 |
| region | `RegionDirectory` | 조회표 | 코드 → 이름·경로·짧은 이름 |
| map | `MapLayerDao` | JDBC | 단계별 GeoJSON 파일 이름 조회 (`map_layer`) |
| map | `GeoJsonReader` | 파서 | GeoJSON → 메르카토르 투영 → `Path2D` |
| map | `MapRegion` | record | 지도 지역 한 개(도형, 이름 기준점, 감싸는 사각형) |
| map | `MapLayers` | record | 단계별 레이어 4개, 하위 지역 여부, 특례시 찾기 |
| map | `MapView` | record | 지금 단계(0~3, 들어간 시·도, 특례시), 위 단계, 경로 |
| map | `MapPanel` | `JPanel` | 지도 그리기(드레이프·지형 프레임 캐시, 글씨 이미지), 확대·이동·기울이기·돌리기, 애니메이션, 마우스·키보드·초점 이벤트 |
| map | `Terrain` | 데이터 | 고도(`terrain.bin`) 읽기, 지도 밖은 바다로, 해안 거리·해안 경사, 기복 흐리기·과장, 줄인 단계(밉맵)·칸별 음영, 카메라 기준 높이 |
| map | `Camera` | 계산 | 확대·이동 + 기울기·방향 원근 투영, 화면 점 → 땅·지형 위 지점 |
| map | `TerrainRenderer` | 렌더러 | 메시 만들기, 드레이프 입히기, z-버퍼 삼각형 칠하기(화면 띠별 병렬) |
| map | `LabelPlacer` | 알고리즘 | 지역 이름 글씨 겹침 피하기 |
| news | `Headline` | record | 헤드라인 한 개 |
| news | `NewsDao` | JDBC | 범위·검색어·분야로 조회(언론사·분야 JOIN), 분야 목록 |
| news | `NewsPanel` | `JPanel` | 머리(검색·분야)와 목록, 조회 요청·늦은 결과 버리기 |
| news | `NewsSearchWorker` | `SwingWorker` | 헤드라인 조회를 백그라운드에서 |
| info | `InfoPanel` | `JPanel` | 메뉴 + HTML 페이지 / ERD |
| info | `ErdPanel` | `JPanel` | DB 구조를 ERD로 그림 |

### 5.3 클래스 사이 관계

```mermaid
flowchart LR
    App[NewsBandoApp] --> MF[MainFrame]
    MF --> LP[LoadingPanel]
    MF -- execute --> SW[StartupWorker]
    SW --> DB[(Database / MySQL)]
    SW --> RD[RegionDao] & ML[MapLayerDao] & ND[NewsDao] & SR[SchemaReader]
    SW --> GJ[GeoJsonReader]
    SW -- Result --> MF
    MF --> MP[MapPanel] & NP[NewsPanel] & IP[InfoPanel]
    MP -- PropertyChange: view / selected / scale --> MF
    MF -- setScope --> NP
    NP -- execute --> NW[NewsSearchWorker] --> ND --> DB
    IP --> EP[ErdPanel]
```

### 5.4 리소스 (종류별)

| 경로 | 내용 |
|---|---|
| `data/map/peninsula.geojson` | 0단계: 남한·북한 두 덩어리 (15KB) |
| `data/map/sido.geojson` | 1단계: 시·도 + 북한 (76KB) |
| `data/map/sigungu.geojson` | 2단계: 전국 시·군·구 + 세종·북한 (450KB) |
| `data/map/gu.geojson` | 3단계: 특례시 일반구 + 나머지 시·군·구 (927KB) |
| `db/schema.sql` | 테이블 14개 정의 (기존 테이블을 지우고 새로 만듦) |
| `db/data.sql` | 시드 데이터 (지역·출처·레이어·언론사·분야·헤드라인·출처·키워드) |
| `secret.properties` | MySQL 접속 정보 (git 제외, 예시는 `secret.properties.example`) |
| `info/sections.txt`, `info/*.html` | 정보 탭 메뉴와 글 |

### 5.5 코드 품질에서 지킨 것

- **기능별 메서드 분리**: 예를 들어 `StartupWorker.doInBackground`는 `Database.isInstalled`·`install`, `RegionDao.findAll`, `NewsDao.findCategories`, `MapLayerDao.findFileNames`, `readMapLayers`, `step`을 차례로 부르는 줄거리만 있다. `MapPanel`은 단계 바꾸기 / 확대·이동 / 키보드 / 이벤트 / 그리기 구역으로 나뉜다.
- **의미 있는 이름**: `goBack`, `settle`, `childAt`, `enterableAt`, `isContext`, `isInstalled`, `install`, `findFileNames`, `findCategories`, `showStartupError` 등 하는 일이 이름에 드러난다.
- **주석**: 모든 클래스·메서드(익명 클래스의 메서드 포함)에 한국어 Javadoc. 상수에는 값의 뜻을 적었다 (예: `ZOOM_IN_STEP = 1.3 // 기준 배율의 1.3배 이상 키우면 한 단계 들어감`).
- **불변 데이터는 record**: `Region`, `Headline`, `MapRegion`, `MapView`, `MapLayers`, `StartupWorker.Result`, `SchemaReader.Table/Column`.
- **화면 스레드 규칙**: Swing 구성 요소는 EDT에서만 고치고, DB·파일은 `SwingWorker`에서.
- **SQL 안전**: 값은 모두 `PreparedStatement`로 넘기고, LIKE 특수 문자(`% _ \`)는 이스케이프.

---

## 6. 동작 방식

### 6.1 시작부터 첫 화면까지

```mermaid
sequenceDiagram
    participant EDT as 화면 스레드(EDT)
    participant W as StartupWorker(백그라운드)
    participant DB as 로컬 MySQL
    EDT->>EDT: NewsBandoApp.main → FlatLaf 설정 → MainFrame 생성
    EDT->>EDT: LoadingPanel 표시
    EDT->>W: execute()
    W->>DB: 5% secret.properties 읽고 연결 (DB가 없으면 만듦)
    W->>DB: isInstalled: map_layer에 행이 있는가
    W->>DB: 15% (처음만) schema.sql 실행 → data.sql 한 트랜잭션 → commit
    W->>DB: 30% region·category·map_layer 조회
    W->>W: 40~76% GeoJSON 4개 읽기 (메르카토르 투영)
    W->>DB: 95% DatabaseMetaData로 모든 테이블 구조 읽기
    W-->>EDT: publish/process → 진행 문구, setProgress → 진행 막대
    W-->>EDT: done() → Result
    EDT->>EDT: showMain: MapPanel·NewsPanel·InfoPanel 생성, 탭 표시
    EDT->>EDT: 1단계(대한민국) 화면, 뉴스 "전체 지역" 조회 시작
```

- 진행 문구는 `publish` → `process`(EDT)로, 진행률은 `setProgress` → `PropertyChangeListener`("progress")로 화면에 전달한다.
- `done()`에서 결과로 화면을 만들다 예외가 나도 실패로 처리해 같은 "다시 시도" 화면을 띄운다.

### 6.2 지도 단계와 좌표

**단계 모델 (`MapView`)**

| 단계 | 보이는 레이어 | 들어간 지역 | 하위 지역이 없는 지역 |
|---|---|---|---|
| 0 한반도 | `peninsula` | — | 북한 |
| 1 대한민국 (첫 화면) | `sido` | — | 세종(36), 북한(99) |
| 2 시·도 안 | `sigungu` | 시·도 | 특례시가 아닌 시·군·구 |
| 3 특례시 안 | `gu` | 특례시(수원·고양·용인·화성·창원) | 일반구 |

- 단계마다 단순화 비율이 달라 경계가 조금씩 어긋나므로 **한 화면에는 한 단계의 레이어만** 그린다. 2·3단계 레이어에는 배경으로 쓸 이웃 지역까지 같은 비율로 들어 있다.

**좌표 변환**

1. 읽을 때: 경도·위도 → 메르카토르 `x = λ(rad)`, `y = −ln(tan(π/4 + φ/2))` (화면처럼 아래가 커지게 부호 반전) → `Path2D`(짝홀 규칙).
2. 그릴 때: `화면 좌표 = k × 지도 좌표 + (tx, ty)` 하나의 확대·이동 값을 `AffineTransform`으로 적용.
3. 단계마다 "기준 화면"(`home(view)`)은 들어간 지역을 감싸는 사각형이 화면의 90%를 채우는 `k, tx, ty`다.

### 6.3 이벤트별 동작

| 입력 | 처리 메서드 | 동작 |
|---|---|---|
| 클릭 (4px 이하 움직임) | `MouseHandler.mouseReleased` → `handleClick` | 하위 지역이 있으면 그 단계로 들어감(`goTo`), 없으면 고름(`select`). 배경 시·군·구 → 그 시·도로, 배경의 다른 특례시 구 → 그 특례시로 |
| 드래그 | `mousePressed`·`mouseDragged`·`mouseReleased` | 누른 곳의 땅이 마우스를 따라오게 이동, 놓으면 `settle()` |
| Shift + 드래그 | 같은 메서드 → `setAngles` | 위아래 1px = 0.4° 기울이기(위로 = 더 기울어짐, 0~60°), 좌우 1px = 0.4° 돌리기. 놓아도 단계를 다시 정하지 않음 |
| 휠 / 두 손가락 스크롤 | `mouseWheelMoved` → `zoomAt` | 위로 = 확대, 아래로 = 축소(한 칸 약 1.15배, 마우스 위치 기준). 0.2초 멈추면 `settleTimer` → `settle()` |
| 마우스 움직임 | `mouseMoved` → `updateHover` | 마우스 아래 지역 강조 + 툴팁 (툴팁 부분만 다시 그림) |
| Tab / Shift+Tab | `onKey` → `moveFocus` | 들어간 지역을 차례로 고름(배경 제외), 끝에서 다음 구성 요소로 |
| Enter / Space | `onKey` → `handleClick` | 클릭과 같음 |
| Shift + 화살표 | `onKey` → `turnByKey` | ↑↓ 기울기 ±5°, →← 방향 ±5°. 0.15초 멈추면 `sharpTimer`가 선명하게 다시 그림 |
| Esc / 뒤로 버튼 | `MainFrame.bindEscape` / `backButton` → `goBack` | 한 단계 위로 |
| 창 크기 변경 | `componentResized` → `onResize` | 지금 단계를 화면에 다시 맞춤 |
| 초점 얻기·잃기 | `FocusHandler` | 키보드 초점 테두리 보이기·숨기기 |

### 6.4 자동 가운데 맞춤 (`settle`)

휠이 멈추거나 드래그가 끝나면, 지금 배율 `k`를 지금 단계의 기준 배율로 나눈 `ratio`로 다음 단계를 정한다.

| 조건 | 결과 |
|---|---|
| `ratio ≥ 1.3` | 마우스 아래(없으면 화면 가운데) 지역으로 한 단계 들어감. 많이 키웠으면 다음 단계 기준 배율을 넘는 만큼 여러 단계 |
| `ratio ≤ 0.8` | 한 단계 나옴. 많이 줄였으면 여러 단계 |
| 그 사이 | 같은 단계. 드래그로 화면 가운데가 옆 시·도(또는 특례시)로 옮겨졌으면 그 지역으로 |

정한 단계로 `goTo` → `animateTo`: `javax.swing.Timer`(15ms 간격)로 0.4초 동안 **화면 가운데의 지도 좌표는 직선으로, 배율은 로그로** 옮기고 cubic ease-in-out을 건다.

### 6.5 그리기와 캐시 (3D, D-031, D-034)

지도는 세 겹으로 나눠 무거운 것일수록 덜 자주 그린다.

1. **지역 그림(드레이프)** (`updateDrape`·`renderDrape`): 지금 단계의 지역들(배경 → 굵은 상위 테두리 → 채우기 → 얇은 경계)을 지도 좌표 사각형의 `BufferedImage`에 그린다. 단계가 바뀌거나, 보이는 땅을 덮지 못하거나, 해상도가 맞지 않을 때만 다시 그린다. 움직이는 동안은 돌려도 덮이게 가운데 둘레를 넉넉히 그리고 해상도는 절반까지 참는다.
2. **지형 프레임** (`drawTerrain` → `TerrainRenderer.render`): 보이는 곳에 촘촘한 격자(멈추면 4px, 움직이는 동안 8px)를 깔고 꼭짓점을 모형 높이(`Terrain`: (바탕 + 큰 흐름 기복 × 30) × 해안 경사, 바다 0)로 올려 `Camera`로 투영한 뒤, 음영을 꼭짓점 사이에 부드럽게 이어 드레이프 색을 칠한다(z-버퍼). 높이·음영은 두 높이 단계를 섞어 확대·축소해도 튀지 않는다. 화면을 32px 띠로 나눠 병렬 스트림으로 칠한다. 카메라·단계·해상도가 마지막 프레임과 같으면 다시 그리지 않는다.
3. **매번 그리는 것** (`paintComponent`): 지형 프레임을 붙인 뒤 강조·선택·초점(경계를 지형 높이에 올려 투영)·이름·툴팁·안내를 그린다.
4. **이름 글씨 이미지** (`labelSprite`): 흰 테두리를 두른 지역 이름을 단계가 바뀔 때 작은 이미지로 한 번 그려 두고, 매 프레임에는 그 이미지만 붙인다. 겹침 자리(`placeLabels`)는 카메라가 바뀔 때만 다시 계산한다.

카메라(`Camera`): 모형은 고정되어 있고 높이도 지도 좌표다. 화면 = k × (지도 − 가운데)를 방향만큼 돌리고, 높이 h = k × (z − 기준 높이). 기준 높이는 화면 가운데 땅의 거친 높이(`Terrain.pivotAt`)라 카메라가 땅 위를 중심으로 돌고 기운다. 화면 가운데를 바라보는 카메라(거리 = 화면 높이 × 1.5)가 기울기만큼 내려가 원근으로 본다. 클릭·마우스 올림(`pickAt`)은 화면 점에서 나온 광선을 가장 높은 곳부터 바다 높이까지 48칸으로 나눠 내려가다 처음 겉면 아래로 들어간 곳을 반씩 좁혀 찾는다. 휠 확대·드래그 이동은 기준 높이의 평면 위 점(`toWorld`)을 기준으로 한다.

부하를 줄이고 프레임률을 높이는 장치 (D-024):

- 글씨 이미지는 화면 장치와 같은 픽셀 형식(`GraphicsConfiguration.createCompatibleImage`)이라 형식 변환 없이 바로 붙는다. 드레이프·지형 프레임은 픽셀을 직접 쓰려고 `TYPE_INT_RGB`다.
- 최대 확대는 둘레 40km 안의 가장 높은 곳이 카메라 거리의 60%를 넘지 않는 배율까지라, 산이 카메라에 닿아 잘리지 않는다.
- 애니메이션 프레임 간격은 화면 주사율에 맞춘다(`frameIntervalMs`: 60Hz 16ms, 120Hz 8ms). 그보다 자주 그리면 보이지 않는 프레임만 늘어난다.
- 움직이지 않으면 그리지 않는다. 마우스가 같은 지역 안에서 움직이면 툴팁 자리만 다시 그린다.
- 위쪽 배율 표시는 소수 둘째 자리가 바뀔 때만 이벤트를 보낸다(드래그 중에는 보내지 않음).
- 뉴스 목록 제목은 HTML 라벨 대신 줄바꿈 글 상자(`JTextArea`)로 그려, 300칸을 채울 때 HTML 해석 부하가 없다. 지도 애니메이션과 목록 갱신이 겹쳐도 끊기지 않는다.

- 움직이는 동안(애니메이션·드래그·휠·키 회전, `isMoving`)은 지형을 화면 배율 1로 빠르게 그린다.
- 멈추면 화면 배율(레티나 2)로 선명하게 다시 그린다.

### 6.6 지역 이름 배치 (`LabelPlacer`)

단계가 바뀔 때 들어간 지역마다 이름 상자를 만들고 앞에서부터 놓는다. 이미 놓은 상자와 겹치면 원래 자리에서 가까운 순서로 위·아래 반 줄, 옆 반 글자씩 옮겨 보고(최대 위아래 6칸, 옆 2칸), 빈자리가 없으면 숨긴다(이름은 툴팁으로 확인).

### 6.7 지도 → 뉴스 목록 연결

```mermaid
sequenceDiagram
    participant MP as MapPanel
    participant MF as MainFrame
    participant NP as NewsPanel
    participant NW as NewsSearchWorker
    participant DB as MySQL
    MP->>MF: firePropertyChange("view" 또는 "selected")
    MF->>MF: updateNewsScope(): 고른 지역 > 들어간 지역 > 전체
    MF->>NP: setScope(code, 제목, 경로)
    NP->>NP: requestId++ , "불러오는 중…"
    NP->>NW: execute(범위, 검색어, 분야)
    NW->>DB: NewsDao.find (새 연결, PreparedStatement, JOIN)
    DB-->>NW: 헤드라인 목록
    NW-->>NP: done() → id == requestId 이면 목록 표시, 아니면 버림
```

- 검색칸은 `DocumentListener`가 글자 변화마다 0.3초 `Timer`를 다시 걸어, 입력을 멈췄을 때 한 번만 조회한다. Enter를 누르면 바로 조회한다.
- 분야 선택 상자는 `ActionListener`로 바로 조회한다.
- 범위가 바뀌어도 검색어·분야는 유지된다.

---

## 7. 스레드

### 7.1 스레드 지도

| 스레드 | 무엇 | 어디서 | 하는 일 |
|---|---|---|---|
| 화면 스레드(EDT) | Swing 기본 | 모든 Swing 구성 요소 | 화면 만들기·그리기·이벤트 처리 |
| 백그라운드 1 | `StartupWorker extends SwingWorker<Result, String>` | `MainFrame.startLoading` | 파일 읽기, DB 연결·스키마·저장, 지도 읽기, 고도 읽기(`Terrain.load`), 구조 읽기 |
| 백그라운드 2 | `NewsSearchWorker extends SwingWorker<List<Headline>, Void>` | `NewsPanel.reload` | 헤드라인 DB 조회 (조회마다 새로 실행) |
| EDT 타이머 | `javax.swing.Timer` × 4 | `MapPanel.animation`, `MapPanel.settleTimer`, `MapPanel.sharpTimer`, `NewsPanel.searchTimer` | 화면 이동 애니메이션(15ms), 휠 멈춤 판단(200ms), 키 회전 멈춤 판단(150ms), 검색어 입력 지연(300ms) |
| 병렬 칠하기 | 병렬 스트림(ForkJoin 공용 풀) | `TerrainRenderer.rasterize` | 지형 삼각형을 화면 띠별로 나눠 칠함. 화면 스레드가 끝날 때까지 기다리고, 띠마다 픽셀이 겹치지 않아 잠금이 없다. Swing 구성 요소는 건드리지 않는다 |

### 7.2 스레드 사이 규칙과 그 이유

| 규칙 | 구현 | 이유 |
|---|---|---|
| Swing은 EDT에서만 고친다 | `SwingUtilities.invokeLater`로 창 열기, 결과는 `process`·`done`(EDT)에서만 화면에 반영 | Swing은 스레드 안전하지 않다 |
| 오래 걸리는 일은 백그라운드 | 파일·DB·GeoJSON 파싱은 `doInBackground` | 화면이 멈추지 않게 |
| 진행 상황 전달 | `setProgress` + `PropertyChangeListener`, `publish` → `process` (여러 번 모이면 마지막 문구만) | 백그라운드에서 화면을 직접 건드리지 않고 알리기 |
| 늦게 끝난 조회 버리기 | `NewsPanel.requestId`를 조회마다 올리고, 결과가 왔을 때 번호가 같을 때만 표시 | 빠르게 지역을 바꾸면 조회 순서와 끝나는 순서가 달라질 수 있다 |
| 연결을 같이 쓰지 않음 | `NewsDao.find`가 조회마다 `db.open()`으로 새 연결 | `Connection`은 스레드 사이에 나눠 쓰면 안전하지 않다 |
| 타이머는 EDT에서 | 애니메이션·지연은 `javax.swing.Timer` | 화면 값(`k, tx, ty`)을 잠금 없이 고칠 수 있다 |
| 중단 처리 | `InterruptedException`이면 인터럽트 상태를 되살리고 오류로 알림 | 스레드 중단 신호를 잃지 않게 |

---

## 8. DB

### 8.1 구성

| 항목 | 값 |
|---|---|
| DB | 그 PC에 설치된 MySQL 8 이상 (localhost) |
| 접근 | 순수 JDBC (`java.sql`) + MySQL Connector/J 9.6 |
| 접속 정보 | `src/main/resources/secret.properties` (git 제외, UTF-8): `db.url`, `db.user`, `db.password` |
| 주소 | `jdbc:mysql://localhost:3306/newsbando?createDatabaseIfNotExist=true&characterEncoding=UTF-8` |
| 처음 설치 | `map_layer`에 행이 없으면 `schema.sql` → `data.sql`(한 트랜잭션) 실행 |

### 8.2 ERD (테이블 14개)

![ERD](erd.png)

| 묶음 | 테이블 | 관계 |
|---|---|---|
| 지역 | `region_level`, `region`, `data_source` | `region_level` 1:N `region`, `region` 1:N `region`(상위 지역, 자기 참조), `data_source` 1:N `region` |
| 지도 | `map_layer` | `region_level` 1:N `map_layer` (그 단계에서 고르는 지역 단계, 0단계는 NULL) |
| 뉴스 | `press_type`, `press`, `category`, `headline`, `headline_source` | `press_type` 1:N `press`, `press` 1:N `headline`, `category` 1:N `headline`, `region` 1:N `headline`, `headline` 1:0..1 `headline_source` |
| 키워드 | `keyword`, `headline_keyword` | `headline` N:M `keyword` |
| 요약 (추후) | `llm_model`, `region_summary`, `summary_headline` | `region` 1:N `region_summary`, `llm_model` 1:N `region_summary`, `region_summary` N:M `headline` |

인스턴스(시드): region_level 3, data_source 2, region 265, map_layer 4, press_type 2, press 38, category 7, headline 2,310, headline_source 85, keyword 30, headline_keyword 3,114. 요약 테이블 3개는 LLM 요약을 구현할 때 채운다.

### 8.3 SQL 작업

| 작업 | 메서드 | SQL·JDBC 기법 |
|---|---|---|
| 설치 여부 | `Database.isInstalled` | `DatabaseMetaData.getTables` + `COUNT(*)` |
| 설치 | `Database.install` | `schema.sql`(DROP·CREATE, 바로 커밋됨) → `setAutoCommit(false)` → `data.sql` → `commit`, 실패하면 `rollback` |
| 지역 | `RegionDao.findAll` | `SELECT code, name, level_code, parent_code FROM region` |
| 지도 레이어 | `MapLayerDao.findFileNames` | `SELECT file_name FROM map_layer ORDER BY stage` |
| 분야 | `NewsDao.findCategories` | `SELECT name FROM category ORDER BY name` |
| 헤드라인 | `NewsDao.find` | `WITH RECURSIVE`로 하위 지역 코드를 모으고 `headline`·`press`·`category` JOIN. 검색어 `LIKE ?`(이스케이프), 분야 `(? = '' OR c.name = ?)`, `ORDER BY news_date DESC, id` |
| ERD | `SchemaReader.read` | `getTables`·`getColumns`·`getPrimaryKeys`·`getImportedKeys`, `COUNT(*)` |

범위 조회 SQL:

```sql
WITH RECURSIVE scope (code) AS (
    SELECT code FROM region WHERE code = ?
    UNION ALL
    SELECT r.code FROM region r JOIN scope s ON r.parent_code = s.code
)
SELECT h.region_code, h.news_date, p.name, c.name, h.title
FROM headline h
JOIN press p ON p.id = h.press_id
JOIN category c ON c.id = h.category_id
JOIN scope s ON s.code = h.region_code
WHERE h.title LIKE ? AND (? = '' OR c.name = ?)
ORDER BY h.news_date DESC, h.id
```

### 8.4 데이터 흐름

```
schema.sql · data.sql (JAR 안) ─ 처음 연결할 때만 ─▶ 로컬 MySQL ─┬─ 시작: region·category·map_layer
                                                                ├─ 지도 탭: NewsDao.find (조회마다 새 연결)
                                                                └─ 정보 탭: SchemaReader → ERD
```

## 9. 데이터

### 9.1 지역 (`region`)

- 265곳: 시·도 17, 시·군·구 229, 일반구 19. 원칙: 모든 지역은 시·군 단위까지, 특례시(수원·고양·용인·화성·창원)만 그 안의 일반구까지. 세종은 하위 없음, 북한은 단일 지역(`99`, 출처 Natural Earth)
- 지역 코드는 GeoJSON과 DB에서 같은 값. 목록은 지도 도구(`tools/map/make_regions_csv.py` → `tools/map/regions.csv`)로 만든 것을 시드로 옮겼다

### 9.2 지도 (GeoJSON 4단계)

| 단계 | 파일 | 단순화 비율 |
|---|---|---|
| 0 | `peninsula.geojson` | 0.05% |
| 1 | `sido.geojson` | 0.3% |
| 2 | `sigungu.geojson` | 1% |
| 3 | `gu.geojson` | 3% |

- 출처: 통계청 SGIS 행정동 경계를 가공한 vuski/admdongkor (CC BY 4.0 + 공공누리 1유형), 북한은 Natural Earth(퍼블릭 도메인)
- 가공: `tools/map/build-map-data.sh`(mapshaper로 합치기·단순화) + `smooth_topojson.py`(이웃이 같이 쓰는 경계선을 TopoJSON arc 단위로 한 번만 둥글게 다듬어 틈이 생기지 않음). 각 지역에 이름 기준점(`lx, ly`)을 미리 넣음

### 9.3 헤드라인 (`headline` 외)

- 2,310건 (231개 지역 × 10건). 지어낸 헤드라인 2,225건(가상 언론사 4곳, "(가상)" 표시) + 실제 기사 제목 85건(실제 언론사·게재일을 출처로 표시, 주소는 `headline_source`에만 있고 화면에 없음, 게재일 미확인 33건은 `date_confirmed = FALSE`)
- 분야 7개: 관광·문화·생활·경제·교통·날씨·교육
- 키워드 30개: 방문객·코스·야간·체험·음악회·상권·향토음식 등 제목에 자주 나오는 낱말과 그 낱말이 들어간 헤드라인
- 원본은 `data.sql`. 처음 원본인 `docs/지역별_뉴스헤드라인.txt`를 한 번 변환해 만들었다

---

## 10. 오류 처리

| 상황 | 처리 | 사용자가 보는 것 |
|---|---|---|
| MySQL이 꺼져 있음 / 주소가 틀림 (SQLState `08…`) | `LoadingPanel.describe`가 구분 | "MySQL이 켜져 있는지, db.url이 맞는지 확인" + 다시 시도 |
| 로그인 실패 (SQLState `28…`) | 같은 곳 | "db.user·db.password 확인 후 다시 빌드" |
| `secret.properties` 없음 | `Database.fromSecretFile` | "example을 복사해 접속 정보를 적고 다시 빌드" |
| 그 밖의 DB 오류 | 같은 곳 | 원래 메시지 |
| 리소스 파일 없음·형식 오류 | `Resources.reader`·`GeoJsonReader`가 `IOException` | 이유 + 다시 시도 |
| 시드 설치 중 실패 | `Database.install`이 `rollback`, 되돌리기 실패는 원래 오류에 덧붙임. 다음 실행 때 다시 설치 | 원래 실패 이유 |
| 불러온 뒤 화면 만들기 실패 | `StartupWorker.done`이 `RuntimeException`을 잡아 실패로 알림, 만들다 만 탭은 지움 | 같은 다시 시도 화면 |
| 헤드라인 조회 실패 | `NewsSearchWorker` → `NewsPanel.showError` | 목록을 비우고 개수 자리에 "불러오지 못했습니다 + 이유" |
| 지도를 분할 막대로 끝까지 접음 (너비 0) | `hasArea()` 검사로 그리기·애니메이션 건너뜀 | 다시 펴면 `onResize`가 맞춤 |
| 움직이는 중 다른 배율 모니터로 창 이동 | 지형 프레임 열쇠에 화면 배율이 있어 다시 그림 | 흐려지지 않음 |

---

## 11. 빌드·실행·배포

1. MySQL을 켜고 사용자를 만든다: `CREATE USER 'newsbando'@'localhost' …; GRANT ALL PRIVILEGES ON newsbando.* TO 'newsbando'@'localhost';`
2. `secret.properties.example`을 `secret.properties`로 복사해 비밀번호를 적는다.

```bash
mvn clean package                 # target/newsbando.jar (MySQL 드라이버·Gson·FlatLaf 포함)
java -jar target/newsbando.jar    # 실행 (처음이면 테이블·시드 설치)
```

- 배포판: jpackage로 Java 실행 환경을 함께 묶는다 (`tools/dist/`). 받는 PC에 Java는 필요 없지만 MySQL과 같은 접속 계정은 있어야 한다 (접속 정보가 빌드 때 JAR에 들어감).
- 프로그램 코드는 OS와 상관없이 같고, OS 차이는 배포 스크립트에만 있다.

---

## 12. 필수 요구사항 대응표 (보고서용)

| 요구사항 | 클래스 | 메서드 / 내용 |
|---|---|---|
| Swing GUI | `app.MainFrame` | `JFrame`, `CardLayout`, `JTabbedPane`, `JSplitPane`, `createTopBar`, `createCredit` |
| | `map.MapPanel` | `paintComponent`, `drawTerrain`, `renderDrape`(Java2D, `AffineTransform`, `Path2D`), `projectShape`, `paintLabels`, `paintTooltip` |
| | `map.TerrainRenderer`, `map.Camera` | `render`(z-버퍼 3D 지형), `project`, `pick` |
| | `news.NewsPanel` | `JTextField`, `JComboBox`, `JList` + `HeadlineRenderer`(`ListCellRenderer`) |
| | `info.InfoPanel`, `info.ErdPanel` | `JList` 메뉴 + `JEditorPane`(HTML), ERD 직접 그리기 |
| | `app.LoadingPanel` | `JProgressBar`, 오류 `JTextArea`, 다시 시도 `JButton` |
| 이벤트 처리 | `map.MapPanel.MouseHandler` | `mousePressed`·`mouseDragged`·`mouseReleased`·`mouseMoved`·`mouseExited`·`mouseWheelMoved` |
| | `map.MapPanel` | `onKey`(KeyListener), `FocusHandler`(FocusListener), `componentResized`(ComponentListener), `firePropertyChange` |
| | `app.MainFrame` | `showMain`(PropertyChangeListener 3개), `bindEscape`(InputMap·ActionMap), 뒤로 버튼 ActionListener |
| | `news.NewsPanel` | `createHeader`(DocumentListener, ActionListener), `createList`(ComponentListener) |
| 스레드 | `app.StartupWorker` | `SwingWorker`: `doInBackground`, `publish`/`process`, `setProgress`, `done` |
| | `news.NewsSearchWorker` | `SwingWorker`: `doInBackground`, `done` |
| | `news.NewsPanel` | `reload`(요청 번호로 늦은 결과 버리기), `searchTimer` |
| | `map.MapPanel` | `animateTo`(`javax.swing.Timer`), `settleTimer` |
| DB 연동 | `db.Database` | `fromSecretFile`, `open`(DriverManager), `isInstalled`(DatabaseMetaData), `install`(트랜잭션) |
| | `region.RegionDao` | `findAll` |
| | `map.MapLayerDao` | `findFileNames` |
| | `news.NewsDao` | `find`(WITH RECURSIVE, JOIN, PreparedStatement), `findCategories` |
| | `db.SchemaReader` | `read`(DatabaseMetaData) |

---

## 13. 평가 항목별 점검과 남은 일

| 평가 항목 | 지금 상태 | 남은 일·주의 |
|---|---|---|
| 기능 완성도 | 지도 4단계 탐색, 지역별 뉴스, 검색·필터, 정보 탭, 오류 복구까지 동작 | 로컬 LLM 지역 한 문장 요약은 추후 구현 (테이블만 있음). 보고서에는 "예정"으로 쓴다 |
| UI/UX | 애니메이션, 강조·툴팁, 이름 겹침 처리, 키보드 조작, 진행 막대 | 색·선 스타일은 참고 이미지를 받은 뒤 맞추기로 한 상태 (미결정). 휠 단계 기준(1.3/0.8)·단순화 비율은 데모를 보며 조정 예정 |
| 코드 품질 | 기능별 패키지, 모든 메서드 Javadoc, record, PreparedStatement | `MapPanel`이 약 1252줄로 가장 크다. 구역 주석으로 나뉘어 있지만, 심사에서 "한 클래스가 크다"는 지적을 받을 수 있다. 자동 테스트(JUnit)는 없다 (미결정) |
| 결과보고서 | 이 문서와 README의 대응표를 바탕으로 작성 | 맨 앞장에 시연 영상 유튜브 링크, 실행 화면 캡처, 어려웠던 점(예: 경계 틈 없애기, 캐시 그리기, 늦은 조회 버리기, DB 파일 잠김 처리), 지도 출처 문구(`DATA_SOURCE.md`) |
| 시연 영상 (3분 이내, 편집 포함) | — | 추천 순서: 시작 진행 막대 → 휠로 확대해 경기도 → 수원시 → 장안구 클릭으로 뉴스 좁히기 → 검색·분야 → 뒤로/Esc·드래그로 옆 시·도 → 키보드 조작 → 정보 탭 ERD → 두 번 실행 시 안내 |
| 스레드 | `SwingWorker` 2개 + Timer 3개, EDT 규칙과 늦은 결과 버리기 | 보고서에 7.2절의 "왜 이렇게 했는지"를 함께 쓰면 좋다 |
| DB | 로컬 MySQL + JDBC, 테이블 14개 ERD, 시드 트랜잭션, 재귀 조회·JOIN·메타데이터 | 보고서에 `docs/erd.png`와 8.2절 관계 표를 넣는다. 요약 테이블 3개는 비어 있으니 "추후 구현"으로 밝힌다 |
