import {createCipheriv,createDecipheriv,randomBytes,timingSafeEqual} from 'node:crypto'
import {openSync,readFileSync,fstatSync,closeSync,constants} from 'node:fs'
import {join} from 'node:path'
import {Fault,check,hash,integer,primaries,reviewer,chatModel} from './policy.mjs'

export function readPrivateFile(variable,name) {
  const dir=process.env.CREDENTIALS_DIRECTORY
  const path=process.env[variable] || (dir ? join(dir,name) : null)
  if(!path)return null
  let fd
  try {
    fd=openSync(path,constants.O_RDONLY|constants.O_NOFOLLOW|constants.O_NONBLOCK)
    const st=fstatSync(fd)
    check(st.isFile() && (st.mode&0o077)===0 && st.size<=512 &&
      (typeof process.geteuid!=='function'||st.uid===process.geteuid()),'Invalid credential file protection',500)
    return readFileSync(fd,'utf8').trim()
  }catch(e){
    if(!process.env[variable] && e.code==='ENOENT')return null
    throw new Fault('Cannot use the protected '+name+' file.',500,'SETUP')
  }finally{if(fd!==undefined)closeSync(fd)}
}

const scopes=['coding','chat']
const models=[...primaries.keys(),reviewer,chatModel]
export const equal=(a,b)=>typeof a==='string'&&typeof b==='string'&&timingSafeEqual(Buffer.from(hash(a)),Buffer.from(hash(b)))

/** Owner-only master key is supplied by the host. Each encrypted value is bound to
 * a specific record. Never store the master, API keys or GitHub tokens in task JSON. */
