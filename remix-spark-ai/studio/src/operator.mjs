import {randomBytes} from 'node:crypto'
import {readFileSync} from 'node:fs'
import {check,Fault,hash,id,primaries,reviewer,chatModel,redact} from './policy.mjs'
import {equal} from './vault.mjs'
import {qaCap} from './provider.mjs'
import {sandboxStatus} from './sandbox.mjs'

const assets=new Map([['','index.html'],['index.html','index.html'],['app.js','app.js'],['style.css','style.css'],['mark.svg','mark.svg']])
const types={html:'text/html; charset=utf-8',js:'text/javascript; charset=utf-8',css:'text/css; charset=utf-8',svg:'image/svg+xml'}
const cookie='__Host-spark-ops'
const fresh=()=>randomBytes(32).toString('hex')
const idle=30*60*1000
const hour=3600000
const modelNames=Object.fromEntries([...primaries,[reviewer,'Meta Muse Ember 1.1'],[chatModel,'Gemini 2.5 Flash-Lite']])

function protectedHeaders(res,scripts=true) {
  res.setHeader('Content-Security-Policy',"default-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; script-src "+(scripts?"'self'":"'none'"))
  res.setHeader('X-Frame-Options','DENY')
  // A native HTML form POST sends Origin: null with no-referrer in Chromium.
  // Keep the exact-origin check and send the origin only within this site.
  res.setHeader('Referrer-Policy',scripts?'no-referrer':'same-origin')
  res.setHeader('Cross-Origin-Resource-Policy','same-origin')
  res.setHeader('Permissions-Policy','microphone=(), camera=(), geolocation=(), payment=()')
  res.setHeader('Cache-Control','private, no-store')
}
function credentialForm(scope,csrf,revision) {
  // This is an isolated browser form. No dashboard JS or third-party code runs here.
  // It accepts a replacement and never reads any saved value back to the client.
  return '<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">'+
    '<title>Update credential · Spark</title><link rel="stylesheet" href="/console/style.css">'+
    '<main class="gate"><section class="login"><img src="/console/mark.svg" class="mark" alt=""><p class="eyebrow">Spark Studio</p><h1>Update '+scope+' key</h1>'+
    '<p class="muted">Enter a new OpenRouter key. It replaces this slot on the server. Saved keys are never displayed. Updating a slot does not revoke the old key at OpenRouter.</p>'+
    '<form method="post" autocomplete="off" action="/console/credential/'+scope+'"><input type="hidden" name="csrf" value="'+csrf+'">'+
    '<input type="hidden" name="revision" value="'+revision+'"><label>New key<input required type="password" name="value" placeholder="Paste a new key" minlength="41" maxlength="209" spellcheck="false" autocomplete="off" autofocus></label>'+
    '<button class="primary wide">Encrypt and replace</button></form><a class="back" href="/console/#keys">Cancel</a></section></main></html>'
}

