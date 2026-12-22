import {test} from 'node:test'
import assert from 'node:assert/strict'
import {mkdtempSync} from 'node:fs'
import {tmpdir} from 'node:os'
import {join} from 'node:path'
import {once} from 'node:events'
import {PNG} from 'pngjs'
import {unzipSync} from 'fflate'
import {Store,leaseMs} from '../src/store.mjs'
import {intake,primaries,reviewer,redact,validateFiles,chatModel,Fault} from '../src/policy.mjs'
import {Provider,backoff} from '../src/provider.mjs'
import {api} from '../src/api.mjs'
import {Worker,fingerprint} from '../src/worker.mjs'
import {compareScreens} from '../src/sandbox.mjs'
import {graph,readyBatch,applyChanges,inspect,indexRepository,retrieve} from '../src/repository.mjs'

const [modelId]=primaries.keys()
const spec={projectId:'abc',name:'Demo',depth:'standard',prompt:'Create sum function',modelId,shareApproved:true,files:{'main.js':'const old = 1'}}
const draft={prd:'Sum two numbers',risk:'Boundary inputs',architecture:'Node function',depth:'full',
  tasks:[{title:'Sum',role:'Library author',weight:2,paths:['main.js'],acceptance:'Correct sum',depends:[]}]}
const yes={accepted:true,summary:'Test reviewer verdict',findings:[]}
const no={accepted:false,summary:'Rejected test fixture',findings:[{severity:'error',file:'main.js',line:1,
  message:'Unexpected semicolon',evidence:'node syntax failure',cause:'Missing operand',correction:'Complete expression',risk:'Recheck inputs',verify:'node --check'}]}
