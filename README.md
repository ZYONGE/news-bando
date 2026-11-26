# 뉴스반도 (NewsBando) — Java 웹 버전

지도에서 지역을 고르면 그 지역의 뉴스 헤드라인 목록을 보여주는 웹 서비스 (localhost 전용, Java 과목 기말고사 대체 과제)

> 이 README는 `java-web-version` 브랜치 기준입니다. iOS 앱 버전은 `main` 브랜치에 있습니다.

## 목차

- [기술 스택](#기술-스택)
- [동작 방식](#동작-방식)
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
| 언어 | Java 17 |
| 빌드 | Maven (WAR) |
| 서버 | Servlet 4.0 (`javax.servlet`) JSON API |
| WAS | Apache Tomcat 9 |
| 화면 | HTML + CSS + JavaScript, D3.js (로컬 파일) |
| DB | MySQL (로컬) |
| 지도 데이터 가공 | mapshaper |

결정 사항과 미결정 항목은 [docs/DECISION.md](docs/DECISION.md), 결정 이력은 [docs/DECISION_LOG.md](docs/DECISION_LOG.md), 지도 데이터 출처는 [docs/DATA_SOURCE.md](docs/DATA_SOURCE.md).

## 동작 방식

1. 직접 만든 헤드라인(약 500개, 가상 언론사)을 txt 파일 하나에 지역별 구역으로 적습니다. 서버가 시작될 때 Java 리더가 읽어 둡니다. (MySQL 저장은 DB 개설 후, 지역 분류용 로컬 LLM 스크립트는 예정)
2. 첫 화면에는 남한 지도가 보이고, 줌 아웃하면 한반도 전체가 보입니다.
3. 지역을 클릭하거나 휠로 확대하면 시·도 → 시·군·구 → (특례시) 일반구로 들어갑니다.
4. 더 나뉘지 않는 지역을 누르면 그 지역의 헤드라인 목록이 나옵니다.

> 현재 지도 데이터(트랙 1), 지도 동작 데모(트랙 2), 헤드라인 txt 파일과 뉴스 API(`/api/news?region=코드`)까지 만들어져 있습니다. 헤드라인은 예시 몇 줄뿐이고, DB와 LLM 분류 스크립트는 아직 없습니다.

### 지도 조작

| 동작 | 결과 |
| --- | --- |
| 휠 / 두 손가락 스크롤 아래로 | 확대 → 멈추면 마우스 아래 지역(시·군·구, 구)으로 들어가 가운데에 맞춤 |
| 휠 / 두 손가락 스크롤 위로 | 축소 → 멈추면 위 단계로, 끝까지 줄이면 한반도 전체(0단계) |
| 핀치 (트랙패드) | 벌리면 확대, 오므리면 축소 (멈춘 뒤는 휠과 같음) |
| 드래그 | 이동 → 놓으면 화면 가운데 지역에 맞춤 (옆 지역으로 옮겼으면 그 지역으로) |
| 클릭 | 하위 지역이 있으면 그 지역으로 확대, 없으면 오른쪽 패널에 지역 표시 |
| 뒤로 버튼 / Esc | 한 단계 위로 |
| Tab · Enter · 스페이스 | 키보드로 지역 고르기 · 들어가기 (마우스 클릭과 같음) |

## 디렉토리 구조

Java 파일은 **기능별**, 그 밖의 파일은 **종류별**로 나눕니다.

```
news-bando/
├── pom.xml
├── src/main/
│   ├── java/com/newsbando/news/     # 헤드라인 리더, /api/news 서블릿
│   ├── resources/data/
│   │   ├── regions.csv              # 지역 목록 (매칭·DB용)
│   │   └── news/headlines.txt       # 헤드라인 (지역별 구역)
│   └── webapp/
│       ├── index.html               # 지도 화면
│       ├── css/map.css              # 지도 스타일 (색·선은 CSS 변수)
│       ├── js/map.js                # 지도 그리기, 휠·트랙패드·클릭 처리
│       ├── js/lib/d3.min.js         # D3 7.9.0 (로컬)
│       └── data/                    # 지도 GeoJSON (peninsula, sido, sigungu, gu)
├── tools/map/
│   ├── build-map-data.sh            # 지도 GeoJSON 생성 (mapshaper)
│   ├── smooth_topojson.py           # 경계선을 둥글게 다듬기
│   ├── make_regions_csv.py          # regions.csv 생성
│   └── source/                      # 원본 데이터 (git 제외)
├── tools/news/                      # 헤드라인 지역 분류 스크립트 (예정, 규칙은 README.md)
├── docs/
│   ├── DECISION.md                  # 현재 결정 사항 · 미결정 항목
│   ├── DECISION_LOG.md              # 결정 이력
│   └── DATA_SOURCE.md               # 지도 데이터 출처 · 가공 방법
├── CLAUDE.md                        # 개발 규칙과 프로젝트 설명
├── README.md
├── LICENSE
└── .gitignore
```

## How to Run

### 요구 사항

| 도구 | 버전 | 비고 |
| --- | --- | --- |
| JDK | 17 | |
| Maven | 3.9 이상 | macOS: `brew install maven` |
| Tomcat | 9.0.x | [tomcat.apache.org](https://tomcat.apache.org/download-90.cgi)에서 받아 압축을 풉니다. Tomcat 10 이상은 `jakarta` 패키지를 써서 동작하지 않습니다 |
| MySQL | 9 | macOS: `brew install mysql`. DB 기능을 만들 때 필요 |
| Node.js | 24 이상 | 지도 데이터를 다시 만들 때만 필요 |

### 빌드와 실행

`CATALINA_HOME`은 Tomcat 9의 압축을 푼 폴더입니다.

```bash
mvn package                                         # target/newsbando.war 생성
cp target/newsbando.war "$CATALINA_HOME/webapps/"   # Tomcat 9에 배포
"$CATALINA_HOME/bin/catalina.sh" run                # Tomcat 9 실행
```

브라우저에서 http://localhost:8080/newsbando/ 를 엽니다.

- 8080 포트가 사용 중이면 `server.xml`의 `<Connector port="8080"`을 비어 있는 다른 포트로 바꾸고, 그 포트로 접속합니다.
- 비밀 값(DB 비밀번호 등)은 `src/main/resources/secret.properties`에 둡니다. 이 파일은 `.gitignore` 대상입니다.

## 헤드라인 넣기

`src/main/resources/data/news/headlines.txt`에 지역별 구역을 나눠 적습니다. 지역 코드는 `src/main/resources/data/regions.csv`의 `code`입니다.

```
[41111 수원시 장안구]
2026-11-20 | 반도일보(가상) | 문화 | 장안구 주민센터에서 가을 음악회 열려
```

- 한 줄은 `날짜 | 언론사 | 분야 | 제목`이고, 날짜는 `YYYY-MM-DD`입니다.
- 지역을 정하지 않은 헤드라인은 `[미분류]` 구역에 적습니다. 화면에는 나오지 않고, 나중에 로컬 LLM 스크립트(`tools/news/`)가 지역 구역으로 옮깁니다.
- 잘못된 줄은 건너뛰고 Tomcat 로그(`logs/localhost.<날짜>.log`)에 줄 번호가 남습니다.
- 파일을 고친 뒤에는 다시 빌드·배포해야 화면에 반영됩니다.

## 지도 데이터 다시 만들기

원본 파일 두 개를 `tools/map/source/`에 받은 뒤 실행합니다. 받는 주소는 [docs/DATA_SOURCE.md](docs/DATA_SOURCE.md)에 있습니다.

```bash
tools/map/build-map-data.sh                  # src/main/webapp/data/*.geojson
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

- 행정구역 경계: 통계청 SGIS 행정동 경계(공공누리 제1유형)를 가공한 [vuski/admdongkor](https://github.com/vuski/admdongkor) (CC BY 4.0). 화면 하단과 보고서에 출처를 표기합니다.
- 북한 경계: [Natural Earth](https://www.naturalearthdata.com) (퍼블릭 도메인)
- 뉴스 헤드라인은 직접 만든 **샘플 데이터**이며 언론사 이름은 가상입니다.
- 외부 API와 크롤링을 쓰지 않습니다. 유료·저작권 문제가 있는 서비스를 쓰지 않습니다.
- 특정 정치색을 드러내지 않습니다.

## License

이 프로젝트의 소스 코드는 [MIT License](LICENSE)를 따릅니다. 지도 데이터는 각 출처의 라이선스를 따릅니다 ([docs/DATA_SOURCE.md](docs/DATA_SOURCE.md)).

## Author

**Jiyong Kim** — [GitHub](https://github.com/ZYONGE)
