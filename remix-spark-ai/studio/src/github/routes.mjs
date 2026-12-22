import {check,Fault,hash,id,integer} from '../policy.mjs'
import {GithubTransport} from './transport.mjs'
import {Accounts} from './accounts.mjs'
import {Publishing} from './publish.mjs'
import {Runs} from './runs.mjs'

export function createGithub({store,vault,clientId,slug,transport=new GithubTransport(),canPoll}){
  const accounts=new Accounts({store,vault,clientId,slug,transport})
  const runs=new Runs({store,vault,accounts,canPoll})
  const publishing=new Publishing({store,vault,accounts,runs})
  let ticking=null,downloads=0
  async function pump(){
    if(ticking||!accounts.ready())return
    ticking=(async()=>{
      publishing.sweep()
      store.db.prepare('DELETE FROM github_codes WHERE expires<=?').run(store.now())
      store.db.prepare("DELETE FROM studio_secrets WHERE name IN (SELECT 'github-token:'||uid FROM github_accounts WHERE expiry<=?)").run(store.now())
      await runs.pump()
    })()
    try{await ticking}finally{ticking=null}
  }
  function state(uid,project){
    const status=accounts.state(uid)
    if(!project||!status.connected)return status
    const {githubId}=accounts.session(uid)
    return {...status,link:publishing.info(uid,project,githubId),runs:runs.list(uid,githubId,project)}
  }
  async function route({req,res,url,uid,read,json,limit,signal}){
    const path=url.pathname.slice('/v1/github'.length)
    const get=req.method==='GET'
    const ok=value=>json(res,200,value)
    if(get&&path==='')return ok(state(uid,url.searchParams.get('projectId')))
    const download=/^\/runs\/([A-Za-z0-9_-]+)\/apk$/.exec(path)
    if(get&&download){
      limit(store,'github:apk:'+uid,5,60000)
      check(!downloads,'Another APK is downloading. Try again shortly.',503,'BUSY')
      downloads++
      try{
        const bytes=await runs.apk(uid,id(download[1]),signal)
        res.writeHead(200,{'Content-Type':'application/vnd.android.package-archive','X-Spark-SHA256':hash(bytes),
          'Content-Length':bytes.length,'Content-Disposition':'attachment; filename="spark-debug.apk"'})
        return res.end(bytes)
      }finally{downloads--}
    }
    if(get&&path==='/repos'){
      limit(store,'github:repos:'+uid,15,60000)
      return ok(await accounts.list(uid,integer(Number(url.searchParams.get('page')||1),1,100)))
    }
    check(req.method==='POST','Unknown GitHub operation.',404)
    limit(store,'github:changes:'+uid,24,60000)
    const b=await read(req,path==='/prepare'?9000000:4096)
    if(path==='/begin'){
      limit(store,'github:device:'+uid,4,600000)
      return ok(await accounts.begin(uid))
    }
    if(path==='/poll')return ok(await accounts.poll(uid))
    if(path==='/disconnect'){
      check(b.confirm===true,'Confirm disconnecting GitHub.',403)
      store.db.prepare("DELETE FROM github_pending WHERE uid=? AND status='pending'").run(uid)
      return ok(accounts.disconnect(uid))
    }
    if(path==='/import'){
      limit(store,'github:import:'+uid,4,60000)
      return ok(await publishing.import(uid,b))
    }
    if(path==='/prepare')return ok(await publishing.prepare(uid,b))
    if(path==='/confirm')return ok(await publishing.confirm(uid,b))
    if(path==='/reject')return ok(publishing.reject(uid,b.approvalId))
    if(path==='/cancel')return ok(await runs.cancel(uid,b.id,b.confirm))
    throw new Fault('Unknown GitHub operation.',404)
  }
  return {route,pump,state,ready:()=>accounts.ready(),settings:()=>accounts.settings(),configure:body=>accounts.configure(body)}
}
