// Real wx.login on the disposable local cxj_test database. Restore the original nickname.
async function exerciseProfile() {
  let session
  let original
  let edited
  const call = (path, method, data) => new Promise((resolve, reject) => wx.request({
    url: 'http://127.0.0.1:18083/api/v1' + path, method, data,
    header: { 'Content-Type': 'application/json', ...(session ? {Authorization:'Bearer '+session.accessToken} : {}) },
    success: r => r.statusCode===200 ? resolve(r.data.data) : reject(Error('API_'+r.statusCode)),
    fail: () => reject(Error('REQUEST_FAILED'))
  }))
  const agreements = []
  for (const type of ['privacy','user']) agreements.push({type,version:(await call('/agreements/'+type,'GET')).version})
  const login = async () => {
    const code = await new Promise((resolve,reject)=>wx.login({success:r=>resolve(r.code),fail:reject}))
    session = await call('/auth/wechat/login','POST',{code,agreements})
  }
  const logout = async () => {
    await call('/auth/logout','POST',{refreshToken:session.refreshToken})
    session = null
  }
  try {
    await login()
    original = await call('/me','GET')
    const body = {nickname:'资料联调'+Date.now(),version:original.profileVersion}
    edited = await call('/me/profile','PUT',body)
    const replay = await call('/me/profile','PUT',body)
    await logout()
    await login()
    const after = await call('/me','GET')
    const restored = await call('/me/profile','PUT',{nickname:original.nickname,version:edited.profileVersion})
    const ok = {edited:edited.nickname===body.nickname,retried:edited.profileVersion===replay.profileVersion,
      relogin:after.id===original.id && after.nickname===body.nickname,restored:restored.nickname===original.nickname}
    edited = null
    return ok
  } finally {
    try {
      if (edited && session) await call('/me/profile','PUT',{nickname:original.nickname,version:edited.profileVersion})
    } finally { if (session) await logout() }
  }
}
