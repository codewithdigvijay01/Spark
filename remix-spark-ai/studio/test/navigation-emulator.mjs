// Standalone integration test confined to the loopback Firestore emulator.
// Uses a named database separate from both the production and default rules databases.
import assert from 'node:assert/strict'
import {randomUUID,randomBytes} from 'node:crypto'
import {once} from 'node:events'
import {initializeApp,deleteApp} from 'firebase-admin/app'
import {getFirestore} from 'firebase-admin/firestore'
import {api} from '../src/api.mjs'
import {operatorConsole} from '../src/operator.mjs'
import {navigationAdmin} from '../src/navigation-admin.mjs'
import {studioAccess} from '../src/access.mjs'
import {Store} from '../src/store.mjs'
import {Vault} from '../src/vault.mjs'

assert.match(process.env.FIRESTORE_EMULATOR_HOST||'',/^127\.0\.0\.1:[1-9]\d{3,4}$/)
const app=initializeApp({projectId:'demo-no-project'},'test-owner')
const firestore=getFirestore(app,'test-owner-'+randomUUID().slice(0,8))
const store=new Store(':memory:')
const vault=new Vault(store,{master:randomBytes(32).toString('hex')})
const origin='https://studio.example.org'
const password=randomBytes(32).toString('hex')
const owner='test_a',peer='test_b'
const allowedUids=new Set([owner,peer])
const access=studioAccess(firestore,uid=>allowedUids.has(uid))
const operator=operatorConsole({store,vault,provider:{},origin,password,navigation:navigationAdmin(firestore,vault)})
const server=api({store,provider:{},vault,operator,allowedUids,authenticate:async token=>token,authorizeCode:access})
server.listen(0,'127.0.0.1')
await once(server,'listening')
const base='http://127.0.0.1:'+server.address().port
let cookie='',csrf=''
const phone=async uid=>(await fetch(base+'/v1/tasks',{headers:{authorization:'Bearer '+uid}})).status
const post=(body,path='navigation')=>fetch(base+'/console/api/'+path,{method:'POST',
  headers:{origin,cookie,'x-spark-csrf':csrf,'content-type':'application/json'},body:JSON.stringify(body)})
try{
  const query={action:'read',scope:'catalog'}
  assert.equal((await post(query)).status,401)
  const login=await post({password},'login')
  cookie=login.headers.get('set-cookie').split(';')[0]
  assert.equal((await post(query)).status,403)
  csrf=(await login.json()).csrf
  const catalog=await (await post(query)).json()
  assert.equal(catalog.exists,false)
  assert.equal(await phone(owner),200)
  const save={scope:'catalog',action:'save',version:catalog.version,confirm:true,value:{...catalog.value,
    defaults:['chat'],revision:1,audiences:{code:['pilot']}}}
  assert.equal((await post(save)).status,200)
  assert.equal((await post(save)).status,409)
  assert.equal(await phone(owner),403)
  const account={scope:'account',uid:owner}
  const user=await (await post({...account,action:'read'})).json()
  const membership={...account,action:'save',version:user.version,confirm:true,value:{schema:1,cohort:'pilot',denied:[]}}
  assert.equal((await post(membership)).status,200)
  assert.equal(await phone(owner),200)
  assert.equal(await phone(peer),403)
  const updated=await (await post({...account,action:'read'})).json()
  assert.equal((await post({...membership,version:updated.version,value:{...membership.value,denied:['code']}})).status,200)
  assert.equal(await phone(owner),403)
  assert.equal((await firestore.doc('users/'+owner+'/preferences/navigation').get()).exists,false)
  assert.deepEqual((await firestore.doc('spark_config/navigation').get()).data().defaults,['chat'])
  console.log('PASS operator session, CSRF and revision checks, Firestore policy and cohort round trip, immediate protected API grant and revocation, personal pins untouched.')
}finally{
  server.close()
  store.close()
  await deleteApp(app)
}
