import {randomUUID} from 'node:crypto'
import {setTimeout as wait} from 'node:timers/promises'
import {Agents} from './agents.mjs'
import {evaluateGate} from './gate.mjs'
import {diagnostics,fingerprint} from './diagnostics.mjs'
import {artifactSummary} from './artifacts.mjs'
import {prepareEdits,approvedEdits} from './edits.mjs'
export {fingerprint} from './diagnostics.mjs'
import {qaCap,backoff} from './provider.mjs'
import {indexRepository,diff,applyChanges,readyBatch} from './repository.mjs'
import {hash,Fault,redact,reviewer,terminal,check} from './policy.mjs'
import {compareScreens,runContainer} from './sandbox.mjs'

const stop=Symbol('Stop')
const checks=['run_build','run_tests','run_lint']
function recordChanges(t,before,emit) {
  const changes=diff(before,t.files)
  t.index=indexRepository(t.files,t.index).entries
  for(const {path,added,removed,kind} of changes)emit('file.modified',path,{path,added,removed,kind},'Primary')
  t.changes=[...new Set([...t.changes,...changes.map(x=>x.path)])]
}
export class Worker {
  constructor({store,provider,image,run=runContainer,parallel=2,repairs=3,rpm=10,signal,policy,authorizeCode}) {
    Object.assign(this,{store,provider,image,run,parallel,repairs,rpm,signal,policy,authorizeCode})
  }
  async loop() {
    while(!this.signal?.aborted) {
      const job=this.store.claim()
      if(job)await this.process(job)
      else await wait(800)
    }
  }
  async process(job) {
    const store=this.store
    if(this.policy) {
      const {parallel,repairs,rpm}=this.policy()
      Object.assign(this,{parallel,repairs,rpm})
    }
    const controller=new AbortController()
    const signal=this.signal?AbortSignal.any([controller.signal,this.signal]):controller.signal
    const heartbeat=setInterval(()=>{
      try {
        const state=store.pulse(job)
        if(!state||state==='cancelling')controller.abort()
      }catch{controller.abort()}
    },8000)
    const deadline=setTimeout(()=>controller.abort(),Math.max(1,store.get(job.taskId,job.uid).deadline-store.now()))
    const commit=(fn,captureResult=false)=>{
      const t=store.commit(job,fn,captureResult)
      if(t.status!=='running')throw stop
      return t
    }
    const agents=new Agents({store,provider:this.provider,job,signal,commit,rpm:this.rpm})
    const original=store.snapshot(job.taskId,job.uid,store.get(job.taskId,job.uid).baseline).files
    const log=(message,tool)=>commit((_,emit)=>emit('log.output',message,{tool},'sandbox'))
    const command=async(t,action)=>{
      const event=action==='run_build'?'build':'tool'
      commit((_,emit)=>emit(event+'.started',action,{tool:action},'sandbox'))
      const result=await this.run({files:t.files,action,signal,image:this.image,onLog:s=>log(s,action)})
      commit((_,emit)=>emit(event+'.completed',action,{tool:action,exit:result.exit,skipped:result.skipped},'sandbox'))
      return result
    }
    const review=async(t,phase,changes)=>{
      const report=await agents.review(t,phase,changes)
      commit((state,emit)=>{
        state.reports.push({...report,phase})
        for(const item of report.findings)emit('qa.finding',item.message,item,'Meta QA')
        emit(phase==='plan'?'plan.reviewed':'qa.completed',report.summary,{phase,accepted:report.accepted},'Meta QA')
      })
      return report
    }
    function checkpoint(t,emit,label){
      const id=store.checkpoint(t,label)
      emit('checkpoint.created',label,{checkpointId:id})
      return id
    }
    function next(stage,update=()=>{}){
      return commit((t,emit)=>{
        update(t,emit)
        t.stage=stage
        t.receipts={}
        t.retries=0
        t.active=[]
        emit('stage.changed',stage)
      })
    }
    // Save the proposal apart from the working tree. An approval applies exactly
    // the reviewed bytes, even if another worker acquires the lease on restart.
    const write=(t,files,progress,approved=false)=>{
      const candidate=approved?null:prepareEdits(t,files,progress)
      commit((s,emit)=>{
        if(s.instructions.length)return
        if(candidate){
          Object.assign(s,candidate)
          store.transition(s,'waiting_approval')
          const {patch,...description}=candidate.approval
          emit('approval.required','Review protected file changes',description)
          return
        }
        const repair=progress.kind==='repair'
        if(repair||approved)checkpoint(s,emit,repair?'Before repair':'Before protected changes')
        const before=s.files
        s.files=files
        s.pendingChange=null
        s.patchFeedback=null
        s.rejected=[]
        recordChanges(s,before,emit)
        if(repair){
          s.prior=[...(s.prior??[]),hash(JSON.stringify(before)),hash(JSON.stringify(files))]
          s.checks=[]
          emit('repair.completed',progress.summary,{id:t.repairKey},'Primary')
          s.stage='verify'
        }else{
          for(const step of progress.completed){
            const node=s.steps.find(x=>x.key===step.key)
            node.status='done'
            emit('subtask.completed',step.summary,{key:node.key},node.role)
          }
          if(s.plan.depth==='full')checkpoint(s,emit,'After '+progress.completed.map(x=>x.key).join(', '))
        }
        s.receipts={}
        s.retries=0
        s.active=[]
        emit('stage.changed',s.stage)
      })
    }
    const repair=(t,report,results)=>{
      const errors=results.filter(c=>c.exit!==0&&!c.skipped)
      const raw=errors.length?errors.map(c=>c.output).join('\n'):report.findings.map(f=>f.message).join('\n')
      const observed=errors.flatMap(c=>c.diagnostics??[]).filter(d=>d.severity==='error')
      const key=observed[0]?.id??fingerprint(errors.map(c=>c.action).join(),raw)
      const attempt=(t.attempts[key]??0)+1
      const fix={id:key,attempt,evidence:redact(raw).slice(-1600),diagnostics:observed.slice(0,4)}
      if(attempt>this.repairs||t.failures.length>=this.repairs*4) {
        commit((s,emit)=>{
          s.failures.push(fix)
          store.transition(s,'partial')
          emit('task.failed','Repair budget reached. Review the recorded evidence.',fix)
        })
      }
      next('repair',(s,emit)=>{
        s.attempts[key]=attempt
        s.failures.push(fix)
        s.repairKey=key
        emit('repair.started','Repair '+attempt+' of '+this.repairs,fix)
      })
    }
    try {
      while(true) {
        if(this.authorizeCode)await this.authorizeCode(job.uid)
        signal.throwIfAborted()
        const t=commit((s,emit)=>{
          if(s.instructions.length){
            checkpoint(s,emit,'Before scope change')
            s.history.push(...s.instructions)
            s.instructions=[]
            s.receipts={}
            s.stage='plan'
            s.plan=null
            s.steps=[]
            s.checks=[]
            s.revision=null
            s.pendingChange=null
            s.patchFeedback=null
            s.planRetries=0
            s.rejected=[]
            s.active=[]
            s.visual=s.visual?.after?{before:s.visual.after}:null
            emit('scope.changed','Additional instructions received. Replanning remaining work.')
          }
        })
        if(t.pendingChange){
          const {files,progress}=approvedEdits(t)
          write(t,files,progress,true)
          continue
        }
        switch(t.stage) {
          case 'inspect': {
            const {entries,changed}=indexRepository(t.files,t.index)
            next('plan',(s,emit)=>{
              s.index=entries
              emit('repository.indexed','Indexed '+Object.keys(entries).length+' files',{changed})
            })
            break
          }
          case 'plan': {
            const {steps,...plan}=await agents.plan(t)
            next('preflight',(s,emit)=>{
              s.plan=plan
              s.steps=steps
              s.verification=null
              emit('plan.created',plan.prd,{architecture:plan.architecture,risk:plan.risk,tasks:steps.length},'Primary')
            })
            break
          }
          case 'preflight': {
            if(t.qaEnabled===false){
              next('checkpoint',(_,emit)=>emit('qa.skipped','Independent review is off for this task.'))
              break
            }
            if(!t.qaBudget){
              commit((s,emit)=>{
                s.approval={id:randomUUID(),model:reviewer,usd:qaCap}
                store.transition(s,'waiting_approval')
                emit('approval.required','Allow paid Meta QA for this task up to $'+qaCap+'?',s.approval)
              })
            }
            const qa=await review(t,'plan',[])
            if(!qa.accepted) {
              check((t.planRetries??0)<this.repairs,'Plan review limit reached',409,'BUDGET')
              next('plan',s=>{s.revision=qa;s.planRetries=(s.planRetries??0)+1})
              break
            }
            next('checkpoint')
            break
          }
          case 'checkpoint': {
            let shot=null
            if(Object.hasOwn(t.files,'index.html')&&!t.visual?.before)shot=await command(t,'capture_preview')
            next('implement',(s,emit)=>{
              if(shot?.png)s.visual={before:shot.png.toString('base64')}
              checkpoint(s,emit,t.qaEnabled===false?'Implementation plan':'Approved implementation plan')
            })
            break
          }
          case 'implement': {
            if(t.steps.every(x=>x.status==='done')){
              next('verify',s=>{s.checks=[]})
              break
            }
            const nodes=readyBatch(t.steps,this.parallel)
            check(nodes.length>0,'No executable graph node',409)
            commit((s,emit)=>{
              s.active=nodes.map(x=>x.key)
              for(const node of nodes)emit('subtask.started',node.title,{key:node.key,paths:node.paths,role:node.role},'Primary')
            })
            // Do not allow late promises from a failed batch to write into another lease.
            const outputs=await Promise.allSettled(nodes.map(n=>agents.work(t,n)))
            if(store.get(job.taskId,job.uid).instructions.length)break
            const error=outputs.find(x=>x.status==='rejected')
            if(error)throw error.reason
            let files=t.files
            for(const [i,node] of nodes.entries())files=applyChanges(files,outputs[i].value.changes,node.paths)
            const qa=t.qaEnabled===false?null:await review({...t,files},'incremental',diff(t.files,files))
            if(qa&&!qa.accepted) {
              const key=hash(JSON.stringify(files))
              check(!(t.rejected??[]).includes(key)&& (t.rejected??[]).length<this.repairs,'Repeated or rejected change set',409,'BUDGET')
              commit((s,emit)=>{
                s.rejected=[...(s.rejected??[]),key]
                s.receipts={}
                s.patchFeedback=qa
                s.active=[]
                emit('repair.requested','Revision requested before writing files')
              })
              break
            }
            write(t,files,{kind:'implementation',completed:nodes.map((node,i)=>({
              key:node.key,summary:outputs[i].value.summary
            }))})
            break
          }
          case 'verify': {
            const action=checks[t.checks.length]
            if(action) {
              const result=await command(t,action)
              const findings=diagnostics(result,t.files)
              next('verify',(s,emit)=>{
                s.checks.push({...result,diagnostics:findings,png:undefined})
                for(const finding of findings)emit('diagnostic.recorded',finding.message,finding,'sandbox')
              })
              break
            }
            next('visual')
            break
          }
          case 'visual': {
            let after,metrics
            if(Object.hasOwn(t.files,'index.html')){
              const shot=await command(t,'capture_preview')
              if(shot.png){
                after=shot.png.toString('base64')
                if(t.visual?.before)metrics=compareScreens(Buffer.from(t.visual.before,'base64'),shot.png)
              }
            }
            next('final',(s,emit)=>{
              s.visual={before:s.visual?.before,after,metrics}
              if(after)emit('preview.captured','Rendered 390 × 844',{metrics})
            })
            break
          }
          case 'final': {
            const changes=diff(original,t.files)
            const qa=t.qaEnabled===false?null:await review(t,'final',changes)
            if((qa&&!qa.accepted)||t.checks.some(c=>c.exit!==0&&!c.skipped)){
              repair(t,qa??{findings:[]},t.checks)
              break
            }
            const artifacts=artifactSummary(t.files,t.visual?.after)
            commit((s,emit)=>{
              if(s.instructions.length)return
              s.artifacts=artifacts
              for(const item of artifacts)emit('artifact.created',item.name,item)
              s.verification=evaluateGate(s,changes,qa)
              const status=s.verification.status
              checkpoint(s,emit,'Final workspace')
              store.transition(s,status)
              emit('task.completed',qa?.summary??'Final checks recorded. Independent review was off.',{verdict:status,files:changes.length,pending:s.verification.pending})
            })
            break
          }
          case 'repair': {
            // QA can point at any observed issue, but cannot expand a writer's scope.
            const allowed=new Set(t.steps.flatMap(n=>n.paths))
            const paths=[...new Set([...(t.reports.at(-1)?.findings??[]).map(x=>x.file),
              ...t.changes,...allowed].filter(p=>allowed.has(p)))].slice(0,40)
            const node={role:'Repair engineer',title:'Correct the latest reported failure',paths,acceptance:'Pass failing checks without disabling tests'}
            const fix=await agents.work(t,node,true)
            const files=applyChanges(t.files,fix.changes,paths)
            const digest=hash(JSON.stringify(files))
            check(!(t.prior??[]).includes(digest),'Repeated failed approach',409,'BUDGET')
            write(t,files,{kind:'repair',summary:fix.summary})
            break
          }
          default: throw new Fault('Unknown stage')
        }
      }
    } catch(error) {
      if(error===stop||error?.code==='FENCED'||this.signal?.aborted)return
      try {
        store.commit(job,(t,emit)=>{
          const safe=error instanceof Fault?error.message:'Worker error. Inspect server diagnostics.'
          // A timed-out paid network request may have reached the provider. Keep its
          // reservation and require a fresh confirmation, even on a different worker.
          if(store.reviewRecovery(t))return
          if(error.code==='TRANSIENT'&&t.retries<4){
            t.ready=store.now()+Math.max(error.delay,backoff(null,t.retries++))
            store.transition(t,'queued')
            emit('provider.cooldown',safe,{retryAt:t.ready})
          } else if(['STALE_PATCH','INVALID_OUTPUT'].includes(error.code)&&t.retries<2){
            t.receipts={}
            t.patchFeedback=safe
            t.ready=store.now()+backoff(null,t.retries++)
            store.transition(t,'queued')
            emit('repair.requested',safe)
          } else {
            const status=['MODEL','TRANSIENT','ACCESS'].includes(error.code)?'paused':
              ['BUDGET','PROVIDER_ACCESS','SANDBOX','SCOPE','SENSITIVE_DATA'].includes(error.code)?'blocked':'failed'
            store.transition(t,status)
            emit(status==='paused'?'task.paused':'task.failed',safe,{code:error instanceof Fault?error.code:'UNKNOWN'})
          }
        })
      }catch(e){if(e.code!=='FENCED')throw e}
    } finally {clearInterval(heartbeat);clearTimeout(deadline);controller.abort()}
  }
}
