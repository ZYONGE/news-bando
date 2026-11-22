/*
 * 뉴스반도 지도
 * 단계: 0 한반도(남한·북한) → 1 시·도 → 2 시·군·구 → 3 특례시 일반구
 * - 휠·두 손가락 스크롤: 아래로 확대, 위로 축소 (SCROLL_DOWN_ZOOMS_IN)
 * - 핀치(트랙패드·터치): 벌리면 확대, 오므리면 축소 / 드래그: 이동
 * - 손을 떼면(휠·핀치·드래그가 끝나면) 배율과 위치로 단계를 정하고, 그 단계의 지역이 화면 가운데에 꽉 차도록 자동으로 맞춘다.
 *   · 기준 배율보다 ZOOM_IN_STEP배 이상 키웠으면 마우스 아래 지역으로 한 단계 들어간다.
 *   · ZOOM_OUT_STEP배 이하로 줄였으면 한 단계 위로 나온다.
 *   · 그 사이면 같은 단계에 머문다. 드래그로 화면 가운데를 옆 지역으로 옮겼으면 그 지역으로 바뀐다.
 * - 클릭: 하위 지역이 있으면 들어가고, 없으면 뉴스 패널을 연다.
 */
(function () {
    "use strict";

    const SCROLL_DOWN_ZOOMS_IN = true;   // false로 바꾸면 휠 방향이 반대
    const ZOOM_IN_STEP = 1.3;            // 기준 배율의 1.3배 이상 키우면 한 단계 들어감
    const ZOOM_OUT_STEP = 0.8;           // 기준 배율의 0.8배 이하로 줄이면 한 단계 나옴
    const FIT_PADDING = 0.9;             // 지역을 화면에 맞출 때 여백
    const NO_CHILD_SIDO = ["36", "99"];  // 세종, 북한: 하위 지역 없음
    const LEVEL_NAMES = ["한반도", "시·도", "시·군·구", "구"];
    const LEVEL_LAYERS = ["nation", "sido", "sigungu", "gu"];

    const svg = d3.select("#map");
    const svgNode = svg.node();
    const root = svg.append("g");
    const layers = {
        nation: root.append("g"),
        sido: root.append("g"),
        sigungu: root.append("g"),
        gu: root.append("g")
    };
    const labelLayer = svg.append("g").attr("class", "labels");
    const tooltip = d3.select("#tooltip");
    const projection = d3.geoMercator();
    const path = d3.geoPath(projection);
    const zoom = d3.zoom()
        .clickDistance(4)
        .wheelDelta(wheelDelta)
        .on("start", onZoomStart)
        .on("zoom", onZoom)
        .on("end", onZoomEnd);

    const data = {};                 // 레이어 이름 → feature 목록
    let specialCities = new Set();   // 일반구가 있는 특례시 코드
    let view = { level: 1, sido: null, city: null };
    let lastPointer = null;          // 마지막 휠·핀치 위치 (화면 좌표)
    let startTransform = null;       // 사용자 동작이 시작될 때의 확대·이동 값
    let gestureStartK = null;        // Safari 핀치 시작 배율
    let width = 0;
    let height = 0;

    Promise.all(["peninsula", "sido", "sigungu", "gu"].map(function (name) {
        return d3.json("data/" + name + ".geojson");
    })).then(init);

    /**
     * 지도 데이터 네 개를 받아 경로를 만들고, 마우스·트랙패드 동작을 연결한다.
     * @param {Object[]} collections peninsula, sido, sigungu, gu 순서의 GeoJSON FeatureCollection
     */
    function init(collections) {
        LEVEL_LAYERS.forEach(function (name, i) { data[name] = collections[i].features; });
        specialCities = new Set(data.gu.map(function (f) { return f.properties.parentCode; }));

        LEVEL_LAYERS.forEach(function (name) {
            layers[name].selectAll("path")
                .data(data[name])
                .join("path")
                .on("mousemove", showTooltip)
                .on("mouseleave", hideTooltip)
                .on("click", onRegionClick);
        });

        svg.call(zoom).on("dblclick.zoom", null);
        listenSafariPinch();
        d3.select("#back").on("click", goBack);
        window.addEventListener("resize", resize);
        resize();
    }

    /**
     * 화면 크기에 맞춰 남한이 꽉 차도록 투영을 다시 맞추고, 지금 단계의 지역을 화면 가운데에 다시 맞춘다.
     */
    function resize() {
        const rect = svgNode.getBoundingClientRect();
        width = rect.width;
        height = rect.height;
        const south = { type: "FeatureCollection", features: data.sido.filter(function (f) { return f.properties.code !== "99"; }) };
        projection.fitExtent([[width * 0.05, height * 0.05], [width * 0.95, height * 0.95]], south);
        root.selectAll("path").attr("d", path);
        LEVEL_LAYERS.forEach(function (name) {
            data[name].forEach(function (f) { f.labelPoint = projection([f.properties.lx, f.properties.ly]); });
        });

        const nationK = fitTransform(nationCollection()).k;
        zoom.extent([[0, 0], [width, height]]).scaleExtent([nationK * 0.5, 400]);
        setView(view);
        svg.call(zoom.transform, homeTransform(view));
    }

    /**
     * 0단계 지도(남한·북한 두 덩어리) 전체를 하나의 FeatureCollection으로 돌려준다.
     * @returns {Object} GeoJSON FeatureCollection
     */
    function nationCollection() {
        return { type: "FeatureCollection", features: data.nation };
    }

    /**
     * 지역(또는 지역 묶음)이 화면 가운데에 꽉 차게 보이는 확대·이동 값을 계산한다.
     * @param {Object} geo GeoJSON Feature 또는 FeatureCollection
     * @returns {d3.ZoomTransform} 확대·이동 값
     */
    function fitTransform(geo) {
        const b = path.bounds(geo);
        const k = Math.min(width / (b[1][0] - b[0][0]), height / (b[1][1] - b[0][1])) * FIT_PADDING;
        return d3.zoomIdentity
            .translate(width / 2, height / 2)
            .scale(k)
            .translate(-(b[0][0] + b[1][0]) / 2, -(b[0][1] + b[1][1]) / 2);
    }

    /**
     * 단계마다 기준이 되는 화면(그 단계의 지역이 가운데에 꽉 찬 화면)의 확대·이동 값을 돌려준다.
     * @param {{level: number, sido: Object|null, city: Object|null}} v 단계
     * @returns {d3.ZoomTransform} 기준 확대·이동 값
     */
    function homeTransform(v) {
        if (v.level === 0) return fitTransform(nationCollection());
        if (v.level === 2) return fitTransform(v.sido);
        if (v.level === 3) return fitTransform(v.city);
        return d3.zoomIdentity;
    }

    /**
     * 휠·두 손가락 스크롤·핀치의 움직임을 확대 비율로 바꾼다.
     * Chrome·Firefox의 트랙패드 핀치는 ctrlKey가 켜진 wheel 이벤트로 온다.
     * @param {WheelEvent} event 휠 이벤트
     * @returns {number} 확대 정도 (양수면 확대, 음수면 축소)
     */
    function wheelDelta(event) {
        const unit = event.deltaMode === 1 ? 0.05 : event.deltaMode ? 1 : 0.002;
        if (event.ctrlKey) {
            return gestureStartK === null ? -event.deltaY * unit * 10 : 0;
        }
        return (SCROLL_DOWN_ZOOMS_IN ? 1 : -1) * event.deltaY * unit;
    }

    /**
     * Safari의 트랙패드 핀치(gesture 이벤트)를 지도 확대·축소로 연결하고, 페이지 전체가 확대되지 않게 막는다.
     * 핀치가 끝나면 다른 동작과 똑같이 단계를 정해 화면을 맞춘다.
     */
    function listenSafariPinch() {
        svgNode.addEventListener("gesturestart", function (event) {
            event.preventDefault();
            gestureStartK = d3.zoomTransform(svgNode).k;
        });
        svgNode.addEventListener("gesturechange", function (event) {
            event.preventDefault();
            lastPointer = d3.pointer(event, svgNode);
            zoom.scaleTo(svg, gestureStartK * event.scale, lastPointer);
        });
        svgNode.addEventListener("gestureend", function (event) {
            event.preventDefault();
            gestureStartK = null;
            settle();
        });
    }

    /**
     * 확대·이동이 바뀔 때마다 지도와 이름 글씨를 옮기고, 휠·핀치 위치를 기억한다.
     * @param {Object} event d3-zoom 이벤트
     */
    function onZoom(event) {
        root.attr("transform", event.transform);
        placeLabels(event.transform);
        if (event.sourceEvent && event.sourceEvent.type === "wheel") {
            lastPointer = d3.pointer(event.sourceEvent, svgNode);
        }
        d3.select("#level-badge").text(view.level + "단계 · " + LEVEL_NAMES[view.level] + " · 배율 " + event.transform.k.toFixed(2));
    }

    /**
     * 사용자 동작(휠·핀치·드래그·클릭)이 시작될 때의 확대·이동 값을 기억한다.
     * @param {Object} event d3-zoom 이벤트
     */
    function onZoomStart(event) {
        startTransform = event.transform;
    }

    /**
     * 사용자의 휠·핀치·드래그가 끝나면 단계를 정하고 화면을 맞춘다.
     * 움직이지 않은 클릭과, 클릭·뒤로 가기로 움직인 경우(sourceEvent 없음)는 제외한다.
     * @param {Object} event d3-zoom 이벤트
     */
    function onZoomEnd(event) {
        const moved = startTransform && startTransform.toString() !== event.transform.toString();
        if (event.sourceEvent && moved) settle();
    }

    /**
     * 지금 배율과 위치를 보고 들어갈지·나올지·옆 지역으로 옮길지 정한 뒤, 그 지역이 가운데에 꽉 차도록 부드럽게 맞춘다.
     */
    function settle() {
        const t = d3.zoomTransform(svgNode);
        const ratio = t.k / homeTransform(view).k;
        const center = toGeo(t, [width / 2, height / 2]);
        let next = view;

        if (ratio >= ZOOM_IN_STEP) {
            const point = toGeo(t, lastPointer || [width / 2, height / 2]);
            let child = childAt(next, point);
            while (child) {
                next = child;
                child = childAt(next, point);
                if (child && t.k < homeTransform(child).k) break;
            }
        } else if (ratio <= ZOOM_OUT_STEP) {
            next = parentOf(next) || next;
            while (parentOf(next) && t.k <= homeTransform(next).k * ZOOM_OUT_STEP) next = parentOf(next);
        } else {
            next = sameLevelAt(next, center);
        }
        lastPointer = null;
        goTo(next);
    }

    /**
     * 화면 좌표를 경도·위도로 바꾼다.
     * @param {d3.ZoomTransform} t 현재 확대·이동 값
     * @param {number[]} point 화면 좌표 [x, y]
     * @returns {number[]} [경도, 위도]
     */
    function toGeo(t, point) {
        return projection.invert(t.invert(point));
    }

    /**
     * 주어진 위치에 있는 한 단계 아래 지역을 찾는다.
     * @param {Object} v 지금 단계
     * @param {number[]} point [경도, 위도]
     * @returns {Object|null} 한 단계 아래 단계, 없으면 null
     */
    function childAt(v, point) {
        if (v.level === 0) {
            const south = data.nation.find(function (f) { return hasChildren(f) && d3.geoContains(f, point); });
            return south ? { level: 1, sido: null, city: null } : null;
        }
        if (v.level === 1) {
            const sido = data.sido.find(function (f) { return hasChildren(f) && d3.geoContains(f, point); });
            return sido ? { level: 2, sido: sido, city: null } : null;
        }
        if (v.level === 2) {
            const city = data.sigungu.find(function (f) {
                return f.properties.parentCode === v.sido.properties.code && hasChildren(f) && d3.geoContains(f, point);
            });
            return city ? { level: 3, sido: v.sido, city: city } : null;
        }
        return null;
    }

    /**
     * 한 단계 위 단계를 돌려준다.
     * @param {Object} v 지금 단계
     * @returns {Object|null} 위 단계, 0단계이면 null
     */
    function parentOf(v) {
        if (v.level === 3) return { level: 2, sido: v.sido, city: null };
        if (v.level === 2) return { level: 1, sido: null, city: null };
        if (v.level === 1) return { level: 0, sido: null, city: null };
        return null;
    }

    /**
     * 같은 단계에서 화면 가운데에 있는 지역을 찾는다. 드래그로 옆 시·도(또는 특례시)로 옮겼을 때 쓴다.
     * @param {Object} v 지금 단계
     * @param {number[]} point 화면 가운데의 [경도, 위도]
     * @returns {Object} 가운데 지역의 단계, 없으면 지금 단계 그대로
     */
    function sameLevelAt(v, point) {
        if (v.level === 2) {
            const sido = data.sido.find(function (f) { return hasChildren(f) && d3.geoContains(f, point); });
            if (sido) return { level: 2, sido: sido, city: null };
        }
        if (v.level === 3) {
            const city = data.sigungu.find(function (f) { return hasChildren(f) && d3.geoContains(f, point); });
            if (city) return { level: 3, sido: findSido(city.properties.parentCode), city: city };
        }
        return v;
    }

    /**
     * 단계를 바꾸고 그 단계의 지역이 가운데에 꽉 차도록 부드럽게 움직인다.
     * @param {Object} v 바꿀 단계
     */
    function goTo(v) {
        setView(v);
        svg.transition().duration(600).call(zoom.transform, homeTransform(v));
    }

    /**
     * 단계를 바꾸고 레이어·이름·위치 표시를 다시 그린다.
     * @param {Object} v 바꿀 단계
     */
    function setView(v) {
        view = v;
        render();
        placeLabels(d3.zoomTransform(svgNode));
    }

    /**
     * 지금 단계의 레이어만 보이게 하고, 다른 시·도의 지역은 흐린 배경(context)으로 바꾼다.
     * 단계마다 단순화 비율이 달라 경계가 조금씩 어긋나므로, 한 화면에는 한 레이어만 그린다.
     */
    function render() {
        const level = view.level;
        const sidoCode = view.sido ? view.sido.properties.code : null;
        const cityCode = view.city ? view.city.properties.code : null;

        LEVEL_LAYERS.forEach(function (name, i) { layers[name].style("display", i === level ? null : "none"); });
        // 3단계에서도 주변이 비지 않도록 시·군·구를 배경으로 깐다. 들어간 특례시는 구와 같은 색으로 아래에 깔아(under)
        // 비율 차이로 생기는 구 바깥 가장자리 틈을 가린다.
        layers.sigungu.style("display", level === 2 || level === 3 ? null : "none")
            .selectAll("path")
            .classed("under", function (d) { return level === 3 && d.properties.code === cityCode; })
            .classed("context", function (d) {
                return level === 3 ? d.properties.code !== cityCode : d.properties.parentCode !== sidoCode;
            });
        layers.gu.selectAll("path").style("display", function (d) { return d.properties.parentCode === cityCode ? null : "none"; });

        const labelData = data[LEVEL_LAYERS[level]].filter(function (d) {
            if (level === 2) return d.properties.parentCode === sidoCode;
            if (level === 3) return d.properties.parentCode === cityCode;
            return true;
        });
        labelLayer.selectAll("text")
            .data(labelData, function (d) { return d.properties.level + d.properties.code; })
            .join("text")
            .text(function (d) { return shortName(d.properties.name); });

        const names = ["한반도"];
        if (level >= 1) names.push("남한");
        if (view.sido) names.push(view.sido.properties.name);
        if (view.city) names.push(view.city.properties.name);
        d3.select("#breadcrumb").text(names.join(" › "));
        d3.select("#back").property("disabled", level === 0);
        hideTooltip();
    }

    /**
     * 지역 이름 글씨를 지금 확대·이동에 맞는 화면 위치로 옮긴다. 글씨 크기는 확대해도 그대로다.
     * @param {d3.ZoomTransform} t 현재 확대·이동 값
     */
    function placeLabels(t) {
        labelLayer.selectAll("text")
            .attr("x", function (d) { return t.applyX(d.labelPoint[0]); })
            .attr("y", function (d) { return t.applyY(d.labelPoint[1]); });
    }

    /**
     * 지도에 적을 짧은 이름을 만든다. (예: "전남광주통합특별시" → "전남광주", "경기도" → "경기")
     * @param {string} name 지역 이름
     * @returns {string} 짧은 이름
     */
    function shortName(name) {
        return name
            .replace(/(특별자치시|특별자치도|통합특별시|특별시|광역시)$/, "")
            .replace(/^(충청|전라|경상)(북|남)도$/, function (m, a, b) { return a[0] + b; })
            .replace(/^(.+)도$/, "$1");
    }

    /**
     * 지역에 하위 지역(들어갈 단계)이 있는지 알려 준다.
     * @param {Object} feature GeoJSON Feature
     * @returns {boolean} 하위 지역이 있으면 true
     */
    function hasChildren(feature) {
        const p = feature.properties;
        if (p.level === "nation") return p.code !== "99";
        if (p.level === "sido") return NO_CHILD_SIDO.indexOf(p.code) === -1;
        if (p.level === "sigungu") return specialCities.has(p.code);
        return false;
    }

    /**
     * 지역을 클릭하면 하위 지역이 있는 곳은 그 지역으로 들어가고, 없는 곳은 뉴스 패널을 연다.
     * 2단계의 흐린 배경 지역을 누르면 그 시·도로 옮긴다.
     * @param {MouseEvent} event 클릭 이벤트
     * @param {Object} feature 클릭한 지역의 GeoJSON Feature
     */
    function onRegionClick(event, feature) {
        const p = feature.properties;
        if (this.classList.contains("context") && p.level === "sigungu") {
            goTo({ level: 2, sido: findSido(p.parentCode), city: null });
        } else if (!hasChildren(feature)) {
            selectRegion(feature);
            goTo(view);   // 움직이는 도중에 클릭했으면 지금 단계 화면으로 다시 맞춘다
        } else if (p.level === "nation") {
            goTo({ level: 1, sido: null, city: null });
        } else if (p.level === "sido") {
            goTo({ level: 2, sido: feature, city: null });
        } else {
            goTo({ level: 3, sido: findSido(p.parentCode), city: feature });
        }
    }

    /**
     * 시·도 코드로 시·도 Feature를 찾는다.
     * @param {string} code 시·도 코드
     * @returns {Object} 시·도 GeoJSON Feature
     */
    function findSido(code) {
        return data.sido.find(function (f) { return f.properties.code === code; });
    }

    /**
     * 뒤로 가기 버튼: 한 단계 위 화면으로 돌아간다.
     */
    function goBack() {
        const parent = parentOf(view);
        if (parent) goTo(parent);
    }

    /**
     * 더 나뉘지 않는 지역을 고른 것으로 표시하고, 오른쪽 패널에 지역 정보를 띄운다.
     * 헤드라인 목록은 API(/api/news?region=코드)가 생기면 이 자리에서 불러온다.
     * @param {Object} feature 고른 지역의 GeoJSON Feature
     */
    function selectRegion(feature) {
        const p = feature.properties;
        root.selectAll("path").classed("selected", function (d) { return d.properties.code === p.code && d.properties.level === p.level; });
        d3.select("#panel-title").text(p.name);
        d3.select("#panel-path").text(regionPath(feature).join(" › ") + " · 코드 " + p.code);
        d3.select("#panel-body").html("")
            .append("p").attr("class", "muted")
            .text("이 지역의 헤드라인 목록이 여기에 나옵니다. (데모: 뉴스 데이터 연결 전)");
    }

    /**
     * 지역의 상위 지역 이름들을 위에서부터 차례로 돌려준다. (예: 경기도 › 수원시 › 장안구)
     * @param {Object} feature GeoJSON Feature
     * @returns {string[]} 지역 이름 목록
     */
    function regionPath(feature) {
        const p = feature.properties;
        if (p.level === "gu") {
            const city = data.sigungu.find(function (f) { return f.properties.code === p.parentCode; });
            return [city.properties.parentName, p.parentName, p.name];
        }
        return p.parentName ? [p.parentName, p.name] : [p.name];
    }

    /**
     * 마우스 아래 지역 이름을 툴팁으로 보여 준다.
     * @param {MouseEvent} event 마우스 이동 이벤트
     * @param {Object} feature 마우스 아래 지역의 GeoJSON Feature
     */
    function showTooltip(event, feature) {
        const point = d3.pointer(event, svgNode.parentNode);
        tooltip.property("hidden", false)
            .style("left", (point[0] + 12) + "px")
            .style("top", (point[1] + 12) + "px")
            .text(feature.properties.name);
    }

    /**
     * 툴팁을 숨긴다.
     */
    function hideTooltip() {
        tooltip.property("hidden", true);
    }
})();
