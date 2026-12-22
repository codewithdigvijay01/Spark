import {test} from 'node:test'
import assert from 'node:assert/strict'
import {once} from 'node:events'
import owner from '../../functions/navigation.cjs'
import {studioAccess} from '../src/access.mjs'
import {Store} from '../src/store.mjs'
import {api} from '../src/api.mjs'
import {intake,primaries} from '../src/policy.mjs'
import {Worker} from '../src/worker.mjs'

const policy = {...owner.defaultPolicy,revision:3,audiences:{code:['pilot']}}
const member = {schema:1,cohort:'pilot',denied:[]}
function scope(){
  const docs=new Map([['spark_config/navigation',policy]])
  const db={
    collection:coll=>({doc:id=>coll+'/'+id}),
    getAll:async(...paths)=>paths.map(path=>({exists:docs.has(path),data:()=>docs.get(path)}))
  }
  return {docs,db,authorizeCode:studioAccess(db,uid=>uid==='user')}
}
test('typed owner documents reject unknown IDs, duplicate defaults, invalid audience types and banned cohorts',()=>{
  assert(owner.allowed('code'))
  assert(!owner.allowed('code',policy))
  assert(owner.allowed('code',policy,member))
  for(const bad of [{schema:2},{revision:-1},{defaults:[]},{defaults:['chat','chat']},{available:['hub','chat','settings','arbitrary']},
    {audiences:{code:'pilot'}},{audiences:{code:[]}}, {audiences:{code:['*']}}])
    assert(!owner.allowed('code',{...policy,...bad},member))
  assert(!owner.allowed('code',policy,{...member,denied:['code']}))
  assert(!owner.allowed('code',policy,{...member,denied:'code'}))
  assert(owner.allowed('chat',{},{}))
})
test('API checks Studio and GitHub access before dispatch, including on re-entry and offline errors',async t=>{
  const {docs,db,authorizeCode}=scope()
  const store=new Store(':memory:')
  let githubCalls=0
  const server=api({store,authenticate:async()=> 'user',allowedUids:new Set(['user']),authorizeCode,
    github:({res})=>{githubCalls++;res.end()}})
  server.listen(0,'127.0.0.1')
  await once(server,'listening')
  t.after(()=>{server.close();store.close()})
  const status=async path=>(await fetch('http://127.0.0.1:'+server.address().port+path,{headers:{Authorization:'Bearer local'}})).status
  assert.equal(await status('/v1/tasks'),403)
  assert.equal(await status('/v1/github?cohort=pilot'),403)
  assert.equal(githubCalls,0)
  docs.set('spark_access/user',member)
  assert.equal(await status('/v1/tasks'),200)
  assert.equal(await status('/v1/github'),200)
  assert.equal(githubCalls,1)
  docs.set('spark_access/user',{...member,denied:['code']})
  assert.equal(await status('/v1/tasks'),403)
  db.getAll=()=>Promise.reject(new Error('database unavailable'))
  assert.equal(await status('/v1/tasks'),503)
  assert.equal(await status('/v1/chat'),404)
})
test('queued worker pauses on revocation before spending provider tokens or running a command',async t=>{
  const {authorizeCode}=scope()
  const store=new Store(':memory:')
  t.after(()=>store.close())
  const task=store.create('user','key',intake({projectId:'app',name:'Project',depth:'standard',
    prompt:'Add an item',modelId:primaries.keys().next().value,shareApproved:true,files:{'index.js':'const ok = 1'}}))
  const worker=new Worker({store,authorizeCode,provider:{},run:()=>assert.fail('ran before authorization')})
  await worker.process(store.claim())
  assert.equal(store.get(task.taskId,'user').status,'paused')
  assert(store.events(task.taskId,'user',0).some(e=>e.eventType==='task.paused'&&e.payload.code==='ACCESS'))
})
