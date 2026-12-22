// Standalone endurance check. Does not contact providers, bill users or emit production events.
import {Store,leaseMs} from '../src/store.mjs'
import {intake,primaries} from '../src/policy.mjs'
import {setTimeout as wait} from 'node:timers/promises'
import {spawnSync} from 'node:child_process'
import assert from 'node:assert/strict'
import {mkdtempSync} from 'node:fs'
import {join} from 'node:path'
import {tmpdir} from 'node:os'
const file=join(mkdtempSync(join(tmpdir(),'spark-durability-')),'probe.db')
const start=Date.now(),end=start+Number(process.argv[2]??122)*60000
let db=new Store(file)
const uid='endurance'
const spec=intake({projectId:'storage',name:'Lease check',modelId:[...primaries.keys()][0],prompt:'Verify storage',shareApproved:true,depth:'autonomous',files:{'hello.js':'console.log(42)'}})
const id=db.create(uid,'check',spec).taskId
let job=db.claim(),last=0,recovered=false,steps=0
console.log('Start',new Date().toISOString(),id)
while(Date.now()<end) {
  if(!recovered && Date.now()-start>65000) {
    db.close()
    await wait(leaseMs+1000)
    db=new Store(file)
    const stale=job
    job=db.claim()
    assert(job)
    assert.throws(()=>db.commit(stale,()=>{}),/lease/)
    recovered=true
    console.log('Recovered',new Date().toISOString())
  }
  assert.equal(db.pulse(job),'running')
  assert.equal(db.claim(),null)
  const code=db.get(id,uid).files['hello.js']
  // Only the fixed test fixture runs as a node syntax check.
  assert.equal(code,'console.log(42)')
  const proc=spawnSync(process.execPath,['--check','-'],{input:code})
  assert.equal(proc.status,0)
  db.commit(job,(t,emit)=>emit('tool.completed','node --check -',{exit:proc.status},'integration-test'))
  steps++
  if(steps%10===1){
    const client=new Store(file)
    const events=client.events(id,uid,last)
    for(const e of events)assert.equal(++last,e.sequenceNumber)
    assert.equal(last,client.get(id,uid).seq)
    assert.equal(client.snapshot(id,uid,client.get(id,uid).baseline).files['hello.js'],code)
    client.close()
    console.log({steps,elapsedSeconds:(Date.now()-start)/1000,last})
  }
  await wait(Math.min(15000,Math.max(0,end-Date.now())))
}
db.control(id,uid,'cancel')
db.commit(job,()=>assert.fail())
assert.equal(db.get(id,uid).status,'cancelled')
db.close()
console.log('Endurance passed',JSON.stringify({steps,recovered,seconds:(Date.now()-start)/1000}))
