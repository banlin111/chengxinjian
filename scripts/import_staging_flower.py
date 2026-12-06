#!/usr/bin/env python3
"""Import the fixed CC0 花间静观 demonstration on the staging host, under SSH operator audit."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import pwd
import subprocess
import uuid

DIRECTORY = Path('/var/lib/cxj/course-demo/flower-observation')
VIDEO_SHA = '44b682a3f59072ed112ef36ad9f668e51c02506567cfee0858f7a7ff59588149'
COVER_SHA = '05c5d444a1c4e5ba8afcd18016b10620218c5366320cccb864ee4482b5618a48'
NAMESPACE = uuid.UUID('bb040558-da05-4981-87ac-8c9ac3848e29')
IDS = {key: str(uuid.uuid5(NAMESPACE, key)) for key in ('category', 'teacher', 'video', 'cover', 'course', 'lesson')}
VIDEO_KEY = 'demo/flower-observation/course.mp4'
COVER_KEY = 'demo/flower-observation/cover.jpg'
SUMMARY = '用二十秒观察一朵花慢慢打开，留意花瓣的边缘与颜色，最后把视线带回身边。'
DESCRIPTION = '免费演示课程，静音中文字幕。画面改编自 Mozilla MDN interactive-examples 的 CC0 花卉短片。'


def checked_file(path, expected, expected_size):
    if path.is_symlink() or not path.is_file() or path.stat().st_size != expected_size:
        raise ValueError('Asset missing or unexpected size: ' + path.name)
    data = path.read_bytes()
    if hashlib.sha256(data).hexdigest() != expected:
        raise ValueError('Asset fingerprint mismatch: ' + path.name)
    return data


def owner_guard_sql(guard_table, client_trial):
    if client_trial:
        # This principal records ownership only. It cannot log in or administer the app.
        return f"""
INSERT INTO {guard_table} SELECT DATABASE()='cxj_client_trial';
SET @owner='ee4ad1ca-8d90-4053-8dcd-921ead0e68e5';
INSERT INTO admin_account(id,username,display_name,password_hash,enabled,data_scope,created_at,updated_at)
 SELECT @owner,'trial_media_import','体验素材导入','!',FALSE,'none',@now,@now
 WHERE NOT EXISTS (SELECT 1 FROM admin_account WHERE id=@owner);
INSERT INTO {guard_table} SELECT COUNT(*)=1 FROM admin_account WHERE id=@owner
 AND username='trial_media_import' AND enabled=FALSE AND password_hash='!' AND data_scope='none'
 AND NOT EXISTS(SELECT 1 FROM admin_account_role WHERE account_id=@owner);
"""
    return f"""SELECT id INTO @owner FROM admin_account
 WHERE username='cxj_staging_owner' AND enabled AND data_scope='all' FOR UPDATE;
INSERT INTO {guard_table} SELECT COUNT(DISTINCT p.permission_code)=2 FROM admin_account_role r
 JOIN admin_role_permission p ON r.role_id=p.role_id
 WHERE r.account_id=@owner AND p.permission_code IN ('content:write','moderation:review');
"""


def statement(cover, operator, publish, client_trial=False):
    owner_guard = owner_guard_sql("import_guard", client_trial)
    # All identifiers, keys and metadata are fixed for this single import.
    # The reason is hex encoded to pass the SSH actor name as data.
    reason = ('SSH operations import; operator=' + operator + '; CC0 demo manifest; no Web login').encode().hex()
    params = '\n'.join(f"SET @{k}='{v}';" for k, v in IDS.items())
    return f"""
SET NAMES utf8mb4;
SET time_zone='+00:00';
CREATE TEMPORARY TABLE import_guard(ok TINYINT NOT NULL CHECK(ok=1));
INSERT INTO import_guard VALUES (GET_LOCK('cxj_import_staging_flower_v1',10));
SET TRANSACTION ISOLATION LEVEL SERIALIZABLE;
START TRANSACTION;
{params}
SET @now=UTC_TIMESTAMP(6), @owner=NULL;
{owner_guard}
SET @fresh=NOT EXISTS(SELECT 1 FROM audit_log WHERE action='staging.ssh.flower.publish' AND target_id=@course);
-- A pre-existing course with this title, archived or otherwise, must be reconciled manually.
INSERT INTO import_guard SELECT NOT EXISTS(SELECT 1 FROM content_course WHERE title='花间静观' AND (@fresh OR id<>@course));
INSERT INTO content_category(id,name,kind,sort_order,status,version,created_at,updated_at)
 SELECT @category,'自然观察（演示）','course',0,'published',1,@now,@now WHERE @fresh;
