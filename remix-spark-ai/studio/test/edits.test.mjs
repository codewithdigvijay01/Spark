import {test} from 'node:test'
import assert from 'node:assert/strict'
import {mkdtempSync,rmSync} from 'node:fs'
import {tmpdir} from 'node:os'
import {join} from 'node:path'
import {Store} from '../src/store.mjs'
import {intake,primaries,reviewer} from '../src/policy.mjs'
import {Worker} from '../src/worker.mjs'
import {protectedReason,approvedEdits} from '../src/edits.mjs'

const primary=[...primaries.keys()][0]
const path='test/example.test.js'
const input=intake({projectId:'p',name:'Example',depth:'standard',prompt:'Improve the test coverage.',
  shareApproved:true,modelId:primary,files:{[path]:'const number = 1'}})
const approved={accepted:true,summary:'Test fixture',findings:[]}
const plan={prd:'Add coverage',architecture:'JS tests',risk:'None',depth:'full',
  tasks:[{title:'Test',role:'Test engineer',paths:[path],weight:1,acceptance:'Checks pass',depends:[]}]}
const proposal={changes:[{tool:'apply_patch',path,find:'1',content:'2'}],summary:'Change number'}
const run=async({action})=>({action,exit:0,skipped:false,output:action==='run_tests'?'# pass 1':'OK'})
async function setup(test) {
  const dir=mkdtempSync(join(tmpdir(),'studio-approval-'))
  const db=join(dir,'data.db')
  let store=new Store(db)
  test.after(()=>{store.close();rmSync(dir,{recursive:true,force:true})})
  const id=store.create('owner','req',input).taskId
  const calls=[]
  const provider={describe:async id=>({id,enabled:true}),async complete({id}){
    const stages=[plan,approved,proposal,approved,approved]
    const answer=stages[calls.length]
    assert(answer)
    calls.push(id)
    return {answer:JSON.stringify(answer),tokens:20,usd:id===reviewer?0.001:0}
  }}
  const work=async()=>new Worker({store,provider,run}).process(store.claim())
  const task=()=>store.get(id,'owner')
  const control=(a,opts)=>store.control(id,'owner',a,opts)
  await work()
  assert.equal(task().approval.model,reviewer)
  control('approve',{approvalId:task().approval.id})
  await work()
  const saved=task(), approval=saved.approval
  assert.equal(saved.status,'waiting_approval')
  assert.equal(approval.kind,'protected_edit')
  assert.match(approval.patch,/\+const number = 2/)
  assert.equal(saved.files[path],input.files[path])
  assert.equal(store.describe(saved,'owner').pendingChange,undefined)
  assert.equal(store.events(id,'owner').some(e=>e.eventType==='file.modified'),false)
  return {id,task,calls,control,work,approval,store,restart(){store.close();store=new Store(db)}}
}

test('Protected changes need their own revision-specific approval and survive restart exactly once',async t=>{
  const {task,calls,approval,control,work,restart,store,id}=await setup(t)
  assert.throws(()=>store.control(id,'other','approve',{approvalId:approval.id,digest:approval.digest}),/unavailable/)
  for(const digest of [null,'other',undefined])assert.throws(
    ()=>control('approve',{approvalId:approval.id,digest}),/Review the current patch/)
  const opts={approvalId:approval.id,digest:approval.digest}
  control('approve',opts)
  assert.throws(()=>control('approve',opts))
  const changed=task()
  changed.files[path]='modified'
  assert.throws(()=>approvedEdits(changed))
  restart()
  await work()
  assert.equal(task().files[path],'const number = 2')
  assert.equal(task().pendingChange,null)
  assert.equal(task().status,'verified')
  assert.deepEqual(calls,[primary,reviewer,primary,reviewer,reviewer])
})
test('Rejecting protected changes keeps the original files',async t=>{
  const {task,control,approval}=await setup(t)
  control('reject',{approvalId:approval.id})
  assert.equal(task().pendingChange,null)
  assert.equal(task().status,'cancelled')
  assert.deepEqual(task().files,input.files)
})
test('New instructions invalidate stale approval and do not apply an old proposal',async t=>{
  const {task,control,approval}=await setup(t)
  control('instructions',{text:'Do not modify any existing tests.'})
  assert.throws(()=>control('approve',{approvalId:approval.id,digest:approval.digest}))
  assert.equal(task().status,'queued')
  assert.equal(task().pendingChange,null)
  assert.deepEqual(task().files,input.files)
})
test('Protected edit classifier checks tests, manifest, dependency configuration and large replacements',()=>{
  for(const name of ['app/build.gradle.kts','package.json','a/AndroidManifest.xml','scripts/install.sh','test/file.js','test_file.py','src/AuthTest.kt',
    'firebase.json','app/storage.rules','res/xml/network_security_config.xml','app/Info.plist','docker-compose.override.yaml','app/vite.config.ts',
    'gradle/wrapper/gradle-wrapper.properties','infra/main.tf','tests/ui.py']){
    assert(protectedReason('old','new',{kind:'modified',path:name}),name)
  }
  assert(protectedReason('old'.repeat(200),'short',{kind:'modified',path:'src/App.kt'}))
  assert.equal(protectedReason('small','change',{kind:'modified',path:'src/App.kt'}),null)
})
