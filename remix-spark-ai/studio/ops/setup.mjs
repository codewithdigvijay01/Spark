// Initialize a fresh, private single-host configuration. Does not start services,
// contact providers, publish a domain, grant users or write a credential to stdout.
import {randomBytes} from 'node:crypto'
import {existsSync,mkdirSync,writeFileSync,lstatSync,realpathSync} from 'node:fs'
import {homedir} from 'node:os'
import {resolve,dirname,join,sep} from 'node:path'
import {fileURLToPath} from 'node:url'
import {check} from '../src/policy.mjs'

export function initialize(root,origin,project='gen-lang-client-0432929933'){
  const url=new URL(origin)
  check(url.protocol==='https:'&&url.origin===origin&&!url.port&&url.hostname.includes('.')&&
    /^[a-z0-9][a-z0-9.-]+[a-z]$/.test(url.hostname),'Use your verified HTTPS origin on the default port, without a trailing slash.')
  check(/^[a-z][a-z0-9-]{4,28}[a-z0-9]$/.test(project),'Check the Firebase project ID.')
  const code=resolve(dirname(fileURLToPath(import.meta.url)),'../..')
  const folder=resolve(root)
  const base=dirname(folder)
  check(realpathSync(base)===base&&base!==folder&&folder!==code&&!folder.startsWith(code+sep)&&
    /^\/[\w./-]+$/.test(folder)&&!existsSync(folder),'Choose a new absolute folder outside the source tree in an existing private location.')
  const parent=lstatSync(base)
  check(parent.isDirectory()&&(!(parent.mode&0o022)||(parent.mode&0o1000)),'Use a protected parent directory.')
  mkdirSync(folder,{mode:0o700})
  const write=(name,value)=>writeFileSync(join(folder,name),value+'\n',{flag:'wx',mode:0o600})
  mkdirSync(join(folder,'state'),{mode:0o700})
  write('console',randomBytes(32).toString('base64url'))
  write('vault',randomBytes(32).toString('hex'))
  const shared=['SPARK_STATE_DIR='+folder+'/state','SPARK_VAULT_KEY_FILE='+folder+'/vault',
    'SPARK_FIREBASE_PROJECT='+project]
  write('api.env',[...shared,'SPARK_CONSOLE_ORIGIN='+origin,'SPARK_ADMIN_PASSWORD_FILE='+folder+'/console',
    'SPARK_ENABLE_PAID_CHAT=no','SPARK_MANAGE_NAVIGATION=no','SPARK_BIND=127.0.0.1','PORT=8787'].join('\n'))
  write('worker.env',[...shared,'SPARK_RUNNER_IMAGE=spark-runner:3',
    'SPARK_DOCKER_SOCKET=/run/user/'+process.getuid()+'/docker.sock'].join('\n'))
  return folder
}
if(resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  process.umask(0o077)
  try{
    if(!process.argv[2])throw Error()
    const folder=initialize(process.argv[3]||join(homedir(),'.spark-studio'),process.argv[2],process.argv[4])
    console.log('Created protected files in '+folder)
    console.log('Read the console file privately and protect the vault file separately. Back up the vault before adding keys.')
    console.log('Check the local socket in worker.env and provision HTTPS before connecting clients.')
  }catch(e){
    console.error(e.name==='TypeError'?'Invalid origin.':e.message||'Usage: node ops/setup.mjs https://studio.example.org /absolute/new/directory [firebase-project-id]')
    process.exitCode=1
  }
}
