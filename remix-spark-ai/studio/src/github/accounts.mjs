import {check,Fault} from '../policy.mjs'
import {positive,repository,repoPattern} from './transport.mjs'

export class Accounts {
  constructor({vault,store,clientId,slug,transport}) {
    Object.assign(this,{vault,store,hostClient:clientId,hostSlug:slug,transport,db:store.db})
    this.db.exec('CREATE TABLE IF NOT EXISTS github_accounts(uid TEXT PRIMARY KEY,githubId INTEGER UNIQUE,login TEXT,expiry INTEGER);'+
      'CREATE TABLE IF NOT EXISTS github_codes(uid TEXT PRIMARY KEY,expires INTEGER,intervalMs INTEGER,nextPoll INTEGER,body TEXT);')
  }
  settings(){
    const row=this.db.prepare("SELECT value FROM studio_settings WHERE id='github_app'").get()
    return row?JSON.parse(row.value):{clientId:/^Iv[.a-zA-Z0-9_-]{8,90}$/.test(this.hostClient||'')?this.hostClient:'',
      slug:/^[a-zA-Z0-9-]{1,60}$/.test(this.hostSlug||'')?this.hostSlug:'',version:0}
  }
  get clientId(){return this.settings().clientId}
  get slug(){return this.settings().slug}
  configure({clientId,slug,version,confirm}){
    check(this.vault.enabled,'Enable the encrypted vault before configuring GitHub.',503)
    check(confirm===true&&typeof clientId==='string'&&typeof slug==='string'&&(
      (!clientId&&!slug)||(/^Iv[.a-zA-Z0-9_-]{8,90}$/.test(clientId)&&/^[a-zA-Z0-9-]{1,60}$/.test(slug))
    ),'Enter the public GitHub App client ID and its slug.')
    this.store.transaction(()=>{
      const current=this.settings()
      check(current.version===version,'GitHub App changed. Refresh before saving.',409)
      if(current.clientId===clientId&&current.slug===slug)return
      check(!this.db.prepare("SELECT 1 FROM github_pending WHERE status='working'").get(),
        'A GitHub operation is in progress. Try again shortly.',409)
      this.db.prepare("INSERT OR REPLACE INTO studio_settings VALUES('github_app',?)").run(JSON.stringify({clientId,slug,version:version+1}))
      // Old device codes and grants are tied to the previous GitHub App.
      this.db.exec("DELETE FROM github_codes; DELETE FROM github_accounts; DELETE FROM studio_secrets WHERE name LIKE 'github-token:%'; DELETE FROM github_pending WHERE status='pending';")
      this.vault.audit('operator',clientId?'github.configured':'github.disabled','revision '+(version+1))
    })
  }
  ready(){
    return this.vault.enabled && typeof this.clientId==='string'&&/^Iv[.a-zA-Z0-9_-]{8,90}$/.test(this.clientId)
  }
  state(uid){
    const row=this.db.prepare('SELECT login,expiry FROM github_accounts WHERE uid=?').get(uid)
    const active=!!row&&row.expiry>this.store.now()
    const pending=this.db.prepare('SELECT expires,nextPoll FROM github_codes WHERE uid=?').get(uid)
    return {configured:this.ready(),connected:this.ready()&&active,login:active?row.login:null,expiry:row?.expiry,
      pending:pending?.expires>this.store.now()?pending:null,
      installation:/^[a-zA-Z0-9-]{1,60}$/.test(this.slug||'')?'https://github.com/apps/'+this.slug+'/installations/new':null}
  }
  async begin(uid){
    check(this.ready(),'The operator must enable a GitHub App with device flow and encrypted credentials.',503,'SETUP')
    const {clientId,version}=this.settings()
    const data=await this.transport.device('device/code',{client_id:clientId})
    check(version===this.settings().version,'GitHub App changed. Start again.',409)
    const url=new URL(data.verification_uri)
    check(url.href==='https://github.com/login/device'&&/^[A-Z0-9]{4}-[A-Z0-9]{4}$/.test(data.user_code)&&
      typeof data.device_code==='string' && data.device_code.length>=16 && data.device_code.length<=256 &&
      Number.isSafeInteger(data.expires_in)&&data.expires_in>0,'GitHub device authorization is unavailable.',502)
    const intervalMs=Math.min(60000,Math.max(5000,Number(data.interval||5)*1000))
    const expires=this.store.now()+Math.min(data.expires_in,900)*1000
    const nextPoll=this.store.now()+intervalMs
    this.db.prepare('INSERT OR REPLACE INTO github_codes VALUES(?,?,?,?,?)')
      .run(uid,expires,intervalMs,nextPoll,this.vault.seal('github-code:'+uid,data.device_code))
    return {verificationUrl:url.href,code:data.user_code,expires,nextPoll}
  }
  async poll(uid){
    check(this.ready(),'GitHub connection unavailable.',503)
    const now=this.store.now()
    const row=this.db.prepare('SELECT * FROM github_codes WHERE uid=?').get(uid)
    if(!row&&this.state(uid).connected)return this.state(uid)
    check(row&&row.expires>now,'Request a new GitHub code.',409)
    if(row.nextPoll>now)return this.state(uid)
    const reserve=this.db.prepare('UPDATE github_codes SET nextPoll=? WHERE uid=? AND body=? AND nextPoll<=?')
      .run(now+row.intervalMs,uid,row.body,now)
    if(!reserve.changes)return this.state(uid)
    const data=await this.transport.device('oauth/access_token',{client_id:this.clientId,
      device_code:this.vault.open('github-code:'+uid,row.body),grant_type:'urn:ietf:params:oauth:grant-type:device_code'})
    if(data.error==='authorization_pending')return this.state(uid)
    if(data.error==='slow_down'){
      this.db.prepare('UPDATE github_codes SET intervalMs=intervalMs+5000,nextPoll=nextPoll+5000 WHERE uid=? AND body=?').run(uid,row.body)
      return this.state(uid)
    }
    if(data.error||typeof data.access_token!=='string'||data.access_token.length<20){
      this.db.prepare('DELETE FROM github_codes WHERE uid=? AND body=?').run(uid,row.body)
      throw new Fault('GitHub approval was declined or expired. Request a new code.',409)
    }
    const user=await this.transport.request(data.access_token,'/user')
    positive(user.id)
    check(/^[A-Za-z0-9-]{1,39}$/.test(user.login),'GitHub user unavailable.',502)
    const ttl=Math.min(Number(data.expires_in||28800),28800)
    check(Number.isFinite(ttl)&&ttl>60,'GitHub session too short.',409)
    this.store.transaction(()=>{
      check(this.db.prepare('DELETE FROM github_codes WHERE uid=? AND body=? AND expires>?').run(uid,row.body,this.store.now()).changes===1,
        'This connection request has expired.',409)
      const conflict=this.db.prepare('SELECT uid FROM github_accounts WHERE githubId=? AND uid<>?').get(user.id,uid)
      check(!conflict,'This GitHub account is already linked to another Spark user.',409)
      this.vault.put('github-token:'+uid,data.access_token)
      this.db.prepare('INSERT OR REPLACE INTO github_accounts VALUES(?,?,?,?)').run(uid,user.id,user.login,now+ttl*1000)
      this.vault.audit('user','github.connected',this.vault.userRef(uid).slice(0,10))
    })
    return this.state(uid)
  }
  disconnect(uid){
    this.store.transaction(()=>{
      this.vault.remove('github-token:'+uid)
      this.db.prepare('DELETE FROM github_accounts WHERE uid=?').run(uid)
      this.db.prepare('DELETE FROM github_codes WHERE uid=?').run(uid)
      this.vault.audit('user','github.disconnected',this.vault.userRef(uid).slice(0,10))
    })
    return this.state(uid)
  }
  session(uid,expectedId){
    const account=this.db.prepare('SELECT githubId,login,expiry FROM github_accounts WHERE uid=?').get(uid)
    check(this.ready()&&account&&account.expiry>this.store.now()&&(!expectedId||expectedId===account.githubId),
      'Connect the GitHub account for this workspace.',409,'GITHUB_AUTH')
    const call=async(path,options)=>{
      const valid=this.db.prepare('SELECT 1 FROM github_accounts WHERE uid=? AND githubId=? AND expiry>?').get(uid,account.githubId,this.store.now())
      check(valid,'Reconnect your GitHub account.',409,'GITHUB_AUTH')
      const token=this.vault.get('github-token:'+uid)
      try{return await this.transport.request(token,path,options)}
      catch(error){
        if(error.code==='GITHUB_AUTH')
          this.db.prepare('UPDATE github_accounts SET expiry=0 WHERE uid=? AND githubId=?').run(uid,account.githubId)
        throw error
      }
    }
    return {...account,call}
  }
  async list(uid,page){
    const {call,githubId}=this.session(uid)
    const rows=await call('/user/repos?affiliation=owner&sort=updated&per_page=30&page='+page)
    check(Array.isArray(rows),'No GitHub repository list.',502)
    const repositories=rows.filter(r=>r.owner?.id===githubId&&!r.archived&&!r.disabled&&repoPattern.test(r.full_name)&&
      !r.full_name.includes('..')&&!r.full_name.endsWith('.git')&&!r.full_name.endsWith('.'))
      .map(r=>({name:repository(r.full_name),private:!!r.private,branch:r.default_branch,writable:!!r.permissions?.push}))
    return {repositories,more:rows.length===30}
  }
  async verify(session,full,repoId,write=false) {
    const repo=await session.call('/repos/'+repository(full))
    check(repo.owner?.id===session.githubId&&repo.full_name?.toLowerCase()===full.toLowerCase()&&(!repoId||repo.id===repoId),
      'Use a repository owned by this GitHub account.',403)
    check(!repo.archived&&!repo.disabled,'This repository is unavailable.',409)
    if(write)check(repo.private===true&&repo.permissions?.push===true,'Spark writes only to private repositories with explicit push access.',403)
    positive(repo.id)
    return repo
  }
}
