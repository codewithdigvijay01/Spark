// Optional operator service. No document paths, field names or identity claims
// supplied by an Android client are accepted as authorization.
import config from '../../functions/navigation.cjs'
import {check,Fault,hash} from './policy.mjs'

const membership={schema:1,cohort:'public',denied:[]}
const subject=/^[A-Za-z0-9_-]{1,128}$/
const exact=(obj,expected)=>obj&&typeof obj==='object'&&!Array.isArray(obj)&&
  Object.keys(obj).sort().join(',')===Object.keys(expected).sort().join(',')
const current=(snapshot,identity,scope)=>{
  const value=snapshot.exists?snapshot.data():scope==='catalog'?config.defaultPolicy:membership
  const isCatalog=scope==='catalog'
  check(exact(value,isCatalog?config.defaultPolicy:membership)&&
    (isCatalog?config.validPolicy(value):config.validAccess(value)),
    'Unexpected document schema. Check the owner document in Firebase before editing.',409)
  const stamp=snapshot.updateTime
  return {exists:snapshot.exists,value,
    version:hash(JSON.stringify([identity,stamp?.seconds,stamp?.nanoseconds,snapshot.exists,value]))}
}

export function navigationAdmin(db,vault){
  return async function operation(body){
    const {scope,action,uid}=body??{}
    const global=scope==='catalog'
    check(global||scope==='account','Choose the destination list or one account.')
    check(action==='read'||action==='save','Unsupported policy action.')
    if(global)check(uid===undefined,'Account ID is only used for a membership.')
    else check(typeof uid==='string'&&subject.test(uid)&&!/^__.*__$/.test(uid),'Check the Firebase UID.')
    const doc=global?db.collection('spark_config').doc('navigation'):db.collection('spark_access').doc(uid)
    const identity=global?'catalog':vault.userRef(uid)
    const read=snapshot=>current(snapshot,identity,scope)
    try{
      if(action==='read'){
        const result=read(await doc.get())
        return {...result,catalog:config.catalog}
      }
      check(body.confirm===true&&typeof body.version==='string','Review the change before saving.',403)
      const update=body.value
      if(global){
        check(exact(update,config.defaultPolicy)&&config.validPolicy(update),
          'Keep Chat, Hub and Settings available. Select one to five unique default tabs and check audience names.')
      }else check(exact(update,membership)&&config.validAccess(update),'Check the cohort and denied destinations.')
      const ref=global?'revision '+update.revision:identity.slice(0,10)
      vault.audit('operator','navigation.'+scope+'.requested',ref)
      await db.runTransaction(async transaction=>{
        const before=read(await transaction.get(doc))
        check(body.version===before.version,'Access changed since you opened this page. Reload before saving.',409)
        if(global)check(update.revision===before.value.revision+1,'Change the policy revision by one.',409)
        transaction.set(doc,update)
      })
      vault.audit('operator','navigation.'+scope+'.updated',ref)
      return {saved:true}
    }catch(e){
      if(e instanceof Fault)throw e
      throw new Fault('Could not confirm this operation. Check the named Firestore database and service permissions, then reload.',503,'ACCESS')
    }
  }
}
