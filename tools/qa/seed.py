import json
import subprocess
from pathlib import Path

root = Path.cwd()
qa = root / 'tmp/qa-20261012'
qa.mkdir(parents=True, exist_ok=True)
sql = ['CREATE DATABASE IF NOT EXISTS gogo_qa_20261012 CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;', 'USE gogo_qa_20261012;']
for name in ['init.sql', 'reviews.sql', 'visits.sql', 'shared-trips.sql']:
    sql.append((root / 'src/main/resources/db' / name).read_text(encoding='utf-8'))
for file in (root / 'src/main/resources/db').glob('*travel*sql'):
    sql.append(file.read_text(encoding='utf-8'))
sql.append((root / 'db/migrations/20261006_travel_notes.sql').read_text(encoding='utf-8'))
themes = ['NATURE', 'CITY', 'SEA', 'FOOD', 'CAFE', 'CULTURE', 'ACTIVITY', 'RELAX']
for theme in themes:
    sql.append(f"INSERT IGNORE INTO THEME VALUES ('{theme}', '{theme}');")
provinces = json.loads((root / 'src/main/resources/mapping/provinces.json').read_text(encoding='utf-8'))
for index, province in enumerate(provinces, 1):
    code, name = province['code'], province['name']
    lat, lng = (33.4, 126.5) if code == '50' else (35.15, 129.1) if code == '26' else (37.55, 126.98) if code == '11' else (35.5 + index * .08, 127 + index * .04)
    sql.append(f"INSERT IGNORE INTO TOURISM_REGION(REGION_ID,KTO_LDONG_REGN_CD,KTO_LDONG_SIGNGU_CD,REGION_NAME,CENTER_LAT,CENTER_LNG,IS_SUPPORTED) VALUES ({index},'{code}','1','{name} QA',{lat},{lng},1);")
    for n in range(40):
        place = index * 100 + n
        sql.append(f"INSERT IGNORE INTO TOURISM_PLACE(PLACE_ID,REGION_ID,SOURCE_CODE,EXTERNAL_ID,PLACE_NAME,ADDRESS,LATITUDE,LONGITUDE,TAG_STATUS,LAST_SYNCED_AT) VALUES ({place},{index},'QA','{place}','{name} QA 장소 {n}','{name} QA 주소',{lat+n*.001},{lng+n*.001},'MANUAL',NOW());")
        sql.append(f"INSERT IGNORE INTO PLACE_THEME(PLACE_ID,THEME_CODE,TAG_SOURCE) VALUES ({place},'{themes[n % 8]}','MANUAL');")
seed = qa / 'seed.sql'
seed.write_text('\n'.join(sql), encoding='utf-8')
subprocess.run([r'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe', '--no-defaults', '--host=127.0.0.1', '--port=13316', '--user=root', '--default-character-set=utf8mb4', '--execute=source ' + seed.as_posix()], check=True)
(qa / 'qa.env').write_text('GOGO_DB_URL=jdbc:mysql://127.0.0.1:13316/gogo_qa_20261012?characterEncoding=UTF-8&serverTimezone=Asia/Seoul&sslMode=DISABLED\nGOGO_DB_USER=root\nGOGO_DB_PASSWORD=\nGOGO_MASCOT_SLM_ENABLED=false\nGOGO_SLM_ENABLED=false\nGOGO_FOOD_INFO_BACKFILL=false\nGOGO_MASCOT_WEB_SEARCH_ENABLED=false\n', encoding='utf-8')
print('Dedicated QA schema initialized; 17 provinces, 680 synthetic places.')
