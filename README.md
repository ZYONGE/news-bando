# 뉴스반도 (NewsBando)

> 한반도 지도 위에서 지역 뉴스를 한눈에.

**뉴스반도**는 한반도 지도에서 지역을 클릭하면 그 지역의 이름·간단한 정보와 함께, 해당 지역 관련 뉴스 **헤드라인**을 모아 보여주는 뉴스 애그리게이터입니다. 기사 본문은 제공하지 않고, 헤드라인과 **원문 링크**로 언론사 페이지에 연결합니다.

- **플랫폼:** 웹, iOS 앱
- **상태:** 🚧 초기 개발 단계

자세한 결정 사항과 근거는 [docs/DECISIONS.md](docs/DECISIONS.md)에 있습니다.

---

## 목차

- [프로젝트 원칙](#프로젝트-원칙)
- [주요 기능](#주요-기능)
- [시스템 구성](#시스템-구성)
- [기술 스택](#기술-스택)
- [저장소 구조](#저장소-구조)
- [시작하기](#시작하기)
- [REST API (초안)](#rest-api-초안)
- [데이터 출처](#데이터-출처)
- [저작권·법률 준수](#저작권법률-준수)
- [로드맵](#로드맵)
- [라이선스](#라이선스)

---

## 프로젝트 원칙

- 모든 작업은 저작권·법률에 근거합니다.
- 특정 정치색을 드러내지 않습니다. 기사 정렬 규칙은 "기사 배열 기본방침" 페이지로 공개합니다.

## 주요 기능

| 기능 | 설명 |
| --- | --- |
| 🗺️ 한반도 지도 | 배경지도 없는 단순 SVG 그래픽. 핀치·휠로 자유롭게 확대 |
| 🏙️ 지역 단계 | 남한은 시·도 → 시·군·구 2단계, 북한은 단일 지역 |
| ℹ️ 지역 정보 | 지역 이름, 인구·면적 (출처·기준연도 표시) |
| 📰 지역 뉴스 헤드라인 | 선택한 지역 관련 헤드라인 목록 + 언론사 원문 링크, 갱신 시각 표시 |
| ⭐ 즐겨찾기 | 로그인 없이 기기에 저장 |

## 시스템 구성

```
 ┌──────────────────────┐
 │ 네이버 뉴스 검색 API     │  (공식 API만 사용, 크롤링 없음)
 └──────────┬───────────┘
            │ 지역별 키워드로 주기적 조회
            ▼
 ┌─────────────────────────────────────┐        ┌───────────┐
 │ apps/api  (Spring Boot)              │◀──────▶│   Redis   │ 캐시
 │  - 수집 모듈 (출처 교체 가능한 인터페이스)   │        └───────────┘
 │  - 키워드 매핑 / 제외어 필터              │        ┌───────────┐
 │  - REST API + OpenAPI 문서            │◀──────▶│ PostgreSQL│ 제목·출처·날짜·링크
 └──────────┬──────────────────────────┘        └───────────┘ (최대 21일 보관)
            │ OpenAPI → TS 타입 생성 (openapi-typescript)
            ▼
 ┌─────────────────────┐   ┌─────────────────────┐
 │ apps/web (Next.js)  │   │ apps/mobile (Expo)  │
 └─────────────────────┘   └─────────────────────┘
          └── packages/ : 지도 데이터 · 공유 타입 · 데이터 요청 훅 · 디자인 상수 ──┘
```

## 기술 스택

| 영역 | 기술 |
| --- | --- |
| 백엔드 | Java 21, Spring Boot 4.1.2, Spring Data JPA, Gradle 9.8.2 (Wrapper) |
| API | REST + OpenAPI (springdoc-openapi 3.2.0) |
| DB / 마이그레이션 | PostgreSQL 18 / Flyway |
| 캐시 | Redis 8 |
| 웹 | Next.js + Tailwind CSS |
| iOS 앱 | React Native (Expo, iOS 빌드만) + StyleSheet |
| 데이터 요청 | TanStack Query + openapi-fetch (웹·앱 공유) |
| 지도 렌더링 | 웹: `<svg>` + d3-zoom / 앱: react-native-svg + gesture-handler + reanimated |
| 모노레포 | pnpm workspace |
| 테스트 | 백엔드: JUnit 5 + Spring Boot Test + Testcontainers / 웹·앱: Jest (jest-expo) + Testing Library |
| 인프라 | Docker, GitHub Actions |

## 저장소 구조

```
뉴스반도/
├── apps/
│   ├── api/            # Spring Boot API 서버 + 뉴스 수집 (Gradle)   ✅
│   ├── web/            # Next.js 웹                                  (예정)
│   └── mobile/         # Expo iOS 앱                                 (예정)
├── packages/           # 지도 데이터, 공유 타입, 데이터 요청 훅, 디자인 상수 (예정)
├── docs/
│   └── DECISIONS.md    # 기술·운영 결정 기록
├── compose.yaml        # 로컬 개발용 PostgreSQL + Redis
├── package.json        # pnpm 워크스페이스 루트
├── pnpm-workspace.yaml
├── README.md
├── LICENSE
└── .gitignore
```

## 시작하기

### 요구 사항

| 도구 | 버전 | 비고 |
| --- | --- | --- |
| JDK | 21 | macOS: `brew install openjdk@21` (아래 참고) |
| Docker | Docker Desktop 등 | 로컬 DB/Redis, Testcontainers 테스트에 필요 |
| Node.js | 24 이상 | 웹·앱 작업 시 |
| pnpm | 12.16.1 | `corepack enable pnpm` (웹·앱 작업 시) |

> **Homebrew로 JDK 21을 설치한 경우**, Gradle이 자동으로 찾지 못합니다. 아래 둘 중 하나를 하세요.
>
> ```bash
> sudo ln -sfn /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk /Library/Java/JavaVirtualMachines/openjdk-21.jdk
> ```
>
> 또는 셸에서 `export JAVA_HOME=/opt/homebrew/opt/openjdk@21` 를 설정합니다.

### 1. 저장소 받기 / 로컬 DB·Redis 실행

```bash
git clone https://github.com/ZYONGE/news-bando.git
cd news-bando
docker compose up -d
```

### 2. API 서버 실행

```bash
cd apps/api
./gradlew bootRun
```

- 기본 프로필은 `local`이며 `compose.yaml`의 PostgreSQL / Redis에 접속합니다.
- 비밀 값(네이버 API 키 등)은 `apps/api/src/main/resources/application-secret.yml`에 둡니다. 이 파일은 `.gitignore` 대상입니다.
- 8080 포트가 이미 사용 중이면 `./gradlew bootRun --args='--server.port=8081'` 처럼 포트를 바꿔 실행합니다.

### 3. 동작 확인

| URL | 설명 |
| --- | --- |
| http://localhost:8080/api/v1/ping | 서버 응답 확인 |
| http://localhost:8080/actuator/health | 헬스 체크 (DB·Redis 포함) |
| http://localhost:8080/swagger-ui.html | Swagger UI |
| http://localhost:8080/v3/api-docs | OpenAPI 문서 (TS 타입 생성 원본) |

### 빌드 / 테스트

```bash
cd apps/api
./gradlew build   # 컴파일 + 테스트 + jar 생성 (Docker 실행 필요: Testcontainers)
./gradlew test
```

## REST API (초안)

> 지역은 **행정구역 코드**로 식별합니다. 북한은 단일 지역 코드로 다룹니다. 실제 명세는 구현 후 Swagger UI 기준입니다.

| Method | Endpoint | 설명 |
| --- | --- | --- |
| `GET` | `/api/v1/regions` | 지역(시·도, 시·군·구, 북한) 목록 |
| `GET` | `/api/v1/regions/{regionCode}` | 지역 정보 (이름, 인구·면적, 출처·기준연도) |
| `GET` | `/api/v1/regions/{regionCode}/headlines` | 지역 헤드라인 목록 (제목·출처·날짜·링크, 갱신 시각) |

## 데이터 출처

| 데이터 | 출처 |
| --- | --- |
| 남한 행정구역 경계 | [SGIS](https://sgis.kostat.go.kr) 공식 경계 |
| 북한 윤곽 | [Natural Earth](https://www.naturalearthdata.com) (퍼블릭 도메인) |
| 인구·면적 | [KOSIS](https://kosis.kr) (북한은 KOSIS 북한통계) |
| 뉴스 헤드라인 | [네이버 뉴스 검색 API](https://developers.naver.com/docs/serviceapi/search/news/news.md) |

## 저작권·법률 준수

뉴스 기사는 각 언론사의 저작물입니다. 뉴스반도는 다음을 지킵니다.

- 크롤링하지 않고 **공식 API만** 사용합니다.
- **제목·출처·날짜·링크만** 저장하며, 서버에 **최대 21일**까지만 보관합니다.
- 모든 헤드라인에 **출처를 표시**하고 **원문 링크**를 제공합니다.
- 네이버 API로 받은 데이터는 AI 요약·학습에 사용하지 않습니다.
- 위키백과 문장을 사용하지 않습니다. 지역 소개문은 직접 작성합니다.
- 북한 매체 콘텐츠는 직접 수집하지 않고, 국내 언론 검색 결과로 한정합니다.
- 정식 공개 전 신문법상 인터넷뉴스서비스 등록 및 기사 배열 기본방침 공개 의무를 확인합니다.

## 로드맵

- [x] 결정 사항 정리 ([docs/DECISIONS.md](docs/DECISIONS.md))
- [x] 모노레포 뼈대 + API 서버 초기화 (Spring Boot, JPA, PostgreSQL, Redis, Flyway, springdoc, Testcontainers)
- [ ] DB 스키마: 지역(행정구역 코드), 키워드·제외어 매핑, 헤드라인
- [ ] 네이버 뉴스 검색 API 수집 모듈 + 21일 보관 정리 작업
- [ ] 지역 / 헤드라인 REST API
- [ ] 지도 데이터 패키지 (SGIS 경계 → 단순화 → SVG 경로, Natural Earth 북한 윤곽)
- [ ] 공유 타입 (openapi-typescript) · 데이터 요청 훅 패키지
- [ ] 웹 (Next.js)
- [ ] iOS 앱 (Expo)
- [ ] "기사 배열 기본방침" 페이지
- [ ] Docker 이미지 + GitHub Actions CI
- [ ] 정식 공개 전 법적 요건 확인

## 라이선스

이 프로젝트의 소스 코드는 [MIT License](LICENSE)를 따릅니다.
뉴스 헤드라인의 저작권은 각 언론사에, 지도·통계 데이터의 권리는 각 출처에 있습니다.
