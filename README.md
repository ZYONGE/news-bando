# 뉴스반도 (NewsBando) — Java 웹 버전

한반도 칸 지도에서 시·도를 누르면 그 지역의 뉴스 헤드라인을 보여주는 웹 페이지 (localhost 전용)

> 이 README는 `java-web-version` 브랜치 기준입니다. iOS 앱 버전은 `main` 브랜치에 있습니다.

## 목차

- [기술 스택](#기술-스택)
- [동작 방식](#동작-방식)
- [디렉토리 구조](#디렉토리-구조)
- [How to Run](#how-to-run)
- [데이터와 원칙](#데이터와-원칙)
- [License](#license)
- [Motivation](#motivation)
- [Author](#author)

## 기술 스택

| 영역 | 기술 |
| --- | --- |
| 언어 | Java 21 |
| 빌드 | Maven (WAR) |
| 웹 | Servlet 4.0 + JSP (`javax.servlet`) |
| WAS | Apache Tomcat 9 |
| 화면 | HTML + CSS |
| DB | MySQL (로컬) |
| 지역 분류 | localhost에서 실행하는 LLM (미정) |

결정 사항과 미결정 항목은 [docs/DECISION.md](docs/DECISION.md), 결정 이력은 [docs/DECISION_LOG.md](docs/DECISION_LOG.md).

## 동작 방식

1. 직접 작성한 헤드라인 텍스트 파일(500개 이상)을 자바 파일 리더로 읽습니다.
2. localhost에서 돌아가는 LLM이 헤드라인마다 시·도를 분류합니다.
3. 분류 결과를 MySQL에 저장합니다.
4. 칸 지도에서 지역을 누르면 그 지역의 헤드라인 목록을 보여줍니다.

> 아직 논리 설계 단계입니다. 지금 코드는 첫 페이지가 뜨는지 확인하는 뼈대뿐입니다.

## 디렉토리 구조

파일은 **기능별**로 나눕니다. 기능이 늘면 `com/newsbando/<기능>/`과 `WEB-INF/views/<기능>/`에 함께 추가합니다.

```
news-bando/
├── pom.xml
├── src/main/
│   ├── java/com/newsbando/
│   │   └── home/
│   │       └── HomeServlet.java     # 첫 화면 요청을 받아 home.jsp로 넘김
│   └── webapp/WEB-INF/views/
│       └── home/
│           └── home.jsp             # 첫 화면 HTML
├── docs/
│   ├── DECISION.md                  # 현재 결정 사항 · 미결정 항목
│   └── DECISION_LOG.md              # 결정 이력
├── CLAUDE.md                        # 개발 규칙과 프로젝트 설명
├── README.md
├── LICENSE
└── .gitignore
```

## How to Run

### 요구 사항

| 도구 | 버전 | 비고 |
| --- | --- | --- |
| JDK | 21 | macOS: `brew install openjdk@21` |
| Maven | 3.9 이상 | macOS: `brew install maven` |
| Tomcat | 9.0.x | Tomcat 10 이상은 `jakarta` 패키지를 써서 이 프로젝트가 동작하지 않습니다 |
| MySQL | 미정 | DB 기능을 만들 때 필요 |

> 기본 `java`가 21이 아니면 빌드·실행 전에 `export JAVA_HOME=/opt/homebrew/opt/openjdk@21`을 설정하세요. Tomcat도 같은 `JAVA_HOME`으로 실행해야 합니다.

### 빌드와 실행

`CATALINA_HOME`은 Tomcat 9을 설치한 폴더입니다. (Homebrew `tomcat@9`이면 `/opt/homebrew/opt/tomcat@9/libexec`, 설정 파일은 `/opt/homebrew/etc/tomcat@9/`)

```bash
mvn package                                         # target/newsbando.war 생성
cp target/newsbando.war "$CATALINA_HOME/webapps/"   # Tomcat 9에 배포
"$CATALINA_HOME/bin/catalina.sh" run                # Tomcat 9 실행
```

브라우저에서 http://localhost:8080/newsbando/ 를 엽니다.

- 8080 포트가 사용 중이면 `$CATALINA_HOME/conf/server.xml`의 `<Connector port="8080"`을 `8081`로 바꿉니다.
- 비밀 값(DB 비밀번호 등)은 `src/main/resources/secret.properties`에 둡니다. 이 파일은 `.gitignore` 대상입니다.

## 데이터와 원칙

- 외부 API와 크롤링을 쓰지 않습니다. 헤드라인은 직접 작성한 텍스트 파일입니다.
- 지역 분류는 localhost에서 실행하는 LLM으로 합니다. 외부 LLM API를 쓰지 않습니다.
- 위키백과 문장, 언론사 로고 등 제3자 저작물을 쓰지 않습니다.
- 특정 정치색을 드러내지 않습니다.

## License

이 프로젝트의 소스 코드는 [MIT License](LICENSE)를 따릅니다.

## Motivation

이 프로젝트는 사업이 아닌 **학습용 사이드 프로젝트**입니다.

## Author

**Jiyong Kim** — [GitHub](https://github.com/ZYONGE)
