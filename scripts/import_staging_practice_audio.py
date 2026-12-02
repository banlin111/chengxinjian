#!/usr/bin/env python3
"""Install catalog rows for the three fingerprinted, reviewed staging practice recordings."""
import argparse
import json
import os
from pathlib import Path
import pwd
import subprocess
import uuid
from import_staging_flower import IDS, checked_file

ROOT = Path('/var/lib/cxj/practice-demo')
MOUNT = '/run/cxj-practice-demo/'
FILES = (
    ('swale', 'noise', '溪流 · 演示', 'd752f90f5ee89bfb6535460ae95acb474f1697ea2144bee7d5a5f10f4d34275f'),
    ('rain', 'noise', '细雨 · 演示', 'afc8ac644dffba84a7cedce2e6d0bcc8bf5a220eb870627d41763467e7360526'),
    ('breath', 'meditation', '颂钵呼吸 · 演示', '0be073e88f6d147735cb55d9f4d80322d405cf3eee1f0ff8658a36397e519c9b'),
)
CREDIT = ('高音吸气、低音呼气。Respiration guidée 4-6，Clarté Mentale。'
          'https://www.contactapaisement-mental.fr/respiration-guidee/ 。'
          '音乐 Deep Relaxation，Kevin MacLeod（incompetech.com）。'
          'CC BY 4.0 https://creativecommons.org/licenses/by/4.0/ 。'
          '颂钵来自 Freesound（steffcaffrey、dersinnsspace、itinerantmonk108，CC0）。截取前30秒、淡出并转码。')


def fixed_id(name):
    return str(uuid.uuid5(uuid.UUID('11df7280-d9f5-43b0-84ad-3e90a1ae5aa4'), name))


def verify():
    app = ['docker', 'exec', 'cxj_staging-app-1']
    subprocess.run(app + ['sh','-ec','test "$APP_DEMO_AUDIO_ENABLED" = true; case ",$SPRING_PROFILES_ACTIVE," in *,staging-agreements,*) ;; *) exit 1;; esac'], check=True)
    for name, _, _, digest in FILES:
        filename = name + '.mp3'
        checked_file(ROOT / filename, digest, 360847)
        path = MOUNT + filename
        actual = subprocess.check_output(app + ['sha256sum', path], text=True).split()[0]
        metadata = json.loads(subprocess.check_output(app + ['ffprobe','-v','error','-show_entries',
            'stream=codec_type,codec_name:format=duration','-of','json',path]))
        if digest != actual or metadata['streams'] != [{'codec_name':'mp3','codec_type':'audio'}] or not 29.9 <= float(metadata['format']['duration']) < 30.1:
            raise ValueError('Incorrect installed audio: ' + filename)
        subprocess.run(app + ['ffmpeg','-nostdin','-v','error','-xerror','-i',path,'-f','null','-'], check=True, timeout=30)


