import {test} from 'node:test'
import assert from 'node:assert/strict'
import {randomBytes} from 'node:crypto'
import {once} from 'node:events'
import {mkdtempSync,readFileSync,readdirSync,rmSync} from 'node:fs'
import {join} from 'node:path'
import {tmpdir} from 'node:os'
import {Store} from '../src/store.mjs'
import {Vault} from '../src/vault.mjs'
import {operatorConsole} from '../src/operator.mjs'
import {Provider} from '../src/provider.mjs'
import {api} from '../src/api.mjs'
import {primaries,intake} from '../src/policy.mjs'

const key=()=>randomBytes(32).toString('hex')
const dummy=()=>['sk','or','v1',key()].join('-')
const origin='https://spark.example.org'
const [modelId]=primaries.keys()
const newTask={projectId:'workspace',prompt:'Owner-only code request',depth:'quick',modelId,shareApproved:true,files:{'main.js':'const tokenCount = 1'},name:'Task'}
test('Vault never persists a cleartext key, rejects slot swaps, stale revisions, reuse and a wrong master',t=>{
  const dir=mkdtempSync(join(tmpdir(),'spark-vault-'))
  const path=join(dir,'state.db')
  let db=new Store(path)
  t.after(()=>{db.close();rmSync(dir,{force:true,recursive:true})})
  const master=key()
  const v=new Vault(db,{master})
  const value=dummy()
  v.replace('coding',value,0)
  assert.throws(()=>v.replace('chat',value,0),/separate/)
  assert.throws(()=>v.replace('coding',dummy(),0),/changed/)
  assert.throws(()=>v.open('provider:chat',v.seal('provider:coding',value)),/unlock/)
  assert.equal(JSON.stringify(v.inventory()).includes(value),false)
  for(const name of readdirSync(dir))assert.equal(readFileSync(join(dir,name)).includes(value),false)
  db.close()
  db=new Store(path)
  assert.throws(()=>new Vault(db,{master:key()}),/unlock/)
  const worker=new Vault(db,{master,initial:{coding:dummy()}})
  assert.equal(worker.credential('coding'),value)
  worker.replace('coding','',1)
  assert.equal(worker.credential('coding'),'')
})
test('Operator endpoints isolate sessions, constrain changes and never return credentials or task content',async t=>{
  let now=100
  const store=new Store(':memory:',()=>now)
  const vault=new Vault(store,{master:key()})
  const password=key(), provider={models:async()=>[]}
  const operator=operatorConsole({store,vault,provider,origin,password,runnerCheck:()=>null})
  const server=api({store,provider,operator,vault,authenticate:async token=>token,allowedUids:new Set()})
  server.listen(0,'127.0.0.1')
  await once(server,'listening')
  t.after(()=>{server.close();store.close()})
  let cookie='',csrf=''
  const request=(path,body,extra={})=>{
    const form=typeof body==='string'
    return fetch('http://127.0.0.1:'+server.address().port+path,{method:body?'POST':'GET',redirect:'manual',
      headers:{origin,cookie,'x-spark-csrf':csrf,'Content-Type':form?'application/x-www-form-urlencoded':'application/json',...extra},
      body:body?(form?body:JSON.stringify(body)):undefined})
  }
  const call=(path,body,extra)=>request('/console/api/'+path,body,extra)
  const phone=()=>request('/v1/tasks',null,{Authorization:'Bearer alice'})
  assert.equal((await call('state')).status,401)
  assert.equal((await phone()).status,403)
  assert.equal((await call('login',{password},{origin:'https://other.example'})).status,403)
  assert.equal((await call('login',{password:'wrong'})).status,401)
  const login=await call('login',{password})
  assert.equal(login.status,200)
  const header=login.headers.get('set-cookie')
  assert.match(header,/Secure; HttpOnly; Path=\/; SameSite=Strict/)
  cookie=header.split(';')[0]
  assert.equal((await call('access',{uid:'alice',enabled:true})).status,403)
  csrf=(await login.json()).csrf
  assert.equal((await call('navigation',{scope:'catalog',action:'read'})).status,403)
  assert.equal((await call('access',{uid:'alice',enabled:true})).status,200)
  assert.equal((await phone()).status,200)
  const form=await request('/console/credential/coding')
  assert.equal(form.headers.get('referrer-policy'),'same-origin')
  assert.equal((await request('/console/credential/coding','csrf=fake',{origin:'null'})).status,403)
  assert.match(form.headers.get('content-security-policy'),/script-src 'none'/)
  assert.match(await form.text(),/type="password"/)
  const value=dummy()
  const save=()=>request('/console/credential/coding',new URLSearchParams({value,csrf,revision:'0'}).toString())
  assert.equal((await save()).status,303)
  assert.equal((await save()).status,409)
  assert.equal(vault.credential('coding'),value)
  assert.equal((await call('disable',{scope:'coding',revision:1})).status,400)
  const task=store.create('alice','t1',intake(newTask))
  const action={seq:task.seq,taskId:task.taskId,confirm:true}
  assert.equal((await call('task',{...action,action:'approve'})).status,403)
  assert.equal((await call('task',{...action,action:'pause'})).status,200)
  assert.equal(store.events(task.taskId,'alice').at(-1).actor,'operator')
  assert.equal((await call('task',{...action,action:'cancel'})).status,409)
  const data=await (await call('state')).text()
  for(const hidden of [value,password,newTask.prompt,'tokenCount','alice'])assert(!data.includes(hidden))
  assert.equal((await call('checks')).status,200)
  const policy={...vault.policy(),accepting:false,disabled:[modelId],repairs:1}
  assert.equal((await call('policy',policy)).status,200)
  assert.equal((await call('policy',policy)).status,409)
  assert.equal(vault.policy().repairs,1)
  assert.equal((await call('access',{uid:'alice',enabled:false})).status,200)
  assert.equal((await phone()).status,403)
  assert.equal((await call('logout',{})).status,200)
  assert.equal((await call('state')).status,401)
  cookie=(await call('login',{password})).headers.get('set-cookie').split(';')[0]
  now+=31*60*1000
  assert.equal((await call('state')).status,401)
})
test('Provider reads an operator update across API and worker instances before a model request',async t=>{
  const store=new Store(':memory:')
  t.after(()=>store.close())
  const master=key(), admin=new Vault(store,{master}), worker=new Vault(store,{master})
  const keys=[]
  const service=new Provider(worker,async(url,init)=>{
    const pricing={prompt:'0',completion:'0'}
    if(url.endsWith('/models'))return Response.json({data:[{id:modelId,pricing}]})
    if(url.endsWith('/endpoints'))return Response.json({data:{endpoints:[{status:0,pricing}]}})
    assert(url.endsWith('/key'))
    keys.push(init.headers.Authorization)
    return Response.json({data:{limit_remaining:1}})
  })
  assert.equal((await service.describe(modelId)).enabled,false)
  const first=dummy(),second=dummy()
  admin.replace('coding',first,0)
  assert.equal((await service.describe(modelId)).enabled,true)
  admin.replace('coding',second,1)
  assert.equal((await service.describe(modelId)).enabled,true)
  assert.deepEqual(keys,['Bearer '+first,'Bearer '+second])
  admin.setPolicy({...admin.policy(),disabled:[modelId]})
  await assert.rejects(service.complete({id:modelId}),e=>e.notBilled===true)
  assert.equal(keys.length,2)
})
