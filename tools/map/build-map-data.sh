#!/usr/bin/env bash
# 지도 데이터(트랙 1) 생성 스크립트
#   입력: tools/map/source/ 의 admdongkor 행정동 GeoJSON, Natural Earth 국가 경계
#   출력: src/main/webapp/data/{peninsula,sido,sigungu,gu}.geojson
#   실행: tools/map/build-map-data.sh   (저장소 루트에서, Node.js 필요)
#
# 화면 단계마다 단순화 비율이 다르다. 값을 바꾸려면 환경 변수로 넘긴다.
#   0단계 한반도 실루엣 (남한·북한 두 덩어리)   L0_SIMPLIFY
#   1단계 남한 시·도 경계                         L1_SIMPLIFY
#   2단계 시·군·구 (도 화면)                      L2_SIMPLIFY
#   3단계 특례시 일반구                           L3_SIMPLIFY
# 단순화한 뒤 경계선(arc)을 둥글게 다듬는다 (smooth_topojson.py, 횟수는 SMOOTH).
# 이웃 지역이 같은 경계선을 쓰므로 다듬어도 지역 사이에 틈이 생기지 않는다.
set -euo pipefail

cd "$(dirname "$0")"
L0_SIMPLIFY="${L0_SIMPLIFY:-0.05%}"
L1_SIMPLIFY="${L1_SIMPLIFY:-0.3%}"
L2_SIMPLIFY="${L2_SIMPLIFY:-1%}"
L3_SIMPLIFY="${L3_SIMPLIFY:-3%}"
L0_MIN_ISLAND="${L0_MIN_ISLAND:-50km2}"   # 0단계에서 이보다 작은 섬은 지운다
SMOOTH="${SMOOTH:-2}"                     # 경계선을 둥글게 다듬는 횟수 (0이면 다듬지 않음)
GAP_FILL_AREA="${GAP_FILL_AREA:-100km2}"  # 육지 안의 빈칸 중 이보다 작은 것은 이웃 지역으로 메운다
MS="npx -y mapshaper@0.8.7"
SRC=source/HangJeongDong_ver20261001.geojson
NE=source/ne_10m_admin_0_countries.geojson
OUT=../../src/main/webapp/data
TMP=build
mkdir -p "$OUT" "$TMP"

# 1) 행정동 → 화면 최소 단위(unit)로 합치기
#    특례시(수원·고양·용인·화성·창원)는 일반구 단위, 나머지 시의 일반구는 시 단위로 합친다.
$MS -i "$SRC" \
  -each 'isGu = /^.+시.+구$/.test(sggnm),
         city = isGu ? sgg.substr(0,4) + "0" : sgg,
         cityName = isGu ? sggnm.replace(/^(.+시).+구$/, "$1") : sggnm,
         guName = isGu ? sggnm.replace(/^.+시(.+구)$/, "$1") : "",
         special = ["41110","41280","41460","41590","48120"].indexOf(city) > -1,
         unit = (isGu && special) ? sgg : city' \
  -dissolve unit copy-fields=sgg,city,cityName,guName,isGu,special,sido,sidonm \
  -o "$TMP/units.geojson"

# 2) 북한 (Natural Earth)
#    Natural Earth 남·북한을 합친 한반도에서 남한(admdongkor)을 지우고, 북한과 겹치는 조각만 남긴다.
#    두 출처의 휴전선 경계가 달라서 생기는 틈이 북한 쪽으로 메워지고, 남북 경계선은 남한 쪽 좌표와 같아진다.
$MS -i "$TMP/units.geojson" -dissolve -o "$TMP/south_outline.json"
$MS -i "$NE" name=ne \
  -filter 'ADM0_A3 == "PRK"' + name=prk \
  -filter 'ADM0_A3 == "PRK" || ADM0_A3 == "KOR"' target=ne + name=north \
  -dissolve target=north \
  -erase "$TMP/south_outline.json" target=north \
  -explode target=north \
  -join prk fields=ADM0_A3 largest-overlap target=north \
  -filter 'ADM0_A3 == "PRK"' target=north \
  -dissolve target=north \
  -each 'unit="99", sgg="99", city="99", cityName="북한", guName="", isGu=false, special=false, sido="99", sidonm="북한"' target=north \
  -o target=north "$TMP/north.json"

