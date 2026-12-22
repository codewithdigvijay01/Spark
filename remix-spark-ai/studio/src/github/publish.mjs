import {randomUUID} from 'node:crypto'
import {readFileSync} from 'node:fs'
import {hash,check,id,Fault,validateFiles,terminal} from '../policy.mjs'
import {commitSha,repository,positive} from './transport.mjs'
import {importSources,fileHashes,checkTree,selectWrites} from './files.mjs'

export const workflowPath='.github/workflows/spark-android.yml'
const starter=readFileSync(new URL('../../starter/spark-android.json',import.meta.url))
export const workflow=readFileSync(new URL('./android-workflow.yml',import.meta.url),'utf8').replace('@@STARTER@@',starter.toString('base64'))
const workPaths=tree=>[...tree.keys()].filter(p=>/^\.github\/workflows\/[^/]+\.ya?ml$/i.test(p))
const encodeRef=ref=>ref.split('/').map(encodeURIComponent).join('/')
function revision(input){
  check(typeof input==='string'&&input.length>0&&input.length<200&&!input.includes('..')&&!input.startsWith('/'),'Invalid branch.')
  return input
}
async function branch(call,full,ref){
  const r=await call('/repos/'+full+'/git/ref/heads/'+encodeRef(revision(ref)))
  check(r.ref==='refs/heads/'+ref&&r.object?.type==='commit','GitHub branch changed.',409)
  return commitSha(r.object.sha)
}
async function treeFor(call,full,sha){
  const root='/repos/'+full+'/git/'
  const commit=await call(root+'commits/'+commitSha(sha))
  check(commit.sha===sha,'Repository changed.',409)
  const treeSha=commitSha(commit.tree?.sha)
  const details=await call(root+'trees/'+treeSha+'?recursive=1')
  check(details.sha===treeSha,'Tree does not match the approved commit.',409)
  return {treeSha,tree:checkTree(details)}
}
async function verifyWorkflow(call,full,sha,tree){
  check(workPaths(tree).length===1&&tree.get(workflowPath)?.mode==='100644','Use a clean Spark build repository with only its reviewed workflow.',409)
  const file=await call('/repos/'+full+'/contents/'+workflowPath+'?ref='+commitSha(sha))
  check(file.type==='file'&&file.encoding==='base64'&&Buffer.from(file.content,'base64').equals(Buffer.from(workflow)),
    'Workflow changed. Review it and use a new private build repository.',409)
}
const held=15*60000
export class Publishing {
  constructor({store,vault,accounts,runs}){
    Object.assign(this,{store,vault,accounts,runs,db:store.db})
    this.db.exec('CREATE TABLE IF NOT EXISTS github_links(uid TEXT,project TEXT,githubId INTEGER,repoId INTEGER,full TEXT,head TEXT,branch TEXT,managed INTEGER,base TEXT,updated INTEGER,PRIMARY KEY(uid,project));'+
      'CREATE TABLE IF NOT EXISTS github_pending(id TEXT PRIMARY KEY,uid TEXT,project TEXT,githubId INTEGER,status TEXT,expires INTEGER,digest TEXT,body TEXT,result TEXT);'+
      "CREATE UNIQUE INDEX IF NOT EXISTS github_publish_lease ON github_pending(uid,project) WHERE status='working';")
  }
  link(uid,project,githubId){
    return this.db.prepare('SELECT * FROM github_links WHERE uid=? AND project=? AND githubId=?').get(uid,id(project),githubId)
  }
  info(uid,project,githubId){
    const r=this.link(uid,project,githubId)
    if(!r)return null
    const {full,branch,head,managed,updated}=r
    return {full,branch,head,managed:!!managed,updated,url:'https://github.com/'+full+'/tree/'+head}
  }
  save(uid,project,session,repo,head,ref,managed,files) {
    this.db.prepare('INSERT OR REPLACE INTO github_links VALUES(?,?,?,?,?,?,?,?,?,?)')
      .run(uid,id(project),session.githubId,positive(repo.id),repository(repo.full_name),commitSha(head),revision(ref),
        managed?1:0,JSON.stringify(fileHashes(files)),this.store.now())
    return this.info(uid,project,session.githubId)
  }
  async import(uid,body){
    check(body.confirm===true,'Confirm importing the selected repository.',403)
    const s=this.accounts.session(uid)
    const repo=await this.accounts.verify(s,repository(body.full))
    check(typeof repo.default_branch==='string'&&repo.default_branch,'This repository has no files yet.',409)
    const full=repo.full_name
    const head=await branch(s.call,full,repo.default_branch)
    const {tree}=await treeFor(s.call,full,head)
    const {files,skipped}=await importSources(s.call,full,head,tree)
    check(Object.keys(files).length>0,'No shareable text files in this repository.',422)
    const projectId=randomUUID()
    const link=this.save(uid,projectId,s,repo,head,repo.default_branch,false,files)
    this.vault.audit('user','github.imported',projectId)
    return {name:repo.name,projectId,link,files,skipped}
  }
  files(uid,body){
    if(body.taskId){
      const t=this.store.get(id(body.taskId),uid)
      check(t.projectId===body.projectId&&terminal.has(t.status)&&body.expectedSeq===t.seq,
        'Stop the task and review the latest project files.',409)
      return validateFiles(t.files)
    }
    return validateFiles(body.files)
  }
  sweep(){
    const now=this.store.now()
    this.db.prepare("DELETE FROM github_pending WHERE status='pending' AND expires<=? OR status<>'working' AND expires<?").run(now,now-86400000)
    this.db.prepare("UPDATE github_pending SET status='interrupted',body='' WHERE status='working' AND expires<?").run(now-held)
  }
  async prepare(uid,body){
    this.sweep()
    const s=this.accounts.session(uid)
    const action=body.action,project=id(body.projectId)
    check(['create','push','build'].includes(action),'Unsupported GitHub action.')
    const buildAfter=body.buildAfter===true
    check(!(buildAfter&&action==='build'),'Only request a build once.')
    const files=this.files(uid,body)
    check(Object.keys(files).length>0,'Add at least one source file.')
    const approvalId=randomUUID()
    const branchName='spark/work-'+approvalId.slice(0,12)
    let full,repoId,base,ref,managed=false,changes=[],autoWorkflows=[]
    if(action==='create'){
      check(typeof body.name==='string'&&/^[A-Za-z0-9][\w.-]{0,69}$/.test(body.name)&&!body.name.includes('..')&&!body.name.endsWith('.'),
        'Choose a repository name with letters, numbers, hyphens, dots or underscores.')
      full=repository(s.login+'/'+body.name)
      managed=true
      changes=selectWrites(files,{},new Map())
    }else{
      const link=this.link(uid,project,s.githubId)
      check(link,'Import a GitHub repository or create one first.',409)
      full=link.full;repoId=link.repoId;base=link.head;ref=link.branch;managed=!!link.managed
      await this.accounts.verify(s,full,repoId,true)
      check(await branch(s.call,full,ref)===base,'Branch changed on GitHub. Reimport before publishing.',409)
      const {tree}=await treeFor(s.call,full,base)
      const known=JSON.parse(link.base)
      changes=selectWrites(files,known,tree)
      if(managed)await verifyWorkflow(s.call,full,base,tree)
      else autoWorkflows=workPaths(tree)
      if(action==='build'){
        check(!changes.length && Object.keys(known).length===Object.keys(files).length,'Publish the latest files before requesting an APK.',409)
      }else{
        check(changes.length>0,'No changed files to publish.',409)
        check(Object.keys(known).every(path=>Object.hasOwn(files,path)),'Remote file deletion is not permitted. Create a separate repository for a smaller snapshot.',409)
      }
    }
    if(action==='build'||buildAfter){
      check(managed,'Create a Spark-managed private repository for this APK build.',409)
      check(('settings.gradle.kts' in files||'settings.gradle' in files)&&('app/build.gradle.kts' in files||'app/build.gradle' in files),
        'This build requires a Gradle Android project with an app module.',409)
    }
    const payload={action,project,full,repoId,base,ref,managed,branchName,files,autoWorkflows,buildAfter,
      taskId:body.taskId,expectedSeq:body.expectedSeq,workflowHash:hash(workflow)}
    const text=JSON.stringify(payload)
    const digest=hash(text)
    const expires=this.store.now()+held
    const encrypted=this.vault.seal('approval:'+approvalId,text)
    this.store.transaction(()=>{
      this.db.prepare("DELETE FROM github_pending WHERE uid=? AND project=? AND status='pending'").run(uid,project)
      const n=this.db.prepare("SELECT COUNT(*) AS n FROM github_pending WHERE uid=? AND status='pending'").get(uid)
      check(n.n<6,'Finish or dismiss existing reviews first.',409)
      this.db.prepare("INSERT INTO github_pending VALUES(?,?,?,?,'pending',?,?,?,NULL)").run(approvalId,uid,project,s.githubId,expires,digest,encrypted)
      this.vault.audit('user','github.review.'+action,approvalId)
    })
    return {approvalId,action,digest,expires,full,buildAfter,sourceSha:base,branch:action==='build'?ref:branchName,
      files:changes.map(c=>c.path),autoWorkflows,workflow:action==='create'?workflow:undefined,workflowHash:managed?hash(workflow):undefined}
  }
  reject(uid,approvalId){
    check(this.db.prepare("DELETE FROM github_pending WHERE uid=? AND id=? AND status='pending'").run(uid,id(approvalId)).changes===1,'Review unavailable.',404)
    this.vault.audit('user','github.rejected',approvalId)
    return {ok:true}
  }
  async confirm(uid,body){
    const approvalId=id(body.approvalId)
    const {s,plan,done}=this.store.transaction(()=>{
      const row=this.db.prepare('SELECT * FROM github_pending WHERE id=? AND uid=?').get(approvalId,uid)
      check(row,'Review unavailable.',404)
      check(row.digest===body.digest&&body.confirm===true,'Confirm the exact GitHub action.',403)
      const s=this.accounts.session(uid,row.githubId)
      if(row.status==='done')return {done:JSON.parse(row.result)}
      check(row.status==='pending'&&row.expires>this.store.now(),'This action was already attempted or expired. Check GitHub before retrying.',409)
      const text=this.vault.open('approval:'+approvalId,row.body)
      const plan=JSON.parse(text)
      check(hash(text)===body.digest&&plan.workflowHash===hash(workflow),'Review the current files again.',409)
      if(plan.action==='build'||plan.buildAfter||plan.autoWorkflows.length)
        check(body.authorizeActions===true,'Confirm GitHub Actions usage and any applicable charges.',403)
      if(plan.taskId)this.files(uid,{taskId:plan.taskId,projectId:plan.project,expectedSeq:plan.expectedSeq})
      check(!this.db.prepare("SELECT 1 FROM github_pending WHERE uid=? AND project=? AND status='working'").get(uid,plan.project),'A GitHub request is already running.',409)
      this.db.prepare("UPDATE github_pending SET status='working',expires=? WHERE id=?").run(this.store.now()+held,approvalId)
      this.vault.audit('user','github.approved.'+plan.action,approvalId)
      return {s,plan}
    })
    if(done)return done
    try{
      const result=await this.apply(uid,s,plan,approvalId)
      this.db.prepare("UPDATE github_pending SET status='done',body='',result=? WHERE id=?").run(JSON.stringify(result),approvalId)
      this.vault.audit('user','github.completed.'+plan.action,approvalId)
      return result
    } catch(e) {
      this.db.prepare("UPDATE github_pending SET status='failed',body='' WHERE id=?").run(approvalId)
      this.vault.audit('user','github.failed.'+plan.action,approvalId)
      if(plan.action==='create')throw new Fault((e instanceof Fault?e.message:'Could not finish GitHub setup.')+' Check GitHub for a partially created private repository.',409)
      throw e
    }
  }
  async apply(uid,s,p,approvalId){
    const {full,action,project,files,branchName}=p
    let repo,head,known={}
    if(action==='create'){
      const created=await s.call('/user/repos',{method:'POST',body:{name:full.split('/')[1],private:true,auto_init:true}})
      check(created.full_name===full&&created.owner?.id===s.githubId&&created.private,'Unexpected repository response.',502)
      repo=await this.accounts.verify(s,full,positive(created.id),true)
      const setup=await s.call('/repos/'+full+'/contents/'+workflowPath,{method:'PUT',body:{
        message:'Configure reviewed manual Spark APK build',content:Buffer.from(workflow).toString('base64'),branch:repo.default_branch}})
      head=commitSha(setup.commit?.sha)
      known={'README.md':'generated by GitHub'}
    }else{
      const existing=this.link(uid,project,s.githubId)
      check(existing&&existing.repoId===p.repoId&&existing.head===p.base&&existing.branch===p.ref,'Workspace revision changed.',409)
      repo=await this.accounts.verify(s,full,p.repoId,true)
      head=await branch(s.call,full,p.ref)
      check(head===p.base,'GitHub branch changed. Review the current revision.',409)
      known=JSON.parse(existing.base)
    }
    const {tree,treeSha}=await treeFor(s.call,full,head)
    if(p.managed)await verifyWorkflow(s.call,full,head,tree)
    if(action==='build'){
      const run=await this.runs.dispatch(uid,s,p,approvalId)
      return {link:this.info(uid,project,s.githubId),run}
    }
    const changes=selectWrites(files,known,tree)
    check(changes.length>0,'No changed files to push.',409)
    const root='/repos/'+full+'/git/'
    const updated=await s.call(root+'trees',{method:'POST',body:{base_tree:treeSha,tree:changes}})
    const commit=await s.call(root+'commits',{method:'POST',body:{message:'Spark Studio · '+changes.length+' source files',
      tree:commitSha(updated.sha),parents:[head]}})
    const sha=commitSha(commit.sha)
    const ref='refs/heads/'+branchName
    const pushed=await s.call(root+'refs',{method:'POST',body:{ref,sha}})
    check(pushed.ref===ref&&pushed.object?.sha===sha,'Could not verify the published branch.',502)
    const link=this.save(uid,project,s,repo,sha,branchName,p.managed,files)
    if(!p.buildAfter)return {link}
    try{
      // Check the newly published commit against the reviewed workflow again.
      await this.accounts.verify(s,full,repo.id,true)
      check(await branch(s.call,full,branchName)===sha,'Published branch changed.',409)
      const {tree:publishedTree}=await treeFor(s.call,full,sha)
      await verifyWorkflow(s.call,full,sha,publishedTree)
      const run=await this.runs.dispatch(uid,s,{...p,repoId:repo.id,base:sha,ref:branchName},approvalId)
      return {link,run}
    }catch(e){
      this.vault.audit('service','github.build.unconfirmed',approvalId)
      return {link,warning:'Branch saved. Check Actions before starting another build. '+(e instanceof Fault?e.message:'Build could not be confirmed.')}
    }
  }
}
