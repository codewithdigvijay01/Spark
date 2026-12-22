import {runContainer} from '../src/sandbox.mjs'
import assert from 'node:assert/strict'
const image='node:24-bookworm-slim'
const files={'index.html':'<script src="main.js"></script>','main.js':'const value = 1','test/main.test.js':`
const assert=require('node:assert/strict')
const fs=require('node:fs')
assert.equal(process.getuid(),1000)
assert.equal(process.env.OPENROUTER_CODING_KEY,undefined)
assert.equal(fs.existsSync('/workspace'),false)
assert.equal(fs.existsSync('/var/run/docker.sock'),false)
assert.throws(()=>fs.writeFileSync('/etc/forbidden','x'))
assert.deepEqual(Object.keys(require('node:os').networkInterfaces()),['lo'])
console.log('container isolation checks passed')
`}
for(const action of ['run_build','run_tests','run_lint','capture_preview']) {
  const r=await runContainer({files,action,image,onLog:console.log})
  console.log(action,r.exit)
  assert.equal(r.exit,action==='run_lint'||action==='capture_preview'?77:0)
}
const fail=await runContainer({files:{'broken.js':'let broken = ;'},action:'run_build',image})
assert.notEqual(fail.exit,0)
assert.match(fail.output,/SyntaxError/)
console.log('Actual syntax failure detected')
