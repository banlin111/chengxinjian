"""Reconcile the reviewed demo manifest from staging into the separate trial DB."""
import json
import os
from pathlib import Path
import pwd
import subprocess
import sys
from urllib.request import urlopen

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'scripts'))
import import_staging_flower as flower
import import_staging_practice_audio as audio


def main():
    # Recheck the currently published relationships and decoded media before promotion.
    for script in (flower.__file__, audio.__file__):
        subprocess.run([sys.executable, script, '--check'], check=True)
    cover = flower.checked_file(flower.DIRECTORY / 'cover.jpg', flower.COVER_SHA, 51049)
    with urlopen('http://127.0.0.1:18080/api/v1/search/hot', timeout=5) as response:
        keywords = json.load(response)['data']['keywords']
    if not isinstance(keywords, list) or not all(isinstance(k, str) for k in keywords):
        raise ValueError('Invalid search configuration')
    actor = pwd.getpwuid(int(os.environ.get('SUDO_UID', os.getuid()))).pw_name
    client = ['docker','exec','-i','cxj_client_trial-mysql-1','sh','-ec',
              'test "$MYSQL_DATABASE" = cxj_client_trial; export MYSQL_PWD="$MYSQL_PASSWORD"; '
              'exec mysql -u"$MYSQL_USER" --default-character-set=utf8mb4 --batch --skip-column-names "$MYSQL_DATABASE"']
    for sql in (flower.statement(cover, actor, True, client_trial=True),
                audio.statement(actor, True, client_trial=True)):
        subprocess.run(client, input=sql, text=True, check=True)
    value = json.dumps(keywords, ensure_ascii=False, separators=(',', ':')).encode().hex()
    sql = f"UPDATE search_hot_config SET keywords_json=CONVERT(UNHEX('{value}') USING utf8mb4),updated_at=UTC_TIMESTAMP(6) WHERE id=1 AND BINARY keywords_json<>UNHEX('{value}');"
    subprocess.run(client, input=sql, text=True, check=True)
    with urlopen('http://127.0.0.1:18180/api/v1/search/hot', timeout=5) as response:
        if json.load(response)['data']['keywords'] != keywords:
            raise ValueError('Trial search configuration differs from staging')


if __name__ == '__main__':
    main()