const broken={summary:'First change',changes:[{tool:'apply_patch',path:'main.js',find:'const old = 1',content:'const value = ;'}]}
const fix={summary:'Second change',changes:[{tool:'apply_patch',path:'main.js',find:'const value = ;',content:'const value = (a,b) => a + b'}]}
const fixture=(answers=[])=>({
  seen:[],
  async describe(id){return {id,enabled:true}},
  async models(){return Promise.all([modelId,reviewer].map(x=>this.describe(x)))},
  async complete({id,messages}){
    this.seen.push({id,messages})
    const result=answers.shift()
    assert(result,'Unexpected AI call')
    if(result instanceof Error)throw result
    return {answer:JSON.stringify(result),usd:id===reviewer?0.001:0,tokens:300}
  }
})
test('prevents traversal, credentials, private files, unsafe edits and secret-bearing prompts',()=>{
  for(const p of ['../x','/x','x/../p','node_modules/x','a\\b','secret.pem','.git/config','foo/.env.local','android/google-services.json','__proto__','app/debug.keystore','config/serviceAccount.json','src\0.txt']){
    assert.throws(()=>validateFiles({[p]:'x'}),p)
  }
  for(const content of ['token = abcdefghijklmnop','name@example.org','Bearer abcd1234abcdefghijkl','sk-'+'or-v1-'+'a'.repeat(64)]) {
    assert.throws(()=>validateFiles({file:content}))
    assert(!redact(content).includes(content))
  }
  assert.throws(()=>intake({...spec,shareApproved:false}))
  assert.throws(()=>intake({...spec,modelId:reviewer}))
  assert.throws(()=>intake({...spec,minutes:600}))
  assert.throws(()=>applyChanges(spec.files,broken.changes,['other']))
  assert.throws(()=>applyChanges({'main.js':'const old = 1; const old = 1'},broken.changes,['main.js']))
  assert.throws(()=>applyChanges(spec.files,[{tool:'delete_file',path:'main.js',content:''}],['main.js']))
})
test('file hashes, scoped queries, dependency ordering and independent scheduling',()=>{
  const files={...spec.files,'README.md':'Notes for the CLI','src/View.kt':'@Composable fun View() {}'}
  const {entries}=indexRepository(files)
  assert.equal(indexRepository({...files,'main.js':'new'},entries).changed,1)
  assert.equal(inspect('inspect_symbols',{path:'src/View.kt'},{files,index:entries}).symbols[0],'View')
  assert.equal(inspect('search_documentation',{query:'CLI'},{files,index:entries}).length,1)
  assert.equal(retrieve(entries,files,'view').manifest[0],'src/View.kt')
  const first=draft.tasks[0]
  const steps=graph([first,first,{...first,paths:['other.js']}],3)
  assert.deepEqual(readyBatch(steps,3).map(x=>x.key),['s1','s3'])
  assert.throws(()=>graph([{...first,depends:['s1']}],1))
})
test('idempotent intake, restart/replay, cross-user isolation, lease fencing, pause/cancel and deadline',()=>{
  let tick=5000
  const file=join(mkdtempSync(join(tmpdir(),'spark-')),'test.db')
  let db=new Store(file,()=>tick)
  const t=db.create('u','k',intake(spec))
  assert.equal(db.create('u','k',intake(spec)).taskId,t.taskId)
  assert.throws(()=>db.create('u','k',{...intake(spec),prompt:'different'}))
  assert.throws(()=>db.create('u','k2',intake(spec)))
  assert.throws(()=>db.get(t.taskId,'other'))
  const first=db.claim()
  assert.equal(db.claim(),null)
  db.close()
  tick+=leaseMs+1
  db=new Store(file,()=>tick)
  const next=db.claim()
  assert.throws(()=>db.commit(first,()=>{}),/lease/)
  assert(db.pulse(next))
  db.control(t.taskId,'u','pause')
  assert.equal(db.commit(next,()=>assert.fail()).status,'paused')
  db.control(t.taskId,'u','resume')
  const last=db.claim()
  db.control(t.taskId,'u','cancel')
  assert.equal(db.commit(last,()=>assert.fail()).status,'cancelled')
  const seq=db.events(t.taskId,'u',1).map(x=>x.sequenceNumber)
  assert.deepEqual(seq,seq.map((_,i)=>i+2))
  const another=db.create('u','new',intake(spec))
  db.claim()
  tick+=3600005
  db.claim()
  assert.equal(db.get(another.taskId,'u').status,'partial')
  db.close()
})
test('independent primary, paid QA gate, compiler feedback, repair, checkpoints and rollback',async()=>{
  const store=new Store(':memory:')
  const provider=fixture([{inspect:[{tool:'read_file',path:'main.js'}]},draft,yes,broken,yes,no,fix,yes])
  const task=store.create('u','test',intake(spec))
  const run=async({action,files,onLog})=>{
    const exit=action==='run_build'&&files['main.js'].includes('= ;')?1:0
    const output=exit?'main.js:1 SyntaxError':action==='run_tests'?'# pass 1':'fixture passed'
    onLog(output)
    return {action,exit,output,skipped:false}
  }
  const worker=new Worker({store,provider,run})
  await worker.process(store.claim())
  const waiting=store.get(task.taskId,'u')
  assert.equal(waiting.status,'waiting_approval')
  assert(provider.seen.every(x=>x.id===modelId))
  assert.throws(()=>store.control(task.taskId,'u','approve',{approvalId:'wrong'}))
  store.control(task.taskId,'u','approve',{approvalId:waiting.approval.id})
  await worker.process(store.claim())
  const done=store.get(task.taskId,'u')
  assert.equal(done.status,'verified',JSON.stringify(store.events(task.taskId,'u').slice(-3)))
  assert.equal(done.failures.length,1)
  assert.equal(done.checks.length,3)
  assert.equal(provider.seen.at(-1).id,reviewer)
  assert(provider.seen.at(-2).messages[1].content.includes('Unexpected semicolon'))
  assert.equal(provider.seen.at(-2).id,modelId)
  assert.equal(store.events(task.taskId,'u').filter(x=>x.eventType==='file.modified').length,2)
  const restore={checkpointId:task.baseline,expectedSeq:done.seq}
  assert.throws(()=>store.control(task.taskId,'u','rollback',restore))
  const restored=store.control(task.taskId,'u','rollback',{...restore,confirm:true})
  assert.deepEqual(restored.files,spec.files)
  assert.equal(restored.status,'partial')
  store.close()
})
test('reviewer rejection and no model switch on provider outage',async()=>{
  const store=new Store(':memory:')
  const provider=fixture([draft,new Fault('Unavailable',503,'MODEL')])
  const t=store.create('u','k',intake(spec))
  const worker=new Worker({store,provider})
  await worker.process(store.claim())
  const waiting=store.get(t.taskId,'u')
  store.control(t.taskId,'u','reject',{approvalId:waiting.approval.id})
  assert.equal(store.get(t.taskId,'u').status,'cancelled')
  const second=store.create('u','k2',intake(spec))
  await worker.process(store.claim())
  assert.equal(store.get(second.taskId,'u').status,'paused')
  assert(provider.seen.every(x=>x.id===modelId))
  store.close()
})
test('endpoint checks and provider isolation enforce model price, key scope and cooldown',async()=>{
  let calls=0
  const provider=new Provider({chat:'chat-fixture',coding:'coding-fixture'},async(url,init)=>{
    const pricing={prompt:'0',completion:'0'}
    if(url.endsWith('/models'))return Response.json({data:[{id:modelId,pricing},{id:chatModel,pricing}]})
    if(url.endsWith('/endpoints'))return Response.json({data:{endpoints:[{status:0,pricing}]}})
    if(url.endsWith('/key'))return Response.json({data:{limit_remaining:1}})
    const req=JSON.parse(init.body)
    assert.equal(init.headers.Authorization,'Bearer '+(req.model===chatModel?'chat-fixture':'coding-fixture'))
    assert(!init.body.includes('-fixture'))
    calls++
    return new Response(null,{status:429,headers:{'Retry-After':'20'}})
  })
  for(const id of [modelId,chatModel]){
    await assert.rejects(provider.complete({id,messages:[],maxTokens:1}),e=>e.delay>=20000)
    assert.equal((await provider.describe(id)).enabled,false)
  }
  assert.equal(calls,2)
  assert.equal((await provider.describe(reviewer)).enabled,false)
  assert(backoff('10')>=10000)
})
test('HTTP auth, idempotency, live SSE cursor, artifact contents and separate chat route',async()=>{
  const store=new Store(':memory:')
  const provider=fixture([{answer:'normal chat'}])
  const server=api({store,provider,authenticate:async t=>t,allowedUids:new Set(['owner','other']),workerReady:()=>true,allowChat:true})
  server.listen(0,'127.0.0.1')
  await once(server,'listening')
  try{
    const req=(route,body,uid='owner')=>fetch('http://127.0.0.1:'+server.address().port+'/v1/'+route,
      {headers:{Authorization:'Bearer '+uid,'content-type':'application/json','idempotency-key':'create-1'},method:body?'POST':'GET',body:body?JSON.stringify(body):undefined})
    assert.equal((await req('tasks',null,'stranger')).status,403)
    const created=await req('tasks',spec)
    assert.equal(created.status,201)
    const {taskId}=await created.json()
    assert.equal((await req('tasks',spec)).status,200)
    const path='tasks/'+taskId
    assert.equal((await req(path+'/files',null,'other')).status,404)
    assert.equal((await req(path+'/checkpoint',{expectedSeq:1},'other')).status,404)
    assert.equal((await req(path+'/checkpoint',{expectedSeq:1})).status,409)
    const paused=await (await req(path+'/pause',{})).json()
    assert.equal((await req(path+'/checkpoint',{expectedSeq:1})).status,409)
    const saved=await (await req(path+'/checkpoint',{expectedSeq:paused.seq})).json()
    assert.equal(saved.checkpoints[0].label,'Manual checkpoint')
    assert.equal(saved.checkpoints.length,2)
    assert.equal(saved.seq,paused.seq+1)
    assert.equal((await req(path+'/checkpoint',{expectedSeq:paused.seq})).status,409)
    assert.equal((await req(path+'/cancel',{})).status,200)
    const events=await (await req(path+'/events?afterSeq=1')).text()
    assert(events.includes('event: checkpoint.created'))
    assert(events.includes('event: task.cancelled'))
    assert(!events.includes('event: task.created'))
    const archive=unzipSync(new Uint8Array(await (await req(path+'/download')).arrayBuffer()))
    assert.equal(Buffer.from(archive['main.js']).toString(),spec.files['main.js'])
    const chat={turns:[{role:'user',text:'Hi'}]}
    assert.equal((await req('chat',chat)).status,403)
    assert.equal((await req('chat',{...chat,allowPaid:true})).status,200)
    assert.deepEqual(provider.seen.map(x=>x.id),[chatModel])
    assert.equal(store.list('owner').length,1)
  }finally{server.close();store.close()}
})
test('Manual checkpoint limits, revision matching and restore after an edit',t=>{
  const db=new Store(':memory:')
  t.after(()=>db.close())
  const {taskId}=db.create('owner','new',intake(spec))
  let task=db.control(taskId,'owner','cancel')
  const save=()=>db.control(taskId,'owner','checkpoint',{expectedSeq:task.seq})
  task=save()
  const saved=db.checkpoints(taskId,'owner')[0]
  assert.throws(()=>db.snapshot(taskId,'other',saved.id),/unavailable/)
  task=db.control(taskId,'owner','edit',{expectedSeq:task.seq,path:'main.js',content:'const changed=1'})
  assert.notEqual(task.files['main.js'],spec.files['main.js'])
  const restore={expectedSeq:task.seq,checkpointId:saved.id}
  assert.throws(()=>db.control(taskId,'owner','rollback',restore),/Confirm/)
  task=db.control(taskId,'owner','rollback',{...restore,confirm:true})
  assert.deepEqual(task.files,spec.files)
  assert.equal(task.status,'partial')
  assert.equal(task.verification,null)
  for(let i=1;i<24;i++)task=save()
  assert.throws(save,/checkpoint limit/)
  assert.equal(db.checkpoints(taskId,'owner').filter(c=>c.label==='Manual checkpoint').length,24)
  assert.equal(db.get(taskId,'owner').seq,task.seq)
})
test('real pixel comparison and recurring error identifiers',()=>{
  const a=new PNG({width:4,height:4})
  const start=PNG.sync.write(a)
  a.data[0]=255
  assert.equal(compareScreens(start,PNG.sync.write(a)).changedPixels,1)
  assert.equal(fingerprint('node','line 21 failed'),fingerprint('node','line 44 failed'))
})

