import {randomUUID} from 'node:crypto'
import {check,id,Fault,redact} from '../policy.mjs'
import {positive,commitSha,repository} from './transport.mjs'
import {checkedApk,failureLog} from './files.mjs'

const workflow='spark-android.yml'
const apkLimit=115*1024*1024
const pollDelay=20000
const retryInterval=4*60*1000
const maxWatch=6*3600000
const inProgress=['dispatching','submitted','queued','in_progress','waiting','cancelling','checking_artifact','reconnect']
const runName=row=>'Spark APK '+row.id
const endpoint=row=>'/repos/'+repository(row.full)+'/actions/'
const matches=(r,row)=>r?.event==='workflow_dispatch'&&r.head_sha===row.commitSha&&
  r.head_branch===row.branch&&r.display_title===runName(row)&&r.repository?.id===row.repoId&&
  ['', '@'+row.branch, '@refs/heads/'+row.branch, '@'+row.commitSha].some(suffix=>
    r.path==='.github/workflows/'+workflow+suffix)&&(!row.runId||row.runId===r.id)
function describe(row,now){
  const {id,project,full,branch,commitSha,state,atMs,updated,runId,details,artifactId,artifactBytes,expiry}=row
  return {id,project,full,branch,commitSha,state,atMs,updated,runId,details,
    url:runId?'https://github.com/'+full+'/actions/runs/'+runId:'https://github.com/'+full+'/actions',
    active:inProgress.includes(state),download:!!artifactId&&state==='success'&&expiry>now,artifactBytes,expiry}
}

