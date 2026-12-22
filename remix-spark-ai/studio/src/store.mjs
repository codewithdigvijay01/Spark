import {DatabaseSync} from 'node:sqlite'
import {deflateRawSync,inflateRawSync} from 'node:zlib'
import {randomUUID} from 'node:crypto'
import {confirmEdits} from './edits.mjs'
import {check, hash, id, integer, publicText, terminal, validateFiles, safePath, redact} from './policy.mjs'

export const leaseMs=45000
const encode=JSON.stringify
const parse=JSON.parse
export function summary(t) {
  const {files,reference,index,steps,history,receipts,pendingReview,pendingChange,instructions,prior,visual,codeBefore,work,...out}=t
  return {...out,qaEnabled:t.qaEnabled!==false,filesCount:Object.keys(files).length,hasReference:!!reference,queuedInstructions:instructions.length,
    tasks:steps.map(({key,title,weight,role,paths,depends,status,acceptance})=>({key,title,weight,role,paths,depends,status,acceptance})),
    hasPreview:!!visual?.after, hasBefore:!!visual?.before, visualMetrics:visual?.metrics, lastSequence:t.seq}
}

export class Store {
  constructor(path,clock=Date.now) {
    this.now=clock
    this.db=new DatabaseSync(path)
    this.db.exec(`
      PRAGMA busy_timeout=5000;
      PRAGMA journal_mode=WAL;
      PRAGMA synchronous=FULL;
      PRAGMA foreign_keys=ON;
      CREATE TABLE IF NOT EXISTS tasks (
        id TEXT PRIMARY KEY,uid TEXT NOT NULL,project TEXT NOT NULL,idem TEXT NOT NULL,
        digest TEXT NOT NULL,state TEXT NOT NULL,lease TEXT,untilMs INTEGER NOT NULL,
        ready INTEGER NOT NULL,touched INTEGER NOT NULL,body TEXT NOT NULL,UNIQUE(uid,idem));
      CREATE INDEX IF NOT EXISTS due ON tasks(state,ready,untilMs);
      CREATE INDEX IF NOT EXISTS recent ON tasks(uid,touched);
      CREATE UNIQUE INDEX IF NOT EXISTS one_writer ON tasks(uid,project)
        WHERE state IN ('running','queued','pausing','paused','waiting_approval','cancelling');
      CREATE TABLE IF NOT EXISTS events(
        task TEXT REFERENCES tasks(id) ON DELETE CASCADE,seq INTEGER,body TEXT,PRIMARY KEY(task,seq));
      CREATE TABLE IF NOT EXISTS checkpoints(
        task TEXT REFERENCES tasks(id) ON DELETE CASCADE,id TEXT PRIMARY KEY,label TEXT,atMs INTEGER,body TEXT);
      CREATE INDEX IF NOT EXISTS timeline ON checkpoints(task,atMs);
      CREATE TABLE IF NOT EXISTS workers(worker TEXT PRIMARY KEY,heartbeat INTEGER NOT NULL);
      CREATE TABLE IF NOT EXISTS rates(bucket TEXT PRIMARY KEY,atMs INTEGER,count INTEGER);
    `)
  }
  close(){this.db.close()}
  transaction(fn) {
    this.db.exec('BEGIN IMMEDIATE')
    try {
      const value=fn()
      this.db.exec('COMMIT')
      return value
    } catch(e) {
      this.db.exec('ROLLBACK')
      throw e
    }
  }
  consume(bucket,count,ms) {
    return this.transaction(()=>{
      const now=this.now()
      this.db.prepare('DELETE FROM rates WHERE atMs<=?').run(now)
      const rate=this.db.prepare('SELECT * FROM rates WHERE bucket=?').get(bucket)
      if(rate?.count>=count) return rate.atMs-now
      this.db.prepare('INSERT INTO rates VALUES(?,?,1) ON CONFLICT(bucket) DO UPDATE SET count=count+1').run(bucket,now+ms)
      return 0
    })
  }
  row(task,uid) {
    const row=this.db.prepare('SELECT * FROM tasks WHERE id=?').get(id(task))
    check(row && row.uid===uid,'Task unavailable',404)
    return row
  }
  get(task,uid){return parse(this.row(task,uid).body)}
  list(uid) {
    // Do not materialize every repository and screenshot to render a recent list.
    return this.db.prepare(`SELECT id taskId,project projectId,state status,touched updated,
      json_extract(body,'$.name') name,json_extract(body,'$.stage') stage,
      json_extract(body,'$.modelId') modelId,json_extract(body,'$.depth') depth
      FROM tasks WHERE uid=? ORDER BY touched DESC LIMIT 50`).all(uid)
  }
  heartbeat(worker) {
    this.db.prepare('DELETE FROM workers WHERE heartbeat<=?').run(this.now()-40000)
    this.db.prepare('INSERT OR REPLACE INTO workers VALUES(?,?)').run(id(worker),this.now())
  }
  retire(worker) {
    this.db.prepare('DELETE FROM workers WHERE worker=?').run(id(worker))
  }
  onlineWorkers() {
    return this.db.prepare('SELECT COUNT(*) AS n FROM workers WHERE heartbeat>?').get(this.now()-40000).n
  }
  describe(t,uid) {
    // Expose a count, never a worker ID, fencing token or machine identifier.
    const live=this.db.prepare(`SELECT 1 FROM tasks WHERE id=? AND uid=? AND
      state IN ('running','pausing','cancelling') AND lease IS NOT NULL AND untilMs>?`).get(t.taskId,uid,this.now())
    return {...summary(t),activeWorkers:live?1:0}
  }
  events(task,uid,seq=0,limit=100) {
    check(this.db.prepare('SELECT 1 FROM tasks WHERE id=? AND uid=?').get(id(task),uid),'Task unavailable',404)
    integer(seq,0,Number.MAX_SAFE_INTEGER)
    return this.db.prepare('SELECT body FROM events WHERE task=? AND seq>? ORDER BY seq LIMIT ?').all(task,seq,limit).map(x=>parse(x.body))
  }
  logs(task,uid) {
    this.row(task,uid)
    const rows=this.db.prepare("SELECT body FROM events WHERE task=? AND json_extract(body,'$.eventType')='log.output' ORDER BY seq")
    const data=[]
    let bytes=0
    for(const row of rows.iterate(task)) {
      const e=parse(row.body)
      if(e.actor!=='sandbox')continue
      const line=new Date(e.timestamp).toISOString()+' '+e.payload.tool+'\n'+e.payload.message+'\n'
      bytes+=Buffer.byteLength(line)
      check(bytes<=16000000,'Log export exceeds limit',413)
      data.push(line)
    }
    return data.join('')
  }
  checkpoints(task,uid){
    this.row(task,uid)
    return this.db.prepare('SELECT id,label,atMs FROM checkpoints WHERE task=? ORDER BY rowid DESC').all(task)
  }
  checkpoint(t,label) {
    const key=randomUUID()
    const snap={files:t.files,stage:t.stage,steps:t.steps,plan:t.plan,index:t.index,rules:t.rules}
    this.db.prepare('INSERT INTO checkpoints VALUES (?,?,?,?,?)').run(t.taskId,key,label,this.now(),deflateRawSync(encode(snap),{level:1}))
    return key
  }
  snapshot(task,uid,key) {
    this.row(task,uid)
    const row=this.db.prepare('SELECT body FROM checkpoints WHERE task=? AND id=?').get(task,id(key))
    check(row,'Checkpoint unavailable',404)
    // Accept previous text snapshots and compressed binary snapshots.
    return parse(typeof row.body==='string'?row.body:inflateRawSync(row.body,{maxOutputLength:64*1024*1024}).toString('utf8'))
  }
  emit(t,eventType,message,payload={},actor='worker') {
    const event={eventId:randomUUID(),taskId:t.taskId,sequenceNumber:++t.seq,timestamp:this.now(),actor,
      eventType,stage:t.stage,status:t.status,payload:{...payload,message:redact(message).slice(0,eventType==='log.output'?16000:4000)}}
    this.db.prepare('INSERT INTO events VALUES(?,?,?)').run(t.taskId,t.seq,encode(event))
    t.updated=event.timestamp
  }
  save(t,lease=null,untilMs=0) {
    this.db.prepare('UPDATE tasks SET state=?,lease=?,untilMs=?,ready=?,touched=?,body=? WHERE id=?')
      .run(t.status,lease,untilMs,t.ready,t.updated,encode(t),t.taskId)
  }
  create(uid,key,input) {
    const digest=hash(encode(input))
    return this.transaction(()=>{
      const old=this.db.prepare('SELECT body,digest FROM tasks WHERE uid=? AND idem=?').get(uid,id(key))
      if(old) {
        check(old.digest===digest,'Request key already used for different input',409)
        return parse(old.body)
      }
      this.ensureIdle(uid,input.projectId)
      let memory={}
      if(input.parentTaskId) {
        const parent=this.get(input.parentTaskId,uid)
        check(parent.projectId===input.projectId && terminal.has(parent.status) && parent.seq===input.parentSeq,
          'The previous task changed. Reopen it first.',409)
        for(const [path,content] of Object.entries(parent.files))
          check(input.files[path]===content,'Use the latest saved files for this project.',409)
        memory={index:parent.index,previousArchitecture:parent.plan?.architecture,
          previousRequirements:parent.plan?.prd,previousVerdict:parent.status}
      }
      const now=this.now()
      const t={...input,taskId:randomUUID(),created:now,updated:now,ready:now,started:null,
        deadline:null,seq:0,status:'queued',stage:'inspect',steps:[],plan:null,index:{},instructions:[],
        history:[],attempts:{},failures:[],reports:[],checks:[],spent:0,used:0,calls:0,qaBudget:0,
        active:[],retries:0,approval:null,changes:[],runMs:0,runningSince:null,...memory}
      this.db.prepare('INSERT INTO tasks VALUES(?,?,?,?,?,?,NULL,0,?,?,?)')
        .run(t.taskId,uid,input.projectId,key,digest,t.status,now,now,encode(t))
      t.baseline=this.checkpoint(t,'Original files')
      this.emit(t,'task.created','Queued for repository inspection',{modelId:t.modelId,depth:t.depth,qaEnabled:t.qaEnabled!==false},'user')
      this.save(t)
      return t
    })
  }
  ensureIdle(uid,project,except='') {
    const busy=this.db.prepare("SELECT id FROM tasks WHERE uid=? AND project=? AND id<>? AND state IN ('queued','running','paused','pausing','cancelling','waiting_approval')").get(uid,project,except)
    check(!busy,'This workspace has an unfinished task. Resume it or stop it first.',409)
  }
  transition(t,status) {
    const now=this.now()
    if(t.runningSince!=null) t.runMs+=Math.max(0,now-t.runningSince)
    t.runningSince=status==='running'?now:null
    t.status=status
    if(status!=='running') t.active=[]
    if(terminal.has(status)) t.finished=now
  }
  reviewRecovery(t) {
    if(!t.pendingReview)return false
    t.approval={id:randomUUID(),model:t.pendingReview.model,usd:t.qaBudget,
      unconfirmed:true,reserved:t.pendingReview.reserved}
    this.transition(t,'waiting_approval')
    this.emit(t,'approval.required','An interrupted review may have been billed. Confirm another attempt inside the original cap.',t.approval)
    return true
  }
  claim() {
    return this.transaction(()=>{
      const now=this.now()
      const row=this.db.prepare(`SELECT * FROM tasks WHERE
        (state='queued' AND ready<=?) OR (state IN ('running','pausing','cancelling') AND untilMs<=?)
        OR (state IN ('paused','waiting_approval') AND json_extract(body,'$.deadline')<=?)
        ORDER BY ready,touched LIMIT 1`).get(now,now,now)
      if(!row) return null
      const t=parse(row.body)
      if(this.boundary(t)||this.reviewRecovery(t)){this.save(t);return null}
      t.started??=now
      t.deadline??=now+t.minutes*60000
      this.transition(t,'running')
      const lease=randomUUID()
      this.emit(t,row.lease?'task.recovered':'task.started',row.lease?'Recovered after lease expired':'Worker acquired task')
      this.save(t,lease,now+leaseMs)
      return {taskId:t.taskId,uid:row.uid,lease}
    })
  }
  pulse(job) {
    const now=this.now()
    const result=this.db.prepare(`UPDATE tasks SET untilMs=? WHERE id=? AND lease=? AND untilMs>? RETURNING state`)
      .get(now+leaseMs,job.taskId,job.lease,now)
    return result?.state
  }
  // Every result, event and stage is committed in the same transaction, with a fencing token.
  commit(job,fn,captureResult=false) {
    return this.transaction(()=>{
      const row=this.row(job.taskId,job.uid)
      check(row.lease===job.lease && row.untilMs>this.now(),'Lost execution lease',409,'FENCED')
      const t=parse(row.body)
      const capture=captureResult && t.status==='pausing'
      if(capture || !this.boundary(t)) fn(t,(...args)=>this.emit(t,...args))
      if(capture)this.boundary(t)
      if(t.status==='running') this.save(t,job.lease,this.now()+leaseMs)
      else this.save(t)
      return t
    })
  }
  boundary(t) {
    if(t.status==='cancelling') {
      this.transition(t,'cancelled')
      this.emit(t,'task.cancelled','Stopped at a safe boundary')
    } else if(t.status==='pausing') {
      this.transition(t,'paused')
      this.emit(t,'task.paused','Paused at a safe boundary')
    } else if(t.deadline && this.now()>=t.deadline) {
      t.approval=null
      t.pendingChange=null
      this.transition(t,'partial')
      this.emit(t,'task.failed','Execution window ended. Export the checkpoint or start a follow-up.')
    } else return false
    return true
  }
  control(task,uid,action,body={},operatorSeq=null) {
    return this.transaction(()=>{
      const row=this.row(task,uid), t=parse(row.body)
      if(operatorSeq!==null)check(operatorSeq===t.seq,'Task changed. Refresh first.',409)
      const is=(...states)=>check(states.includes(t.status),'Control unavailable in this state',409)
      let event=action,detail='',payload={}
      switch(action) {
        case 'checkpoint': {
          check(terminal.has(t.status) || t.status==='paused','Pause before saving a checkpoint.',409)
          this.ensureIdle(uid,t.projectId,task)
          check(body.expectedSeq===t.seq,'Workspace changed. Review the latest revision first.',409)
          const count=this.db.prepare("SELECT COUNT(*) AS n FROM checkpoints WHERE task=? AND label='Manual checkpoint'").get(task)
          check(count.n<24,'This task has reached the manual checkpoint limit.',409)
          const checkpointId=this.checkpoint(t,'Manual checkpoint')
          this.emit(t,'checkpoint.created','Manual checkpoint',{checkpointId},'user')
          this.save(t)
          return t
        }
        case 'pause':
          is('running','queued')
          if(t.status==='running') {t.status='pausing';event='pause_requested'}
          else {this.transition(t,'paused');event='paused'}
          break
        case 'cancel':
          is('running','pausing','queued','paused','waiting_approval')
          if(row.lease) {t.status='cancelling';event='cancel_requested'}
          else {this.transition(t,'cancelled');event='cancelled'}
          t.approval=null
          t.pendingChange=null
          break
        case 'resume':
        case 'retry':
          if(action==='retry') is('failed','blocked')
          else is('paused')
          this.ensureIdle(uid,t.projectId,task)
          check(!t.deadline || t.deadline>this.now(),'Window expired. Start a new task.',409)
          this.transition(t,'queued')
          t.ready=this.now()
          t.finished=null
          t.retries=0
          event=action==='resume'?'resumed':'retried'
          break
        case 'instructions':
          is('running','queued','paused','waiting_approval','pausing')
          check(t.instructions.length+t.history.length<12,'Instruction limit reached')
          payload.instruction=publicText(body.text,3000)
          t.instructions.push(payload.instruction)
          if(t.approval?.kind==='protected_edit') {
            t.pendingChange=null
            t.approval=null
            t.ready=this.now()
            this.transition(t,'queued')
            this.emit(t,'approval.withdrawn','The proposed patch was discarded for the new instructions.')
          }
          event='instructions_queued'
          break
        case 'approve':
        case 'reject':
          is('waiting_approval')
          check(body.approvalId===t.approval?.id,'Stale approval',409)
          check(!t.deadline||t.deadline>this.now(),'Approval has expired.',409)
          if(action==='reject') {
            this.transition(t,'cancelled')
            detail=t.approval.kind==='protected_edit'?'File changes declined':'Paid QA declined'
            t.pendingChange=null
            event='cancelled'
          } else {
            if(t.approval.kind==='protected_edit'){
              confirmEdits(t,body.digest)
              detail='File changes approved'
              payload.digest=t.approval.digest
            }else {
              t.qaBudget=t.approval.usd
              t.pendingReview=null
              detail='Meta QA budget approved'
            }
            t.ready=this.now()
            this.transition(t,'queued')
            event='approved'
          }
          t.approval=null
          break
        case 'rollback': {
          check(terminal.has(t.status)||t.status==='paused','Pause before restoring files',409)
          this.ensureIdle(uid,t.projectId,task)
          check(body.confirm===true && body.expectedSeq===t.seq,'Confirm the current revision first.',409)
          const snap=this.snapshot(task,uid,body.checkpointId)
          this.checkpoint(t,'Before restore')
          t.receipts={}
          t.pendingReview=null
          t.pendingChange=null
          Object.assign(t,snap,{stage:'inspect',plan:null,steps:[],changes:[],checks:[],visual:null,verification:null,artifacts:[],work:null,prior:null})
          this.transition(t,'partial')
          detail='Restored files. Start a follow-up for a new verification.'
          event='restored'
          payload.checkpointId=body.checkpointId
          break
        }
        case 'edit': {
          check(terminal.has(t.status),'Stop the task before manual editing',409)
          this.ensureIdle(uid,t.projectId,task)
          check(body.expectedSeq===t.seq,'Files changed. Reload before editing.',409)
          const path=safePath(body.path)
          const files=validateFiles({...t.files,[path]:body.content})
          check(body.content.trim().length>0 || !t.files[path]?.trim(),
            'Clearing an existing file is not supported here.',409)
          this.checkpoint(t,'Before manual edit')
          t.files=files
          t.changes=[...new Set([...t.changes,path])]
          t.visual=null
          t.verification=null
          t.artifacts=[]
          t.checks=[]
          this.transition(t,'partial')
          payload.path=path
          this.emit(t,'file.modified',path,{path,kind:'manual'},'user')
          event='edited'
          detail='Manual edit · re-verification required'
          break
        }
        default: throw new Error('Unsupported action')
      }
      this.emit(t,'task.'+event,detail||event.replaceAll('_',' '),payload,operatorSeq===null?'user':'operator')
      this.save(t,row.lease,row.untilMs)
      return t
    })
  }
}
