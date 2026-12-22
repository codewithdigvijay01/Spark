import {test} from 'node:test'
import assert from 'node:assert/strict'
import {unzipSync} from 'fflate'
import {Store} from '../src/store.mjs'
import {hash,intake,primaries} from '../src/policy.mjs'
import {sourceArchive,artifactSummary} from '../src/artifacts.mjs'
import {diagnostics} from '../src/diagnostics.mjs'

test('Archive is deterministic across restarts and order, and cannot export unsafe files',()=>{
  const files={'src/demo.js':'console.log(1)','index.html':'<p>Hello</p>'}
  const one=sourceArchive(files)
  const two=sourceArchive(Object.fromEntries(Object.entries(files).reverse()))
  assert.equal(hash(one),hash(two))
  assert.equal(artifactSummary(files)[0].sha256,hash(one))
  assert.equal(Buffer.from(unzipSync(one)['index.html']).toString(),files['index.html'])
  assert.throws(()=>sourceArchive({'../escapes.txt':'no'}))
  assert.throws(()=>sourceArchive({'.env':'private'}))
})

test('A checkpoint restores compressed and legacy text rows without data loss',()=>{
  const db=new Store(':memory:')
  const files={'Main.kt':'val x = 1\n'.repeat(1200)}
  const task=db.create('test','request',intake({depth:'quick',projectId:'proj',name:'Sample',prompt:'Edit a constant',
    modelId:[...primaries.keys()][0],files,shareApproved:true}))
  const snap=db.snapshot(task.taskId,'test',task.baseline)
  assert.deepEqual(snap.files,files)
  const size=db.db.prepare('SELECT length(body) AS n FROM checkpoints WHERE id=?').get(task.baseline).n
  assert.ok(size<1200)
  db.db.prepare('UPDATE checkpoints SET body=? WHERE id=?').run(JSON.stringify(snap),task.baseline)
  assert.deepEqual(db.snapshot(task.taskId,'test',task.baseline),snap)
  assert.throws(()=>db.snapshot(task.taskId,'outsider',task.baseline))
  db.close()
})

test('Diagnostics identify real lines only inside the project and suppress personal data',()=>{
  const files={'src/Main.kt':'fun main() {}','app.py':'print(1)'}
  const result={action:'run_build',exit:1,output:'e: file:///work/src/Main.kt:41:2 Unresolved reference: View\nowner@example.invalid'}
  const [error]=diagnostics(result,files)
  assert.equal(error.file,'src/Main.kt')
  assert.equal(error.line,41)
  assert.equal(error.column,2)
  assert.equal(error.severity,'error')
  assert.ok(!error.evidence.includes('@'))
  const python=diagnostics({action:'run_tests',exit:1,output:'File "/work/app.py", line 3\nValueError: input'},files)
  assert.equal(python[0].file,'app.py')
  assert.equal(python[0].line,3)
  assert.equal(diagnostics({...result,skipped:true},files).length,0)
  assert.equal(diagnostics({...result,output:'strange exit'},files)[0].exit,1)
  assert.equal(diagnostics({...result,output:'e: file:///root/config.js:9:1 not found'},files)[0].file,'')
})
