import {test} from 'node:test'
import assert from 'node:assert/strict'
import {navigationAdmin} from '../src/navigation-admin.mjs'
import owner from '../../functions/navigation.cjs'
import {hash} from '../src/policy.mjs'

function fixture(){
  const rows=new Map(), log=[]
  let clock=0
  const get=path=>{
    const snap=rows.get(path)
    return {exists:!!snap,updateTime:snap?.at,data:()=>structuredClone(snap?.value)}
  }
  const db={
    collection:name=>({doc:id=>({path:name+'/'+id,get:async()=>get(name+'/'+id)})}),
    runTransaction:async fn=>fn({get:doc=>get(doc.path),
      set:(doc,value)=>rows.set(doc.path,{at:{seconds:++clock,nanoseconds:0},value:structuredClone(value)})})
  }
  return {rows,log,execute:navigationAdmin(db,{userRef:hash,audit:(...event)=>log.push(event)})}
}
test('An operator edit compares the exact revision, protects recovery tools and cannot overwrite preferences',async()=>{
  const {execute,rows}=fixture()
  const request={scope:'catalog',action:'read'}
  const {value,version}=await execute(request)
  assert.equal(value.revision,0)
  const next={...value,defaults:['chat'],revision:1,audiences:{code:['pilot']}}
  const save={...request,action:'save',version,confirm:true,value:next}
  await assert.rejects(execute({...save,confirm:false}),/Review/)
  await assert.rejects(execute({...save,value:{...next,available:['chat']}}),/Chat/)
  await assert.rejects(execute({...save,value:{...next,revision:10}}),/revision/)
  await assert.rejects(execute({...save,value:{...next,unknown:'untrusted'}}),/Chat/)
  await assert.rejects(execute({...save,value:{...next,audiences:{settings:[]}}}),/Chat/)
  assert.equal(rows.size,0)
  await execute(save)
  assert.deepEqual([...rows.keys()],['spark_config/navigation'])
  const policy=(await execute(request)).value
  assert.equal(owner.allowed('code',policy),false)
  assert.equal(owner.allowed('code',policy,{schema:1,cohort:'pilot',denied:[]}),true)
  assert.deepEqual(policy.defaults,['chat'])
  await assert.rejects(execute(save),/changed/)
})
test('Account membership is UID scoped and explicitly denied capabilities take priority',async()=>{
  const {execute,log,rows}=fixture()
  const request={scope:'account',uid:'member_A',action:'read'}
  const {version}=await execute(request)
  const edit={...request,action:'save',version,confirm:true,value:{schema:1,cohort:'pilot',denied:['code']}}
  await assert.rejects(execute({...request,uid:'a/b'}),/UID/)
  await assert.rejects(execute({...request,scope:'custom'}),/Choose/)
  await assert.rejects(execute({...edit,uid:'member_B'}),/changed/)
  await assert.rejects(execute({...edit,value:{...edit.value,denied:['hub']}}),/cohort/)
  assert.equal(rows.size,0)
  await execute(edit)
  assert.equal(owner.allowed('code',undefined,(await execute(request)).value),false)
  assert.equal(owner.allowed('code',undefined,(await execute({...request,uid:'member_B'})).value),true)
  assert.ok(!JSON.stringify(log).includes(request.uid))
  assert.equal(log.at(-1)[1],'navigation.account.updated')
  assert.deepEqual([...rows.keys()],['spark_access/member_A'])
})
test('Service and schema errors are sanitized and do not cause destructive recovery',async()=>{
  const {rows,execute}=fixture()
  rows.set('spark_config/navigation',{value:{schema:2}})
  await assert.rejects(execute({action:'read',scope:'catalog'}),/Unexpected document schema/)
  assert.equal(rows.get('spark_config/navigation').value.schema,2)
  const fail=navigationAdmin({collection:()=>({doc:()=>({get:()=>{throw Error('private service identity')}})})},{})
  await assert.rejects(fail({action:'read',scope:'catalog'}),e=>e.status===503&&!e.message.includes('private'))
})
