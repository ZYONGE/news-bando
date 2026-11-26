# 지도 데이터 출처

> 지도 데이터(트랙 1) 산출물의 원본·버전·라이선스·가공 방법 기록. 보고서와 화면 하단 출처 표기의 근거다.

## 산출물

| 파일 | 화면 단계 | 내용 | 개수 | 단순화 | 용량 |
|---|---|---|---|---|---|
| `src/main/resources/data/map/peninsula.geojson` | 0단계 (한반도) | 남한·북한 두 덩어리 실루엣, 50km² 미만 섬 제거 | 2 | 0.05% | 16KB |
| `src/main/resources/data/map/sido.geojson` | 1단계 (남한) | 시·도 16개 + 북한 1개 | 17 | 0.3% | 76KB |
| `src/main/resources/data/map/sigungu.geojson` | 2단계 (도 화면) | 시·군·구 229개 (특례시 외 일반구는 시로 합침) + 배경용 세종·북한 (`level: "sido"`) | 231 | 1% | 451KB |
| `src/main/resources/data/map/gu.geojson` | 3단계 (특례시) | 특례시(수원·고양·용인·화성·창원)의 일반구 19개 + 배경용 시·군·구 224개(특례시 제외) + 세종·북한 (`level: "sido"`) | 245 | 3% | 927KB |
| `src/main/resources/data/regions.csv` | — | sido·sigungu·gu의 지역 목록 (매칭·DB용) | 265 | — | 15KB |

- 단순화 비율은 사용자가 단계별로 정했다 (2026-11-22). 0·1단계 값은 "0단계는 아주 대략적인 실루엣, 1단계는 0과 2단계 사이"라는 기준으로 Claude가 고른 값이며, 데모를 보며 조정한다.
- `peninsula.geojson`의 남한 덩어리 코드는 `00`, 북한은 `99`다. `00`은 뉴스 지역이 아니므로 `regions.csv`에 넣지 않는다.

## 원본

### 1. 남한 행정구역 경계 — admdongkor

- 저장소: https://github.com/vuski/admdongkor
- 파일: `ver20261001/HangJeongDong_ver20261001.geojson` (행정동 3,559개, WGS84, UTF-8)
- 받은 날: 2026-11-22
- 라이선스: **CC BY 4.0** (가공 데이터), 원자료는 통계청 SGIS **공공누리 제1유형(출처표시)**. 출처표시 의무는 가공 여부와 무관하게 승계된다.
- **필수 출처 표기** (admdongkor `LICENSE-DATA` §3, 보고서와 화면 하단에 유지):

  > 본 데이터는 통계청 통계지리정보서비스(SGIS, https://sgis.kostat.go.kr)에서 공공누리 제1유형으로 개방한 행정동 경계를 가공한 것이며(가공: vuski/admdongkor, https://github.com/vuski/admdongkor), CC BY 4.0으로 배포됩니다.

- 이 프로젝트에서 추가로 가공함: 시·군·구/시·도 단위로 합침, 단순화 (아래 "가공 방법")

### 2. 북한 경계 — Natural Earth

- 저장소: https://github.com/nvkelso/natural-earth-vector
- 파일: `geojson/ne_10m_admin_0_countries.geojson` (1:10m 국가 경계)
- 받은 날: 2026-11-22
- 라이선스: **퍼블릭 도메인**. 출처 표기 의무는 없으나 표기한다: "Made with Natural Earth."

### 3. 지도 그리기

- Swing 버전(`java-swing-version`)은 Java2D로 직접 그린다 (외부 그리기 라이브러리 없음). GeoJSON은 Gson(Apache 2.0)으로 읽는다.
- 웹 버전(`java-web-version`)은 D3.js 7.9.0(ISC)을 썼다.

## 가공 방법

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

## properties 스키마

```json
{ "code": "41111", "name": "장안구", "level": "gu", "parentCode": "41110", "parentName": "수원시", "lx": 127.005, "ly": 37.3135 }
```

| level | code | parentCode |
|---|---|---|
| `nation` | 남한 `00`, 북한 `99` | `null` |
| `sido` | 시·도 코드 2자리 (북한은 `99`) | `null` |
| `sigungu` | 시·군·구 코드 5자리 | 시·도 코드 |
| `gu` | 일반구 코드 5자리 | 특례시 코드 |

## 점검 결과 (2026-11-22)

- feature 수: 한반도 2 / 시·도 17 / 시·군·구 229 / 일반구 19, 모든 feature에 `code`, `name`, `level`, `parentCode` 있음
- 용량: 합계 약 600KB (둥글게 다듬어 꼭짓점이 4배로 늘어남)
- 경계: 같은 단계 안에서는 틈·겹침 없음 (남북 경계 포함, 다듬은 뒤에도)
- 2026-11-26 다시 만듦 (D-014): 3단계 레이어에 배경 시·군·구를 함께 넣고 빈칸을 메움. 모든 단계에서 육지 안의 구멍 0개, 합계 약 1.47MB
- 이름이 같은 시·군·구: 강서구, 고성군, 남구, 동구, 북구, 서구, 중구 → `is_duplicate_name=true`
- 울릉도·독도, 제주도는 1~3단계에서 유지. 0단계는 단순화 후 50km² 미만인 섬을 지워 제주·거제·남해·진도·완도만 남음 (울릉도·독도는 1단계부터 보임)

## 원본 데이터에서 확인된 행정구역 변화 (인계서와 다른 점)

- 광주광역시와 전라남도가 **전남광주통합특별시(코드 12)** 로 통합됨 → 시·도가 17개가 아니라 16개
- 인천광역시 구 개편: 제물포구·영종구·서해구·검단구 신설
- 화성시 일반구 4개 신설: 만세구·효행구·병점구·동탄구
- 시·도 코드 변경: 강원특별자치도 `51`, 전북특별자치도 `52`