// Polling is a durable read operation. Network failures never trigger another dispatch.
export class Runs {
  constructor({store,vault,accounts,canPoll=()=>true}){
    Object.assign(this,{store,vault,accounts,canPoll,db:store.db})
    this.db.exec('CREATE TABLE IF NOT EXISTS github_runs(id TEXT PRIMARY KEY,uid TEXT,project TEXT,githubId INTEGER,repoId INTEGER,full TEXT,commitSha TEXT,branch TEXT,atMs INTEGER,updated INTEGER,state TEXT,runId INTEGER,details TEXT,artifactId INTEGER,artifactDigest TEXT,artifactBytes INTEGER,expiry INTEGER,nextPoll INTEGER,lease TEXT,leaseUntil INTEGER,attempts INTEGER DEFAULT 0);'+
      'CREATE INDEX IF NOT EXISTS github_next ON github_runs(nextPoll,leaseUntil);'+
      'CREATE INDEX IF NOT EXISTS github_history ON github_runs(uid,githubId,project,atMs);')
  }
  record(uid,requestId){
    const row=this.db.prepare('SELECT * FROM github_runs WHERE id=? AND uid=?').get(id(requestId),uid)
    check(row,'Build unavailable.',404)
    return row
  }
  list(uid,githubId,project) {
    return this.db.prepare('SELECT * FROM github_runs WHERE uid=? AND githubId=? AND project=? ORDER BY atMs DESC LIMIT 8')
      .all(uid,githubId,id(project)).map(row=>describe(row,this.store.now()))
  }
  async dispatch(uid,s,p,requestId){
    const now=this.store.now()
    const full=repository(p.full)
    const source=commitSha(p.base)
    check(p.managed&&/^spark\/work-[a-f0-9-]+$/.test(p.ref),'Use an approved Spark branch.',409)
    this.store.transaction(()=>{
      const counts=this.db.prepare('SELECT project FROM github_runs WHERE uid=? AND nextPoll IS NOT NULL AND atMs>?').all(uid,now-maxWatch)
      check(counts.length<3&&!counts.some(r=>r.project===p.project),'Wait for the current build before starting another.',409)
      check(this.db.prepare('SELECT COUNT(*) AS total FROM github_runs WHERE uid=? AND atMs>?').get(uid,now-86400000).total<12,'Daily build limit reached.',429)
      this.db.prepare("INSERT INTO github_runs (id,uid,project,githubId,repoId,full,commitSha,branch,atMs,updated,state,nextPoll) VALUES (?,?,?,?,?,?,?,?,?,?,'dispatching',?)")
        .run(id(requestId),uid,id(p.project),s.githubId,positive(p.repoId),full,source,p.ref,now,now,now+45000)
      this.vault.audit('user','github.dispatching',requestId)
    })
    let state='submitted',details=null,nextPoll=this.store.now()+7000
    try{
      const receipt=await s.call('/repos/'+full+'/actions/workflows/'+workflow+'/dispatches',{method:'POST',body:{
        ref:p.ref,inputs:{request_id:requestId,source_sha:source}}})
      if(Number.isSafeInteger(receipt?.workflow_run_id)&&receipt.workflow_run_id>0){
        // The receipt is a hint only. Bind identity before storing a usable run ID.
        const hint=await s.call('/repos/'+full+'/actions/runs/'+receipt.workflow_run_id).catch(()=>null)
        const row=this.record(uid,requestId)
        if(hint?.id===receipt.workflow_run_id&&matches(hint,row))
          this.db.prepare('UPDATE github_runs SET runId=? WHERE id=?').run(hint.id,requestId)
      }
    }catch(e){
      const rejected=e instanceof Fault&&e.status<500
      if(rejected){state='rejected';nextPoll=null;details=e.message}
      else {
        state='dispatching'
        details='The dispatch response was interrupted. Checking GitHub for the existing request.'
      }
    }
    this.db.prepare("UPDATE github_runs SET state=?,updated=?,nextPoll=?,details=? WHERE id=? AND state='dispatching' AND lease IS NULL")
      .run(state,this.store.now(),nextPoll,details,requestId)
    this.vault.audit('service','github.build.'+state,requestId)
    return describe(this.record(uid,requestId),this.store.now())
  }
  async observe(row){
    const s=this.accounts.session(row.uid,row.githubId)
    await this.accounts.verify(s,row.full,row.repoId,true)
    const root=endpoint(row)
    let runId=row.runId
    if(!runId){
      const list=await s.call(root+'workflows/'+workflow+'/runs?event=workflow_dispatch&head_sha='+row.commitSha+'&per_page=100')
      const candidates=list.workflow_runs?.filter(r=>matches(r,row))||[]
      if(!candidates.length){
        if(this.store.now()-row.atMs>12*60000)return {state:'unconfirmed',details:'No matching GitHub run found. Check Actions before approving another request.'}
        return {state:'submitted',details:'Waiting for a matching workflow run.'}
      }
      check(candidates.length===1,'Multiple matching runs. Inspect GitHub Actions.',409,'RUN_MISMATCH')
      runId=positive(candidates[0].id)
    }
    const r=await s.call(root+'runs/'+positive(runId))
    check(r.id===runId&&matches(r,row),'Build identity or source revision changed.',409,'RUN_MISMATCH')
    if(r.status!=='completed'){
      return {runId,state:row.state==='cancelling'?'cancelling':['queued','in_progress'].includes(r.status)?r.status:'waiting'}
    }
    if(r.conclusion==='success'){
      const list=await s.call(root+'runs/'+runId+'/artifacts?per_page=100')
      const files=list.artifacts?.filter(a=>a.name==='spark-apk-'+row.id&&a.workflow_run?.id===runId&&a.workflow_run.head_sha===row.commitSha)||[]
      if(!files.length && row.attempts<4)return {runId,state:'checking_artifact',details:'Waiting for the signed APK artifact.'}
      const [file]=files
      if(files.length!==1||file.expired||!/^sha256:[a-f0-9]{64}$/.test(file.digest||'')||
        !(file.size_in_bytes>0&&file.size_in_bytes<=apkLimit)||!(Date.parse(file.expires_at)>this.store.now())){
        return {state:'artifact_unavailable',runId,details:'Build finished. A unique, unexpired APK with a trusted SHA-256 digest was unavailable.'}
      }
      return {state:'success',runId,artifactId:positive(file.id),artifactDigest:file.digest,
        artifactBytes:file.size_in_bytes,expiry:Date.parse(file.expires_at)}
    }
    if(r.conclusion==='cancelled')return {state:'cancelled',runId}
    let details='GitHub Actions reported '+redact(String(r.conclusion||'an unsuccessful result')).slice(0,80)+'.'
    try{
      const archive=await s.call(root+'runs/'+runId+'/logs',{binary:'logs',limit:5000000})
      details=failureLog(archive)||details
    }catch{/* Keep the verified conclusion if job logs are restricted or expired. */}
    return {state:'failed',runId,details}
  }
  async poll(row){
    const lease=randomUUID()
    const now=this.store.now()
    const claim=this.db.prepare('UPDATE github_runs SET lease=?,leaseUntil=? WHERE id=? AND nextPoll<=? AND (leaseUntil IS NULL OR leaseUntil<=?)')
      .run(lease,now+180000,row.id,now,now)
    if(!claim.changes)return
    let result,delay=pollDelay
    try{
      if(now-row.atMs>maxWatch)result={state:'unconfirmed',details:'Monitoring window ended. Check the workflow in GitHub.'}
      else if(!await this.canPoll(row.uid))result={state:'unconfirmed',details:'Workspace access was revoked. Check the workflow in GitHub.'}
      else result=await this.observe(row)
    }catch(e){
      if(e.code==='RUN_MISMATCH')result={state:'unconfirmed',details:e.message}
      else {
        result={state:e.code==='GITHUB_AUTH'?'reconnect':row.state,
          details:e instanceof Fault?e.message:'Could not read the GitHub run. Retrying.'}
        delay=Math.max(e.delay||0,Math.min(retryInterval,15000*2**Math.min(row.attempts,4)))
      }
    }
    const finished=this.store.now()
    const next=inProgress.includes(result.state)?finished+delay:null
    const change=this.db.prepare('UPDATE github_runs SET state=?,updated=?,runId=coalesce(?,runId),details=?,artifactId=?,artifactDigest=?,artifactBytes=?,expiry=?,nextPoll=?,lease=NULL,leaseUntil=NULL,attempts=? WHERE id=? AND lease=?')
      .run(result.state,finished,result.runId??null,result.details??null,result.artifactId??null,result.artifactDigest??null,
        result.artifactBytes??null,result.expiry??null,next,result.state===row.state?row.attempts+1:0,row.id,lease)
    if(change.changes&&row.state!==result.state)this.vault.audit('service','github.build.'+result.state,row.id)
  }
  async pump(){
    const now=this.store.now()
    const rows=this.db.prepare('SELECT * FROM github_runs WHERE nextPoll<=? AND (leaseUntil IS NULL OR leaseUntil<=?) ORDER BY nextPoll LIMIT 3').all(now,now)
    await Promise.all(rows.map(row=>this.poll(row)))
  }
  async cancel(uid,requestId,confirm){
    check(confirm===true,'Confirm stopping the GitHub run.',403)
    const row=this.record(uid,requestId)
    check(row.runId&&inProgress.includes(row.state)&&row.state!=='cancelling','No running build to cancel.',409)
    const s=this.accounts.session(uid,row.githubId)
    await this.accounts.verify(s,row.full,row.repoId,true)
    const path=endpoint(row)+'runs/'+positive(row.runId)
    const current=await s.call(path)
    check(matches(current,row)&&current.status!=='completed','This build is no longer active.',409)
    await s.call(path+'/cancel',{method:'POST'})
    this.db.prepare("UPDATE github_runs SET state='cancelling',lease=NULL,leaseUntil=NULL,nextPoll=?,updated=? WHERE id=? AND nextPoll IS NOT NULL")
      .run(this.store.now()+10000,this.store.now(),row.id)
    this.vault.audit('user','github.cancel.requested',row.id)
    return describe(this.record(uid,row.id),this.store.now())
  }
  async apk(uid,requestId,signal) {
    const row=this.record(uid,requestId)
    check(describe(row,this.store.now()).download,'No signed APK available for this run.',409)
    const s=this.accounts.session(uid,row.githubId)
    await this.accounts.verify(s,row.full,row.repoId,true)
    const data=await s.call(endpoint(row)+'artifacts/'+positive(row.artifactId)+'/zip',{binary:'artifact',limit:apkLimit,signal})
    check(data.length===row.artifactBytes,'Artifact size changed.',502)
    return checkedApk(data,row.artifactDigest)
  }
}
