import {test} from 'node:test'
import assert from 'node:assert/strict'
import {randomUUID} from 'node:crypto'
import {once} from 'node:events'
import {api} from '../src/api.mjs'
import {Store} from '../src/store.mjs'
import {chatModel,Fault} from '../src/policy.mjs'

async function fixture(t,options={}){
  const records=[],store=new Store(':memory:')
  const server=api({store,provider:{},allowedUids:new Set(['invited','chat-only']),
    authenticate:async token=>token==='bad'?null:token,
    authorizeCode:async uid=>{if(uid==='chat-only')throw new Fault('Restricted',403,'ACCESS')},
    recordHttp:item=>records.push(item),...options})
  server.listen(0,'127.0.0.1')
  await once(server,'listening')
  t.after(()=>{server.close();store.close()})
  const get=(path,token='invited',headers={})=>fetch('http://127.0.0.1:'+server.address().port+path,
    {redirect:'error',headers:{authorization:'Bearer '+token,...headers}})
  return {get,records}
}

test('Mobile trace correlates client and server without dynamic paths, tokens, queries or supplied text',async t=>{
  const {get,records}=await fixture(t)
  const id=randomUUID()
  const response=await get('/v1/tasks?private=confidential','invited',{'X-Request-ID':id})
  assert.equal(response.status,200)
  assert.equal(response.headers.get('x-request-id'),id)
  assert.deepEqual(await response.json(),{tasks:[]})
  const bad=await get('/v1/tasks/private_session/events?foo=secret','bad',{'X-Request-ID':'secret'})
  assert.equal(bad.status,401)
  assert.match(bad.headers.get('x-request-id'),/^[a-f0-9-]{36}$/)
  await bad.text()
  assert.equal(records[0].requestId,id)
  assert.equal(records[1].route,'/v1/tasks/:id/events')
  assert.doesNotMatch(JSON.stringify(records),/secret|private|confidential|invited|Bearer/)
})

test('Readiness distinguishes liveness, signed access, operator pause and worker availability',async t=>{
  let active=false,accepting=true
  const {get}=await fixture(t,{workerReady:()=>active,vault:{invited:uid=>uid==='invited',policy:()=>({accepting})}})
  assert.equal((await get('/health','bad')).status,200)
  assert.equal((await get('/ready','bad')).status,401)
  assert.equal((await get('/ready','another')).status,403)
  assert.equal((await get('/ready')).status,503)
  active=true
  assert.equal((await get('/ready')).status,200)
  accepting=false
  assert.equal((await get('/ready')).status,503)
  assert.equal((await get('/v1/tasks')).status,200)
  assert.equal((await get('/v1/v1/tasks')).status,404)
})

test('Chat discovery cannot grant code, reveal budgets or run inference',async t=>{
  let calls=0
  const {get}=await fixture(t,{allowChat:true,provider:{models:async()=>{calls++;return [
    {id:'unrelated',enabled:true},{id:chatModel,enabled:true,remainingUsd:12}
  ]}}})
  assert.equal((await get('/v1/chat/status','bad')).status,401)
  assert.equal((await get('/v1/chat/status','outside')).status,403)
  assert.equal((await get('/v1/models','chat-only')).status,403)
  assert.equal((await get('/v1/tasks','chat-only')).status,403)
  assert.deepEqual(await (await get('/v1/chat/status','chat-only')).json(),
    {chat:true,chatCap:0.01,models:[{id:chatModel,enabled:true}]})
  assert.equal(calls,1)
})
test('Disabled relay is reported without contacting the provider',async t=>{
  const {get}=await fixture(t)
  assert.deepEqual(await (await get('/v1/chat/status','chat-only')).json(),{chat:false,chatCap:0.01,models:[]})
})