# 3) 남한 최소 단위 + 북한을 한 레이어로 (경계선을 공유하도록 snap)
#    육지 안의 빈칸(영산호 등 어느 행정동에도 속하지 않는 곳, 지역 사이의 가는 틈)은 이웃 지역으로 메운다.
$MS -i "$TMP/units.geojson" "$TMP/north.json" combine-files snap \
  -merge-layers force name=all \
  -clean gap-fill-area="$GAP_FILL_AREA" \
  -each 'nation = sido == "99" ? "north" : "south"' \
  -o "$TMP/all.json"

# 4) 단계별 레이어: 단계마다 따로 단순화 → TopoJSON(경계선 공유)으로 내보내기 → 경계선을 둥글게 다듬어 GeoJSON으로
#    한 화면에는 한 단계만 그리므로 단계 사이 경계선의 작은 어긋남은 보이지 않는다.
#    lx, ly: 지역 이름을 적을 안쪽 기준점 (경도, 위도)
FIELDS=code,name,level,parentCode,parentName,lx,ly
LABEL='lx=Math.round(this.innerX*10000)/10000, ly=Math.round(this.innerY*10000)/10000'

# 레이어 하나를 TopoJSON으로 내보낸 뒤 다듬어 GeoJSON으로 저장한다.  $1: 이름, 나머지: mapshaper 명령
build_level() {
  local name="$1"; shift
  $MS -i "$TMP/all.json" "$@" -filter-fields $FIELDS \
    -o format=topojson no-quantization "$TMP/$name.topojson"
  python3 -I smooth_topojson.py "$TMP/$name.topojson" "$OUT/$name.geojson" "$SMOOTH"
}

# 0단계: 남한·북한 두 덩어리, 작은 섬 제거
build_level peninsula \
  -simplify visvalingam weighted "$L0_SIMPLIFY" keep-shapes \
  -dissolve nation \
  -filter-islands min-area="$L0_MIN_ISLAND" \
  -each 'code = nation == "north" ? "99" : "00", name = nation == "north" ? "북한" : "대한민국", level="nation", parentCode=null, parentName=null' \
  -each "$LABEL"

# 1단계: 시·도 16개 + 북한
build_level sido \
  -simplify visvalingam weighted "$L1_SIMPLIFY" keep-shapes \
  -dissolve sido copy-fields=sidonm \
  -each 'code=sido, name=sidonm, level="sido", parentCode=null, parentName=null' \
  -each "$LABEL"

# 2단계: 시·군·구. 하위 지역이 없는 세종·북한도 같은 비율로 넣어(level="sido") 배경 경계가 어긋나지 않게 한다.
build_level sigungu \
  -simplify visvalingam weighted "$L2_SIMPLIFY" keep-shapes \
  -dissolve city copy-fields=cityName,sido,sidonm \
  -each 'whole = sido == "36" || sido == "99",
         code = whole ? sido : city, name = whole ? sidonm : cityName, level = whole ? "sido" : "sigungu",
         parentCode = whole ? null : sido, parentName = whole ? null : sidonm' \
  -each "$LABEL"

# 3단계: 특례시 일반구 + 배경용 전국 시·군·구(세종·북한 포함)를 같은 비율로 한 번에 단순화한다.
#    3단계 화면은 이 레이어 하나만 그리므로, 특례시 바깥 경계와 주변 시·군·구 경계가 정확히 같다.
build_level gu \
  -simplify visvalingam weighted "$L3_SIMPLIFY" keep-shapes \
  -each 'isG = isGu && special, whole = sido == "36" || sido == "99",
         code = whole ? sido : isG ? sgg : city, name = whole ? sidonm : isG ? guName : cityName,
         level = whole ? "sido" : isG ? "gu" : "sigungu",
         parentCode = whole ? null : isG ? city : sido, parentName = whole ? null : isG ? cityName : sidonm' \
  -each "$LABEL"

ls -l "$OUT"
