import {test} from 'node:test'
import assert from 'node:assert/strict'
import {once} from 'node:events'
import {createHash,randomBytes} from 'node:crypto'
import {readFileSync,mkdtempSync,rmSync} from 'node:fs'
import {join} from 'node:path'
import {tmpdir} from 'node:os'
import {zipSync} from 'fflate'
import {Vault} from '../src/vault.mjs'
import {Store} from '../src/store.mjs'
import {api} from '../src/api.mjs'
import {check,Fault,hash} from '../src/policy.mjs'
import {createGithub} from '../src/github/routes.mjs'
import {GithubTransport,githubFailure} from '../src/github/transport.mjs'
import {workflow,workflowPath} from '../src/github/publish.mjs'
import {checkedApk,selectWrites} from '../src/github/files.mjs'

const clientId='Iv.test-client'
const uid='test-owner',second='test-guest'
const starter=JSON.parse(readFileSync(new URL('../starter/spark-android.json',import.meta.url)))
const projectId='spark-project'
const full='dev/notes'
const sha=letter=>letter.repeat(40)
const blob=text=>createHash('sha1').update('blob '+Buffer.byteLength(text)+'\0').update(text).digest('hex')
const artifact=Buffer.from(zipSync({'spark-debug.apk':zipSync({'AndroidManifest.xml':Buffer.from('fixture XML')})}))

/** Offline GitHub protocol fixtures. No real accounts, tokens, builds or remote writes. */
class Service {
  flow=['authorization_pending','slow_down']
  credential=randomBytes(32).toString('hex')
  code=randomBytes(22).toString('hex')
  mutations=[]
  repo={id:44,owner:{id:11},private:true,permissions:{push:true},name:'notes',full_name:full,default_branch:'main',size:0}
  ref='main'
  revision=sha('a')
  source={'README.md':'demo\n'}
  config=''
  run=null
  dispatches=0
  calls=0
  async device(step,params){
    assert.equal(params.client_id,clientId)
    if(step==='device/code')return {device_code:this.code,user_code:'ABCD-1234',verification_uri:'https://github.com/login/device',expires_in:900,interval:5}
    assert.equal(step,'oauth/access_token')
    assert.equal(params.device_code,this.code)
    this.calls++
    return this.flow.length?{error:this.flow.shift()}:{access_token:this.credential,expires_in:28800}
  }
  async request(token,route,{method='GET',body,binary}={}){
    assert.equal(token,this.credential)
    if(method!=='GET')this.mutations.push([method,route])
    if(route==='/user')return {id:11,login:'dev'}
    if(route==='/user/repos'){
      assert.deepEqual(body,{name:'notes',private:true,auto_init:true})
      return this.repo
    }
    if(route.startsWith('/user/repos?'))return [this.repo,{...this.repo,owner:{id:23}},{...this.repo,archived:true}]
    const prefix='/repos/'+full
    assert.ok(route.startsWith(prefix))
    const path=route.slice(prefix.length)
    if(!path)return this.repo
    if(path.startsWith('/contents/'+workflowPath)){
      if(method==='PUT'){
        this.config=Buffer.from(body.content,'base64').toString()
        this.source[workflowPath]=this.config
        return {commit:{sha:this.revision}}
      }
      return {encoding:'base64',type:'file',content:Buffer.from(this.config).toString('base64')}
    }
    if(path==='/git/ref/heads/'+this.ref)return {ref:'refs/heads/'+this.ref,object:{type:'commit',sha:this.revision}}
    if(path==='/git/commits/'+this.revision)return {sha:this.revision,tree:{sha:sha('b')}}
    if(path==='/git/trees/'+sha('b')+'?recursive=1'){
      const tree=Object.entries(this.source).map(([path,text])=>({path,type:'blob',mode:path==='link.txt'?'120000':'100644',
        size:Buffer.byteLength(text),sha:path==='replaced.js'?sha('f'):blob(text)}))
      return {truncated:false,sha:sha('b'),tree}
    }
    if(path.startsWith('/zipball/')){
      assert.equal(binary,'source')
      return Buffer.from(zipSync(Object.fromEntries(Object.entries(this.source).map(([name,text])=>['root/'+name,Buffer.from(text)]))))
    }
    if(path==='/git/trees'){
      assert.equal(method,'POST')
      assert.equal(body.base_tree,sha('b'))
      for(const entry of body.tree){
        assert.ok(!entry.path.startsWith('.github/'))
        assert.equal(entry.type,'blob')
        this.source[entry.path]=entry.content
      }
      return {sha:sha('c')}
    }
    if(path==='/git/commits'){
      assert.deepEqual(body.parents,[this.revision])
      this.revision=sha(this.revision===sha('d')?'e':'d')
      return {sha:this.revision}
    }
    if(path==='/git/refs'){
      assert.equal(method,'POST')
      assert.match(body.ref,/^refs\/heads\/spark\/work-/)
      this.ref=body.ref.slice('refs/heads/'.length)
      return {ref:body.ref,object:{type:'commit',sha:this.revision}}
    }
    if(path==='/actions/workflows/spark-android.yml/dispatches'){
      this.dispatches++
      assert.equal(body.ref,this.ref)
      assert.equal(body.inputs.source_sha,this.revision)
      this.id=body.inputs.request_id
      this.run={id:766,head_branch:this.ref,head_sha:this.revision,repository:{id:this.repo.id},event:'workflow_dispatch',
        display_title:'Spark APK '+this.id,path:workflowPath+'@'+this.ref,status:'in_progress'}
      if(this.interrupted)throw new Fault('Interrupted',503,'GITHUB_NETWORK')
      return {workflow_run_id:766}
    }
    if(path.startsWith('/actions/workflows/spark-android.yml/runs?')){
      return {workflow_runs:[{...this.run,id:23,head_sha:sha('c')},this.run]}
    }
    if(path==='/actions/runs/766')return this.run
    if(path==='/actions/runs/766/cancel'){
      assert.equal(method,'POST')
      this.complete('cancelled')
      return {}
    }
    if(path==='/actions/runs/766/artifacts?per_page=100')return {artifacts:[{
      name:'spark-apk-'+this.id,workflow_run:{id:766,head_sha:this.revision},expired:false,
      expires_at:new Date(Date.now()+86400000).toISOString(),size_in_bytes:artifact.length,
      digest:'sha256:'+hash(artifact),id:7331}]}
    if(path==='/actions/artifacts/7331/zip')return this.corrupt?Buffer.alloc(artifact.length):artifact
    if(path==='/actions/runs/766/logs')return Buffer.from(zipSync({'job/1_Build.txt':
      Buffer.from('Compiling\nError Main.kt:10 missing function\ntoken='+this.credential+' error\n')}))
    assert.fail('Unexpected fixture request '+path)
  }
  complete(conclusion){Object.assign(this.run,{status:'completed',conclusion})}
}

