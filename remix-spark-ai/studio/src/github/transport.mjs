import {Fault,check} from '../policy.mjs'

export const repoPattern=/^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,37}[a-zA-Z0-9])?\/[a-zA-Z0-9_][a-zA-Z0-9_.-]{0,99}$/
export const shaPattern=/^[a-f0-9]{40}$/
export function repository(value){
  check(typeof value==='string'&&repoPattern.test(value)&&!value.endsWith('.git')&&!value.endsWith('.'),'Use a valid owner/repository name.')
  return value
}
export function commitSha(value) {
  check(typeof value==='string'&&shaPattern.test(value),'The GitHub revision is unavailable.',409)
  return value
}
export function positive(value) {
  check(Number.isSafeInteger(value)&&value>0,'Invalid GitHub identifier.',502)
  return value
}
export function githubFailure(response){
  const {status,headers}=response
  const reset=Number(headers.get('x-ratelimit-reset'))*1000-Date.now()
  const retry=Number(headers.get('retry-after'))*1000
  if(status===429||status===403&&(headers.get('x-ratelimit-remaining')==='0'||retry>0))
    return new Fault('GitHub request limit reached. Wait before retrying.',429,'GITHUB_LIMIT',Math.max(10000,retry,reset))
  if(status===401)return new Fault('Reconnect your GitHub account.',409,'GITHUB_AUTH')
  if(status===403)return new Fault('GitHub denied this action. Check the app installation and repository permissions.',403,'GITHUB_PERMISSIONS')
  if(status===404)return new Fault('GitHub item unavailable. Check access and the selected repository.',404,'GITHUB_MISSING')
  if(status===409||status===422)return new Fault('GitHub could not apply this change. Check the name, branch and current revision.',409,'GITHUB_CONFLICT')
  return new Fault('GitHub is unavailable (HTTP '+status+').',502,'GITHUB')
}
async function bytes(response,max){
  let size=0
  const parts=[]
  if(Number(response.headers.get('Content-Length'))>max){
    await response.body?.cancel()
    throw new Fault('GitHub response too large.',413)
  }
  if(response.body)for await(const part of response.body){
    size+=part.length
    check(size<=max,'GitHub response too large.',413)
    parts.push(part)
  }
  return Buffer.concat(parts)
}
export class GithubTransport {
  constructor(transport=fetch){this.fetch=transport}
  async send(url,init={},signal,timeout=35000) {
    const timer=AbortSignal.timeout(timeout)
    try{
      return await this.fetch(url,{...init,redirect:'manual',signal:signal?AbortSignal.any([timer,signal]):timer})
    } catch {
      throw new Fault('GitHub connection interrupted. Check the last operation before retrying.',503,'GITHUB_NETWORK')
    }
  }
  async device(endpoint,params){
    check(['device/code','oauth/access_token'].includes(endpoint),'Unsupported authorization step')
    const res=await this.send('https://github.com/login/'+endpoint,{
      method:'POST',headers:{Accept:'application/json','Content-Type':'application/x-www-form-urlencoded'},
      body:new URLSearchParams(params).toString()})
    if(!res.ok){await res.body?.cancel();throw githubFailure(res)}
    return JSON.parse((await bytes(res,10000)).toString())
  }
  async request(token,path,{method='GET',body,signal,limit=5000000,binary}={}){
    check(token&&path.startsWith('/')&&!path.startsWith('//')&&!path.includes('..')&&!path.includes('\\'),'Invalid GitHub operation.')
    const headers={Accept:'application/vnd.github+json','X-GitHub-Api-Version':'2026-03-10',
      'User-Agent':'Spark-Studio/3.0',Authorization:'Bearer '+token}
    if(body)headers['Content-Type']='application/json'
    let res=await this.send('https://api.github.com'+path,{method,headers,body:body?JSON.stringify(body):undefined},signal)
    if(binary&&[301,302,303,307,308].includes(res.status)){
      await res.body?.cancel()
      const next=new URL(res.headers.get('location'))
      const host=next.hostname.toLowerCase()
      const ok=binary==='source'?host==='codeload.github.com':
        host==='objects.githubusercontent.com'||host.endsWith('.actions.githubusercontent.com')||host.endsWith('.blob.core.windows.net')
      check(next.protocol==='https:'&&ok&&!next.port&&!next.username&&!next.password,'Unexpected GitHub download location.',502)
      // Signed artifact links are single-use transport data. No bearer on the second origin.
      res=await this.send(next.href,{headers:{'User-Agent':'Spark-Studio/3.0'}},signal,100000)
    }
    if(!res.ok){await res.body?.cancel();throw githubFailure(res)}
    const data=await bytes(res,limit)
    if(binary)return data
    return data.length?JSON.parse(data.toString()):{}
  }
}
