// Read-only deployment preflight. Never makes a model request or logs a key.
import {lstatSync,accessSync,constants,existsSync} from 'node:fs'
import {resolve,join} from 'node:path'
import {DatabaseSync} from 'node:sqlite'
import {loadCredentials} from '../src/provider.mjs'
import {sandboxStatus} from '../src/sandbox.mjs'
import {Store} from '../src/store.mjs'
import {Vault,readPrivateFile} from '../src/vault.mjs'

const env=process.env
const role=process.argv[2]??'all'
if(!['all','api','worker'].includes(role))throw Error('Choose all, api or worker')
function result(ok,label){
  console.log(ok?'PASS':'SETUP',label)
  if(!ok)process.exitCode=1
}
const [major,minor]=process.versions.node.split('.').map(Number)
result(major>24||major===24&&minor>=10,'Node.js 24.10 or newer')
result(!env.FIREBASE_AUTH_EMULATOR_HOST&&!env.FIRESTORE_EMULATOR_HOST,'Production Firebase environment')
const dir=resolve(env.SPARK_STATE_DIR||'./state')
const path=join(dir,'studio.db')
let protectedDir=false
try{
  const stat=lstatSync(dir)
  accessSync(dir,constants.R_OK|constants.W_OK|constants.X_OK)
  protectedDir=stat.isDirectory()&&!(stat.mode&0o077)&&stat.uid===process.geteuid()
}catch{}
result(protectedDir,'Owner-only writable state directory')
let keys={},vaultReady=false,grants=0,app=false
const memory=new Store(':memory:')
try{
  const initial=loadCredentials()
  const master=readPrivateFile('SPARK_VAULT_KEY_FILE','vault')
  const vault=new Vault(memory,{initial,master})
  if(protectedDir&&existsSync(path)){
    if(!lstatSync(path).isFile())throw new Error()
    const db=new DatabaseSync(path,{readOnly:true})
    try{
      const has=table=>db.prepare("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?").get(table)
      if(has('studio_secrets')){
        const rows=db.prepare("SELECT name,body FROM studio_secrets WHERE name IN ('vault:check','provider:chat','provider:coding')").all()
        for(const row of rows){
          const raw=vault.open(row.name,row.body)
          if(row.name==='vault:check'&&raw!=='Spark Studio 3')throw new Error()
          if(row.name!=='vault:check')vault.put(row.name,raw)
        }
      }
      if(has('studio_invites'))grants=db.prepare('SELECT count(*) n FROM studio_invites WHERE enabled=1').get().n
      if(has('studio_settings')){
        const entry=db.prepare("SELECT value FROM studio_settings WHERE id='github_app'").get()
        if(entry)app=!!JSON.parse(entry.value).clientId
        else app=!!env.SPARK_GITHUB_CLIENT_ID
      }
    }finally{db.close()}
  }else app=!!env.SPARK_GITHUB_CLIENT_ID
  keys=Object.fromEntries(vault.inventory().map(item=>[item.scope,item.configured]))
  vaultReady=vault.enabled
  if(keys.chat&&keys.coding)result(vault.credential('chat')!==vault.credential('coding'),'Separate chat and coding credentials')
}catch{result(false,'Check the vault, ownership, database and host credentials')}
finally{memory.close()}
if(role!=='api')result(!!keys.coding,'Studio provider credential')
if(role!=='worker'){
  if(env.SPARK_CONSOLE_ORIGIN){
    try{
      const url=new URL(env.SPARK_CONSOLE_ORIGIN)
      result(url.protocol==='https:'&&url.origin===env.SPARK_CONSOLE_ORIGIN,'Exact HTTPS operator origin')
      const password=readPrivateFile('SPARK_ADMIN_PASSWORD_FILE','console')
      result(password?.length>=24&&password.length<=256,'Dedicated console sign-in file')
    }catch{result(false,'Check console origin and access file')}
    result(vaultReady,'Encrypted credential management')
  }
  const allowed=grants||env.SPARK_ALLOWED_UIDS?.split(',').some(x=>x.trim())
  if(!allowed&&env.SPARK_CONSOLE_ORIGIN)console.log('INFO No invitations recorded. Grant a Firebase UID from the console.')
  else result(!!allowed,'At least one invited Firebase UID')
  if(!keys.coding)console.log('INFO Coding provider requires a separate key.')
  if(env.SPARK_ENABLE_PAID_CHAT==='yes')result(!!keys.chat,'Separate chat credential')
  else console.log('INFO Optional paid chat is disabled')
  if(app)result(vaultReady,'GitHub device authorization storage')
  else console.log('INFO GitHub App is unconfigured.')
  const bind=env.SPARK_BIND||'127.0.0.1'
  if(!['127.0.0.1','::1'].includes(bind))console.log('REVIEW Limit non-loopback access to the trusted TLS proxy')
}
if(role!=='api'){
  const issue=sandboxStatus(env.SPARK_RUNNER_IMAGE||'spark-runner:3')
  result(!issue,issue||'Local runner, seccomp, namespace and cgroup controllers')
}
console.log('REVIEW Verify storage encryption, backups, HTTPS, provider privacy terms, budget and a private end-to-end canary separately.')
