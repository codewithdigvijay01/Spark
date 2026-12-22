import {test} from 'node:test'
import assert from 'node:assert/strict'
import {mkdtempSync, mkdirSync, writeFileSync, symlinkSync, rmSync} from 'node:fs'
import {tmpdir} from 'node:os'
import {join} from 'node:path'
import {gradleTestCount} from '../sandbox/gradle-reports.mjs'
import {countPassingTests} from '../src/gate.mjs'

test('Gradle counts executed cases across modules and ignores symlinks, source XML and skipped cases',t=>{
  const root=mkdtempSync(join(tmpdir(),'studio-gradle-'))
  t.after(()=>rmSync(root,{recursive:true,force:true}))
  function report(module,tests,skipped,errors=0){
    const folder=join(root,module,'build/test-results/testDebugUnitTest')
    mkdirSync(folder,{recursive:true})
    const file=join(folder,'TEST-Suite.xml')
    writeFileSync(file,'<?xml version="1.0"?>\n<testsuite name="Suite" tests="'+tests+'" skipped="'+skipped+'" failures="0" errors="'+errors+'"></testsuite>')
    return file
  }
  const file=report('app',6,2)
  report('account/core',4,4)
  report('lib',3,0)
  symlinkSync(file,join(root,'app/build/test-results/testDebugUnitTest/TEST-Fake.xml'))
  symlinkSync(join(root,'app'),join(root,'shadow'))
  writeFileSync(join(root,'TEST-Source.xml'),'invalid')
  assert.equal(gradleTestCount(root),7)
  report('problem',1,0,1)
  assert.equal(gradleTestCount(root),null)
  report('problem',1,3)
  assert.equal(gradleTestCount(root),null)
})

test('Unittest and Gradle reports with no executed passing tests cannot verify a project',()=>{
  assert.equal(countPassingTests('Ran 4 tests in 0.001s\n\nOK (skipped=3, expected failures=1)\n'),0)
  assert.equal(countPassingTests('Ran 1 test in 0.001s\n\nOK'),1)
  assert.equal(countPassingTests('SPARK_TEST_RESULTS 9\nBUILD SUCCESSFUL\nSPARK_TEST_RESULTS 0\n'),0)
  assert.equal(countPassingTests('SPARK_TEST_RESULTS 3\n'),3)
  assert.equal(countPassingTests('BUILD SUCCESSFUL'),null)
})
