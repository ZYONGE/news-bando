# 뉴스반도 결정 이력

> 결정이 생기거나 바뀔 때마다 **아래에 새 항목을 추가**한다. 기존 항목은 고치지 않는다.
> 지금 유효한 결정만 보려면 [DECISION.md](DECISION.md)를 본다.

| ID | 날짜 | 요약 |
|---|---|---|
| [D-001](#d-001-프로젝트-개설) | 2026-11-05 | 프로젝트 개설 |
| [D-002](#d-002-1차-결정-문서) | 2026-11-05 | 1차 결정 문서 |
| [D-003](#d-003-spring-boot-3--412) | 2026-11-05 | Spring Boot 3 → 4.1.2 |
| [D-004](#d-004-2차-결정-문서-ios-전용--네이버-약관-반영) | 2026-11-06 | 2차 결정 문서 (iOS 전용, 네이버 약관 반영) |
| [D-005](#d-005-2차-문서-후속-확인) | 2026-11-06 | 2차 문서 후속 확인 (Spring Boot 확정, Redis 제거, 이전 항목 정리) |
| [D-006](#d-006-결정-문서-분할과-논리-설계-단계-명시) | 2026-11-06 | 결정 문서 분할, 논리 설계 단계 명시 |
| [D-007](#d-007-java-web-version-브랜치-java-웹-버전으로-전환) | 2026-11-22 | `java-web-version` 브랜치: Java 웹 버전으로 전환 |
| [D-008](#d-008-maven과-tomcat-9-homebrew-설치) | 2026-11-22 | Maven과 Tomcat 9을 Homebrew로 설치 |

---

## D-001. 프로젝트 개설

- **날짜:** 2026-11-05
- **결정:**
  - 여러 언론사의 기사를 모아, 한반도 지도에서 도시를 클릭하면 관련 기사를 보여주는 서비스
  - 플랫폼: iOS, 웹페이지
  - 백엔드: Spring Boot, Spring, Gradle, REST API. 나머지 스택은 추후 결정
  - 라이선스: MIT
- **결과:** README, LICENSE, .gitignore 작성. `backend/`에 Spring Boot 4.1.2 + Java 17 프로젝트 생성 (이후 D-002에서 `apps/api`로 이동)

## D-002. 1차 결정 문서

- **날짜:** 2026-11-05
- **결정 (당시 내용):**
  - 컨셉: 지역 클릭 → 지역 정보 + 헤드라인, 전문 미제공, 헤드라인 + 원문 링크
  - 플랫폼: 웹 + iOS (안드로이드 없음)
  - 지도: 한반도 전체. 남한은 시·도/시·군·구 2단계, 북한은 단일 지역
  - 로그인 없음, 즐겨찾기 기기 저장
  - 스택: Java 21 + Spring Boot 3, Spring Data JPA, Gradle / REST + OpenAPI / PostgreSQL / Redis / Flyway / 웹 Next.js + Tailwind / iOS React Native(Expo) + StyleSheet / TanStack Query + openapi-fetch / pnpm workspace / JUnit 5 + Testcontainers / Jest + Testing Library / Docker + GitHub Actions
  - 지도: 배경지도 없는 SVG, 웹 `<svg>` + d3-zoom, 앱 react-native-svg + gesture-handler + reanimated
  - 데이터: SGIS 경계, Natural Earth 북한 윤곽, KOSIS 인구·면적, 네이버 뉴스 검색 API
  - 제약: 크롤링 금지, 제목·출처·날짜·링크만 저장, 서버 보관 최대 21일, AI 요약 금지, 위키백과 미사용, 북한 매체 직접 수집 안 함
  - 설계: 지역별 검색어 매핑 + 제외어 관리, 수집 모듈 인터페이스 분리, 갱신 주기 설정값, 갱신 시각 표시, 기사 배열 기본방침 페이지
- **결과:** `backend/` → `apps/api/` 이동, pnpm 워크스페이스 루트 생성, JPA·PostgreSQL·Redis·Flyway·springdoc·Testcontainers 추가, `compose.yaml` 작성

## D-003. Spring Boot 3 → 4.1.2

- **날짜:** 2026-11-05
- **변경:** D-002의 "Spring Boot 3"을 **Spring Boot 4.1.2**로 변경. Java 17 → 21 (Homebrew로 JDK 21 설치)
- **이유:** Spring Boot 3의 마지막 줄인 3.5는 무료 지원이 2026-06-30에 종료됨 (마지막 버전 3.5.16). 사용자 확인

## D-004. 2차 결정 문서 (iOS 전용 · 네이버 약관 반영)

- **날짜:** 2026-11-06
- **결정:**
  - 학습용 사이드 프로젝트로 성격 명시 (제작 → 배포 → 패치 학습)
  - iOS 전용 (iPhone + iPad), GPS 미사용, 지도 단계 행정동까지 4단계, 원문은 외부 Safari
  - 뉴스 소스: 네이버 API HUB 뉴스 검색, `originallink` 우선. 빅카인즈는 1단계 미채택
  - 수집: 플러그인 구조, 같은 서버 안의 모듈로 시작, Mock 플러그인 + 계약 테스트 1단계 포함
  - 저장소: 공개하되 핵심 비공개 (범위 미정)
  - 네이버 약관 조건 정리 (공용 캐시 금지 → 탭할 때마다 실시간 조회 등)
- **폐기된 이전 결정:**

  | 이전 결정 | 폐기 사유 |
  |---|---|
  | 웹 (Next.js + Tailwind CSS) | 플랫폼이 iOS 전용으로 확정 |
  | 배경지도 없는 SVG 지도 + d3-zoom / react-native-svg 렌더링 | 지도 SDK 미정 (MapKit vs 네이버 지도) |
  | SGIS 경계 / Natural Earth 북한 윤곽 | 행정구역 경계 데이터 출처 재검토 |
  | 남한 시·도/시·군·구 2단계 | 행정동까지 4단계로 변경 |
  | 주기적 수집 + 서버 저장 후 제공, 갱신 주기 설정값 | 약관상 지역 탭 시 실시간 조회 구조 필요 |
  | 지역별 제외어 필터 ("북한산" 등) | 약관상 결과 필터링 금지 |
  | 행정동: "제목에 시·군·구+동 이름이 있을 때만 표시" | 약관의 가공 금지와 충돌 가능 → 미결정으로 되돌림 |

- **불필요해진 것:**
  - 위치기반서비스사업 신고 (GPS 미사용)
  - 빅카인즈 지원사업 선정 (1단계 미채택)
  - 언론사 개별 계약 (비영리 학습용, 제목 + 원문 링크 구조)

## D-005. 2차 문서 후속 확인

- **날짜:** 2026-11-06
- **결정 (사용자 확인):**
  - 백엔드는 **Java 21 + Spring Boot** 확정. 서버 호스팅만 미정
  - **Redis 제거**: 공용 캐시 금지로 원래 용도가 사라짐. 사용량 관리 규칙을 정할 때 재검토
  - 2차 문서와 충돌하지 않는 1차 결정은 유지: Expo, Jest + Testing Library, Docker + GitHub Actions, openapi-typescript, PostgreSQL, KOSIS 인구·면적, 북한 단일 지역, 즐겨찾기 기기 저장, 행정구역 코드 공통 키, 지역별 검색어 매핑, 조회 시각 표시, 디자인 상수 공유, 기사 배열 기본방침 페이지
- **결과:** `apps/api`에서 Redis 의존성·설정·테스트 컨테이너, `compose.yaml`에서 Redis 서비스 제거

## D-006. 결정 문서 분할과 논리 설계 단계 명시

- **날짜:** 2026-11-06
- **결정:**
  - `docs/DECISIONS.md`를 둘로 나눔: 현재 결정만 담는 `docs/DECISION.md`, 과거 이력을 담는 `docs/DECISION_LOG.md`
  - 현재는 **논리 설계 단계**이며, 사용자가 명시적으로 요청하지 않는 한 코드를 작성하지 않음
  - 저장소 최상단에 `CLAUDE.md`를 두어 개발 규칙과 프로젝트 설명을 기록

## D-007. java-web-version 브랜치: Java 웹 버전으로 전환

- **날짜:** 2026-11-22
- **범위:** `java-web-version` 브랜치에만 해당한다. `main` 브랜치에서는 D-001 ~ D-006이 그대로 유효하다.
- **결정 (사용자 확인):**
  - 프로젝트 구조를 완전히 바꿔, HTML만 겨냥한 Java 기반 웹 프로젝트로 사용
  - 스펙: Java, HTML·CSS, Maven 기반 프로젝트
  - localhost 범위 안에서 구현: Tomcat 9, 로컬 DB
  - DB: **MySQL만** 사용 (처음 후보였던 Oracle은 쓰지 않음)
  - 외부 API 사용 안 함
  - 뉴스 데이터: 사용자가 헤드라인 500개 이상을 텍스트로 직접 작성 → 자바 파일 리더로 읽음 → **실행 중에 localhost의 LLM을 호출**해 지역별로 분류
  - 지역: 남한 17개 시·도 + 북한 1개, CSS 그리드로 그린 **칸 지도**
  - 개발 규칙: 코드는 최소한·가장 단순하게·필요한 것만 / 파일 디렉토리는 항상 기능별로 분할 / 모든 메소드에 설명 주석
  - 이번 작업 범위: 문서 갱신 + 기존 파일 삭제 + Maven WAR · Servlet/JSP · Tomcat 9 뼈대 생성
- **그대로 둔 결정:** Java 21 (D-003), 학습용 사이드 프로젝트, 결정은 사용자 확인 후 진행, 저작권·법률 준수, 정치 중립, 저장소 비공개
- **이 브랜치에서 폐기된 이전 결정:**

  | 이전 결정 | 폐기 사유 |
  |---|---|
  | iOS 전용 앱 (React Native, Expo), iPhone + iPad | HTML 웹 페이지로 전환 |
  | Spring Boot 4.1.2, Spring Data JPA, Gradle | Maven + Servlet/JSP + Tomcat 9 |
  | REST + OpenAPI, openapi-typescript, TanStack Query + openapi-fetch | 앱·서버 분리 구조가 없어짐 (JSP가 화면을 만듦) |
  | PostgreSQL + Flyway, Docker Compose 로컬 DB | 로컬 MySQL |
  | pnpm workspace 모노레포 (`apps/`, `packages/`) | 단일 Maven 프로젝트 |
  | 네이버 API HUB 뉴스 검색, 지역 탭마다 실시간 조회, 네이버 약관 조건 | 외부 API 미사용, 직접 작성한 헤드라인 사용 |
  | 뉴스 출처 플러그인 + Mock 플러그인 + 계약 테스트 | 출처가 텍스트 파일 하나뿐이고 "코드 최소화" 규칙에 따름 |
  | 지도 단계: 한반도 → 시·도 → 시·군·구 → 행정동 | 시·도 단위 |
  | 지도 SDK (MapKit vs 네이버 지도), 행정구역 경계 데이터 | 경계 데이터가 필요 없는 칸 지도 |
  | Testcontainers, Jest + Testing Library, GitHub Actions | 테스트 방식 미정 |

- **결과:** `apps/`, `packages/`, `package.json`, `pnpm-workspace.yaml`, `compose.yaml` 삭제. 저장소 루트에 Maven WAR 뼈대(`pom.xml`, `com/newsbando/home/HomeServlet.java`, `WEB-INF/views/home/home.jsp`) 생성. `CLAUDE.md`, `docs/DECISION.md`, `README.md`, `.gitignore`를 새 구조에 맞게 갱신

## D-008. Maven과 Tomcat 9 Homebrew 설치

- **날짜:** 2026-11-22
- **범위:** `java-web-version` 브랜치
- **결정 (사용자 확인):** 빌드·실행 확인을 위해 Maven과 Tomcat 9을 Homebrew로 설치 (D-007 미결정 항목 "Tomcat 9 설치 방식" 해소)
- **결과:** Maven 3.10.1, Tomcat 9.0.124 설치 (Maven 의존성으로 OpenJDK 27도 함께 설치됨 → 빌드·실행 시 `JAVA_HOME`을 JDK 21로 지정). `mvn package`로 `newsbando.war` 생성, Tomcat 9에 배포해 `http://localhost:8080/newsbando/` 첫 페이지 응답(200) 확인