test('follow-up tasks preserve the approved parent version and reuse the incremental index only for the owner',()=>{
  const db=new Store(':memory:')
  const first=db.create('u','parent',intake(spec))
  const job=db.claim()
  const saved=db.commit(job,(t,emit)=>{
    t.index=indexRepository(t.files).entries
    t.plan={architecture:'one module',prd:'initial requirements'}
    db.transition(t,'partial')
    emit('task.completed','Workspace saved')
  })
  const next={...spec,parentTaskId:first.taskId,parentSeq:saved.seq,prompt:'Add tests'}
  assert.throws(()=>db.create('other','other',intake(next)),/unavailable/)
  assert.throws(()=>db.create('u','stale',intake({...next,parentSeq:1})),/changed/)
  assert.throws(()=>db.create('u','wrong-files',intake({...next,files:{}})),/latest/)
  const child=db.create('u','child',intake(next))
  assert.equal(child.previousArchitecture,'one module')
  assert.equal(child.previousRequirements,'initial requirements')
  assert.deepEqual(child.index,saved.index)
  assert.equal(child.qaBudget,0)
  assert.throws(()=>db.control(first.taskId,'u','edit',{path:'main.js',content:'edit',expectedSeq:saved.seq}),/unfinished/)
  db.close()
})

test('skipped tests never count as verified even if an image incorrectly reports zero exit status',async()=>{
  const store=new Store(':memory:')
  const provider=fixture([draft,yes,broken,yes,yes])
  const t=store.create('u','notest',intake(spec))
  const worker=new Worker({store,provider,run:async({action})=>({action,exit:0,skipped:action==='run_tests',output:'fixture'})})
  await worker.process(store.claim())
  store.control(t.taskId,'u','approve',{approvalId:store.get(t.taskId,'u').approval.id})
  await worker.process(store.claim())
  assert.equal(store.get(t.taskId,'u').status,'partial')
  store.close()
})

