"""Two-role test-only agreement publication and real WeChat login, exclusively on cxj_test."""
from datetime import datetime, timedelta, timezone
import json
import os
import secrets
import subprocess
import uuid
import urllib.request
import urllib.error
from local_backend import ROOT


class Operator:
    def __init__(self):
        self.tag=uuid.uuid4().hex
        self.name='agreement-'+self.tag
        self.password=secrets.token_urlsafe(24)
        self.captcha=secrets.token_urlsafe(24)

    def environment(self):
        return dict(SPRING_PROFILES_ACTIVE='local,mysql,staging-agreements',LOCAL_ADMIN_USERNAME=self.name,LOCAL_ADMIN_PASSWORD=self.password,LOCAL_CAPTCHA_TICKET=self.captcha)

    def exercise(self,db,ide):
        role=str(uuid.uuid4())
        versions=[self.tag+'-'+str(i) for i in range(3)]
        mysql=next((ROOT.parent/'.tools').glob('mysql-*/bin/mysql'))
        def sql(statement):
            subprocess.run([str(mysql),'--protocol=TCP','-h127.0.0.1','-P33306','-u'+db['TEST_DB_USERNAME'],'cxj_test'],
                input=statement,text=True,capture_output=True,check=True,env=dict(os.environ,MYSQL_PWD=db['TEST_DB_PASSWORD']))
        http=urllib.request.build_opener(urllib.request.ProxyHandler({}))
        auth={}
        def api(path,body,method='POST'):
            req=urllib.request.Request('http://127.0.0.1:18083/api/v1'+path,json.dumps(body).encode(),
                dict(auth,**{'Content-Type':'application/json','Idempotency-Key':str(uuid.uuid4())}),method=method)
            with http.open(req,timeout=10) as res:
                return json.load(res)['data']
        def publish(kind,version,age):
            doc=dict(type=kind,version=version,title='【仅供测试】'+kind,content='内部联调测试正文',
                effectiveAt=(datetime.now(timezone.utc)-timedelta(seconds=age)).isoformat(),testOnly=True)
            draft=api('/admin/agreements',doc)
            assert not draft['published']
            path='/admin/agreements/'+kind+'/'+version
            edited=api(path,dict(title=doc['title'],content='供隔离测试人员确认的版本 '+version,
                effectiveAt=doc['effectiveAt'],revision=draft['revision']),'PUT')
            assert api(path+'/publish',dict(revision=edited['revision']))['published']
        def page(method,*args):
            return ide('wechat_automator','evaluate',fn_source="""async function(name,args){
                const page=getCurrentPages().slice(-1)[0];await page[name](...args);
                const d=page.data;return {logged:!!d.loggedIn,checked:!!d.consented,status:d.status,history:d.consentHistory||[]}
            }""",args_json=json.dumps([method,args]))['result']
        def check_box():
            ide('wechat_automator','element_info',selector='#agree')
            ide('wechat_automator','tap',selector='#agree')
            # A simulator tap may omit the native checkbox-group change.
            ide('wechat_automator','evaluate',fn_source="""function(){
                const p=getCurrentPages().slice(-1)[0]; if(!p.data.consented)p.consentChanged({detail:{value:['agree']}});
                return !!p.data.consented
            }""")
        def confirm_login():
            check_box()
            if not page('login')['logged']: raise RuntimeError('Test consent/login failed')
        def history():
            return {row['version']:row['time'] for row in page('readConsents')['history'] if row['version'] in versions and row['testOnly']}
        token=None
        try:
            sql("INSERT INTO admin_role(id,name) VALUES ('"+role+"','"+role+"');"
                "INSERT INTO admin_role_permission VALUES ('"+role+"','agreements:test-manage'),('"+role+"','agreements:test-publish');"
                "INSERT INTO admin_account_role SELECT id,'"+role+"' FROM admin_account WHERE username='"+self.name+"';")
            token=api('/admin/auth/login',dict(username=self.name,password=self.password,captchaTicket=self.captcha))
            auth['Authorization']='Bearer '+token['accessToken']
            try:
                api('/admin/agreements',dict(type='privacy',title='正式草稿',content='测试越权拦截',version=versions[1],
                    effectiveAt=datetime.now(timezone.utc).isoformat(),testOnly=False))
            except urllib.error.HTTPError as e:
                if e.code!=403: raise
            else:
                raise RuntimeError('Preview-only operator could write official agreement')
            publish('user',versions[0],10);publish('privacy',versions[1],9)
            page('setBackendPort',18083)
            loaded=page('readAgreements')
            assert not loaded['checked'] and all(v in loaded['status'] for v in versions[:2])
            assert not page('login')['logged']
            confirm_login()
            first=history()
            assert set(first)==set(versions[:2])
            page('logout')
            page('readAgreements')
            check_box()
            publish('privacy',versions[2],1)
            stale=page('login')
            assert not stale['logged'] and not stale['checked'] and 'AGREEMENT_VERSION_CHANGED' in stale['status']
            assert versions[2] in page('readAgreements')['status']
            confirm_login()
            after=history()
            assert set(after)==set(versions) and all(after[k]==v for k,v in first.items())
            page('logout')
            page('readAgreements');confirm_login()
            assert history()==after
            assert not page('logout')['logged']
            return dict(draftEditPublish=True,uncheckedBlocked=True,staleRejected=True,firstEvidencePreserved=True,
                        repeatedLoginDeduplicated=True,testConsentVersions=len(after))
        finally:
            try:
                if token: api('/admin/auth/logout',dict(refreshToken=token['refreshToken']))
            finally:
                # Only synthetic rows from this run in the disposable database, never an existing account's other consents.
                selected=','.join("'"+v+"'" for v in versions)
                sql("DELETE FROM user_agreement_consent WHERE agreement_version IN ("+selected+");"
                    "DELETE FROM agreement_version WHERE test_only=TRUE AND version IN ("+selected+");"
                    "UPDATE admin_account SET enabled=FALSE WHERE username='"+self.name+"';"
                    "DELETE FROM admin_account_role WHERE role_id='"+role+"';DELETE FROM admin_role_permission WHERE role_id='"+role+"';"
                    "DELETE FROM admin_role WHERE id='"+role+"';")
