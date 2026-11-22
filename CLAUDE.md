# CLAUDE.md

이 저장소에서 작업하는 AI 에이전트와 개발자를 위한 프로젝트 설명과 개발 규칙이다.

> 이 문서는 **`java-web-version` 브랜치** 기준이다. `main` 브랜치는 iOS 앱(React Native) + Spring Boot 구조이고 규칙도 다르다.

## 프로젝트 설명

**뉴스반도 (NewsBando) — Java 웹 버전** — 한반도 칸 지도에서 시·도를 누르면, 그 지역으로 분류된 뉴스 헤드라인 목록을 보여주는 웹 페이지.

- 학습용 사이드 프로젝트. 사업 아님
- **localhost 안에서만** 동작: Tomcat 9 + 로컬 MySQL
- Java 21, Maven(WAR), Servlet + JSP (`javax.servlet`), 화면은 HTML·CSS
- **외부 API 사용 안 함**
- 뉴스 데이터: 사용자가 직접 쓴 헤드라인 텍스트 파일(500개 이상) → 자바 파일 리더로 읽음 → localhost의 LLM을 실행 중에 호출해 시·도별로 분류 → MySQL 저장

자세한 내용은 아래 문서가 기준이다.

| 문서 | 내용 |
|---|---|
| [docs/DECISION.md](docs/DECISION.md) | **현재 유효한 결정**, 미결정 항목 |
| [docs/DECISION_LOG.md](docs/DECISION_LOG.md) | 과거 결정과 변경 이유 (추가만 함) |
| [README.md](README.md) | 실행 방법, 디렉토리 구조 |

## ⚠️ 현재 단계: 논리 설계 단계

- 지금은 기능·데이터 흐름을 정하는 **논리 설계 단계**다.
- **함부로 코드를 짜지 않는다.** 사용자가 특정 코드 작업을 명시적으로 요청한 경우에만 코드를 작성·수정한다.
  - "어떻게 만들지", "설계해 줘" 같은 요청은 코드가 아니라 문서·설명으로 답한다.
  - 코드가 필요해 보이면 먼저 사용자에게 묻는다.
- `docs/DECISION.md`의 **미결정 항목**에 걸린 기능은 결정 전까지 구현하지 않는다.
- 현재 코드는 Tomcat 9에서 첫 페이지가 뜨는지 확인하는 뼈대(`HomeServlet` + `home.jsp`)일 뿐이다.

## 개발 규칙

### 1. 결정은 사용자가 한다

- "결정해야 할 사항"(버전, 라이브러리, 스키마, 데이터 형식, 구조, 화면 동작 등)은 반드시 사용자 확인 후 진행한다. 임의로 정하지 않는다.
- 작업 전에 `docs/DECISION.md`를 먼저 읽는다. 요청이 문서와 충돌하거나 결정되지 않은 내용에 기대면, 진행하지 말고 선택지와 추천안을 제시해 묻는다.
- 결정이 확정되면 두 문서를 함께 갱신한다.
  - `docs/DECISION.md`: 현재 상태로 고친다 (현재 결정만 남긴다).
  - `docs/DECISION_LOG.md`: 새 ID(D-00N)로 항목을 **추가**한다. 기존 항목은 고치지 않는다.

### 2. 코드 작성 원칙 (사용자가 요청한 경우)

- **코드는 최소한으로, 가장 단순하게, 필요한 것만** 만든다. 당장 쓰지 않는 추상화·설정·라이브러리·파일을 미리 넣지 않는다.
- **디렉토리는 항상 기능별로 나눈다.** 계층(controller/service/dao)이나 파일 종류별로 나누지 않는다.
  - Java: `src/main/java/com/newsbando/<기능>/`
  - JSP: `src/main/webapp/WEB-INF/views/<기능>/`
  - 여러 기능이 함께 쓰는 것만 `common/`에 둔다.
- **모든 메소드에 설명 주석(Javadoc)을 단다.** 무엇을 하는지와 파라미터·반환값·예외를 적는다.
- Tomcat 9는 Servlet 4.0이므로 `javax.servlet.*`를 쓴다. `jakarta.*`(Tomcat 10 이상용)를 쓰지 않는다.
- 외부 API를 부르지 않는다. 모든 동작은 localhost 안에서 끝난다.
- 비밀 값(DB 비밀번호 등)은 `src/main/resources/secret.properties`에만 둔다 (`.gitignore` 대상). 절대 커밋하지 않는다.
- 변경 후 빌드(`mvn package`)해서 확인한다.

### 3. 저작권·법률 준수

- 모든 작업은 저작권·법률에 근거한 범위 안에서 한다.
- 헤드라인 데이터는 사용자가 직접 작성한다. 크롤링하지 않는다.
- 위키백과 문장을 쓰지 않는다.
- 언론사 로고 등 제3자 저작물·상표를 허락 없이 쓰지 않는다.

### 4. 정치 중립

- 특정 정치색을 드러내지 않는다. 문구·예시 데이터·LLM 분류 지시문·정렬 모두 해당된다.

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
```

## 로컬 환경 메모

- **JDK 21**: 이 Mac의 기본 `java`는 17(Temurin)이고, Homebrew Maven이 의존성으로 OpenJDK 27도 설치했다. 빌드·실행 전에 항상 `export JAVA_HOME=/opt/homebrew/opt/openjdk@21`을 설정한다. Tomcat도 같은 `JAVA_HOME`으로 실행해야 한다.
- **Maven 3.10.1, Tomcat 9.0.124**: Homebrew로 설치함 (2026-11-22).
  - `CATALINA_HOME=/opt/homebrew/opt/tomcat@9/libexec`
  - 설정 파일(`server.xml` 등)은 `/opt/homebrew/etc/tomcat@9/`에 있다 (`libexec/conf`는 그 폴더로 연결된 링크).
  - 백그라운드 실행·종료: `"$CATALINA_HOME/bin/catalina.sh" start` / `stop`
- **MySQL**: Homebrew로 26.10이 설치되어 있다 (서비스는 꺼져 있음). 사용자가 말한 버전은 MySQL 9라서 버전은 미결정이다.
- **포트 8080**: 사용자의 다른 Docker 컨테이너(Oracle ORDS)가 쓰고 있을 수 있다. 그 컨테이너는 건드리지 말고, 충돌하면 Tomcat `conf/server.xml`의 Connector 포트를 8081로 바꾼다.
