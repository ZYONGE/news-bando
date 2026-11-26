# CLAUDE.md

이 저장소에서 작업하는 AI 에이전트와 개발자를 위한 프로젝트 설명과 개발 규칙이다.

> 이 문서는 **`java-web-version` 브랜치** 기준이다. `main` 브랜치는 iOS 앱(React Native) + Spring Boot 구조이고 규칙도 다르다.

## 프로젝트 설명

**뉴스반도 (NewsBando) — Java 웹 버전** — 지도에서 지역을 고르면 그 지역의 뉴스 헤드라인 목록을 보여주는 웹 서비스. Java 과목 기말고사 대체 과제용 학습 프로젝트.

- **localhost 안에서만** 동작: Tomcat 9 + 로컬 MySQL
- Java 17, Maven(WAR), Servlet 4.0 (`javax.servlet`) JSON API
- 화면: 정적 HTML + CSS + JavaScript, D3.js로 GeoJSON 지도를 SVG로 그림
- **외부 API 사용 안 함** (외부 뉴스 API, 외부 LLM API 모두)
- 뉴스 데이터: 직접 만든 헤드라인 약 500개(가상 언론사)를 txt 파일 하나(`src/main/resources/data/news/headlines.txt`)에 지역별 구역으로 적음 → Java 리더로 읽기 → (지금) 서버 메모리 / (DB 개설 후) MySQL. 지역 분류는 로컬 LLM 스크립트(`tools/news/`, 본체 미정)
- 지역: 시·도 → 시·군·구 → (특례시만) 일반구, 북한은 단일 지역

자세한 내용은 아래 문서가 기준이다.

| 문서 | 내용 |
|---|---|
| [docs/DECISION.md](docs/DECISION.md) | **현재 유효한 결정**, 미결정 항목 |
| [docs/DECISION_LOG.md](docs/DECISION_LOG.md) | 과거 결정과 변경 이유 (추가만 함) |
| [docs/DATA_SOURCE.md](docs/DATA_SOURCE.md) | 지도 데이터 출처·라이선스·가공 방법 |
| [README.md](README.md) | 실행 방법, 디렉토리 구조 |

## ⚠️ 현재 단계

- 지도 작업은 **트랙 1 (지도 데이터)** → **트랙 2 (그래픽 적용)** 순서다. 트랙 1과 트랙 2 동작 데모는 완료, 스타일은 사용자의 참고 이미지를 받은 뒤 맞춘다.
- **함부로 코드를 짜지 않는다.** 사용자가 특정 작업을 명시적으로 요청한 경우에만 코드를 작성·수정한다.
  - "어떻게 만들지", "설계해 줘" 같은 요청은 코드가 아니라 문서·설명으로 답한다.
  - 코드가 필요해 보이면 먼저 사용자에게 묻는다.
- `docs/DECISION.md`의 **미결정 항목**에 걸린 기능은 결정 전까지 구현하지 않는다.
- Java 코드는 `com.newsbando.news`(헤드라인 리더 + `/api/news` 서블릿)뿐이다. 서블릿은 서버가 시작될 때 `headlines.txt`를 읽으므로, 파일을 고치면 다시 빌드·배포해야 한다. 형식은 `docs/DECISION.md` 5절.
- 지도 데이터는 화면 단계마다 단순화 비율이 다르다. 한 화면에는 한 단계의 레이어만 그린다 (경계가 조금씩 어긋나므로).
- GeoJSON 바깥 고리는 반드시 시계 방향이어야 한다 (`smooth_topojson.py`가 맞춤). RFC 7946 방향이면 d3-geo가 도형을 지구 전체로 그린다.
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
- **Java 외의 파일은 종류별로** 나눈다: `webapp/css/`, `webapp/js/`, `webapp/js/lib/`, `webapp/data/`, `webapp/mock/`, `resources/data/`, `resources/data/news/`
- **모든 메소드(함수)에 설명 주석을 단다.** Java는 Javadoc, JavaScript는 JSDoc, 스크립트도 같다.
- Tomcat 9는 Servlet 4.0이므로 `javax.servlet.*`를 쓴다. `jakarta.*`(Tomcat 10 이상용)를 쓰지 않는다.
- 외부 API를 부르지 않는다. 라이브러리는 무료·오픈소스만, CDN 대신 로컬 파일로 둔다.
- 지역 코드(`code`)는 GeoJSON, `regions.csv`, DB, API에서 모두 같은 값을 쓴다.
- 비밀 값(DB 비밀번호 등)은 `src/main/resources/secret.properties`에만 둔다 (`.gitignore` 대상). 절대 커밋하지 않는다.
- 변경 후 빌드(`mvn package`)해서 확인한다.