test('only genuine sandbox log events are exported and manual edits revoke prior verification',()=>{
  const db=new Store(':memory:')
  const task=db.create('u','logs',intake(spec))
  const job=db.claim()
  const result=db.commit(job,(t,emit)=>{
    emit('log.output','pretend entry',{tool:'run_build'},'Primary')
    emit('log.output','actual output: name@example.org',{tool:'run_build'},'sandbox')
    db.transition(t,'verified')
  })
  assert.throws(()=>db.logs(task.taskId,'other'),/unavailable/)
  const output=db.logs(task.taskId,'u')
  assert.match(output,/actual output/)
  assert.doesNotMatch(output,/pretend|example.org/)
  const edit=db.control(task.taskId,'u','edit',{expectedSeq:result.seq,path:'main.js',content:'updated'})
  assert.equal(edit.status,'partial')
  assert.deepEqual(edit.changes,['main.js'])
  assert.throws(()=>db.control(task.taskId,'u','edit',{expectedSeq:result.seq,path:'main.js',content:'stale'}))
  db.close()
})

test('instructions submitted while a call is in flight are queued, replanned and reviewed before any write',async()=>{
  const store=new Store(':memory:')
  const t=store.create('u','instructions',intake(spec))
  const provider=fixture([draft,draft,yes,broken,yes,yes])
  const original=provider.complete.bind(provider)
  provider.complete=async opts=>{
    if(!provider.seen.length)store.control(t.taskId,'u','instructions',{text:'Keep dark theme'})
    return original(opts)
  }
  const worker=new Worker({store,provider,run:async({action})=>({action,exit:0,output:'fixture',skipped:false})})
  await worker.process(store.claim())
  const waiting=store.get(t.taskId,'u')
  assert.equal(waiting.status,'waiting_approval')
  assert.deepEqual(waiting.history,['Keep dark theme'])
  assert.equal(waiting.files['main.js'],spec.files['main.js'])
  assert(provider.seen[1].messages[1].content.includes('Keep dark theme'))
  assert(store.events(t.taskId,'u').some(e=>e.eventType==='scope.changed'))
  store.close()
})