export function operatorConsole({store,vault,provider,origin,password,allowedUids=new Set(),allowChat=false,githubReady=()=>false,github,preview=false,navigation=null,runnerImage,runnerCheck=sandboxStatus}){
  check(typeof password==='string'&&password.length>=24&&password.length<=256,'Use a dedicated private console password with at least 24 characters.',500)
  const target=new URL(origin)
  check(origin===target.origin && target.protocol==='https:' && !target.username && !target.password,'Set the exact HTTPS console origin.',500)
  const sessions=new Map()
  const db=store.db
  const tokenFor=req=>req.headers.cookie?.split(';').map(x=>x.trim()).find(x=>x.startsWith(cookie+'='))?.slice(cookie.length+1)
  function sessionFor(req){
    const token=tokenFor(req)
    const session=token&&sessions.get(hash(token))
    const now=store.now()
    if(!session||now>=session.until||session.last+idle<=now)return null
    session.last=now
    return session
  }
  function payload(){
    const counts=db.prepare('SELECT state,count(*) AS n FROM tasks GROUP BY state').all()
    const tasks=db.prepare('SELECT id, state, touched, json_extract(body,\'$.name\') AS name,'+
      " json_extract(body,'$.modelId') AS model,json_extract(body,'$.stage') AS stage,"+
      " json_extract(body,'$.seq') AS seq,json_extract(body,'$.used') AS tokens,"+
      " json_extract(body,'$.calls') AS calls,json_extract(body,'$.spent') AS spent"+
      ' FROM tasks ORDER BY touched DESC LIMIT 60').all()
    const activity=db.prepare('SELECT atMs,actor,action,subject FROM studio_audit ORDER BY rowid DESC LIMIT 50').all()
    const usage=db.prepare("SELECT SUM(json_extract(body,'$.used')) AS tokens, SUM(json_extract(body,'$.spent')) AS usd, SUM(json_extract(body,'$.calls')) AS calls FROM tasks").get()
    const access=db.prepare('SELECT substr(id,1,10) AS ref,enabled FROM studio_invites ORDER BY rowid DESC LIMIT 80').all()
    const builds=db.prepare("SELECT 1 FROM sqlite_master WHERE type='table' AND name='github_runs'").get()?
      db.prepare('SELECT id,state,atMs,runId,substr(commitSha,1,9) AS sha FROM github_runs ORDER BY atMs DESC LIMIT 50').all():[]
    return {now:store.now(),workers:store.onlineWorkers(),policy:vault.policy(),keys:vault.inventory(),vault:vault.enabled,
      models:modelNames,reviewer,chatModel,qaCap,allowChat,github:githubReady(),counts,usage,builds,activity,access,
      githubSettings:github?.settings(),preview,manageNavigation:!!navigation&&!preview,
      initialUsers:allowedUids.size,tasks:tasks.map(t=>({...t,name:redact(t.name).slice(0,100)}))}
  }
  return async function serve({req,res,url,read,json,limit}){
    protectedHeaders(res)
    const path=url.pathname.slice('/console/'.length)
    const post=req.method==='POST',get=req.method==='GET'
    if(get&&url.pathname==='/console'){res.writeHead(302,{Location:'/console/'});res.end();return}
    if(get&&assets.has(path)){
      const name=assets.get(path)
      const bytes=readFileSync(new URL('../console/'+name,import.meta.url))
      res.writeHead(200,{'Content-Type':types[name.split('.').at(-1)]})
      return res.end(bytes)
    }
    check(get||post,'Unsupported operation',405)
    if(post){
      check(req.headers.origin===origin,'Use the configured console address.',403)
      check(!req.headers['sec-fetch-site']||req.headers['sec-fetch-site']==='same-origin','Cross-site operation denied.',403)
    }
    if(post&&path==='api/login'){
      limit(store,'console:login',10,60000)
      const data=await read(req,1024)
      check(equal(password,data.password),'The console code is incorrect.',401)
      const token=fresh(), now=store.now()
      const session={last:now,until:now+8*hour,csrf:fresh()}
      for(const [key,old] of sessions)if(old.until<now||old.last+idle<now)sessions.delete(key)
      if(sessions.size>=8)sessions.delete(sessions.keys().next().value)
      sessions.set(hash(token),session)
      vault.audit('operator','console.login','session')
      res.setHeader('Set-Cookie',cookie+'='+token+'; Secure; HttpOnly; Path=/; SameSite=Strict; Max-Age=28800')
      return json(res,200,{csrf:session.csrf})
    }
    const session=sessionFor(req)
    check(session,'Sign in to the operator console.',401)
    if(get&&path==='api/state')return json(res,200,{...payload(),csrf:session.csrf})
    if(get&&path==='api/checks'){
      limit(store,'console:checks',8,60000)
      const models=await provider.models()
      const issue=runnerCheck(runnerImage||'spark-runner:3')
      return json(res,200,{models,issue,at:store.now()})
    }
    if(get&&path==='api/events'){
      const task=id(url.searchParams.get('task'))
      const entries=db.prepare("SELECT json_extract(body,'$.eventType') AS type, json_extract(body,'$.timestamp') AS atMs, "+
        "json_extract(body,'$.stage') AS stage, seq FROM events WHERE task=? ORDER BY seq DESC LIMIT 60").all(task)
      return json(res,200,{entries})
    }
    const form=/^credential\/(coding|chat)$/.exec(path)
    if(form){
      protectedHeaders(res,false)
      const scope=form[1]
      check(vault.enabled,'Configure encrypted storage first.',503)
      if(get){
        const revision=vault.inventory().find(k=>k.scope===scope).revision
        res.writeHead(200,{'Content-Type':'text/html; charset=utf-8'})
        return res.end(credentialForm(scope,session.csrf,revision))
      }
      check(req.headers['content-type']?.split(';')[0]==='application/x-www-form-urlencoded','Use the credential form.',415)
      limit(store,'console:secrets',8,60000)
      const chunks=[]
      let n=0
      for await(const b of req){n+=b.length;check(n<1200,'Invalid form.',413);chunks.push(b)}
      const data=new URLSearchParams(Buffer.concat(chunks).toString('utf8'))
      check(equal(session.csrf,data.get('csrf')),'Refresh the credential form.',403)
      const value=data.get('value')?.trim()
      check(value && data.has('revision'),'Provide a replacement key and revision.')
      vault.replace(scope,value,Number(data.get('revision')))
      res.writeHead(303,{Location:'/console/#keys'})
      return res.end()
    }
    check(post&&equal(session.csrf,req.headers['x-spark-csrf']),'Refresh the console and retry.',403)
    limit(store,'console:writes',40,60000)
    if(path==='api/navigation'){
      check(navigation&&!preview,'Owner policy management is disabled on this host.',403)
      limit(store,'console:policy',25,60000)
      return json(res,200,await navigation(await read(req,22000)))
    }
    const body=await read(req,2500)
    switch(path) {
      case 'api/logout':
        sessions.delete(hash(tokenFor(req)))
        res.setHeader('Set-Cookie',cookie+'=; Secure; HttpOnly; Path=/; SameSite=Strict; Max-Age=0')
        vault.audit('operator','console.logout','session')
        break
      case 'api/policy':vault.setPolicy(body);break
      case 'api/access':vault.setInvite(body);break
      case 'api/github':
        check(github,'GitHub integration unavailable.',503)
        github.configure(body)
        break
      case 'api/disable':
        check(body.confirm===true,'Confirm credential deactivation.')
        vault.replace(body.scope,'',body.revision)
        break
      case 'api/task': {
        check(['pause','cancel','resume','retry'].includes(body.action) && body.confirm===true,'Choose a permitted task control.',403)
        const row=db.prepare("SELECT uid, json_extract(body,'$.seq') AS seq FROM tasks WHERE id=?").get(id(body.taskId))
        check(row&&row.seq===body.seq,'Task changed. Refresh first.',409)
        // Operators may stop or release work, never approve costs or accept code on behalf of a user.
        store.control(body.taskId,row.uid,body.action,{},body.seq)
        vault.audit('operator','task.'+body.action,body.taskId)
        break
      }
      default: throw new Fault('Unknown action.',404)
    }
    return json(res,200,{ok:true})
  }
}