### 3. 저작권·법률 준수

- 모든 작업은 저작권·법률에 근거한 범위 안에서 한다.
- 헤드라인은 직접 만든 샘플 데이터이고 언론사 이름은 가상으로 만든다. 화면에 "샘플 데이터"를 표시한다. 크롤링하지 않는다.
- 지도 데이터 출처(admdongkor·SGIS, CC BY 4.0 + 공공누리 1유형)를 보고서와 화면 하단에 반드시 표기한다. 문구는 `docs/DATA_SOURCE.md`.
- 위키백과 문장, 언론사 로고 등 제3자 저작물·상표를 허락 없이 쓰지 않는다.

### 4. 정치 중립

- 특정 정치색을 드러내지 않는다. 문구·샘플 헤드라인·LLM 분류 지시문·정렬 모두 해당된다.

### 5. Git

- 커밋·푸시는 사용자가 요청할 때만 한다.
- 커밋 메시지는 영어로 쓴다.
- 원격: `https://github.com/ZYONGE/news-bando` (비공개). 공개 범위가 정해지기 전까지 공개로 바꾸지 않는다.

### 6. 문서

- 문서는 한국어로 쓴다.
- 결정·제약이 바뀌면 README의 관련 부분(기술 스택, 실행 방법)도 함께 맞춘다.

## 명령어

```bash
mvn package                                         # target/newsbando.war 생성
cp target/newsbando.war "$CATALINA_HOME/webapps/"   # Tomcat 9에 배포
"$CATALINA_HOME/bin/catalina.sh" run                # Tomcat 9 실행 → http://localhost:8080/newsbando/
tools/map/build-map-data.sh                         # 지도 GeoJSON 다시 만들기 (원본은 tools/map/source/, L0_SIMPLIFY~L3_SIMPLIFY로 단계별 비율 조정)
python3 -I tools/map/make_regions_csv.py            # regions.csv 다시 만들기
curl 'http://localhost:<포트>/newsbando/api/news?region=41111'   # 뉴스 API 확인
```

## 로컬 환경 메모

- **JDK**: 이 Mac의 기본 `java`는 17(Temurin)이라 따로 설정할 필요가 없다. Homebrew로 openjdk@21, openjdk 27(Maven 의존성)도 설치되어 있다.
- **Maven 3.10.2**: Homebrew로 설치함 (2026-11-24). Maven이 JDK 27로 돌기 때문에 빌드할 때 `JAVA_HOME=/opt/homebrew/opt/openjdk@17`을 지정한다.
- **Tomcat 9.0.117**: `CATALINA_HOME=/Users/jiyongkim/Developer/Server/apache-tomcat-9.0.117` (직접 설치, 다른 프로젝트도 같이 씀).
  - 공용 `conf/server.xml`·`webapps/`는 고치지 않는다. 이 프로젝트는 따로 만든 `CATALINA_BASE`(conf 복사 + 포트만 바꿈)로 띄운다.
- **Node.js 24**: mapshaper를 `npx -y mapshaper@0.8.7`로 실행한다 (전역 설치 안 함).
- **데모 실행**: `mvn clean package` → WAR를 `CATALINA_BASE/webapps/`에 복사 → `catalina.sh run`. 이전 빌드의 클래스가 남지 않도록 `clean`을 꼭 넣는다.
- **지도 원본 데이터**: `tools/map/source/`에 받아 둔다 (약 48MB, `.gitignore` 대상). 받는 주소는 `docs/DATA_SOURCE.md`.
- **MySQL 9.6.0**: Homebrew `mysql`로 설치되어 있다 (평소엔 꺼져 있음). DB는 추후 개설.
- **포트**: 8080은 다른 프로젝트의 Tomcat이나 Docker 컨테이너(Oracle ORDS)가 쓰고 있을 수 있다. 그쪽은 건드리지 말고, 비어 있는 다른 포트로 띄운 뒤 사용자에게 `http://localhost:<포트>/newsbando/` 주소를 알려 준다.