async function setup(t,{connected=true}={}){
  const dir=mkdtempSync(join(tmpdir(),'spark-gh-')),path=join(dir,'state.db')
  let now=Date.now()
  const tick=(ms=30000)=>{now+=ms}
  const service=new Service()
  const master=randomBytes(32).toString('hex')
  let store,vault,gh,server,url
  async function start(){
    store=new Store(path,()=>now)
    vault=new Vault(store,{master})
    gh=createGithub({store,vault,clientId,slug:'spark-example',transport:service})
    server=api({store,vault,allowedUids:new Set([uid,second]),github:gh.route,authenticate:async token=>token})
    server.listen(0,'127.0.0.1')
    await once(server,'listening')
    url='http://127.0.0.1:'+server.address().port+'/v1/github'
  }
  async function close(){
    await new Promise(resolve=>server.close(resolve))
    store.close()
  }
  await start()
  t.after(async()=>{await close();rmSync(dir,{recursive:true,force:true})})
  const raw=(suffix='',body=null,user=uid)=>fetch(url+suffix,{method:body?'POST':'GET',body:body?JSON.stringify(body):undefined,
    headers:{'Content-Type':'application/json',Authorization:'Bearer '+user}})
  async function call(suffix='',body=null,expected=200,user=uid){
    const res=await raw(suffix,body,user)
    const text=await res.text()
    assert.equal(text.includes(service.credential),false)
    assert.equal(text.includes(service.code),false)
    assert.equal(res.status,expected,text.slice(0,190))
    return JSON.parse(text)
  }
  const approve=(item,extra={})=>({approvalId:item.approvalId,digest:item.digest,confirm:true,...extra})
  const prepare=(action,files=starter)=>call('/prepare',{action,files,projectId,name:'notes'})
  const create=async()=>call('/confirm',approve(await prepare('create')))
  const run=async()=>call('/confirm',approve(await prepare('build'),{authorizeActions:true}))
  if(connected){
    service.flow=[]
    await call('/begin',{})
    tick()
    assert.ok((await call('/poll',{})).connected)
  }
  return {raw,call,service,approve,prepare,create,run,tick,state:()=>call('?projectId='+projectId),
    pump:()=>gh.pump(),restart:async()=>{await close();await start()},db:()=>store.db}
}

