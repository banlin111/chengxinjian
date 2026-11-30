"""Exercise only marked test agreements via the existing SSH tunnel, using a developer's real wx.login."""
import argparse
import json
import urllib.request
from local_backend import ROOT
from smoke_phone_reauth import ide


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--confirm-test-login',action='store_true',required=True,
                        help='Confirm the displayed test versions using the developer identity')
    parser.parse_args()
    api=urllib.request.build_opener(urllib.request.ProxyHandler({}))
    versions={}
    for kind in ('privacy','user'):
        with api.open('http://127.0.0.1:18081/api/v1/agreements/'+kind,timeout=6) as response:
            doc=json.load(response)['data']
        if doc['type']!=kind or not doc['title'].startswith('【仅供测试】'):
            raise RuntimeError('Expected clearly marked test text')
        versions[kind]=doc['version']

    ide('wechat_ide','status')
    if not ide('wechat_automator','start').get('verified'): raise RuntimeError('IDE unavailable')
    if ide('wechat_automator','page_data',expected_path='pages/login/index').get('path')!='pages/login/index':
        raise RuntimeError('Expected the independent login project')
    def page(method,*args):
        return ide('wechat_automator','evaluate',fn_source="""async function(method,args){
            const p=getCurrentPages().slice(-1)[0];await p[method](...args);
            const d=p.data;return {logged:!!d.loggedIn,checked:!!d.consented,history:d.consentHistory||[],status:d.status};
        }""",args_json=json.dumps([method,args]))['result']
    def login_and_read():
        loaded=page('readAgreements')
        if loaded['checked'] or loaded['status'].count('【仅供测试】')!=2 or not all(v in loaded['status'] for v in versions.values()):
            raise RuntimeError('Unexpected test terms or selection')
        page('consentChanged',dict(detail=dict(value=['agree'])))
        logged=page('login')
        if not logged['logged']:
            code=logged['status'].split('：')[-1]
            raise RuntimeError('Staging login failed: '+(code if code.isascii() and code.replace('_','').isalnum() else 'UNKNOWN'))
        try:
            rows=page('readConsents')['history']
            matching={r['type']:r['time'] for r in rows if r['testOnly'] and versions.get(r['type'])==r['version']}
            if set(matching)!=set(versions): raise RuntimeError('Missing test consent evidence')
            return matching
        finally:
            if page('logout')['logged']: raise RuntimeError('Logout failed')
    page('setBackendPort',18081)
    try:
        first=login_and_read()
        if login_and_read()!=first: raise RuntimeError('Repeated login changed test consent evidence')
    finally:
        page('setBackendPort',18080)
    proof=dict(wxLogin=True,tunnel=True,versions=versions,firstConsentPreserved=True,logout=True)
    (ROOT/'server/target/agreements-staging-real.json').write_text(json.dumps(proof,indent=2))
    print('Real WeChat login, two test consents, replay and logout verified on staging.')


if __name__=='__main__': main()