test('missing reviewer and missing primary cannot be silently accepted at intake',async()=>{
  for(const missing of [modelId,reviewer]){
    const store=new Store(':memory:')
    const provider=fixture()
    provider.models=async()=>[modelId,reviewer].filter(id=>id!==missing).map(id=>({id,enabled:true}))
    const service=api({store,provider,authenticate:async()=> 'owner',allowedUids:new Set(['owner']),workerReady:()=>true})
    service.listen(0,'127.0.0.1')
    await once(service,'listening')
    try{
      const response=await fetch('http://127.0.0.1:'+service.address().port+'/v1/tasks',{
        method:'POST',headers:{Authorization:'Bearer test','Content-Type':'application/json','Idempotency-Key':'create'},
        body:JSON.stringify(spec)})
      assert.equal(response.status,503)
      assert.equal(store.list('owner').length,0)
    }finally{service.close();store.close()}
  }
})

test('unknown paid request outcome requires confirmation within the original cap after a crash',()=>{
  let now=1_000_000
  const db=new Store(':memory:',()=>now)
  const t=db.create('u','billing',intake(spec))
  const lease=db.claim()
  db.commit(lease,s=>{
    s.qaBudget=.05
    s.spent=.012
    s.pendingReview={model:reviewer,receipt:'r',reserved:.012}
    s.stage='preflight'
  })
  now+=leaseMs+1
  assert.equal(db.claim(),null)
  const waiting=db.get(t.taskId,'u')
  assert.equal(waiting.status,'waiting_approval')
  assert.equal(waiting.approval.unconfirmed,true)
  assert.equal(waiting.approval.usd,.05)
  assert.throws(()=>db.commit(lease,()=>{}),/lease/)
  db.control(t.taskId,'u','approve',{approvalId:waiting.approval.id})
  assert(db.claim())
  const recovered=db.get(t.taskId,'u')
  assert.equal(recovered.spent,.012)
  assert.equal(recovered.qaBudget,.05)
  assert.equal(recovered.pendingReview,null)
  db.close()
})

