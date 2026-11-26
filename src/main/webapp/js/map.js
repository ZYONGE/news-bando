/*
 * 뉴스반도 지도
 * 단계: 0 한반도(대한민국·북한) → 1 시·도 → 2 시·군·구 → 3 특례시 일반구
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
    const LABEL_GAP = 4;                 // 이름 글씨 사이 최소 가로 간격
    const LABEL_MAX_SHIFT = 6;           // 겹친 글씨를 위·아래로 옮겨 볼 최대 칸 수 (한 칸 = 반 줄)
    // 화면 맞추기 애니메이션 시간. 움직임 줄이기 설정을 켠 사용자에게는 바로 바꾼다.
    const DURATION = window.matchMedia("(prefers-reduced-motion: reduce)").matches ? 0 : 600;

    const svg = d3.select("#map");
    const svgNode = svg.node();
    const root = svg.append("g");
    const layers = {
        nation: root.append("g").attr("class", "layer"),
        sido: root.append("g").attr("class", "layer"),
        sigungu: root.append("g").attr("class", "layer"),
        gu: root.append("g").attr("class", "layer")
    };
    // 상위 지역 굵은 테두리: 하위 지역들을 굵게 그리고, 하위 지역 안쪽은 마스크(cut)로 가려 바깥 경계만 남긴다.
    // 마스크 크기는 fitMask()가 화면에 보이는 영역에 맞춘다.
    const outlineMask = root.append("mask").attr("id", "outline-mask").attr("maskUnits", "userSpaceOnUse");
    const outlineMaskRect = outlineMask.append("rect").attr("fill", "#fff");
    const outlineCut = outlineMask.append("g").attr("class", "cut");
    const outline = root.append("g").attr("class", "outline").attr("mask", "url(#outline-mask)");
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
    let selectedKey = null;          // 뉴스 패널에 띄운 지역 (level + code)
    let focusedFeature = null;       // 키보드 초점이 있는 지역 (툴팁을 따라 옮김)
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
        specialCities = new Set(data.gu.filter(function (f) { return f.properties.level === "gu"; })
            .map(function (f) { return f.properties.parentCode; }));

        LEVEL_LAYERS.forEach(function (name) {
            layers[name].selectAll("path")
                .data(data[name])
                .join("path")
                .on("mousemove", showTooltip)
                .on("mouseleave", hideTooltip)
                .on("focus", onRegionFocus)
                .on("blur", onRegionBlur)
                .on("click", onRegionClick)
                .attr("role", "button")
                .attr("aria-label", function (d) { return d.properties.name; })
                .on("keydown", onRegionKey);
        });

        svg.call(zoom).on("dblclick.zoom", null);
        listenSafariPinch();
        d3.select("#back").on("click", goBack);
        document.addEventListener("keydown", function (event) {
            if (event.key === "Escape") goBack();
        });
        window.addEventListener("resize", resize);
        resize();
    }

    /**
     * 화면 크기에 맞춰 대한민국이 꽉 차도록 투영을 다시 맞추고, 지금 단계의 지역을 화면 가운데에 다시 맞춘다.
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
     * 0단계 지도(대한민국·북한 두 덩어리) 전체를 하나의 FeatureCollection으로 돌려준다.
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
        fitMask(event.transform);
        placeLabels(event.transform);
        if (focusedFeature) placeTooltip(event.transform.apply(focusedFeature.labelPoint), focusedFeature.properties.name);
        if (event.sourceEvent && event.sourceEvent.type === "wheel") {
            lastPointer = d3.pointer(event.sourceEvent, svgNode);
        }
        d3.select("#level-badge").text(view.level + "단계 · " + LEVEL_NAMES[view.level] + " · 배율 " + event.transform.k.toFixed(2));
    }

    /**
     * 굵은 테두리 마스크를 지금 화면에 보이는 영역(조금 여유를 둠)에 맞춘다.
     * 마스크가 화면보다 훨씬 크면 브라우저가 낮은 해상도로 그려, 테두리가 군데군데 가늘어지거나 지워진다.
     * @param {d3.ZoomTransform} t 현재 확대·이동 값
     */
    function fitMask(t) {
        const p0 = t.invert([0, 0]);
        const p1 = t.invert([width, height]);
        const pad = (p1[0] - p0[0]) * 0.1;
        [outlineMask, outlineMaskRect].forEach(function (el) {
            el.attr("x", p0[0] - pad).attr("y", p0[1] - pad)
                .attr("width", p1[0] - p0[0] + pad * 2).attr("height", p1[1] - p0[1] + pad * 2);
        });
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
            const south = enterableAt(data.nation, point);
            return south ? { level: 1, sido: null, city: null } : null;
        }
        if (v.level === 1) {
            const sido = enterableAt(data.sido, point);
            return sido ? { level: 2, sido: sido, city: null } : null;
        }
        if (v.level === 2) {
            const city = enterableAt(data.sigungu.filter(function (f) {
                return f.properties.parentCode === v.sido.properties.code;
            }), point);
            return city ? { level: 3, sido: v.sido, city: city } : null;
        }
        return null;
    }

    /**
     * 주어진 위치를 품고 있으면서 하위 지역(들어갈 단계)이 있는 지역을 찾는다.
     * @param {Object[]} features 찾을 GeoJSON Feature 목록
     * @param {number[]} point [경도, 위도]
     * @returns {Object|undefined} 찾은 Feature, 없으면 undefined
     */
    function enterableAt(features, point) {
        return features.find(function (f) { return hasChildren(f) && d3.geoContains(f, point); });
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
            const sido = enterableAt(data.sido, point);
            if (sido) return { level: 2, sido: sido, city: null };
        }
        if (v.level === 3) {
            const city = enterableAt(data.sigungu, point);
            if (city) return cityView(city);
        }
        return v;
    }

    /**
     * 단계를 바꾸고 그 단계의 지역이 가운데에 꽉 차도록 부드럽게 움직인다.
     * @param {Object} v 바꿀 단계
     */
    function goTo(v) {
        setView(v);
        svg.transition().duration(DURATION).call(zoom.transform, homeTransform(v));
    }

    /**
     * 단계를 바꾸고 레이어·이름·위치 표시를 다시 그린다.
     * 키보드 초점이 지도나 뒤로 버튼에 있었는데 그 요소가 숨겨지거나 꺼졌으면, 새 단계의 첫 지역으로 초점을 옮긴다.
     * @param {Object} v 바꿀 단계
     */
    function setView(v) {
        const focused = document.activeElement;
        const hadFocus = svgNode.contains(focused) || focused.id === "back";
        view = v;
        render();
        placeLabels(d3.zoomTransform(svgNode));
        if (hadFocus && !canKeepFocus(focused)) {
            const first = layers[LEVEL_LAYERS[v.level]].select("path[tabindex='0']").node();
            if (first) first.focus({ preventScroll: true });
        }
    }

    /**
     * 초점이 있던 요소가 단계를 바꾼 뒤에도 보이고 누를 수 있는지 알려 준다.
     * @param {Element} el 초점이 있던 요소
     * @returns {boolean} 그대로 둬도 되면 true
     */
    function canKeepFocus(el) {
        if (el.id === "back") return !el.disabled;
        return el.getAttribute("tabindex") === "0" && el.parentNode.style.display !== "none";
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
        // 2단계 레이어에는 전국 시·군·구가, 3단계 레이어에는 특례시 구 + 전국 시·군·구가 같은 비율로 들어 있다.
        // 지금 들어간 지역 밖은 흐린 배경으로 그린다.
        layers.sigungu.selectAll("path").classed("context", function (d) { return d.properties.parentCode !== sidoCode; });
        layers.gu.selectAll("path").classed("context", function (d) { return d.properties.parentCode !== cityCode; });
        // 키보드 Tab으로는 지금 들어간 지역만 고른다 (흐린 배경 지역까지 넣으면 Tab을 수백 번 눌러야 한다).
        layers[LEVEL_LAYERS[level]].selectAll("path")
            .attr("tabindex", function () { return this.classList.contains("context") ? -1 : 0; });

        const labelData = data[LEVEL_LAYERS[level]].filter(function (d) {
            if (level === 2) return d.properties.parentCode === sidoCode;
            if (level === 3) return d.properties.parentCode === cityCode;
            return true;
        });
        labelLayer.selectAll("text")
            .data(labelData, function (d) { return d.properties.level + d.properties.code; })
            .join("text")
            .text(function (d) { return shortName(d.properties.name); })
            .each(function (d) {
                const box = this.getBBox();   // 겹침 판단에 쓰는 글씨 크기 (글꼴마다 다름)
                d.labelWidth = box.width;
                d.labelHeight = box.height;
            });
        // 0단계는 한반도 전체(대한민국 + 북한), 1단계부터는 북한을 뺀 지금 단계의 지역들을 굵은 선으로 감싼다.
        drawOutline(level === 0 ? labelData : labelData.filter(function (d) { return d.properties.code !== "99"; }));

        const names = ["한반도"];
        if (level >= 1) names.push("대한민국");
        if (view.sido) names.push(view.sido.properties.name);
        if (view.city) names.push(view.city.properties.name);
        const crumbs = d3.select("#breadcrumb").html("").append("ol");
        names.forEach(function (name, i) {
            const li = crumbs.append("li");
            if (i > 0) li.append("span").attr("aria-hidden", "true").text(" › ");
            li.append("span").text(name);
            if (i === names.length - 1) li.attr("aria-current", "location");
        });
        d3.select("#back").property("disabled", level === 0);
        hideTooltip();
    }

    /**
     * 지금 단계에 보이는 지역들을 감싼 상위 지역(한반도, 대한민국, 시·도, 특례시)의 바깥 경계만 굵게 그린다.
     * 하위 지역 사이의 경계는 마스크로 가려 보이지 않는다.
     * @param {Object[]} features 같은 상위 지역에 속한 하위 지역 Feature 목록 (없으면 테두리를 지운다)
     */
    function drawOutline(features) {
        [outline, outlineCut].forEach(function (g) {
            g.selectAll("path").data(features).join("path").attr("d", path);
        });
    }

    /**
     * 지역 이름 글씨를 지금 확대·이동에 맞는 화면 위치로 옮긴다. 글씨 크기는 확대해도 그대로다.
     * 작은 지역이 붙어 있어 글씨가 겹치면(예: 서울·인천) 가까운 빈자리로 옮긴다.
     * @param {d3.ZoomTransform} t 현재 확대·이동 값
     */
    function placeLabels(t) {
        const texts = labelLayer.selectAll("text");
        const boxes = texts.data().map(function (d) {
            return { x: t.applyX(d.labelPoint[0]), y: t.applyY(d.labelPoint[1]), w: d.labelWidth || 0, h: d.labelHeight || 0 };
        });
        spreadLabels(boxes);
        texts.attr("x", function (d, i) { return boxes[i].x; })
            .attr("y", function (d, i) { return boxes[i].y; })
            .attr("visibility", function (d, i) { return boxes[i].hidden ? "hidden" : null; });
    }

    /**
     * 이름 글씨가 서로 겹치지 않게 놓는다. 앞에서부터 차례로, 이미 놓은 글씨와 겹치면
     * 원래 자리에서 가까운 빈자리(위·아래 반 줄씩, 옆으로 반 글자씩)를 찾아 옮긴다.
     * 가까이에 빈자리가 없으면 그 글씨는 숨긴다 (이름은 툴팁·화면 읽기로 알 수 있다).
     * 겹치지 않는 글씨는 움직이지 않는다.
     * @param {{x: number, y: number, w: number, h: number, hidden: boolean}[]} boxes 글씨 가운데 좌표와 크기 (x · y · hidden을 고친다)
     */
    function spreadLabels(boxes) {
        const placed = [];
        boxes.forEach(function (box) {
            const x0 = box.x;
            const y0 = box.y;
            const free = labelOffsets(box.w, box.h).some(function (o) {
                box.x = x0 + o[0];
                box.y = y0 + o[1];
                return !placed.some(function (p) { return labelsOverlap(box, p); });
            });
            box.hidden = !free;
            if (free) {
                placed.push(box);
            } else {
                box.x = x0;
                box.y = y0;
            }
        });
    }

    /**
     * 겹친 글씨를 옮겨 볼 자리(원래 자리에서의 [dx, dy])를 가까운 순서로 돌려준다.
     * @param {number} w 글씨 너비
     * @param {number} h 글씨 높이
     * @returns {number[][]} [dx, dy] 목록, 첫 항목은 [0, 0]
     */
    function labelOffsets(w, h) {
        const offsets = [];
        for (let i = -LABEL_MAX_SHIFT; i <= LABEL_MAX_SHIFT; i++) {
            for (let j = -2; j <= 2; j++) {
                offsets.push([j * (w / 2 + LABEL_GAP), i * h / 2]);
            }
        }
        return offsets.sort(function (a, b) { return Math.hypot(a[0], a[1]) - Math.hypot(b[0], b[1]); });
    }

    /**
     * 두 이름 글씨 상자가 겹치는지 알려 준다.
     * @param {{x: number, y: number, w: number, h: number}} a 글씨 상자
     * @param {{x: number, y: number, w: number, h: number}} b 글씨 상자
     * @returns {boolean} 겹치면 true
     */
    function labelsOverlap(a, b) {
        return Math.abs(a.x - b.x) < (a.w + b.w) / 2 + LABEL_GAP && Math.abs(a.y - b.y) < (a.h + b.h) / 2;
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
     * 흐린 배경의 시·군·구를 누르면 그 시·도로, 배경의 다른 특례시 구를 누르면 그 특례시로 옮긴다.
     * @param {MouseEvent} event 클릭 이벤트
     * @param {Object} feature 클릭한 지역의 GeoJSON Feature
     */
    function onRegionClick(event, feature) {
        const p = feature.properties;
        const isContext = this.classList.contains("context");
        if (isContext && p.level === "sigungu") {
            const sido = findSido(p.parentCode);
            if (sido) goTo({ level: 2, sido: sido, city: null });
        } else if (isContext && p.level === "gu") {
            const city = findSigungu(p.parentCode);
            if (city && findSido(city.properties.parentCode)) goTo(cityView(city));
        } else if (!hasChildren(feature)) {
            selectRegion(feature);
            goTo(view);   // 움직이는 도중에 클릭했으면 지금 단계 화면으로 다시 맞춘다
        } else if (p.level === "nation") {
            goTo({ level: 1, sido: null, city: null });
        } else if (p.level === "sido") {
            goTo({ level: 2, sido: feature, city: null });
        } else {
            goTo(cityView(feature));
        }
    }

    /**
     * 지역에 키보드 초점이 있을 때 Enter·스페이스를 누르면 클릭과 똑같이 처리한다.
     * @param {KeyboardEvent} event 키 이벤트
     * @param {Object} feature 초점이 있는 지역의 GeoJSON Feature
     */
    function onRegionKey(event, feature) {
        if (event.key === "Enter" || event.key === " ") {
            event.preventDefault();
            onRegionClick.call(this, event, feature);
        }
    }

    /**
     * 특례시 하나를 고른 3단계를 만든다.
     * @param {Object} city 특례시(시·군·구) GeoJSON Feature
     * @returns {Object} 그 특례시의 3단계
     */
    function cityView(city) {
        return { level: 3, sido: findSido(city.properties.parentCode), city: city };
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
     * 시·군·구 코드로 시·군·구 Feature를 찾는다.
     * @param {string} code 시·군·구 코드
     * @returns {Object} 시·군·구 GeoJSON Feature
     */
    function findSigungu(code) {
        return data.sigungu.find(function (f) { return f.properties.code === code; });
    }

    /**
     * 뒤로 가기 버튼: 한 단계 위 화면으로 돌아간다.
     */
    function goBack() {
        const parent = parentOf(view);
        if (parent) goTo(parent);
    }

    /**
     * 더 나뉘지 않는 지역을 고른 것으로 표시하고, 오른쪽 패널에 지역 정보와 헤드라인 목록(/api/news?region=코드)을 띄운다.
     * 응답이 오기 전에 다른 지역을 고르면 늦게 온 응답은 버린다.
     * @param {Object} feature 고른 지역의 GeoJSON Feature
     */
    function selectRegion(feature) {
        const p = feature.properties;
        const key = p.level + p.code;
        selectedKey = key;
        root.selectAll("g.layer > path").classed("selected", function (d) { return d.properties.code === p.code && d.properties.level === p.level; });
        d3.select("#panel-title").text(p.name);
        d3.select("#panel-path").text(regionPath(feature).join(" › ") + " · 코드 " + p.code);
        showPanelMessage("헤드라인을 불러오는 중…");

        d3.json("api/news?region=" + encodeURIComponent(p.code)).then(function (res) {
            if (selectedKey === key) renderNews(res.items);
        }).catch(function () {
            if (selectedKey === key) showPanelMessage("헤드라인을 불러오지 못했습니다. 서버가 켜져 있는지 확인하세요.");
        });
    }

    /**
     * 헤드라인 목록을 오른쪽 패널에 그린다.
     * @param {{date: string, press: string, category: string, title: string}[]} items 최신순 헤드라인 목록
     */
    function renderNews(items) {
        if (items.length === 0) {
            showPanelMessage("이 지역의 헤드라인이 아직 없습니다.");
            return;
        }
        const li = d3.select("#panel-body").html("")
            .append("ul").attr("class", "news-list")
            .selectAll("li").data(items).join("li");
        li.append("p").attr("class", "news-title").text(function (d) { return d.title; });
        li.append("p").attr("class", "muted").text(function (d) { return d.press + " · " + d.date + " · " + d.category; });
    }

    /**
     * 오른쪽 패널 본문에 안내 문구 하나를 띄운다.
     * @param {string} message 안내 문구
     */
    function showPanelMessage(message) {
        d3.select("#panel-body").html("")
            .append("p").attr("class", "muted")
            .text(message);
    }

    /**
     * 지역의 상위 지역 이름들을 위에서부터 차례로 돌려준다. (예: 경기도 › 수원시 › 장안구)
     * @param {Object} feature GeoJSON Feature
     * @returns {string[]} 지역 이름 목록
     */
    function regionPath(feature) {
        const p = feature.properties;
        if (p.level === "gu") {
            const city = findSigungu(p.parentCode);
            return city ? [city.properties.parentName, p.parentName, p.name] : [p.parentName, p.name];
        }
        return p.parentName ? [p.parentName, p.name] : [p.name];
    }

    /**
     * 마우스 아래 지역 이름을 툴팁으로 보여 준다.
     * @param {MouseEvent} event 마우스 이동 이벤트
     * @param {Object} feature 마우스 아래 지역의 GeoJSON Feature
     */
    function showTooltip(event, feature) {
        placeTooltip(d3.pointer(event, svgNode.parentNode), feature.properties.name);
    }

    /**
     * 툴팁을 지도 위 한 점 옆에 띄운다.
     * @param {number[]} point 지도 영역 안의 화면 좌표 [x, y]
     * @param {string} name 보여 줄 지역 이름
     */
    function placeTooltip(point, name) {
        tooltip.property("hidden", false)
            .style("left", (point[0] + 12) + "px")
            .style("top", (point[1] + 12) + "px")
            .text(name);
    }

    /**
     * 키보드로 지역에 초점이 오면 그 지역 이름 위치에 툴팁을 띄운다. 지도가 움직이면 onZoom이 따라 옮긴다.
     * @param {FocusEvent} event 초점 이벤트
     * @param {Object} feature 초점이 온 지역의 GeoJSON Feature
     */
    function onRegionFocus(event, feature) {
        focusedFeature = feature;
        placeTooltip(d3.zoomTransform(svgNode).apply(feature.labelPoint), feature.properties.name);
    }

    /**
     * 지역에서 초점이 빠지면 툴팁을 숨긴다.
     */
    function onRegionBlur() {
        focusedFeature = null;
        hideTooltip();
    }

    /**
     * 툴팁을 숨긴다.
     */
    function hideTooltip() {
        tooltip.property("hidden", true);
    }
})();