def statement(actor, publish):
    reason = ('Fixed three demo clips; listening accepted by project owner 2026-12-02; SSH operator=' + actor).encode().hex()
    lines = [f"""
SET NAMES utf8mb4;
CREATE TEMPORARY TABLE guard(ok TINYINT NOT NULL CHECK(ok=1));
INSERT INTO guard VALUES(GET_LOCK('cxj_staging_audio_three',10));
SET TRANSACTION ISOLATION LEVEL SERIALIZABLE;
START TRANSACTION;
SET @now=UTC_TIMESTAMP(6), @owner=NULL, @req=UUID(), @cover='{IDS["cover"]}';
SELECT id INTO @owner FROM admin_account WHERE username='cxj_staging_owner' AND enabled AND data_scope='all' FOR UPDATE;
INSERT INTO guard SELECT COUNT(DISTINCT p.permission_code)=2 FROM admin_account_role r JOIN admin_role_permission p ON r.role_id=p.role_id
 WHERE r.account_id=@owner AND p.permission_code IN ('content:write','moderation:review');
INSERT INTO guard SELECT COUNT(*)=1 FROM media_asset WHERE id=@cover AND purpose='cover' AND review_status='approved' AND status='ready' AND public_url IS NOT NULL;
SET @fresh=NOT EXISTS(SELECT 1 FROM audit_log WHERE action='staging.ssh.audio.publish' AND target_id='{fixed_id("breath")}');
"""]
    for kind, label in [('noise','环境音（演示）'),('meditation','呼吸引导（演示）')]:
        category = fixed_id(kind)
        lines.append(f"""
INSERT INTO content_category(id,name,kind,sort_order,status,version,created_at,updated_at)
 SELECT '{category}','{label}','{kind}',0,'published',1,@now,@now WHERE @fresh;
INSERT INTO guard SELECT COUNT(*)=1 FROM content_category WHERE id='{category}' AND kind='{kind}' AND status='published';
""")
    for name, kind, title, digest in FILES:
        asset, audio, category = fixed_id(name+'-asset'), fixed_id(name), fixed_id(kind)
        summary = "CONVERT(UNHEX('" + CREDIT.encode().hex() + "') USING utf8mb4)" if kind == 'meditation' else 'NULL'
        lines.append(f"""
INSERT INTO media_asset(id,purpose,filename,mime_type,size_bytes,duration_seconds,sha256,object_key,status,
 owner_admin_id,public_url,version,created_at,updated_at,quarantine_cleaned,review_status)
 SELECT '{asset}','{kind}_media','{name}.mp3','audio/mpeg',360847,30,'{digest}','demo/practice/{name}.mp3','ready',@owner,NULL,1,@now,@now,TRUE,'approved' WHERE @fresh;
INSERT INTO practice_audio(id,kind,title,summary,category_id,teacher_id,cover_asset_id,asset_id,access_policy,status,version,created_at,updated_at)
 SELECT '{audio}','{kind}','{title}',{summary},'{category}',NULL,@cover,'{asset}','free','published',1,@now,@now WHERE @fresh;
INSERT INTO audit_log(id,operator_id,action,target_id,reason,request_id,occurred_at)
 SELECT UUID(),@owner,ops.action,ops.target,CONVERT(UNHEX('{reason}') USING utf8mb4),@req,@now FROM
 (SELECT 'staging.ssh.asset.approve' action,'{asset}' target UNION ALL SELECT 'staging.ssh.audio.publish','{audio}') ops WHERE @fresh;
INSERT INTO guard SELECT COUNT(*)=1 FROM practice_audio c JOIN media_asset a ON a.id=c.asset_id
 WHERE c.id='{audio}' AND c.kind='{kind}' AND c.category_id='{category}' AND c.cover_asset_id=@cover AND c.status='published' AND c.access_policy='free'
 AND a.id='{asset}' AND a.purpose='{kind}_media' AND a.sha256='{digest}' AND a.object_key='demo/practice/{name}.mp3'
 AND a.owner_admin_id=@owner AND a.review_status='approved' AND a.status='ready' AND a.public_url IS NULL;
""")
    lines.append(("COMMIT" if publish else "ROLLBACK") + "; SELECT IF(@fresh,'fresh','already_published');")
    return '\n'.join(lines)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument('--check', action='store_true')
    group.add_argument('--publish', action='store_true')
    args = parser.parse_args()
    verify()
    actor = pwd.getpwuid(int(os.environ.get('SUDO_UID', os.getuid()))).pw_name
    command = ['docker','exec','-i','cxj_staging-mysql-1','sh','-ec',
        'test "$MYSQL_USER" = chengxinjian; export MYSQL_PWD="${MYSQL_PASSWORD:?}"; exec mysql --user="$MYSQL_USER" --batch --skip-column-names chengxinjian']
    result = subprocess.run(command, input=statement(actor,args.publish), capture_output=True, text=True, timeout=45)
    if result.returncode:
        raise SystemExit('Import refused; verify installed assets, permissions and catalog state.')
    print(json.dumps({'commit':args.publish,'state':result.stdout.strip(),'assets':3}))


if __name__ == '__main__':
    main()
