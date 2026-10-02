-- Additive migration loaded by Database.initialize after reviews.sql.
-- 보관함 '나의 여행 지도'에서 사용자가 직접 '다녀왔어요' 도장을 찍은 시·군·구.
-- (보관함에서 '다녀왔어요'로 바꾼 여행은 SAVED_RECOMMENDATION에 이미 있어 여기에 따로 넣지 않는다.)
CREATE TABLE IF NOT EXISTS USER_VISITED_DISTRICT (
    USER_ID       BIGINT      NOT NULL,
    DISTRICT_CODE VARCHAR(10) NOT NULL,
    CREATED_AT    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (USER_ID, DISTRICT_CODE),
    CONSTRAINT FK_VISITED_USER FOREIGN KEY (USER_ID) REFERENCES APP_USER(USER_ID)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;