test('pause during successful Meta completion saves the billed receipt and avoids a duplicate request',async()=>{
  const store=new Store(':memory:')
  const t=store.create('u','pause-paid',intake(spec))
  const provider=fixture([draft,yes,broken,yes,yes])
  const original=provider.complete.bind(provider)
  provider.complete=async opts=>{
    const answer=await original(opts)
    if(provider.seen.length===2)store.control(t.taskId,'u','pause')
    return answer
  }
  const worker=new Worker({store,provider,run:async({action})=>({action,exit:0,skipped:false,output:action==='run_tests'?'# pass 1':'fixture'})})
  await worker.process(store.claim())
  store.control(t.taskId,'u','approve',{approvalId:store.get(t.taskId,'u').approval.id})
  await worker.process(store.claim())
  const paused=store.get(t.taskId,'u')
  assert.equal(paused.status,'paused')
  assert.equal(Object.keys(paused.receipts).length,1)
  assert.equal(paused.spent,.001)
  store.control(t.taskId,'u','resume')
  await worker.process(store.claim())
  assert.equal(store.get(t.taskId,'u').status,'verified')
  assert.deepEqual(provider.seen.map(c=>c.id),[modelId,reviewer,modelId,reviewer,reviewer])
  store.close()
})

test('screenshots are decoded, stripped of trailing data, and invalid PNGs are rejected',()=>{
  const png=PNG.sync.write(new PNG({width:2,height:2}))
  const leaked=Buffer.concat([png,Buffer.from('metadata marker')])
  const clean=intake({...spec,reference:leaked.toString('base64')}).reference
  assert(!Buffer.from(clean,'base64').includes('metadata marker'))
  assert.equal(PNG.sync.read(Buffer.from(clean,'base64')).width,2)
  assert.throws(()=>intake({...spec,reference:png.subarray(0,40).toString('base64')}),/image/)
  assert.throws(()=>validateFiles({'dev@example.org':'safe'}),/private/)
  assert.throws(()=>validateFiles({'main.js':'https://example.org/?access_token=abcdefg'}))
  assert.equal(validateFiles({'test.txt':'hello\r\nworld'})['test.txt'],'hello\nworld')
})

test('zero tests, incomplete diff coverage and missing visual review cannot produce verified',async()=>{
  const {evaluateGate,countPassingTests}=await import('../src/gate.mjs')
  const t={steps:[{status:'done'}],files:{'index.html':'demo'},checks:['run_build','run_tests','run_lint'].map(action=>({action,exit:0,skipped:false,output:'No test evidence'}))}
  assert.equal(countPassingTests('ℹ pass 0'),0)
  assert.equal(countPassingTests('Ran 7 tests in 0.1s\n\nOK'),7)
  const changes=[{path:'index.html',patch:'+demo'}]
  assert.equal(evaluateGate(t,changes,yes).status,'partial')
  t.checks[1].output='ℹ pass 2'
  assert.equal(evaluateGate(t,changes,yes).status,'warnings')
  t.visual={after:'rendered'}
  const review={...yes,visualSummary:'Test fixture'}
  assert.equal(evaluateGate(t,changes,review).status,'verified')
  changes[0].incomplete=true
  assert.equal(evaluateGate(t,changes,review).status,'warnings')
})

