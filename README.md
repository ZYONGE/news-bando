# 뉴스반도 (NewsBando)

> 한반도 지도 위에서, 그 지역에 지금 어떤 일이 일어나고 있는지.

**뉴스반도**는 지도에서 지역을 탭하면 그 지역 관련 뉴스 **헤드라인**(제목 + 언론사 + 원문 링크)을 보여주는 iOS 앱입니다. 기사 본문은 제공하지 않고, 원문은 Safari에서 언론사 페이지로 엽니다.

- **플랫폼:** iOS (iPhone + iPad)
- **성격:** 학습용 사이드 프로젝트 — 제작 → 배포 → 패치 과정을 익히는 것이 목적입니다.
- **상태:** 🚧 초기 개발 단계

모든 결정 사항, 외부 제약, 미정 항목은 [docs/DECISIONS.md](docs/DECISIONS.md)에 있습니다.

---

## 목차

- [프로젝트 원칙](#프로젝트-원칙)
- [주요 기능](#주요-기능)
- [시스템 구성](#시스템-구성)
- [기술 스택](#기술-스택)
- [저장소 구조](#저장소-구조)
- [시작하기](#시작하기)
- [데이터 출처와 약관](#데이터-출처와-약관)
- [로드맵](#로드맵)
- [라이선스](#라이선스)

---

## 프로젝트 원칙

- 결정해야 할 사항은 프로젝트 소유자 확인 후 진행합니다.
- 모든 작업은 저작권·법률에 근거한 범위 안에서 진행합니다.
- 특정 정치색을 드러내지 않습니다.

## 주요 기능

| 기능 | 설명 |
| --- | --- |
| 🗺️ 지도 탐색 | 한반도 → 시·도 → 시·군·구 → 행정동. GPS 없이 직접 탐색 |
| 📰 지역 헤드라인 | 지역을 탭할 때마다 실시간 조회. 제목 + 언론사 + 원문 링크, 조회 시각 표시 |
| ℹ️ 지역 정보 | 지역 이름, 인구·면적 (출처·기준연도 표시) |
| ⭐ 즐겨찾기 | 계정 없이 기기에 저장 |

- 북한은 단일 지역으로 다루며, 국내 언론 검색 결과만 보여줍니다.
- 지도 SDK(Apple MapKit / 네이버 지도)와 행정구역 경계 데이터는 아직 정하지 않았습니다.

## 시스템 구성

```
 ┌──────────────────────┐
 │ apps/mobile (Expo)   │  iOS 앱 — 우리 서버 API만 호출
 └──────────┬───────────┘
            │ 지역 탭할 때마다 요청
            ▼
 ┌──────────────────────────────────────────┐      ┌────────────┐
 │ apps/api (Spring Boot)                   │◀────▶│ PostgreSQL │
 │  - 지역 / 헤드라인 REST API + OpenAPI 문서   │      └────────────┘
 │  - 뉴스 출처 플러그인 (교체 가능한 인터페이스)    │       지역 정보, 검색어 매핑,
 │      ├─ 네이버 API HUB 뉴스 검색 플러그인      │       언론사 도메인 매핑 등
 │      └─ Mock 플러그인 (개발·테스트용)          │
 └──────────┬───────────────────────────────┘
            │ 실시간 조회 (공용 캐시 없음)
            ▼
 ┌──────────────────────┐
 │ 네이버 API HUB 뉴스 검색 │
 └──────────────────────┘
```

- 뉴스 결과는 서버에서 여러 사용자에게 나눠주지 않습니다 (네이버 약관상 공용 캐시 금지).
- 수집 플러그인은 같은 서버 안의 모듈로 시작하고, 인터페이스를 지켜 나중에 별도 서비스로 분리할 수 있게 합니다.
- 모든 플러그인은 같은 **계약 테스트**를 통과해야 합니다.

## 기술 스택

| 영역 | 기술 |
| --- | --- |
| 백엔드 | Java 21, Spring Boot 4.1.2, Spring Data JPA, Gradle 9.8.2 (Wrapper) |
| API | REST + OpenAPI (springdoc-openapi 3.2.0 → openapi-typescript) |
| DB / 마이그레이션 | PostgreSQL 18 / Flyway |
| iOS 앱 | React Native (Expo, iOS 빌드만) + StyleSheet |
| 데이터 요청 | TanStack Query + openapi-fetch |
| 모노레포 | pnpm workspace |
| 테스트 | 백엔드: JUnit 5 + Spring Boot Test + Testcontainers / 앱: Jest (jest-expo) + Testing Library |
| 인프라 | Docker, GitHub Actions (서버 호스팅은 미정) |

## 저장소 구조

```
news-bando/
├── apps/
│   ├── api/            # Spring Boot API 서버 + 뉴스 출처 플러그인 (Gradle)   ✅
│   └── mobile/         # Expo iOS 앱                                       (예정)
├── packages/           # 공유 타입, 데이터 요청 훅, 디자인 상수, 지도 데이터       (예정)
├── docs/
│   └── DECISIONS.md    # 결정 사항 · 외부 제약 · 미정 항목
├── compose.yaml        # 로컬 개발용 PostgreSQL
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
| Docker | Docker Desktop 등 | 로컬 DB, Testcontainers 테스트에 필요 |
| Node.js | 24 이상 | 앱 작업 시 |
| pnpm | 12.16.1 | `corepack enable pnpm` (앱 작업 시) |

> **Homebrew로 JDK 21을 설치한 경우**, Gradle이 자동으로 찾지 못합니다. 아래 둘 중 하나를 하세요.
>
> ```bash
> sudo ln -sfn /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk /Library/Java/JavaVirtualMachines/openjdk-21.jdk
> ```
>
> 또는 셸에서 `export JAVA_HOME=/opt/homebrew/opt/openjdk@21` 를 설정합니다.

### 1. 저장소 받기 / 로컬 DB 실행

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

- 기본 프로필은 `local`이며 `compose.yaml`의 PostgreSQL에 접속합니다.
- 비밀 값(네이버 API HUB 키 등)은 `apps/api/src/main/resources/application-secret.yml`에 둡니다. 이 파일은 `.gitignore` 대상입니다.
- 8080 포트가 이미 사용 중이면 `./gradlew bootRun --args='--server.port=8081'` 처럼 포트를 바꿔 실행합니다.

### 3. 동작 확인

| URL | 설명 |
| --- | --- |
| http://localhost:8080/api/v1/ping | 서버 응답 확인 |
| http://localhost:8080/actuator/health | 헬스 체크 (DB 포함) |
| http://localhost:8080/swagger-ui.html | Swagger UI |
| http://localhost:8080/v3/api-docs | OpenAPI 문서 (TS 타입 생성 원본) |

### 빌드 / 테스트

```bash
cd apps/api
./gradlew build   # 컴파일 + 테스트 + jar 생성 (Docker 실행 필요: Testcontainers)
./gradlew test
```

## 데이터 출처와 약관

| 데이터 | 출처 |
| --- | --- |
| 뉴스 헤드라인 | [네이버 API HUB 뉴스 검색](https://developers.naver.com/docs/serviceapi/search/news/news.md) |
| 인구·면적 | [KOSIS](https://kosis.kr) (북한은 KOSIS 북한통계) |
| 행정구역 경계 | 미정 |

네이버 검색 API 약관에 따라 다음을 지킵니다.

- 헤드라인 목록에 **"네이버 검색 결과"** 임을 표시하고, **원본 출처와 원문 링크**를 제공합니다.
- 결과를 **가공하지 않고 받은 순서 그대로** 보여줍니다 (필터링·재정렬·내용 수정 없음, 제목의 `<b>` 태그만 제거).
- **공용 캐시를 쓰지 않습니다.** 지역을 탭할 때마다 실시간으로 조회합니다.
  - 기기 보관은 24시간 또는 새 질의 시점 중 짧은 쪽까지, 서버 보관은 이력 조회 목적으로 최대 21일까지만 허용됩니다.
- AI 입력·학습·요약, 제3자 제공·판매, 광고 및 수익화에 사용하지 않습니다.
- 원문 링크는 `originallink`(언론사 원문)를 쓰고, 비어 있으면 `link`로 대체합니다.
- 응답에 언론사명이 없으므로, 원문 도메인 → 언론사명 매핑 표를 직접 관리합니다.

그 밖에 위키백과 문장은 쓰지 않고(지역 소개문은 직접 작성), 북한 매체 콘텐츠는 직접 수집하지 않습니다.

## 로드맵

- [x] 결정 사항 정리 ([docs/DECISIONS.md](docs/DECISIONS.md))
- [x] 모노레포 뼈대 + API 서버 초기화 (Spring Boot, JPA, PostgreSQL, Flyway, springdoc, Testcontainers)
- [ ] 뉴스 출처 플러그인 인터페이스 + Mock 플러그인 + 계약 테스트
- [ ] 네이버 API HUB 뉴스 검색 플러그인
- [ ] DB 스키마: 지역(행정구역 코드), 지역별 검색어, 언론사 도메인 매핑
- [ ] 지역 / 헤드라인 REST API
- [ ] 공유 타입 (openapi-typescript) · 데이터 요청 훅 패키지
- [ ] iOS 앱 (Expo) — 지도 SDK 결정 후
- [ ] "기사 배열 기본방침" 페이지
- [ ] Docker 이미지 + GitHub Actions CI
- [ ] 출시 전: 네이버 서면 문의, 신문법 등록 여부 확인, 개인정보처리방침

## 라이선스

이 프로젝트의 소스 코드는 [MIT License](LICENSE)를 따릅니다.
뉴스 헤드라인의 저작권은 각 언론사에, 통계·지도 데이터의 권리는 각 출처에 있습니다.
