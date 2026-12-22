// Only results from the sandbox runner count towards verification. Model statements
// and terminal lines embedded in the repository are not accepted as stage outcomes.
export function countPassingTests(text) {
  if(typeof text!=='string')return null
  const plain=text.replace(/\x1b\[[\d;]*[a-zA-Z]/g,'')
  const gradle=/^SPARK_TEST_RESULTS\s+(\d+)\s*$/m.exec(plain.trim().split('\n').at(-1))
  if(gradle)return Number(gradle[1])
  const python=/^Ran (\d+) tests? in [\d.]+s\s+OK\b(?: \(([^)]*)\))?/m.exec(plain)
  if(python){
    const skipped=Number(/skipped=(\d+)/.exec(python[2])?.[1]??0)
    const expected=Number(/expected failures=(\d+)/.exec(python[2])?.[1]??0)
    return Math.max(0,Number(python[1])-skipped-expected)
  }
  const patterns=[
    /^(?:ℹ|#)\s*pass\s+(\d+)\s*$/m,                       // node:test
    /(?:^|\s)(\d+) passed\b(?:,\s*\d+ \w+)*\s*(?:\(|in\b|=|$)/im,
  ]
  for(const pattern of patterns){
    const match=pattern.exec(plain)
    if(match&&Number.isSafeInteger(Number(match[1])))return Number(match[1])
  }
  return null
}

export function evaluateGate(t,changes,qa) {
  const check=name=>t.checks.find(c=>c.action===name)
  const ok=name=>check(name)?.exit===0 && !check(name).skipped
  const verifiedChecks=ok('run_tests')?countPassingTests(check('run_tests').output):null
  const ui=Object.hasOwn(t.files,'index.html')||changes.some(c=>
    /(?:\.tsx|\.jsx|\.css|\.html|\.vue|\.svelte|\.swift|\.dart|Screen\.kt|Activity\.kt)$/.test(c.path)||
    Object.hasOwn(t.files,c.path)&&/@Composable\b/.test(t.files[c.path]))
  const tests=ok('run_tests') && verifiedChecks>0
  const built=ok('run_build')
  const lint=ok('run_lint')
  const visual=!!t.visual?.after && !!qa?.visualSummary
  const findings=qa?.findings?.length??0
  const complete=t.steps.length>0&&t.steps.every(s=>s.status==='done')
  const evidence={changedFiles:changes.length,complete,built,tests,verifiedChecks,lint,ui,visual,
    reviewerAccepted:qa?.accepted===true,findings,reviewedDiff:!!qa&&changes.every(c=>!c.incomplete)&&
      changes.map(d=>d.patch).join('\n').length<=22000}
  const pending=[]
  if(!complete)pending.push('Unfinished planned work')
  if(!changes.length)pending.push('No file changes')
  if(!built)pending.push('Build unavailable or failed')
  if(!tests)pending.push('No confirmed passing test run')
  if(!lint)pending.push('Lint unavailable or failed')
  if(ui&&!visual)pending.push('Visual review unavailable')
  if(findings)pending.push('Open QA findings')
  const optedOut=t.qaEnabled===false&&!qa
  if(optedOut)pending.push('Independent review was off')
  else if(!qa?.accepted)pending.push('QA acceptance missing')
  if(qa&&!evidence.reviewedDiff)pending.push('QA reviewed a partial diff')
  const status=!complete||!tests||!built||!changes.length||(!optedOut&&!qa?.accepted)?'partial':pending.length?'warnings':'verified'
  return {status,...evidence,pending}
}