test('waiting approval expires automatically and releases exclusive project ownership',()=>{
  let now=1700000000000
  const store=new Store(':memory:',()=>now)
  const task=store.create('u','approval-expiration',intake({...spec,minutes:1}))
  store.commit(store.claim(),t=>{t.approval={id:'pending'};store.transition(t,'waiting_approval')})
  now+=61000
  assert.equal(store.claim(),null)
  const expired=store.get(task.taskId,'u')
  assert.equal(expired.status,'partial')
  assert.equal(expired.approval,null)
  assert.equal(store.create('u','new-request',intake(spec)).status,'queued')
  store.close()
})

test('Recent task list stays small and per-task worker counts follow actual leases',()=>{
  let now=1000
  const s=new Store(':memory:',()=>now)
  const t=s.create('owner','request',intake(spec))
  assert.equal(s.describe(t,'owner').activeWorkers,0)
  s.heartbeat('a')
  s.heartbeat('b')
  assert.equal(s.onlineWorkers(),2)
  s.retire('b')
  assert.equal(s.onlineWorkers(),1)
  const job=s.claim()
  assert.equal(s.describe(s.get(t.taskId,'owner'),'owner').activeWorkers,1)
  assert.ok(!JSON.stringify(s.list('owner')).includes('const old'))
  assert.equal(s.list('other').length,0)
  assert.equal(s.list('owner')[0].projectId,spec.projectId)
  assert.equal(s.list('owner')[0].status,'running')
  assert.equal(s.list('owner')[0].name,'Demo')
  now+=leaseMs+1
  assert.equal(s.onlineWorkers(),0)
  assert.equal(s.describe(t,'owner').activeWorkers,0)
  assert.equal(s.pulse(job),undefined)
  s.close()
})

test('explicitly opting out keeps one free primary, still repairs and never invents independent verification',async()=>{
  assert.throws(()=>intake({...spec,qaEnabled:'no'}))
  assert.throws(()=>intake({...spec,qaEnabled:false,reference:'image'}))
  const store=new Store(':memory:')
  const provider=fixture([draft,broken,fix])
  provider.models=async()=>[{id:modelId,enabled:true}]
  const service=api({store,provider,authenticate:async()=> 'owner',allowedUids:new Set(['owner']),workerReady:()=>true})
  service.listen(0,'127.0.0.1')
  await once(service,'listening')
  try{
    const response=await fetch('http://127.0.0.1:'+service.address().port+'/v1/tasks',{
      method:'POST',headers:{Authorization:'Bearer test','Content-Type':'application/json','Idempotency-Key':'free-primary'},
      body:JSON.stringify({...spec,qaEnabled:false})})
    assert.equal(response.status,201)
    const task=await response.json()
    assert.equal(task.qaEnabled,false)
    const run=async({action,files,onLog})=>{
      const exit=action==='run_build'&&files['main.js'].includes('= ;')?1:0
      const output=exit?'main.js:1 SyntaxError':action==='run_tests'?'# pass 1':'fixture passed'
      onLog(output)
      return {action,exit,output,skipped:false}
    }
    await new Worker({store,provider,run}).process(store.claim())
    const done=store.get(task.taskId,'owner')
    assert.equal(done.status,'warnings',JSON.stringify(store.events(task.taskId,'owner').slice(-3)))
    assert.equal(done.verification.reviewerAccepted,false)
    assert.equal(done.verification.reviewedDiff,false)
    assert.equal(done.reports.length,0)
    assert.equal(done.failures.length,1)
    assert.equal(done.qaBudget,0)
    assert.equal(done.spent,0)
    assert.equal(provider.seen.length,3)
    assert(provider.seen.every(x=>x.id===modelId))
    assert(provider.seen.at(-1).messages[1].content.includes('SyntaxError'))
    const events=store.events(task.taskId,'owner')
    assert(events.some(e=>e.eventType==='qa.skipped'))
    assert(!events.some(e=>e.actor==='Meta QA'||e.eventType==='plan.reviewed'))
  }finally{service.close();store.close()}
})
