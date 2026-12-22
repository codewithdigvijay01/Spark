// Real isolated commands against fixed, reviewed fixtures. The scripted model adapter below
// is strictly test-only. No user code, live inference, secrets, or paid calls are involved.
import {strict as assert} from 'node:assert'
import {mkdtempSync,writeFileSync} from 'node:fs'
import {join} from 'node:path'
import {tmpdir} from 'node:os'
import {Store} from '../src/store.mjs'
import {Worker} from '../src/worker.mjs'
import {diff} from '../src/repository.mjs'
import {intake,reviewer,primaries} from '../src/policy.mjs'

const image=process.env.STUDIO_TEST_IMAGE||'node:24-bookworm-slim'
const modelId=[...primaries.keys()][1]
const plan={prd:'Implement absolute difference and test both argument orders.',architecture:'One JS module with node:test.',risk:'Reversed input',depth:'full',
  tasks:[{role:'Library engineer',title:'Implement difference',paths:['main.cjs'],weight:3,depends:[],acceptance:'Works for negative and reversed inputs'}]}
const accepted={accepted:true,summary:'Test adapter permits the next stage',findings:[]}
const rejected={accepted:false,summary:'The regression test caught a signed result.',findings:[{severity:'error',file:'main.cjs',line:1,
  message:'Result for 3 and 4 was negative.',evidence:'The assertion expected 1.',cause:'Signed subtraction',correction:'Use absolute value.',
  risk:'Reversed operands',verify:'Run node:test again.'}]}
const change=(find,content)=>({summary:'Adjust absolute difference expression.',changes:[{tool:'apply_patch',path:'main.cjs',find,content}]})
const script=[plan,accepted,change('null','a-b'),accepted,rejected,change('a-b','Math.abs(a-b)'),accepted]
const calls=[]
const provider={
  async describe(id){return {id,enabled:[modelId,reviewer].includes(id)}},
  async complete({id,messages}){
    const idx=calls.length
    assert.equal(id,[1,3,4,6].includes(idx)?reviewer:modelId)
    const request=JSON.parse(messages.at(-1).content)
    if(idx===4){
      assert(request.checks.some(c=>c.action==='run_tests'&&c.exit===1&&c.tail.includes('AssertionError')))
    }
    if(idx===5)assert(request.failedChecks.some(c=>c.includes('AssertionError')))
    if(idx===6)assert(request.checks.some(c=>c.action==='run_tests'&&c.exit===0&&!c.skipped))
    calls.push(id)
    return {answer:JSON.stringify(script[idx]),tokens:200,usd:0}
  }
}
const dir=mkdtempSync(join(tmpdir(),'spark-container-'))
const path=join(dir,'test.sqlite')
const uid='integration'
let db=new Store(path)
const testFile="const difference=require('../main.cjs'); const {test}=require('node:test'); const assert=require('node:assert/strict'); test('both orders',()=>{assert.equal(difference(3,4),1);assert.equal(difference(4,3),1);assert.equal(difference(-4,-4),0)})"
const task=db.create(uid,'initial',intake({projectId:'math',name:'Math',modelId,shareApproved:true,depth:'deep',
  prompt:'Fix absolute difference',files:{'main.cjs':'module.exports=(a,b)=>null','test/main.test.cjs':testFile}}))
await new Worker({store:db,provider,image}).process(db.claim())
const pending=db.get(task.taskId,uid)
assert.equal(pending.status,'waiting_approval')
assert.equal(calls.length,1)
db.close()
db=new Store(path)
db.control(task.taskId,uid,'approve',{approvalId:pending.approval.id})
await new Worker({store:db,provider,image}).process(db.claim())
const result=db.get(task.taskId,uid)
const events=db.events(task.taskId,uid)
console.log('Test-only scripted inference. Commands inside isolated containers:')
console.log(db.logs(task.taskId,uid))
console.log('Last event:',events.at(-1))
assert.equal(result.status,'warnings','a missing lint script must not count as a pass')
assert.equal(result.checks.find(c=>c.action==='run_tests').exit,0)
assert.equal(result.failures.length,1)
assert.equal(result.files['main.cjs'],'module.exports=(a,b)=>Math.abs(a-b)')
assert.equal(result.files['test/main.test.cjs'],testFile)
assert.equal(events.filter(e=>e.eventType==='repair.completed').length,1)
assert.equal(events.filter(e=>e.eventType==='build.completed').length,2)
assert.equal(events.filter(e=>e.eventType==='file.modified').length,2)
assert.equal(calls.length,7)
if(process.env.STUDIO_TEST_OUTPUT)writeFileSync(process.env.STUDIO_TEST_OUTPUT,JSON.stringify(events,null,2))
if(process.env.STUDIO_REPLAY_OUTPUT) {
  const task={...db.describe(result,uid),checkpoints:db.checkpoints(result.taskId,uid)}
  const files={files:result.files,sequenceNumber:result.seq,changes:diff(db.snapshot(result.taskId,uid,result.baseline).files,result.files)}
  writeFileSync(process.env.STUDIO_REPLAY_OUTPUT,JSON.stringify({task,files,events},null,2))
}
console.log('Passed real container discovery, preflight gate, process restart, first failure, repair and regression check.')
db.close()
