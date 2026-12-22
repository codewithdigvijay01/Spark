import {test} from 'node:test'
import assert from 'node:assert/strict'
import {statSync,readFileSync,mkdtempSync,rmSync,chmodSync} from 'node:fs'
import {spawnSync} from 'node:child_process'
import {tmpdir} from 'node:os'
import {join} from 'node:path'
import {fileURLToPath} from 'node:url'
import {initialize} from '../ops/setup.mjs'
import {Store} from '../src/store.mjs'
import {Vault} from '../src/vault.mjs'
import {createGithub} from '../src/github/routes.mjs'
import {randomBytes} from 'node:crypto'

test('Single-host setup keeps independent protected files and never overwrites the vault on re-run',t=>{
  const base=mkdtempSync(join(tmpdir(),'spark-setup-'))
  t.after(()=>rmSync(base,{recursive:true,force:true}))
  const dir=join(base,'private')
  const origin='https://studio.example.org'
  for(const value of ['http://studio.example.org','https://studio.example.org/path','https://u@studio.example.org','https://studio.example.org/'])
    assert.throws(()=>initialize(dir,value))
  initialize(dir,origin,'spark-owner-policy')
  for(const file of ['console','vault','api.env','worker.env','state'])assert.equal(statSync(join(dir,file)).mode&0o077,0)
  const read=file=>readFileSync(join(dir,file),'utf8').trim()
  assert.throws(()=>initialize(dir,origin))
  const password=read('console'),master=read('vault')
  assert.notEqual(password,master)
  assert.match(master,/^[a-f0-9]{64}$/)
  assert.equal(read('worker.env').includes('console'),false)
  for(const file of ['api.env','worker.env']){
    assert.equal(read(file).split('\n').filter(line=>line.startsWith('SPARK_FIREBASE_PROJECT=')).join(), 'SPARK_FIREBASE_PROJECT=spark-owner-policy')
    assert.ok(!read(file).includes(password)&&!read(file).includes(master))
  }
  const database=new Store(join(dir,'state/studio.db'))
  const vault=new Vault(database,{master})
  const value=['sk','or','v1',randomBytes(32).toString('hex')].join('-')
  vault.replace('coding',value,0)
  vault.setInvite({uid:'fixture',enabled:true})
  database.close()
  const doctor=()=>spawnSync(process.execPath,['--env-file='+join(dir,'api.env'),'ops/doctor.mjs','api'],
    {cwd:fileURLToPath(new URL('..',import.meta.url)),encoding:'utf8',env:{PATH:process.env.PATH}})
  const report=doctor()
  assert.equal(report.status,0)
  assert.doesNotMatch(report.stdout,/SETUP|Coding provider requires/)
  for(const item of [password,master,value])assert.equal((report.stderr+report.stdout).includes(item),false)
  chmodSync(join(dir,'vault'),0o644)
  assert.equal(doctor().status,1)
})
test('Changing the GitHub App invalidates saved grants and pending device codes with optimistic locking',t=>{
  const db=new Store(':memory:')
  t.after(()=>db.close())
  const vault=new Vault(db,{master:randomBytes(32).toString('hex')})
  const gh=createGithub({store:db,vault})
  const update={clientId:'Iv.demo-app-2345',slug:'spark-ws',version:0,confirm:true}
  assert.equal(gh.ready(),false)
  assert.throws(()=>gh.configure({...update,clientId:'wrong-format'}))
  assert.throws(()=>gh.configure({...update,confirm:false}))
  gh.configure(update)
  assert.ok(gh.ready())
  assert.throws(()=>gh.configure(update),/changed/)
  assert.equal(gh.state('x').installation,'https://github.com/apps/spark-ws/installations/new')
  vault.put('github-token:x','test-value')
  db.db.prepare('INSERT INTO github_codes VALUES(?,?,?,?,?)').run('x',Date.now()+10000,5000,Date.now(),'opaque')
  gh.configure({clientId:'',slug:'',version:1,confirm:true})
  assert.equal(vault.get('github-token:x'),null)
  assert.equal(gh.state('x').pending,null)
  assert.equal(gh.ready(),false)
})
