# packages

웹(`apps/web`)과 iOS 앱(`apps/mobile`)이 함께 쓰는 공유 패키지가 들어갈 자리입니다. (예정)

| 패키지 | 내용 |
| --- | --- |
| 지도 데이터 | SGIS 경계 · Natural Earth 북한 윤곽 → 단순화한 SVG 경로, 행정구역 코드 |
| 공유 타입 | `apps/api` OpenAPI 문서에서 openapi-typescript 로 생성한 TS 타입 |
| 데이터 요청 훅 | TanStack Query + openapi-fetch 기반 훅 |
| 디자인 상수 | 색 · 간격 등 웹 · 앱 공통 값 |
