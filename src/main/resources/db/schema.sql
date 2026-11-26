-- 뉴스반도 DB 스키마 (MySQL). 프로그램이 시작할 때 Database.createSchema()가 실행한다.
-- 문장은 ";"로 나눈다. 이미 있는 테이블은 그대로 둔다.

-- 지역: 시·도 → 시·군·구 → (특례시만) 일반구. parent_code로 상위 지역을 가리킨다.
CREATE TABLE IF NOT EXISTS region (
    code        VARCHAR(10) NOT NULL,
    name        VARCHAR(40) NOT NULL,
    level       VARCHAR(10) NOT NULL,
    parent_code VARCHAR(10) NULL,
    PRIMARY KEY (code),
    CONSTRAINT fk_region_parent FOREIGN KEY (parent_code) REFERENCES region (code)
);

-- 헤드라인: headlines.txt의 한 줄. file_order는 같은 날짜일 때 파일에 적힌 순서로 정렬하려고 둔다.
CREATE TABLE IF NOT EXISTS headline (
    id          INT          NOT NULL AUTO_INCREMENT,
    region_code VARCHAR(10)  NOT NULL,
    news_date   DATE         NOT NULL,
    press       VARCHAR(60)  NOT NULL,
    category    VARCHAR(20)  NOT NULL,
    title       VARCHAR(300) NOT NULL,
    file_order  INT          NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_headline_region FOREIGN KEY (region_code) REFERENCES region (code),
    INDEX idx_headline_date (news_date, file_order)
);
