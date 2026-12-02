# 외부 자료 출처

> 이 프로젝트가 쓰거나 참고한 **모든 외부 자료**의 출처·버전·라이선스 기록 (D-028: 외부 자료는 출처를 밝혀 이 문서에 기록한다). 보고서·화면 출처 표기와 결과보고서 "참고 자료 출처"의 근거다.
> 출처를 확인하지 못한 자료는 근거로 쓰지 않는다. 새 자료를 쓰거나 참고하면 아래 목록과 해당 절에 함께 적는다.

## 외부 자료 목록

| 분류 | 자료 | 쓰는 곳 | 라이선스·이용 조건 | 상태 | 자세히 |
|---|---|---|---|---|---|
| 지도 | vuski/admdongkor (통계청 SGIS 행정동 경계 가공) | 남한 지도 GeoJSON | CC BY 4.0 + 공공누리 제1유형 (출처표시 의무) | 사용 중 | [지도 데이터](#지도-데이터) |
| 지도 | Natural Earth 1:10m 국가 경계 | 북한 지도 GeoJSON | 퍼블릭 도메인 | 사용 중 | [지도 데이터](#지도-데이터) |
| 고도 | NOAA NCEI ETOPO 2022 Global Relief Model | 3D 지도 지형 | CC0 1.0 | 사용 중 (D-028, D-030, D-031) | [고도 자료](#고도-자료) |
| 뉴스 | 지역별 뉴스 헤드라인 (사용자 작성 문서, 실제 기사 85건 포함) | 뉴스 목록 (이 프로젝트의 유일한 외부 데이터) | 실제 기사는 제목·언론사·게재일만, 지어낸 문장은 "(가상)" 표시 | 사용 중 | [뉴스 헤드라인](#뉴스-헤드라인) |
| LLM | Qwen3-4B-Instruct-2507 (GGUF Q4_K_M) | 지역 한 문장 요약 | Apache 2.0 | 예정 (D-026) | [로컬 LLM](#로컬-llm) |
| LLM | llama.cpp `llama-server` b12101 | 로컬 LLM 실행 (프로그램 밖) | MIT | 예정 (D-026) | [로컬 LLM](#로컬-llm) |
| 라이브러리 | FlatLaf 3.8 (`com.formdev:flatlaf`) | 화면 테마 | Apache 2.0 | 사용 중 | [라이브러리](#라이브러리) |
| 라이브러리 | Gson 2.15.0 (`com.google.code.gson:gson`) | GeoJSON·피드·LLM 응답 읽기 | Apache 2.0 | 사용 중 | [라이브러리](#라이브러리) |
| 라이브러리 | MySQL Connector/J 9.6.0 (`com.mysql:mysql-connector-j`) | JDBC 드라이버 | GPL 2.0 + Universal FOSS Exception | 사용 중 | [라이브러리](#라이브러리) |
| 배포 도구 | WiX Toolset 3.14 | Windows 설치 파일(.exe) 만들기 (빌드하는 PC에만, 프로그램 밖) | MS-RL | 사용 중 (D-043) | [라이브러리](#라이브러리) |
| 참고 문서 | Google Maps JavaScript API "벡터 지도 기능" (기울기·회전 조작) | 3D 지도 조작 방식 설계 | 문서 CC BY 4.0 | 참고 (D-028) | [참고 문서](#참고-문서) |

---

## 지도 데이터

> 지도 데이터(트랙 1) 산출물의 원본·버전·라이선스·가공 방법 기록. 보고서와 화면 하단 출처 표기의 근거다.

### 산출물

| 파일 | 화면 단계 | 내용 | 개수 | 단순화 | 용량 |
|---|---|---|---|---|---|
| `src/main/resources/data/map/peninsula.geojson` | 0단계 (한반도) | 남한·북한 두 덩어리 실루엣, 50km² 미만 섬 제거 | 2 | 0.05% | 16KB |
| `src/main/resources/data/map/sido.geojson` | 1단계 (남한) | 시·도 16개 + 북한 1개 | 17 | 0.3% | 76KB |
| `src/main/resources/data/map/sigungu.geojson` | 2단계 (도 화면) | 시·군·구 229개 (특례시 외 일반구는 시로 합침) + 배경용 세종·북한 (`level: "sido"`) | 231 | 1% | 451KB |
| `src/main/resources/data/map/gu.geojson` | 3단계 (특례시) | 특례시(수원·고양·용인·화성·창원)의 일반구 19개 + 배경용 시·군·구 224개(특례시 제외) + 세종·북한 (`level: "sido"`) | 245 | 3% | 927KB |
| `tools/map/regions.csv` | — | sido·sigungu·gu의 지역 목록 (DB `region` 시드와 같은 목록) | 265 | — | 15KB |

- 단순화 비율은 사용자가 단계별로 정했다 (2026-11-22). 0·1단계 값은 "0단계는 아주 대략적인 실루엣, 1단계는 0과 2단계 사이"라는 기준으로 Claude가 고른 값이며, 데모를 보며 조정한다.
- `peninsula.geojson`의 남한 덩어리 코드는 `00`, 북한은 `99`다. `00`은 뉴스 지역이 아니므로 `regions.csv`에 넣지 않는다.

### 원본

#### 1. 남한 행정구역 경계 — admdongkor

- 저장소: https://github.com/vuski/admdongkor
- 파일: `ver20261001/HangJeongDong_ver20261001.geojson` (행정동 3,559개, WGS84, UTF-8)
- 받은 날: 2026-11-22
- 라이선스: **CC BY 4.0** (가공 데이터), 원자료는 통계청 SGIS **공공누리 제1유형(출처표시)**. 출처표시 의무는 가공 여부와 무관하게 승계된다.
- **필수 출처 표기** (admdongkor `LICENSE-DATA` §3, 보고서와 화면 하단에 유지):

  > 본 데이터는 통계청 통계지리정보서비스(SGIS, https://sgis.kostat.go.kr)에서 공공누리 제1유형으로 개방한 행정동 경계를 가공한 것이며(가공: vuski/admdongkor, https://github.com/vuski/admdongkor), CC BY 4.0으로 배포됩니다.

- 이 프로젝트에서 추가로 가공함: 시·군·구/시·도 단위로 합침, 단순화 (아래 "가공 방법")

#### 2. 북한 경계 — Natural Earth

- 저장소: https://github.com/nvkelso/natural-earth-vector
- 파일: `geojson/ne_10m_admin_0_countries.geojson` (1:10m 국가 경계)
- 받은 날: 2026-11-22
- 라이선스: **퍼블릭 도메인**. 출처 표기 의무는 없으나 표기한다: "Made with Natural Earth."

#### 3. 지도 그리기

- Swing 버전(`java-swing-windows`·`java-swing-mac`)은 Java2D와 순수 Java 3D 렌더러로 직접 그린다 (외부 그리기 라이브러리 없음, D-031). GeoJSON은 Gson(Apache 2.0)으로 읽는다.
- 웹 버전(`java-web-version`)은 D3.js 7.9.0(ISC)을 썼다.

### 가공 방법

- 도구: mapshaper 0.8.7 (`npx -y mapshaper@0.8.7`)
- 스크립트: `tools/map/build-map-data.sh` → `tools/map/make_regions_csv.py`
- 원본 파일은 `tools/map/source/`에 받아 둔다 (용량 때문에 git에 넣지 않음).

1. 행정동을 "화면 최소 단위"로 합침 (`-dissolve`)
   - 일반구 판별: 시·군·구 이름이 `○○시○○구` 형태 (예: `수원시장안구`)
   - 특례시(41110 수원, 41280 고양, 41460 용인, 41590 화성, 48120 창원)의 일반구는 그대로 둠
   - 그 밖의 시의 일반구(성남, 안양, 부천, 안산, 청주, 천안, 포항, 전주)는 시 코드(앞 4자리 + `0`)로 합침
2. 북한: Natural Earth 남·북한을 합친 한반도에서 admdongkor 남한을 지우고, 북한과 겹치는 조각만 남김 → 휴전선 부근 두 출처의 경계 차이로 생기는 틈을 북한 쪽으로 메움
3. 남한 최소 단위 + 북한을 한 레이어로 합침 (경계선 공유). 육지 안의 빈칸(영산호 약 56km², 부산 약 2km², 지역 사이의 가는 틈 등 13곳)은 `-clean gap-fill-area=100km2`로 이웃 지역에 붙임
4. 단계마다 따로 단순화(`-simplify visvalingam weighted <비율> keep-shapes`)한 뒤 그 단계 단위로 합침
   - 단계 사이 경계선은 조금씩 어긋난다. 화면은 한 번에 한 단계(같은 비율)의 레이어만 그린다.
   - 지역마다 이름을 적을 안쪽 기준점(`lx`, `ly`, mapshaper `this.innerX/innerY`)을 넣음
5. **경계선 둥글게 다듬기** (`tools/map/smooth_topojson.py`, 기본 2회): TopoJSON으로 내보내 이웃 지역이 함께 쓰는 경계선(arc)을 Chaikin 방식으로 다듬음. arc 단위로 다듬으므로 이웃 지역 사이에 틈이 생기지 않고, 세 지역 이상이 만나는 점은 움직이지 않음. 정확도보다 둥근 모양을 우선한 사용자 결정
6. 출력: 좌표 소수 4자리(약 11m), 바깥 고리 시계 방향(웹 버전의 d3-geo가 기대하는 방향. Swing 버전은 짝홀 규칙으로 채워 방향과 상관없음)

### properties 스키마

```json
{ "code": "41111", "name": "장안구", "level": "gu", "parentCode": "41110", "parentName": "수원시", "lx": 127.005, "ly": 37.3135 }
```

| level | code | parentCode |
|---|---|---|
| `nation` | 남한 `00`, 북한 `99` | `null` |
| `sido` | 시·도 코드 2자리 (북한은 `99`) | `null` |
| `sigungu` | 시·군·구 코드 5자리 | 시·도 코드 |
| `gu` | 일반구 코드 5자리 | 특례시 코드 |

### 점검 결과 (2026-11-22)

- feature 수: 한반도 2 / 시·도 17 / 시·군·구 229 / 일반구 19, 모든 feature에 `code`, `name`, `level`, `parentCode` 있음
- 용량: 합계 약 600KB (둥글게 다듬어 꼭짓점이 4배로 늘어남)
- 경계: 같은 단계 안에서는 틈·겹침 없음 (남북 경계 포함, 다듬은 뒤에도)
- 2026-11-26 다시 만듦 (D-014): 3단계 레이어에 배경 시·군·구를 함께 넣고 빈칸을 메움. 모든 단계에서 육지 안의 구멍 0개, 합계 약 1.47MB
- 이름이 같은 시·군·구: 강서구, 고성군, 남구, 동구, 북구, 서구, 중구 → `is_duplicate_name=true`
- 울릉도·독도, 제주도는 1~3단계에서 유지. 0단계는 단순화 후 50km² 미만인 섬을 지워 제주·거제·남해·진도·완도만 남음 (울릉도·독도는 1단계부터 보임)

### 원본 데이터에서 확인된 행정구역 변화 (인계서와 다른 점)

- 광주광역시와 전라남도가 **전남광주통합특별시(코드 12)** 로 통합됨 → 시·도가 17개가 아니라 16개
- 인천광역시 구 개편: 제물포구·영종구·서해구·검단구 신설
- 화성시 일반구 4개 신설: 만세구·효행구·병점구·동탄구
- 시·도 코드 변경: 강원특별자치도 `51`, 전북특별자치도 `52`

---

## 고도 자료

- 자료: **NOAA National Centers for Environmental Information, ETOPO 2022 Global Relief Model** (지형·해저 통합 고도 모델)
- 페이지: https://www.ncei.noaa.gov/products/etopo-global-relief-model (2026-12-01 확인)
- 해상도: 15·30·60 arc-second (GeoTIFF·NetCDF). "Grid Extract"로 원하는 범위만 잘라 받을 수 있다
- 인용 문구 (페이지에 적힌 형식): NOAA National Centers for Environmental Information. 2022: ETOPO 2022 15 Arc-Second Global Relief Model. NOAA National Centers for Environmental Information. DOI: 10.25921/fd45-gt74. Accessed [date].
- 이용 조건 (ISO 메타데이터, https://www.ncei.noaa.gov/metadata/geoportal/rest/metadata/item/gov.noaa.ngdc.mgg.dem:etopo_2022/html , 2026-12-01 확인): **CC0 1.0** (NOAA가 저작권과 관련 권리를 포기). 정확성 보증 없음, 항해용 아님. 위 인용 문구로 출처를 밝힌다
- 받은 파일 (사용자 확인, D-030): `ETOPO_2022_v1_15s_N45E120_surface.tif` (15초, 북위 30~45°·동경 120~135°, 3600×3600 float32, deflate, 20,965,352바이트, 2026-12-01)
  - 주소: https://www.ngdc.noaa.gov/mgg/global/relief/ETOPO2022/data/15s/15s_surface_elev_gtif/ETOPO_2022_v1_15s_N45E120_surface.tif
  - SHA-256: `6468864758e6eab87a6d5349280d5eab1764a1e239d8e944159b6eeb2396bf9a`
  - 저장 위치: `tools/map/source/` (`.gitignore` 대상)
- 가공 (D-031, 도구 `tools/map/TerrainBuilder.java`, 실행 `java tools/map/TerrainBuilder.java`): 북위 33.0~43.2°·동경 124.0~132.0°(독도까지, D-034)만 읽어 2×2칸 평균으로 30초(약 900m) 간격으로 줄이고, 바다(0m 미만)는 0으로, 3×3 평균 2번으로 둥글게 다듬어 `src/main/resources/data/map/terrain.bin`(960×1224칸, int16 m, 약 2.3MB)으로 넣는다. 다듬기 때문에 봉우리가 낮아진다(예: 백두산 약 2,224m, 한라산 약 1,619m)
- 프로그램에서 (D-034): 지도 지역(3단계 레이어) 밖의 육지(중국·일본 등)는 바다로 보고, 고도를 약 15km 폭으로 크게 흐려 큰 흐름(동고서저)만 남긴 뒤 30배로 과장한다. 여기에 내륙 바탕(25km)을 더하고 해안에서 50km 안쪽까지 둥글게 낮춘다
- **독도 위치** (D-034): 이 타일에서 높이 20m보다 높은 칸(37.2313~37.2479°N, 131.8521~131.8646°E 칸 가운데, 가장 높은 칸 146m)을 감싸는 타원을 지도에 독도로 넣는다 (`tools/map/add_dokdo.py`). 외교부 독도 누리집 https://dokdo.mofa.go.kr/kor/introduce/location.jsp (2026-12-02 확인)에는 좌표가 없고 동도 98.6m·73,297m², 서도 168.5m·88,740m²(원본 출처 국토교통부 브이월드)만 있어 위치 근거로 쓰지 않았다
- 화면 표기: 정보 탭 "데이터 출처"에 위 인용 문구를 적는다

## 뉴스 헤드라인

- **이 프로젝트의 유일한 외부 데이터**다 (D-028). 원래 뉴스 API(D-004: 네이버 뉴스 검색)를 상정했으나 가용성 때문에 파일 피드로 대신한다 (D-027)
- 원본: 사용자가 작성한 `docs/지역별_뉴스헤드라인.txt` (작성일 2026-11-26, 231개 지역 × 10건 = 2,310건)
  - **[실제] 85건**: 실제 기사 제목. 각 줄 아래에 언론사·게재일·URL이 적혀 있다. 게재일을 확인하지 못한 33건은 "게재일 미확인". 화면에는 언론사·게재일만 보이고 링크는 보이지 않는다 (D-018)
  - **[생성] 2,225건**: 지어낸 문장. 가상 언론사 이름에 "(가상)"을 붙인다. 정치 내용·실제 인물의 특정 사실을 담지 않는다
- 현재 DB 시드: `src/main/resources/db/data.sql` (위 txt를 한 번 변환, D-024)
- 예정: 프로그램 밖 폴더 `external-data/news/`의 JSON 피드 파일과 그 폴더의 README로 옮긴다 (D-027, D-028)

## 로컬 LLM

| 항목 | 값 |
|---|---|
| 모델 | Qwen3-4B-Instruct-2507 (비-thinking Instruct) — 원본 https://huggingface.co/Qwen/Qwen3-4B-Instruct-2507 |
| GGUF | https://huggingface.co/unsloth/Qwen3-4B-Instruct-2507-GGUF, 파일 `Qwen3-4B-Instruct-2507-Q4_K_M.gguf` (2,497,281,120 bytes, SHA256 `3605803b982cb64aead44f6c1b2ae36e3acdb41d8e46c8a94c6533bc4c67e597`) |
| 모델 라이선스 | Apache 2.0 |
| 실행기 | llama.cpp `llama-server` b12101 — https://github.com/ggml-org/llama.cpp/releases/tag/b12101 |
| 실행기 라이선스 | MIT (배포 파일의 `LICENSE`) |
| 이 PC 위치 | `~/Developer/playground/LLM` (사용자의 USB 휴대용 구성 복사본, 버전·체크섬은 그 폴더의 `VERSIONS.md`) |

- 프로그램에 넣지 않는다. 프로그램 밖에서 따로 실행하고, 프로그램은 OpenAI 호환 API로 부른다 (D-026, D-028)

## 라이브러리

Maven Central에서 받아 실행 JAR에 묶는다 (`pom.xml`).

| 라이브러리 | 좌표 | 라이선스 | 비고 |
|---|---|---|---|
| FlatLaf 3.8 | `com.formdev:flatlaf:3.8` | Apache 2.0 | 화면 테마 |
| Gson 2.15.0 | `com.google.code.gson:gson:2.15.0` | Apache 2.0 | JSON 읽기 |
| MySQL Connector/J 9.6.0 | `com.mysql:mysql-connector-j:9.6.0` | GPL 2.0 + Universal FOSS Exception | `protobuf-java` 제외 |

- 웹 버전(`java-web-version`)은 D3.js 7.9.0(ISC)을 썼다
- Windows 설치 파일은 jpackage가 WiX Toolset 3.14(MS-RL, https://wixtoolset.org)로 만든다. 빌드하는 PC에만 설치하고 프로그램·JAR에는 들어가지 않는다 (D-043)
- 앱 아이콘(한반도 실루엣)은 외부 그림 없이 `app/AppIcon.java`가 `peninsula.geojson`(위 지도 데이터: admdongkor·Natural Earth)의 윤곽을 그려 만든다. 배포판 .ico도 같은 그림이다 (D-043, D-044)

## 참고 문서

설계에 참고한 외부 문서. 내용을 옮겨 쓰지 않고 방식만 참고한다.

| 문서 | 주소 | 확인일 | 참고한 내용 |
|---|---|---|---|
| Google Maps JavaScript API, "벡터 지도 기능" (Google for Developers, 문서 CC BY 4.0, 최종 업데이트 2026-11-10) | https://developers.google.com/maps/documentation/javascript/vector-map?hl=ko | 2026-12-01 | 기울기·회전 조작: Shift + 위아래 드래그 = 기울기, Shift + 좌우 드래그 = 방향, Shift + 화살표 키도 같음. 기울기는 바로 아래(0°)부터, 방향은 북쪽 0°에서 시계 방향 (D-028) |
| Google Maps JavaScript API, "지도 상호작용 컨트롤" (gestureHandling, Google for Developers) | https://developers.google.com/maps/documentation/javascript/interaction | 2026-12-02 | 기본 동작은 스크롤 이벤트에 반응해 지도가 확대됨 → Mac 브랜치 두 손가락 스크롤 = 확대·축소 (D-035). 트랙패드 핀치·두 손가락 회전은 적혀 있지 않음 |

- 카카오맵의 3D 조작 방식은 공식 문서를 찾지 못해 근거로 쓰지 않았다 (2026-12-01)