test('GitHub requires an invited Firebase identity and verified, rate-limited device consent',async t=>{
  const {call,tick,service,db}=await setup(t,{connected:false})
  await call('',null,403,'other')
  assert.equal((await call()).connected,false)
  assert.equal((await call('/begin',{})).code,'ABCD-1234')
  assert.equal(db().prepare('SELECT body FROM github_codes').get().body.includes(service.code),false)
  await call('/poll',{})
  assert.equal(service.calls,0)
  tick(5000)
  await call('/poll',{})
  tick(5000)
  const slower=await call('/poll',{})
  tick(5000)
  assert.equal((await call('/poll',{})).pending.nextPoll,slower.pending.nextPoll)
  assert.equal(service.calls,2)
  tick(5000)
  assert.ok((await call('/poll',{})).connected)
  assert.equal(db().prepare("SELECT body FROM studio_secrets WHERE name LIKE 'github-token:%'").get().body.includes(service.credential),false)
  await call('/begin',{},200,second)
  tick()
  await call('/poll',{},409,second)
  assert.equal((await call('/repos?page=1')).repositories.length,1)
  await call('/disconnect',{},403)
  assert.equal((await call('/disconnect',{confirm:true})).connected,false)
  assert.equal(db().prepare("SELECT count(*) n FROM studio_secrets WHERE name LIKE 'github-token:%'").get().n,0)
  await call('/repos',null,409)
})

test('Import selects exact verified text blobs, skips secrets, symlinks, substitutions and workflows, and gates pushes',async t=>{
  const {call,service,approve}=await setup(t)
  Object.assign(service.source,{'app.kt':'class Demo\n','.env':'private data','google-services.json':'{}','link.txt':'app.kt',
    'replaced.js':'unexpected archive substitution','x.png':'picture','key.txt':'Bearer '+service.credential,
    '.github/workflows/release.yml':'name: legacy'})
  await call('/import',{full},403)
  const imported=await call('/import',{full,confirm:true})
  assert.deepEqual(Object.keys(imported.files).sort(),['README.md','app.kt'])
  assert.equal(imported.skipped,7)
  const plan=await call('/prepare',{projectId:imported.projectId,action:'push',files:{...imported.files,'app.kt':'class Notes'}})
  assert.deepEqual(plan.files,['app.kt'])
  assert.equal(plan.autoWorkflows.length,1)
  await call('/confirm',approve(plan),403)
  await call('/confirm',approve(plan,{authorizeActions:true}))
  assert.equal(service.source['app.kt'],'class Notes')
  assert.equal(service.source['.env'],'private data')
  assert.ok(!service.mutations.some(([method])=>method==='DELETE'||method==='PATCH'))
  assert.throws(()=>selectWrites({'a.js':'hello'},{},new Map([['a.js',{type:'blob',mode:'120000'}]])),/excluded/)
})

test('An exact approval is private, expires, can be rejected and cannot be used on changed branches or workflows',async t=>{
  const {call,service,approve,prepare,tick}=await setup(t)
  const stale=await prepare('create')
  assert.match(stale.workflow,/workflow_dispatch/)
  assert.equal(service.mutations.length,0)
  await call('/confirm',approve(stale),404,second)
  await call('/confirm',approve(stale,{digest:'wrong'}),403)
  tick(16*60000)
  await call('/confirm',approve(stale),409)
  const rejected=await prepare('create')
  await call('/reject',{approvalId:rejected.approvalId})
  await call('/confirm',approve(rejected),404)
  const accepted=await prepare('create')
  const first=await call('/confirm',approve(accepted))
  assert.equal(first.link.managed,true)
  assert.deepEqual(await call('/confirm',approve(accepted)),first)
  assert.equal(service.mutations.filter(([,path])=>path==='/user/repos').length,1)
  const plan=await prepare('push',{...starter,'new.kt':'class File'})
  service.revision=sha('1')
  await call('/confirm',approve(plan),409)
  service.revision=first.link.head
  service.config+=' # more\n'
  await call('/prepare',{action:'build',projectId,files:starter},409)
  assert.equal(service.dispatches,0)
})

