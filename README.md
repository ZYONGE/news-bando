# 뉴스반도 (NewsBando)

> 한반도 지도 위에서 지역 뉴스를 한눈에.

**뉴스반도**는 대한민국 여러 언론사의 기사를 모아 지역별로 분류하고, 화면에 띄운 한반도 지도에서 도시를 클릭하면 그 도시와 관련된 기사를 보여주는 서비스입니다.

- **플랫폼:** iOS 앱, 웹페이지
- **상태:** 🚧 기획 / 초기 개발 단계

---

## 목차

- [주요 기능](#주요-기능)
- [시스템 구성](#시스템-구성)
- [기술 스택](#기술-스택)
- [프로젝트 구조](#프로젝트-구조)
- [REST API (초안)](#rest-api-초안)
- [시작하기](#시작하기)
- [로드맵](#로드맵)
- [기사 수집 원칙](#기사-수집-원칙)
- [라이선스](#라이선스)

---

## 주요 기능

| 기능 | 설명 |
| --- | --- |
| 🗺️ 인터랙티브 한반도 지도 | 시·도 / 시·군·구 단위로 지역을 표시하고 확대·축소, 클릭 가능 |
| 📰 지역별 기사 목록 | 선택한 도시와 관련된 기사를 최신순으로 표시 |
| 🔎 다중 언론사 수집 | 여러 언론사의 기사를 주기적으로 수집해 한곳에 모음 |
| 🏷️ 지역 자동 분류 | 기사 제목·본문에서 지명을 추출해 해당 지역에 연결 |
| 🔥 지역별 기사량 표시 | 기사가 많은 지역을 지도 위에 색상(히트맵)으로 강조 |
| 🔗 원문 바로가기 | 요약과 함께 언론사 원문 링크 제공 |

## 시스템 구성

```
 ┌─────────────┐   RSS / 크롤링   ┌──────────────────────────────┐
 │  언론사들     │ ───────────────▶ │        수집기 (Collector)       │
 └─────────────┘                  │  - 주기적 수집 (Scheduler)      │
                                  │  - 중복 제거 / 정제              │
                                  │  - 지명 추출 → 지역 매핑          │
                                  └──────────────┬───────────────┘
                                                 │
                                                 ▼
                                  ┌──────────────────────────────┐
                                  │        Database               │
                                  │  기사 · 언론사 · 지역 정보          │
                                  └──────────────┬───────────────┘
                                                 │
                                                 ▼
                                  ┌──────────────────────────────┐
                                  │   API 서버 (Spring Boot)       │
                                  │         REST API              │
                                  └───────┬──────────────┬───────┘
                                          │              │
                                          ▼              ▼
                                   ┌───────────┐  ┌───────────┐
                                   │  웹페이지   │  │  iOS 앱    │
                                   └───────────┘  └───────────┘
```

## 기술 스택

### 확정

| 영역 | 기술 |
| --- | --- |
| 언어 (백엔드) | Java 17 |
| 백엔드 프레임워크 | Spring Boot 4.1.2 (Spring Framework 7) |
| 빌드 도구 | Gradle 9.8.2 (Wrapper, Groovy DSL) |
| API | REST API (Spring Web MVC) |
| 기타 | Spring Validation, Spring Boot Actuator, Lombok, DevTools |

### 미정 (추후 결정)

| 영역 | 후보 |
| --- | --- |
| 데이터베이스 | PostgreSQL(+PostGIS) / MySQL |
| 캐시 | Redis |
| 기사 수집 | RSS 파서(Rome), Jsoup, Spring Batch / `@Scheduled` |
| 지명 추출 | 형태소 분석기(Komoran, Nori 등), 행정구역 사전 매칭 |
| 웹 프론트엔드 | React / Vue / Next.js 등 |
| 지도 렌더링 (웹) | D3.js + GeoJSON / Leaflet / Mapbox |
| iOS | Swift, SwiftUI, MapKit 또는 커스텀 GeoJSON 렌더링 |
| 인프라 / 배포 | Docker, AWS / NCP, GitHub Actions |

## 프로젝트 구조

> 아래는 계획된 구조이며 개발이 진행되면서 바뀔 수 있습니다.

```
뉴스반도/
├── backend/          # Spring Boot API 서버 + 기사 수집기 (Gradle)
├── web/              # 웹 프론트엔드
├── ios/              # iOS 앱 (Xcode 프로젝트)
├── docs/             # 설계 문서, API 명세
├── README.md
├── LICENSE
└── .gitignore
```

## REST API (초안)

| Method | Endpoint | 설명 |
| --- | --- | --- |
| `GET` | `/api/v1/regions` | 지역(시·도, 시·군·구) 목록 |
| `GET` | `/api/v1/regions/{regionCode}` | 특정 지역 정보 |
| `GET` | `/api/v1/regions/{regionCode}/articles` | 특정 지역의 기사 목록 (페이지네이션) |
| `GET` | `/api/v1/articles/{articleId}` | 기사 상세 (요약, 원문 링크) |
| `GET` | `/api/v1/articles/stats` | 지역별 기사 수 (지도 히트맵용) |
| `GET` | `/api/v1/press` | 수집 대상 언론사 목록 |

지역 코드는 [행정표준코드관리시스템](https://www.code.go.kr)의 법정동 코드를 기준으로 할 예정입니다.

## 시작하기

### 요구 사항

- JDK 17 이상 (Gradle은 Wrapper가 자동으로 받으므로 따로 설치할 필요 없음)

### 백엔드 실행

```bash
git clone https://github.com/<your-account>/<repo-name>.git
cd <repo-name>/backend
./gradlew bootRun
```

- 기본 프로필은 `local` 입니다.
- 비밀 값(DB 비밀번호, API 키 등)은 `backend/src/main/resources/application-secret.yml` 또는 `application-local.yml`에 두세요. 두 파일 모두 `.gitignore` 대상입니다.

### 동작 확인

| URL | 설명 |
| --- | --- |
| http://localhost:8080/api/v1/ping | 서버 응답 확인 (`{"message":"pong", ...}`) |
| http://localhost:8080/actuator/health | 헬스 체크 |

### 빌드 / 테스트

```bash
cd backend
./gradlew build   # 컴파일 + 테스트 + 실행 가능한 jar 생성 (build/libs/)
./gradlew test    # 테스트만 실행
```

## 로드맵

- [ ] 기술 스택 확정
- [x] 백엔드 프로젝트 초기화 (Spring Boot + Gradle)
- [ ] 행정구역 데이터 및 한반도 GeoJSON 준비
- [ ] 언론사 RSS 기반 기사 수집기 구현
- [ ] 기사 → 지역 매핑 로직 구현
- [ ] REST API 구현
- [ ] 웹 지도 UI 구현
- [ ] iOS 앱 구현
- [ ] 배포

## 기사 수집 원칙

뉴스 기사는 각 언론사의 저작물입니다. 뉴스반도는 다음 원칙을 따릅니다.

- 언론사가 공개한 **RSS 피드** 등 공식 경로를 우선 사용합니다.
- 각 사이트의 `robots.txt`와 이용약관을 확인하고 지킵니다.
- 기사 **전문을 저장·재배포하지 않고**, 제목·짧은 요약·출처·**원문 링크**만 제공합니다.
- 언론사 서버에 부담을 주지 않도록 수집 주기와 요청 빈도를 제한합니다.

## 라이선스

이 프로젝트는 [MIT License](LICENSE)를 따릅니다.
단, 수집된 기사의 저작권은 각 언론사에 있습니다.
