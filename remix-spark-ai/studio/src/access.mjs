import owner from '../../functions/navigation.cjs'
import {check,Fault} from './policy.mjs'

export const databaseId='ai-studio-android-sparkai-3f05375d-7bba-42ba-9326-70de5c901745'

export function studioAccess(db,invited) {
  return async uid=>{
    check(invited(uid),'Workspace access requires an owner invitation.',403,'ACCESS')
    let timer,granted
    try{
      granted=await Promise.race([
        owner.eligible(db,uid,'code'),
        new Promise((_,reject)=>{timer=setTimeout(reject,8000)})
      ])
    }catch{
      throw new Fault('Workspace permission could not be confirmed. Try again later.',503,'ACCESS')
    }finally{clearTimeout(timer)}
    check(granted,'The owner has restricted Spark Code for this account.',403,'ACCESS')
  }
}