INSERT INTO content_teacher(id,name,bio,credentials_json,status,version,created_at,updated_at)
 SELECT @teacher,'澄心涧演示','自然观察体验素材。','[]','published',1,@now,@now WHERE @fresh;
INSERT INTO media_asset(id,purpose,filename,mime_type,size_bytes,duration_seconds,sha256,object_key,status,
 owner_admin_id,public_url,version,created_at,updated_at,quarantine_cleaned,review_status)
 SELECT @video,'course_media','course.mp4','video/mp4',853880,20,'{VIDEO_SHA}','{VIDEO_KEY}',
 'ready',@owner,NULL,1,@now,@now,TRUE,'approved' WHERE @fresh;
SET @cover_url=CONCAT('https://api.chengxinjian.com/media/images/',@cover);
INSERT INTO media_asset(id,purpose,filename,mime_type,size_bytes,sha256,object_key,status,owner_admin_id,
 public_url,version,created_at,updated_at,quarantine_cleaned,review_status)
 SELECT @cover,'cover','cover.jpg','image/jpeg',51049,'{COVER_SHA}','{COVER_KEY}',
 'ready',@owner,@cover_url,1,@now,@now,TRUE,'approved' WHERE @fresh;
INSERT INTO editorial_image(asset_id,image_bytes) SELECT @cover,UNHEX('{cover.hex()}') WHERE @fresh;
INSERT INTO content_course(id,title,summary,description,cover_asset_id,category_id,teacher_id,difficulty,
 access_policy,price_fen,status,version,created_at,updated_at)
 SELECT @course,'花间静观','{SUMMARY}','{DESCRIPTION}',@cover,@category,@teacher,'beginner',
 'free',0,'published',1,@now,@now WHERE @fresh;
INSERT INTO content_lesson(id,course_id,title,sort_order,asset_id,trial_seconds,status,version,created_at,updated_at)
 SELECT @lesson,@course,'观察一朵花打开',1,@video,0,'published',1,@now,@now WHERE @fresh;
INSERT INTO content_reference_history(course_id,lesson_id,asset_id,teacher_id,category_id,revision)
 SELECT @course,NULL,@cover,@teacher,@category,1 WHERE @fresh UNION ALL
 SELECT @course,@lesson,@video,@teacher,@category,1 WHERE @fresh;
SET @request=UUID();
INSERT INTO audit_log(id,operator_id,action,target_id,reason,request_id,occurred_at)
 SELECT UUID(),@owner,operations.action,operations.target,CONVERT(UNHEX('{reason}') USING utf8mb4),@request,@now
 FROM (SELECT 'staging.ssh.category.create' action,@category target UNION ALL
 SELECT 'staging.ssh.teacher.create',@teacher UNION ALL
 SELECT 'staging.ssh.asset.approve',@video UNION ALL SELECT 'staging.ssh.asset.approve',@cover UNION ALL
 SELECT 'staging.ssh.lesson.publish',@lesson UNION ALL SELECT 'staging.ssh.flower.publish',@course) operations WHERE @fresh;
