import {spawn,execFileSync} from 'node:child_process'
import {randomUUID} from 'node:crypto'
import {StringDecoder} from 'node:string_decoder'
import {readFileSync} from 'node:fs'
import {PNG} from 'pngjs'
import {check,Fault,redact,validateFiles,integer} from './policy.mjs'

// Keep the container entry point self-contained. No host directory is mounted.
const runner=['gradle-reports.mjs','runner.mjs']
  .map(name=>readFileSync(new URL('../sandbox/'+name,import.meta.url),'utf8')).join('\n')
const socket=process.env.SPARK_DOCKER_SOCKET||'/var/run/docker.sock'
check(/^\/(?:[\w-]+\/)+[\w.-]+\.sock$/.test(socket),'Use a local Docker Unix socket.')
const dockerArgs=['--host=unix://'+socket]
const cliEnv={PATH:process.env.PATH,DOCKER_CONFIG:'/nonexistent'}
export const checks=['run_build','run_tests','run_lint','capture_preview']
// Resolve a local, reviewed image once and execute its immutable content ID.
// An operator replacing a tag cannot silently change commands half-way through a task.
function inspectRunner(image) {
  const run=(...args)=>execFileSync('docker',[...dockerArgs,...args],{env:cliEnv,timeout:10000,encoding:'utf8',stdio:['ignore','pipe','ignore']}).trim()
  check(/^[a-zA-Z0-9][a-zA-Z0-9./:@_-]+$/.test(image),'Invalid runner image')
  const features=run('info','--format','{{.MemoryLimit}} {{.CPUCfsQuota}} {{.PidsLimit}}')
  check(features==='true true true','Worker needs Docker CPU, memory and PID controllers enabled')
  const security=JSON.parse(run('info','--format','{{json .SecurityOptions}}'))
  check(security.some(x=>/name=(rootless|userns)/.test(x)),'Use a dedicated rootless or user-namespace Docker daemon')
  check(security.some(x=>/name=seccomp/.test(x)),'Enable Docker seccomp filtering')
  const pinned=run('image','inspect','--format','{{.Id}}',image)
  check(/^sha256:[0-9a-f]{64}$/.test(pinned),'Runner image missing')
  return pinned
}

export function requireRunner(image) {
  try { return inspectRunner(image) }
  catch(e) { throw new Fault(e instanceof Fault ? e.message : 'Isolated worker image or Docker service unavailable',503,'SANDBOX') }
}

export function sandboxStatus(image) {
  try { requireRunner(image); return null } catch(e){ return e.message }
}

export function compareScreens(before,after) {
  const a=PNG.sync.read(before),b=PNG.sync.read(after)
  check(a.width===b.width && a.height===b.height,'Viewport mismatch')
  let count=0
  for(let i=0;i<a.data.length;i+=4){
    const delta=Math.max(...[0,1,2,3].map(k=>Math.abs(a.data[i+k]-b.data[i+k])))
    if(delta>20)count++
  }
  return {width:a.width,height:a.height,changedPixels:count,ratio:count/(a.width*a.height)}
}

// Caller verifies Docker controllers at worker startup. Tests use a fixed, trusted fixture.
export function runContainer({files,action,image,signal,onLog=()=>{},timeout=90000,width=390}) {
  check(checks.includes(action),'Unsupported sandbox action')
  validateFiles(files)
  check(/^[a-zA-Z0-9][a-zA-Z0-9./:@_-]+$/.test(image),'Invalid runner image')
  integer(width,320,1440)
  signal?.throwIfAborted()
  const name='spark-'+randomUUID()
  const capture=action==='capture_preview'
  const args=[...dockerArgs,'run','-i','--rm','--pull=never','--name',name,
    '--read-only','--user=1000:1000','--cap-drop=ALL','--security-opt=no-new-privileges',
    '--network=none','--pids-limit=128','--memory=1024m','--memory-swap=1024m','--cpus=1',
    '--ulimit','nofile=1024:1024','--ulimit','fsize=67108864:67108864','--ulimit','cpu=90:95',
    '--tmpfs','/work:rw,nosuid,nodev,noexec,size=192m,uid=1000,gid=1000',
    '--tmpfs','/tmp:rw,nosuid,nodev,noexec,size=128m,uid=1000,gid=1000',
    '--workdir=/work','--env=HOME=/tmp','--env=CI=true','--env=NODE_OPTIONS=--max-old-space-size=256',
    '--log-driver=none','--entrypoint=node',image,'--input-type=module','-e',runner]
  return new Promise((resolve,reject)=>{
    const proc=spawn('docker',args,{env:cliEnv,stdio:['pipe','pipe','pipe']})
    let output='',bytes=0,reason=null
    const pipes=[0,1].map(()=>({decoder:new StringDecoder('utf8'),pending:'',discard:false}))
    const imageParts=[]
    function abort(error){
      if(reason)return
      reason=error
      const stop=spawn('docker',[...dockerArgs,'rm','-f',name],{env:cliEnv,timeout:8000,stdio:'ignore'})
      stop.on('error',()=>{})
      proc.kill('SIGKILL')
    }
    const cancelled=()=>abort(signal.reason??new Error('Cancelled'))
    const timer=setTimeout(()=>abort(new Fault('Isolated command timed out',408,'TIMEOUT')),timeout)
    signal?.addEventListener('abort',cancelled,{once:true})
    function flush(pipe,part,final=false){
      const text=pipe.pending+part
      const lines=text.split('\n')
      pipe.pending=final?'':lines.pop()
      if(pipe.discard){
        if(!lines.length){pipe.pending='';return}
        lines.shift()
        pipe.discard=false
      }
      if(pipe.pending.length>16384){
        lines.push('[Oversized output line omitted]')
        pipe.pending=''
        pipe.discard=true
      }
      if(!lines.length)return
      const clean=redact(lines.map(x=>x.length<=16384?x:'[Oversized output line omitted]').join('\n'))
      output=(output+clean+'\n').slice(-24000)
      // Complete redaction before splitting long chunks into durable stream events.
      for(let i=0;i<clean.length;i+=16000){
        const chunk=clean.slice(i,i+16000)
        if(chunk.trim()) {
          try{onLog(chunk)}catch(error){abort(error);return}
        }
      }
    }
    function receive(buffer,stdout){
      bytes+=buffer.length
      if(bytes>(capture?2600000:128000))return abort(new Fault('Tool output limit reached',413))
      if(capture && stdout){imageParts.push(buffer);return}
      const pipe=pipes[stdout?0:1]
      flush(pipe,pipe.decoder.write(buffer))
    }
    proc.stdout.on('data',b=>receive(b,true))
    proc.stderr.on('data',b=>receive(b,false))
    proc.stdin.on('error',()=>{})
    proc.on('error',()=>abort(new Fault('Docker unavailable',503,'SANDBOX')))
    proc.on('close',exit=>{
      clearTimeout(timer)
      signal?.removeEventListener('abort',cancelled)
      for(const pipe of pipes)flush(pipe,pipe.decoder.end(),true)
      if(reason)return reject(reason)
      if(exit===125 || exit===null)return reject(new Fault('Container failed to start',503,'SANDBOX'))
      let png=null
      if(capture && exit===0){
        png=Buffer.concat(imageParts)
        if(png.length<33||png.subarray(0,8).toString('hex')!=='89504e470d0a1a0a'||
           png.readUInt32BE(16)!==width||png.readUInt32BE(20)!==844)
          return reject(new Fault('Invalid screenshot',422))
      }
      resolve({action,exit,output,skipped:exit===77,png})
    })
    proc.stdin.end(JSON.stringify({files,action,width}))
  })
}