export class Vault {
  #key
  #seed
  constructor(store,{master,initial={},settings={}}={}) {
    this.store=store
    this.db=store.db
    if(master){
      check(/^[a-fA-F0-9]{64}$/.test(master),'Use a 32-byte vault key encoded as hex.',500)
      this.#key=Buffer.from(master,'hex')
    }
    this.#seed=initial
    this.defaults={accepting:true,parallel:2,repairs:3,rpm:8,disabled:[],...settings}
    this.db.exec('CREATE TABLE IF NOT EXISTS studio_secrets(name TEXT PRIMARY KEY,body TEXT NOT NULL,updated INTEGER,revision INTEGER);'+
      'CREATE TABLE IF NOT EXISTS studio_settings(id TEXT PRIMARY KEY,value TEXT NOT NULL);'+
      'CREATE TABLE IF NOT EXISTS studio_audit(atMs INTEGER,actor TEXT,action TEXT,subject TEXT);'+
      'CREATE TABLE IF NOT EXISTS studio_invites(id TEXT PRIMARY KEY,enabled INTEGER NOT NULL);')
    if(master){
      const sentry=this.db.prepare("SELECT body FROM studio_secrets WHERE name='vault:check'").get()
      if(!sentry)this.put('vault:check','Spark Studio 3')
      else check(this.open('vault:check',sentry.body)==='Spark Studio 3','Wrong vault key.',500)
    }
  }
  get enabled(){return !!this.#key}
  seal(name,value){
    check(this.enabled,'Set up encrypted storage on this host.',503,'SETUP')
    const iv=randomBytes(12)
    const cipher=createCipheriv('aes-256-gcm',this.#key,iv)
    cipher.setAAD(Buffer.from('spark-v1:'+name))
    const ciphertext=Buffer.concat([cipher.update(value,'utf8'),cipher.final()])
    return Buffer.concat([iv,cipher.getAuthTag(),ciphertext]).toString('base64')
  }
  open(name,body){
    try{
      const bytes=Buffer.from(body,'base64')
      const reader=createDecipheriv('aes-256-gcm',this.#key,bytes.subarray(0,12))
      reader.setAAD(Buffer.from('spark-v1:'+name))
      reader.setAuthTag(bytes.subarray(12,28))
      return Buffer.concat([reader.update(bytes.subarray(28)),reader.final()]).toString('utf8')
    } catch { throw new Fault('Unable to unlock protected credentials.',503,'SETUP') }
  }
  put(name,value){
    this.db.prepare('INSERT INTO studio_secrets VALUES(?,?,?,1) ON CONFLICT(name) DO UPDATE SET body=excluded.body, updated=excluded.updated,revision=revision+1')
      .run(name,this.seal(name,value),this.store.now())
  }
  get(name){
    const row=this.db.prepare('SELECT body FROM studio_secrets WHERE name=?').get(name)
    return row?this.open(name,row.body):null
  }
  remove(name){this.db.prepare('DELETE FROM studio_secrets WHERE name=?').run(name)}
  credential(scope){
    check(scopes.includes(scope),'Unknown key scope')
    return this.get('provider:'+scope)??this.#seed[scope]??''
  }
  inventory(){
    return scopes.map(scope=>{
      const row=this.db.prepare('SELECT revision,updated FROM studio_secrets WHERE name=?').get('provider:'+scope)
      return {scope,configured:!!this.credential(scope),source:row?'vault':this.#seed[scope]?'host':'empty',
        updated:row?.updated??null,revision:row?.revision??0}
    })
  }
  replace(scope,value,revision){
    check(scopes.includes(scope)&&typeof value==='string','Unknown key scope')
    check(value===''||/^sk-or-v1-[A-Za-z0-9_-]{32,200}$/.test(value),'Check the OpenRouter key format.')
    return this.store.transaction(()=>{
      const slot=this.inventory().find(k=>k.scope===scope)
      check(revision===slot.revision,'Credential changed. Refresh and retry.',409)
      if(value)check(!equal(value,this.credential(scope==='coding'?'chat':'coding')),'Chat and coding require separate keys.',409)
      // Empty encrypted value deliberately overrides a host credential until explicitly replaced.
      this.put('provider:'+scope,value)
      this.audit('operator',value?'credential.updated':'credential.disabled',scope)
    })
  }
  policy(){
    const json=this.db.prepare("SELECT value FROM studio_settings WHERE id='agent_policy'").get()?.value
    return json?JSON.parse(json):{...this.defaults,version:0}
  }
  setPolicy(body){
    check(typeof body.accepting==='boolean'&&Array.isArray(body.disabled)&&body.disabled.every(x=>models.includes(x)),'Invalid agent policy.')
    return this.store.transaction(()=>{
      const current=this.policy()
      check(body.version===current.version,'Settings changed. Refresh before saving.',409)
      const next={accepting:body.accepting,disabled:[...new Set(body.disabled)],
        parallel:integer(body.parallel,1,4,'concurrency'),rpm:integer(body.rpm,1,30,'request limit'),
        repairs:integer(body.repairs,1,5,'repair budget'),version:current.version+1}
      this.db.prepare("INSERT OR REPLACE INTO studio_settings VALUES('agent_policy',?)").run(JSON.stringify(next))
      this.audit('operator','policy.updated','revision '+next.version)
      return next
    })
  }
  userRef(uid){return hash('spark-operator-user:'+uid)}
  invited(uid,initial) {
    const row=this.db.prepare('SELECT enabled FROM studio_invites WHERE id=?').get(this.userRef(uid))
    return row?!!row.enabled:initial.has(uid)
  }
  setInvite({uid,enabled}){
    check(typeof uid==='string' && /^[\w-]{1,128}$/.test(uid)&&typeof enabled==='boolean','Enter the Firebase UID.')
    const id=this.userRef(uid)
    this.db.prepare('INSERT OR REPLACE INTO studio_invites VALUES(?,?)').run(id,enabled?1:0)
    this.audit('operator',enabled?'access.granted':'access.revoked',id.slice(0,10))
  }
  audit(actor,action,subject){
    this.db.prepare('INSERT INTO studio_audit VALUES(?,?,?,?)').run(this.store.now(),actor,action,subject)
  }
}
