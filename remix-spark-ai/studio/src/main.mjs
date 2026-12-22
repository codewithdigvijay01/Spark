import {randomUUID} from 'node:crypto'
import {mkdirSync} from 'node:fs'
import {resolve} from 'node:path'
import {Store} from './store.mjs'
import {Provider,loadCredentials} from './provider.mjs'
import {Worker} from './worker.mjs'
import {api} from './api.mjs'
import {firebaseIdentity} from './identity.mjs'
import {requireRunner} from './sandbox.mjs'
import {check,integer} from './policy.mjs'
import {Vault,readPrivateFile} from './vault.mjs'
import {operatorConsole} from './operator.mjs'
import {createGithub} from './github/routes.mjs'

import {studioAccess,databaseId} from './access.mjs'
import {navigationAdmin} from './navigation-admin.mjs'
import {initializeApp} from 'firebase-admin/app'
import {getFirestore} from 'firebase-admin/firestore'

process.umask(0o077)
const dir=resolve(process.env.SPARK_STATE_DIR||'./state')
mkdirSync(dir,{recursive:true,mode:0o700})
const store=new Store(resolve(dir,'studio.db'))
const signal=new AbortController()
const bounded=(name,fallback,max)=>integer(Number(process.env[name]??fallback),1,max,name)
const vault=new Vault(store,{master:readPrivateFile('SPARK_VAULT_KEY_FILE','vault'),initial:loadCredentials(),
  settings:{parallel:bounded('SPARK_PARALLEL',2,4),repairs:bounded('SPARK_REPAIRS',3,5),rpm:bounded('SPARK_RPM',8,30)}})
const provider=new Provider(vault)
check(!process.env.FIREBASE_AUTH_EMULATOR_HOST && !process.env.FIRESTORE_EMULATOR_HOST,'Production service cannot use emulator identities or policies.')
const firebase=initializeApp({projectId:process.env.SPARK_FIREBASE_PROJECT||'gen-lang-client-0432929933'})
const allowedUids=new Set((process.env.SPARK_ALLOWED_UIDS||'').split(',').map(s=>s.trim()).filter(Boolean))
const ownerDb=getFirestore(firebase,databaseId)
const authorizeCode=studioAccess(ownerDb,uid=>vault.invited(uid,allowedUids))
if(process.argv[2]==='worker'){
  const image=requireRunner(process.env.SPARK_RUNNER_IMAGE||'spark-runner:3')
  const workerId=randomUUID()
  const pulse=()=>store.heartbeat(workerId)
  pulse()
  const timer=setInterval(pulse,12000)
  process.on('SIGTERM',()=>signal.abort())
  process.on('SIGINT',()=>signal.abort())
  const worker=new Worker({store,provider,image,signal:signal.signal,authorizeCode,policy:()=>vault.policy()})
  try{await worker.loop()}finally{clearInterval(timer);store.retire(workerId);store.close()}
} else if(process.argv[2]==='api'){
  const {getAuth}=await import('firebase-admin/auth')
  const auth=getAuth(firebase)
  const allowChat=process.env.SPARK_ENABLE_PAID_CHAT==='yes'
  const origin=process.env.SPARK_CONSOLE_ORIGIN
  const github=createGithub({store,vault,clientId:process.env.SPARK_GITHUB_CLIENT_ID,
    slug:process.env.SPARK_GITHUB_APP_SLUG,canPoll:uid=>authorizeCode(uid).then(()=>true,err=>{if(err.status===403)return false;throw err})})
  const operator=origin?operatorConsole({store,vault,provider,origin,allowedUids,allowChat,
    githubReady:github.ready,github,preview:process.env.SPARK_CONSOLE_PREVIEW==='yes',
    navigation:process.env.SPARK_MANAGE_NAVIGATION==='yes'&&process.env.SPARK_CONSOLE_PREVIEW!=='yes'
      ?navigationAdmin(ownerDb,vault):null,
    password:readPrivateFile('SPARK_ADMIN_PASSWORD_FILE','console'),runnerImage:process.env.SPARK_RUNNER_IMAGE}):null
  check(allowedUids.size||operator,'Configure SPARK_ALLOWED_UIDS or the private operator console before launch.')
  const server=api({store,provider,allowedUids,authorizeCode,allowChat,vault,operator,github:github.route,
    recordHttp:row=>console.info(JSON.stringify({event:'studio.http',...row})),
    workerReady:()=>store.onlineWorkers()>0,
    authenticate:firebaseIdentity(auth,{checkRevoked:process.env.SPARK_CHECK_REVOKED==='yes'})})
  server.listen(bounded('PORT',8787,65535),process.env.SPARK_BIND||'127.0.0.1')
  let watch=Promise.resolve()
  const poll=()=>{watch=watch.then(github.pump).catch(()=>console.warn('GitHub monitor paused until next check.'))}
  const timer=setInterval(poll,10000)
  poll()
  const stop=()=>{clearInterval(timer);server.close(()=>watch.finally(()=>store.close()))}
  process.once('SIGTERM',stop)
  process.once('SIGINT',stop)
}else throw new Error('Choose api or worker')