test('Explicitly approved APK runs survive restart, bind a single GitHub commit and verify each artifact',async t=>{
  const {call,service,approve,prepare,create,tick,state,pump,restart,raw}=await setup(t)
  await create()
  const plan=await prepare('build')
  await call('/confirm',approve(plan),403)
  const consent=approve(plan,{authorizeActions:true})
  const {run}=await call('/confirm',consent)
  await call('/confirm',consent)
  assert.equal(service.dispatches,1)
  assert.equal(run.runId,766)
  await restart()
  tick()
  await Promise.all([pump(),pump()])
  assert.equal((await state()).runs[0].state,'in_progress')
  service.complete('success')
  tick()
  await pump()
  assert.equal((await state()).runs[0].download,true)
  const path='/runs/'+run.id+'/apk'
  await call(path,null,404,second)
  const file=await raw(path)
  assert.equal(file.status,200)
  assert.equal(file.headers.get('Content-Type'),'application/vnd.android.package-archive')
  assert.equal(hash(Buffer.from(await file.arrayBuffer())),file.headers.get('X-Spark-SHA256'))
  service.corrupt=true
  await call(path,null,502)
  assert.equal(service.dispatches,1)
})
test('Ambiguous dispatch is reconciled once. Failed logs are redacted, cancellation is explicit',async t=>{
  const {call,service,create,run,tick,state,pump}=await setup(t)
  await create()
  service.interrupted=true
  const first=await run()
  assert.equal(first.run.state,'dispatching')
  tick()
  await pump()
  assert.equal((await state()).runs[0].runId,766)
  service.complete('failure')
  tick()
  await pump()
  const failure=(await state()).runs[0]
  assert.equal(failure.state,'failed')
  assert.match(failure.details,/Main.kt:10/)
  assert.match(failure.details,/redacted/)
  assert.equal(service.dispatches,1)
  service.interrupted=false
  const next=await run()
  await call('/cancel',{id:next.run.id},403)
  await call('/cancel',{id:next.run.id,confirm:true})
  tick()
  await pump()
  assert.equal((await state()).runs[0].state,'cancelled')
})
test('A mismatched run is blocked and repository access is rechecked before dispatch',async t=>{
  const {call,service,create,run,tick,state,pump}=await setup(t)
  await create()
  service.repo.private=false
  await call('/prepare',{action:'build',projectId,files:starter},403)
  service.repo.private=true
  await run()
  service.run.head_sha=sha('1')
  tick()
  await pump()
  const unsafe=(await state()).runs[0]
  assert.equal(unsafe.state,'unconfirmed')
  assert.equal(unsafe.download,false)
})
test('One explicitly authorized publish-and-build request runs only the new revision, at most once',async t=>{
  const {call,service,approve}=await setup(t)
  await call('/prepare',{projectId,action:'create',name:'notes',buildAfter:true,files:{'index.html':'<html>'}},409)
  const request=await call('/prepare',{projectId,action:'create',name:'notes',buildAfter:true,files:starter})
  assert.equal(request.buildAfter,true)
  await call('/confirm',approve(request),403)
  assert.equal(service.mutations.length,0)
  const body=approve(request,{authorizeActions:true})
  const result=await call('/confirm',body)
  assert.equal(result.run.commitSha,result.link.head)
  assert.equal(result.run.branch,result.link.branch)
  assert.equal(service.dispatches,1)
  assert.deepEqual(await call('/confirm',body),result)
  assert.equal(service.dispatches,1)
})
test('GitHub transport never forwards a bearer to downloads and rejects unsafe origins, overflows and corrupt APKs',async()=>{
  let destination='https://trusted.blob.core.windows.net/artifacts/abc'
  const transport=new GithubTransport(async(url,opts)=>{
    assert.equal(opts.redirect,'manual')
    if(url.startsWith('https://api.github.com/')){
      assert.ok(opts.headers.Authorization)
      return Response.redirect(destination)
    }
    assert.equal(opts.headers.Authorization,undefined)
    return new Response(artifact)
  })
  const fetchArtifact=limit=>transport.request('fixture','/repos/'+full+'/actions/artifacts/7/zip',{binary:'artifact',limit})
  assert.ok(checkedApk(await fetchArtifact(10000),'sha256:'+hash(artifact)))
  await assert.rejects(fetchArtifact(1),/too large/)
  for(destination of ['https://attacker.invalid/','https://trusted.blob.core.windows.net.attacker.invalid/','http://objects.githubusercontent.com/'])
    await assert.rejects(fetchArtifact(10000),/location/)
  assert.throws(()=>checkedApk(artifact,'sha256:'+sha('a')),/digest/)
  const bad=Buffer.from(zipSync({'spark-debug.apk':zipSync({'file.xml':Buffer.from('hi')})}))
  assert.throws(()=>checkedApk(bad,'sha256:'+hash(bad)),/manifest/)
  const retry=githubFailure(new Response(null,{status:403,headers:{'Retry-After':'73'}}))
  assert.equal(retry.delay,73000)
})

test('Android workflow pins dependencies, restricts execution and embeds exactly the app starter',()=>{
  assert.equal(workflow.includes('@@STARTER@@'),false)
  const payload=workflow.match(/STARTER: '([A-Za-z0-9+/=]+)'/)[1]
  assert.deepEqual(JSON.parse(Buffer.from(payload,'base64').toString()),starter)
  for(const used of workflow.matchAll(/uses: (\S+)/g))assert.match(used[1],/@[a-f0-9]{40}$/)
  for(const rule of ['github.sha == inputs.source_sha','contents: read','persist-credentials: false',
    '--network=none','--cap-drop=ALL','--read-only','--offline','--pids-limit','--memory=','--cpus=',
    'sha256sum --check','apksigner verify','zipalign -c','retention-days: 7','--pull=never'])
    assert.ok(workflow.includes(rule),rule)
  assert.doesNotMatch(workflow,/\bsecrets\.|\bgithub\.token|push:|pull_request_target|workflow_call:/)
})
