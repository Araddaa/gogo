-- 8개 허용 테마 (v3.2 / THEME_MAPPING MVP)
-- schema.sql 실행 후 적용

INSERT INTO THEME (THEME_CODE, THEME_NAME) VALUES
    ('NATURE',   '자연'),
    ('CITY',     '도시'),
    ('SEA',      '바다'),
    ('FOOD',     '음식'),
    ('CAFE',     '카페'),
    ('CULTURE',  '문화'),
    ('ACTIVITY', '액티비티'),
    ('RELAX',    '휴식')
ON DUPLICATE KEY UPDATE THEME_NAME = VALUES(THEME_NAME);
