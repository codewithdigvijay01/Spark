// Local, isolated emulator contract. Production main.mjs rejects emulator tokens.
import assert from 'node:assert/strict'
import {once} from 'node:events'
import {randomUUID} from 'node:crypto'
import {initializeApp, deleteApp} from 'firebase-admin/app'
import {getAuth} from 'firebase-admin/auth'
import {Store} from '../src/store.mjs'
import {api} from '../src/api.mjs'
import {firebaseIdentity} from '../src/identity.mjs'
import {primaries,intake} from '../src/policy.mjs'

const host=process.env.FIREBASE_AUTH_EMULATOR_HOST
assert.match(host??'',/^127\.0\.0\.1:[1-9]\d{3,4}$/)
const app=initializeApp({projectId:'demo-no-project'},'isolated-studio-test')
const auth=getAuth(app)
const db=new Store(':memory:')
async function newUser(anonymous=false) {
  const result=await fetch('http://'+host+'/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo',{
    method:'POST',redirect:'error',headers:{'content-type':'application/json'},
    body:JSON.stringify(anonymous?{returnSecureToken:true}:{
      email:randomUUID()+'@example.invalid',password:randomUUID(),returnSecureToken:true
    })
  })
  assert.equal(result.status,200)
  const session=await result.json()
  assert.ok(session.idToken && session.localId)
  return session
}
const owner=await newUser(), peer=await newUser(), outside=await newUser(), guest=await newUser(true)
const server=api({store:db, provider:{},allowedUids:new Set([owner.localId,peer.localId,guest.localId]),
  authenticate:firebaseIdentity(auth,{checkRevoked:true})
})
server.listen(0,'127.0.0.1')
await once(server,'listening')
try{
  const task=db.create(owner.localId,'create',intake({
    projectId:'owner',modelId:[...primaries.keys()][0],prompt:'Check access',name:'Private project',depth:'quick',
    shareApproved:true,files:{'main.js':'const result = true'}
  }))
  async function read(session,suffix='') {
    const res=await fetch('http://127.0.0.1:'+server.address().port+'/v1/tasks'+suffix,{
      headers:{authorization:'Bearer '+session.idToken},redirect:'error'
    })
    return {status:res.status,body:await res.json()}
  }
  // Drive the actual phone contract with signed emulator identities and no provider.
  for (const [path,session,status] of [
    ['/health',guest,200], ['/ready',owner,503], ['/v1/chat/status',owner,200],
    ['/v1/chat/status',outside,403], ['/v1/chat/status',guest,401], ['/v1/tasks',owner,200]
  ]) {
    const result=await fetch('http://127.0.0.1:'+server.address().port+path,{
      headers:{authorization:'Bearer '+session.idToken},redirect:'error'})
    assert.equal(result.status,status)
    const id=result.headers.get('x-request-id')
    assert.match(id,/^[a-f0-9-]{36}$/)
    assert.match(result.headers.get('content-type'),/^application\/json/)
    const body=await result.json()
    if(path==='/v1/chat/status' && status===200) assert.equal(body.chat,false)
    console.log('GET',path,status,'application/json',id)
  }
  const mine=await read(owner)
  assert.equal(mine.status,200)
  assert.equal(mine.body.tasks.length,1)
  assert.equal((await read(owner,'/'+task.taskId+'/files')).status,200)
  assert.equal((await read(peer)).body.tasks.length,0)
  assert.equal((await read(peer,'/'+task.taskId+'/files')).status,404)
  assert.equal((await read(outside)).status,403)
  assert.equal((await read(guest)).status,401)
  assert.equal((await read({idToken:'invalid'})).status,401)
  console.log('PASS Firebase Auth emulator tokens verified by Admin SDK. Owner isolated, peer denied, uninvited, anonymous and invalid identities rejected.')
}finally{
  server.close()
  db.close()
  await deleteApp(app)
}
