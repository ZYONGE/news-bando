# 뉴스반도 (NewsBando)

한반도 지도에서 지역을 탭하면, 그 지역에 지금 어떤 일이 일어나고 있는지 뉴스 헤드라인으로 보여주는 iOS 앱입니다.

## 목차

- [기술 스택](#기술-스택)
- [디렉토리 구조](#디렉토리-구조)
- [How to Run](#how-to-run)
- [Build / Test](#build--test)
- [데이터 출처와 약관 (중요)](#데이터-출처와-약관-중요)
- [License](#license)
- [Motivation](#motivation)
- [Author](#author)

## 기술 스택

| 영역 | 기술 |
| --- | --- |
| 백엔드 | Java 21, Spring Boot 4.1.2, Spring Data JPA, Gradle 9.8.2 (Wrapper) |
| API | REST + OpenAPI (springdoc-openapi 3.2.0 → openapi-typescript) |
| DB / 마이그레이션 | PostgreSQL 18 / Flyway |
| iOS 앱 | React Native (Expo, iOS 빌드만) + StyleSheet — iPhone + iPad |
| 데이터 요청 | TanStack Query + openapi-fetch |
| 모노레포 | pnpm workspace |
| 테스트 | 백엔드: JUnit 5 + Spring Boot Test + Testcontainers / 앱: Jest (jest-expo) + Testing Library |
| 인프라 | Docker, GitHub Actions (서버 호스팅은 미정) |

결정 사항과 미결정 항목은 [docs/DECISION.md](docs/DECISION.md), 결정 이력은 [docs/DECISION_LOG.md](docs/DECISION_LOG.md)에 있습니다.

## 디렉토리 구조

```
news-bando/
├── apps/
│   ├── api/                 # Spring Boot API 서버 + 뉴스 출처 플러그인 (Gradle)
│   └── mobile/              # Expo iOS 앱 (예정)
├── packages/                # 공유 타입, 데이터 요청 훅, 디자인 상수, 지도 데이터 (예정)
├── docs/
│   ├── DECISION.md          # 현재 결정 사항 · 외부 제약 · 미결정 항목
│   └── DECISION_LOG.md      # 결정 이력
├── CLAUDE.md                # 개발 규칙과 프로젝트 설명
├── compose.yaml             # 로컬 개발용 PostgreSQL
├── package.json             # pnpm 워크스페이스 루트
├── pnpm-workspace.yaml
├── README.md
├── LICENSE
└── .gitignore
```

> 현재는 **논리 설계 단계**입니다. `apps/api`에는 실행 환경 확인용 뼈대만 있습니다.

## How to Run

### 요구 사항

| 도구 | 버전 | 비고 |
| --- | --- | --- |
| JDK | 21 | macOS: `brew install openjdk@21` |
| Docker | Docker Desktop 등 | 로컬 DB, Testcontainers 테스트에 필요 |
| Node.js | 24 이상 | 앱 작업 시 |
| pnpm | 12.16.1 | `corepack enable pnpm` (앱 작업 시) |

> Homebrew로 JDK 21을 설치한 경우 Gradle이 자동으로 찾지 못할 수 있습니다. 아래 명령을 한 번 실행하거나, `export JAVA_HOME=/opt/homebrew/opt/openjdk@21`을 설정하세요.
>
> ```bash
> sudo ln -sfn /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk /Library/Java/JavaVirtualMachines/openjdk-21.jdk
> ```

### 실행

```bash
git clone https://github.com/ZYONGE/news-bando.git
cd news-bando
docker compose up -d          # 로컬 PostgreSQL
cd apps/api
./gradlew bootRun             # API 서버 (기본 프로필 local)
```

- 비밀 값(네이버 API HUB 키 등)은 `apps/api/src/main/resources/application-secret.yml`에 둡니다. 이 파일은 `.gitignore` 대상입니다.
- 8080 포트가 사용 중이면 `./gradlew bootRun --args='--server.port=8081'`로 실행합니다.

| URL | 설명 |
| --- | --- |
| http://localhost:8080/api/v1/ping | 서버 응답 확인 |
| http://localhost:8080/actuator/health | 헬스 체크 (DB 포함) |
| http://localhost:8080/swagger-ui.html | Swagger UI |
| http://localhost:8080/v3/api-docs | OpenAPI 문서 (TS 타입 생성 원본) |

## Build / Test

```bash
cd apps/api
./gradlew build   # 컴파일 + 테스트 + jar 생성 (build/libs/)
./gradlew test    # 테스트만
```

테스트는 Testcontainers로 PostgreSQL 컨테이너를 띄우므로 **Docker가 실행 중**이어야 합니다.

## 데이터 출처와 약관 (중요)

| 데이터 | 출처 |
| --- | --- |
| 뉴스 헤드라인 | [네이버 API HUB 뉴스 검색](https://developers.naver.com/docs/serviceapi/search/news/news.md) |
| 인구·면적 | [KOSIS](https://kosis.kr) (북한은 KOSIS 북한통계), 출처·기준연도 표시 |
| 행정구역 경계 | 미정 (출처·이용 조건 확인 중) |

### 네이버 검색 API 약관에 따라 지키는 것

- 헤드라인 목록에 **"네이버 검색 결과"** 임을 표시하고, **원본 출처와 원문 링크**를 제공합니다.
- 결과를 **가공하지 않고 받은 순서 그대로** 보여줍니다. (필터링·재정렬·내용 수정 없음, 제목의 `<b>` 태그만 제거)
- **공용 캐시를 쓰지 않습니다.** 지역을 탭할 때마다 실시간으로 조회합니다.
  - 기기 보관: 24시간 또는 새 질의 시점 중 짧은 쪽까지
  - 서버 보관: 이력 조회 목적으로 최대 21일까지
- AI 입력·학습·요약, 제3자 제공·판매, 광고 및 수익화에 사용하지 않습니다.
- 원문 링크는 `originallink`(언론사 원문)를 쓰고, 비어 있으면 `link`로 대체합니다.
- 응답에 언론사명이 없으므로, 원문 도메인 → 언론사명 매핑 표를 직접 관리합니다.

### 그 밖의 원칙

- 크롤링하지 않고 공식 API만 사용합니다.
- 기사 본문은 제공하지 않습니다. 원문은 외부 Safari에서 언론사 페이지로 엽니다.
- 위키백과 문장을 쓰지 않습니다. 지역 소개문은 직접 작성합니다.
- 북한 매체 콘텐츠는 직접 수집하지 않고, 국내 언론 검색 결과로 한정합니다.
- 특정 정치색을 드러내지 않습니다. 기사 정렬 규칙은 "기사 배열 기본방침" 페이지로 공개합니다.

## License

이 프로젝트의 소스 코드는 [MIT License](LICENSE)를 따릅니다.
뉴스 헤드라인의 저작권은 각 언론사에, 통계·지도 데이터의 권리는 각 출처에 있습니다.

## Motivation

뉴스는 대부분 주제별로 묶여 있어서, "우리 동네에, 혹은 저 지역에 지금 무슨 일이 있지?"를 알기가 어렵습니다. 뉴스반도는 지도를 출발점으로 삼아, 언론 보도를 바탕으로 지역에서 일어나는 일을 한눈에 볼 수 있게 하려는 시도입니다.

동시에 이 프로젝트는 사업이 아닌 **학습용 사이드 프로젝트**입니다. 앱 하나를 기획 → 제작 → 배포 → 패치하는 전 과정을 직접 겪어 보고, 그 과정에서 저작권·약관 같은 현실의 제약을 지키며 설계하는 법을 익히는 것이 목표입니다.

## Author

**Jiyong Kim** — [GitHub](https://github.com/ZYONGE)
