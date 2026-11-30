// Use synthetic contact information on cxj_test only. Do not disturb existing defaults.
async function exerciseAddresses() {
  let session, createdId
  const path = '/me/addresses'
  const call = (route, method, data, key) => new Promise((resolve,reject)=>wx.request({
    url:'http://127.0.0.1:18083/api/v1'+route, method,data,
    header:{'Content-Type':'application/json',...(session?{Authorization:'Bearer '+session.accessToken}:{}),
      ...(key?{'Idempotency-Key':key}:{})},
    success:r=>r.statusCode===200?resolve(r.data.data):reject(Error('API_'+r.statusCode)),
    fail:()=>reject(Error('REQUEST_FAILED'))
  }))
  const agreements=[]
  for (const type of ['privacy','user']) agreements.push({type,version:(await call('/agreements/'+type,'GET')).version})
  const login=async ()=>{
    const code=await new Promise((resolve,reject)=>wx.login({success:r=>resolve(r.code),fail:reject}))
    session=await call('/auth/wechat/login','POST',{code,agreements})
  }
  const logout=async ()=>{
    await call('/auth/logout','POST',{refreshToken:session.refreshToken})
    session=null
  }
  try {
    await login()
    const key='xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g,c=>{
      const n=Math.floor(Math.random()*16)
      return (c==='x'?n:((n&3)|8)).toString(16)
    })
    const body={recipient:'开发联调',phone:'13800000001',provinceCode:'310000',cityCode:'310100',
      districtCode:'310101',detail:'虚构测试地址，请勿投递',isDefault:false}
    const created=await call(path,'POST',body,key)
    createdId=created.id
    const replay=await call(path,'POST',body,key)
    await logout()
    await login()
    const addresses=await call(path,'GET')
    const changed=await call(path+'/'+createdId,'PUT',{...body,recipient:'测试修改',version:created.version})
    await call(path+'/'+createdId,'DELETE')
    const remaining=await call(path,'GET')
    const result={retried:replay.id===createdId,relogin:addresses.some(a=>a.id===createdId && a.detail===body.detail),
      updated:changed.version===created.version+1 && changed.recipient==='测试修改',deleted:!remaining.some(a=>a.id===createdId)}
    createdId=null
    return result
  } finally {
    try { if(createdId && session) await call(path+'/'+createdId,'DELETE') }
    finally { if(session) await logout() }
  }
}