-- A retry checks the published relationships and bytes. It never restores content withdrawn after import.
INSERT INTO import_guard SELECT COUNT(*)=1 FROM content_course c
 JOIN content_category k ON k.id=c.category_id AND k.id=@category AND k.kind='course' AND k.status='published'
 JOIN content_teacher t ON t.id=c.teacher_id AND t.id=@teacher AND t.status='published'
 JOIN media_asset a ON a.id=c.cover_asset_id AND a.id=@cover AND a.status='ready' AND a.review_status='approved'
   AND a.purpose='cover' AND a.owner_admin_id=@owner AND a.sha256='{COVER_SHA}' AND a.public_url=@cover_url
 JOIN editorial_image i ON i.asset_id=a.id AND SHA2(i.image_bytes,256)='{COVER_SHA}'
 JOIN content_lesson l ON l.course_id=c.id AND l.id=@lesson AND l.status='published' AND l.trial_seconds=0
 JOIN media_asset v ON v.id=l.asset_id AND v.id=@video AND v.status='ready' AND v.review_status='approved'
   AND v.owner_admin_id=@owner AND v.purpose='course_media' AND v.sha256='{VIDEO_SHA}'
   AND v.object_key='{VIDEO_KEY}' AND v.duration_seconds=20 AND v.public_url IS NULL
 WHERE c.id=@course AND c.title='花间静观' AND c.status='published' AND c.price_fen=0 AND c.access_policy='free';
{'COMMIT' if publish else 'ROLLBACK'};
SELECT IF(@fresh,'{'published' if publish else 'ready_to_publish'}','already_published');
"""


def check_served_video():
    container = ['docker', 'exec', 'cxj_staging-app-1']
    video = '/run/cxj-course-demo/course.mp4'
    probe = subprocess.run(container + ['ffprobe', '-v', 'error', '-show_entries',
                           'stream=codec_type,codec_name,width,height:format=format_name,duration',
                           '-of', 'json', video], check=True, capture_output=True, text=True, timeout=15)
    metadata = json.loads(probe.stdout)
    video_stream = {'codec_name': 'h264', 'codec_type': 'video', 'width': 960, 'height': 540}
    if (metadata.get('streams') != [video_stream] or
            'mp4' not in metadata['format']['format_name'].split(',') or
            float(metadata['format']['duration']) != 20.0):
        raise SystemExit('Expected one silent 20-second H.264 MP4 (960x540).')
    subprocess.run(container + ['ffmpeg', '-nostdin', '-v', 'error', '-xerror',
                   '-err_detect', 'explode', '-i', video, '-map', '0:v:0', '-f', 'null', '-'],
                   check=True, capture_output=True, timeout=60)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    actions = parser.add_mutually_exclusive_group(required=True)
    actions.add_argument('--check', action='store_true', help='Run the complete database transaction then roll it back')
    actions.add_argument('--publish', action='store_true', help='Commit this fixed staging course')
    actions.add_argument('--verify-files', action='store_true', help='Inspect fingerprints only')
    args = parser.parse_args()
    checked_file(DIRECTORY / 'course.mp4', VIDEO_SHA, 853880)
    cover = checked_file(DIRECTORY / 'cover.jpg', COVER_SHA, 51049)
    if args.verify_files:
        print('SHA-256 fingerprints match both demo files')
        return
    check = subprocess.run(['docker', 'exec', 'cxj_staging-app-1', 'sh', '-ec',
                            'test "$APP_DEMO_COURSE_ENABLED" = true; '
                            'case ",$SPRING_PROFILES_ACTIVE," in *,staging-agreements,*) ;; *) exit 1;; esac; '
                            'sha256sum /run/cxj-course-demo/course.mp4'],
                           text=True, capture_output=True, timeout=15)
    if check.returncode or check.stdout.split()[:1] != [VIDEO_SHA]:
        raise SystemExit('The staging application has not enabled and mounted the verified demo.')
    check_served_video()
    uid = int(os.environ.get('SUDO_UID', str(os.getuid())))
    actor = pwd.getpwuid(uid).pw_name
    client = ['docker', 'exec', '-i', 'cxj_staging-mysql-1', 'sh', '-ec',
              'test "$MYSQL_USER" = chengxinjian; export MYSQL_PWD="${MYSQL_PASSWORD:?}"; '
              'exec mysql --user="$MYSQL_USER" --batch '
              '--skip-column-names --default-character-set=utf8mb4 chengxinjian']
    # Batch mysql stops at the first error and disconnect rolls the transaction back.
    result = subprocess.run(client, input=statement(cover, actor, args.publish), text=True, capture_output=True, timeout=45)
    if result.returncode:
        raise SystemExit('Import refused: verify operator grants, content collisions and MySQL availability.')
    print(json.dumps(dict(status=result.stdout.strip(), courseId=IDS['course'], lessonId=IDS['lesson'])))


if __name__ == '__main__':
    main()
