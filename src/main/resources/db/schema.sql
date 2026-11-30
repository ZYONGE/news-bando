-- 뉴스반도 DB 스키마 (MySQL 8 이상). 처음 연결할 때 Database.install()이 이 파일과 data.sql을 차례로 실행한다.
-- 다시 실행하면 모든 테이블을 지우고 새로 만든다. 문장은 줄 끝의 세미콜론으로 나눈다.

-- 참조하는 쪽(자식)부터 지운다. region·headline은 예전 구조(D-019)의 테이블도 함께 지운다.
DROP TABLE IF EXISTS summary_headline;
DROP TABLE IF EXISTS region_summary;
DROP TABLE IF EXISTS llm_model;
DROP TABLE IF EXISTS headline_keyword;
DROP TABLE IF EXISTS keyword;
DROP TABLE IF EXISTS headline_source;
DROP TABLE IF EXISTS headline;
DROP TABLE IF EXISTS category;
DROP TABLE IF EXISTS press;
DROP TABLE IF EXISTS press_type;
DROP TABLE IF EXISTS map_layer;
DROP TABLE IF EXISTS region;
DROP TABLE IF EXISTS data_source;
DROP TABLE IF EXISTS region_level;

-- 지역 단계: sido(시·도) → sigungu(시·군·구) → gu(특례시의 일반구)
CREATE TABLE region_level (
    code  VARCHAR(10) NOT NULL,
    name  VARCHAR(20) NOT NULL,
    depth TINYINT     NOT NULL,
    PRIMARY KEY (code)
);

-- 지도·지역 데이터 출처와 라이선스
CREATE TABLE data_source (
    id      INT          NOT NULL AUTO_INCREMENT,
    name    VARCHAR(100) NOT NULL,
    license VARCHAR(100) NOT NULL,
    url     VARCHAR(200) NOT NULL,
    PRIMARY KEY (id)
);

-- 지역. parent_code로 상위 지역을 가리킨다 (시·도는 NULL). 코드는 GeoJSON과 같은 값
CREATE TABLE region (
    code        VARCHAR(10) NOT NULL,
    name        VARCHAR(40) NOT NULL,
    level_code  VARCHAR(10) NOT NULL,
    parent_code VARCHAR(10),
    source_id   INT         NOT NULL,
    PRIMARY KEY (code),
    CONSTRAINT fk_region_level  FOREIGN KEY (level_code)  REFERENCES region_level (code),
    CONSTRAINT fk_region_parent FOREIGN KEY (parent_code) REFERENCES region (code),
    CONSTRAINT fk_region_source FOREIGN KEY (source_id)   REFERENCES data_source (id)
);

-- 지도 레이어: 화면 단계(0~3)마다 읽을 GeoJSON 파일. region_level_code는 그 단계에서 고르는 지역 단계 (0단계는 NULL)
CREATE TABLE map_layer (
    stage             TINYINT      NOT NULL,
    name              VARCHAR(20)  NOT NULL,
    file_name         VARCHAR(40)  NOT NULL,
    simplify_percent  DECIMAL(5,2) NOT NULL,
    region_level_code VARCHAR(10),
    PRIMARY KEY (stage),
    CONSTRAINT fk_map_layer_level FOREIGN KEY (region_level_code) REFERENCES region_level (code)
);

-- 언론사 종류: fictional(지어낸 가상 언론사), real(실제 언론사)
CREATE TABLE press_type (
    code VARCHAR(10) NOT NULL,
    name VARCHAR(20) NOT NULL,
    PRIMARY KEY (code)
);

-- 언론사
CREATE TABLE press (
    id        INT         NOT NULL AUTO_INCREMENT,
    name      VARCHAR(60) NOT NULL,
    type_code VARCHAR(10) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_press_name (name),
    CONSTRAINT fk_press_type FOREIGN KEY (type_code) REFERENCES press_type (code)
);

-- 분야 (관광·문화·생활·경제·교통·날씨·교육)
CREATE TABLE category (
    id   INT         NOT NULL AUTO_INCREMENT,
    name VARCHAR(20) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_category_name (name)
);

-- 헤드라인. 같은 날짜는 id(원본에 적힌 순서) 순으로 보인다
CREATE TABLE headline (
    id          INT          NOT NULL AUTO_INCREMENT,
    region_code VARCHAR(10)  NOT NULL,
    press_id    INT          NOT NULL,
    category_id INT          NOT NULL,
    news_date   DATE         NOT NULL,
    title       VARCHAR(300) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_headline_date (news_date),
    CONSTRAINT fk_headline_region   FOREIGN KEY (region_code) REFERENCES region (code),
    CONSTRAINT fk_headline_press    FOREIGN KEY (press_id)    REFERENCES press (id),
    CONSTRAINT fk_headline_category FOREIGN KEY (category_id) REFERENCES category (id)
);

-- 실제 기사의 출처 (헤드라인 하나에 하나). 주소는 화면에 보이지 않는다
CREATE TABLE headline_source (
    headline_id    INT          NOT NULL,
    url            VARCHAR(300) NOT NULL,
    date_confirmed BOOLEAN      NOT NULL,
    PRIMARY KEY (headline_id),
    CONSTRAINT fk_source_headline FOREIGN KEY (headline_id) REFERENCES headline (id)
);

-- 키워드
CREATE TABLE keyword (
    id   INT         NOT NULL AUTO_INCREMENT,
    word VARCHAR(20) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_keyword_word (word)
);

-- 헤드라인과 키워드의 N:M 연결
CREATE TABLE headline_keyword (
    headline_id INT NOT NULL,
    keyword_id  INT NOT NULL,
    PRIMARY KEY (headline_id, keyword_id),
    CONSTRAINT fk_hk_headline FOREIGN KEY (headline_id) REFERENCES headline (id),
    CONSTRAINT fk_hk_keyword  FOREIGN KEY (keyword_id)  REFERENCES keyword (id)
);

-- 지역 요약에 쓰는 로컬 LLM 모델 (추후 구현)
CREATE TABLE llm_model (
    id      INT         NOT NULL AUTO_INCREMENT,
    name    VARCHAR(60) NOT NULL,
    runtime VARCHAR(30) NOT NULL,
    PRIMARY KEY (id)
);

-- 지역 뉴스를 한 문장으로 모은 요약 (추후 구현)
CREATE TABLE region_summary (
    id          INT          NOT NULL AUTO_INCREMENT,
    region_code VARCHAR(10)  NOT NULL,
    model_id    INT          NOT NULL,
    sentence    VARCHAR(300) NOT NULL,
    created_at  DATETIME     NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_summary_region FOREIGN KEY (region_code) REFERENCES region (code),
    CONSTRAINT fk_summary_model  FOREIGN KEY (model_id)    REFERENCES llm_model (id)
);

-- 요약에 쓴 헤드라인 (N:M)
CREATE TABLE summary_headline (
    summary_id  INT NOT NULL,
    headline_id INT NOT NULL,
    PRIMARY KEY (summary_id, headline_id),
    CONSTRAINT fk_sh_summary  FOREIGN KEY (summary_id)  REFERENCES region_summary (id),
    CONSTRAINT fk_sh_headline FOREIGN KEY (headline_id) REFERENCES headline (id)
);
