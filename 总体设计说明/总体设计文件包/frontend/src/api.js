let csrfToken = ''
export async function refreshCsrf() {
 const res=await fetch('/api/v1/auth/csrf',{credentials:'same-origin'})
 const body=await res.json(); if(!res.ok) throw new Error(body.message||'无法获取请求校验信息')
 csrfToken=body.data.token
}
export async function api(path,{method='GET',body}={}) {
 if(method!=='GET'&&!csrfToken) await refreshCsrf()
 const res=await fetch('/api/v1'+path,{method,credentials:'same-origin',headers:{'Content-Type':'application/json',...(method==='GET'?{}:{'X-XSRF-TOKEN':csrfToken})},body:body===undefined?undefined:JSON.stringify(body)})
 const value=await res.json()
 if(!res.ok){const e=new Error(value.message||'请求失败');e.code=value.code;e.status=res.status;throw e}
 return value.data
}
