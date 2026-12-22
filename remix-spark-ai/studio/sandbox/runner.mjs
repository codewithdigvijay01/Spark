// Invoked as the fixed entry point of a disposable networkless container. Never run
// project commands on the API or worker host. Only plain source files arrive on stdin.
import {mkdirSync,writeFileSync,readFileSync,existsSync,lstatSync,realpathSync} from 'node:fs'
import {dirname,resolve} from 'node:path'
import {spawn} from 'node:child_process'

if(process.cwd()!=='/work'||process.getuid()===0)throw Error('Invalid container')
// A host crash must not leave an orphaned, sleeping project process alive.
setTimeout(()=>process.exit(124),90000).unref()
const input=[]
for await (const chunk of process.stdin)input.push(chunk)
const {files,action,width}=JSON.parse(Buffer.concat(input))
for(const [path,text] of Object.entries(files)){
  if(!resolve(path).startsWith('/work/')||path.split('/').includes('..'))throw Error('Invalid file')
  mkdirSync(dirname(path),{recursive:true})
  writeFileSync(path,text,{flag:'wx'})
}
const paths=Object.keys(files)
const pkg=files['package.json']?JSON.parse(files['package.json']):{}
const android=paths.some(p=>/^settings\.gradle(\.kts)?$/.test(p))
const hasPython=paths.some(p=>p.endsWith('.py'))
const web=existsSync('index.html')
const js=paths.filter(p=>/\.[cm]?js$/.test(p))
async function run(program,args,output='inherit'){
  if(output==='inherit')console.log('$',program,...args)
  const child=spawn(program,args,{stdio:['ignore',output,output],shell:false})
  await new Promise((ok,fail)=>{
    child.on('error',fail)
    child.on('exit',(code,signal)=>{
      if(signal || code!==0)process.exit(code>0 && code!==77 ? code : 1)
      ok()
    })
  })
}
function skip(message) {
  console.log(message)
  process.exit(77)
}
function artifact(path,limit){
  if(!existsSync(path)||!lstatSync(path).isFile()||realpathSync(path)!==resolve(path)||lstatSync(path).size>limit)throw Error('Missing or oversized artifact')
  process.stdout.write(readFileSync(path))
}
if(action==='capture_preview'){
  if(!web||!existsSync('/usr/bin/chromium'))skip('Static index.html and a Chromium worker are required')
  await run('/usr/bin/chromium',['--no-sandbox','--headless','--disable-gpu','--disable-dev-shm-usage','--disable-background-networking',
    '--user-data-dir=/tmp/chrome','--hide-scrollbars','--virtual-time-budget=2000','--window-size='+width+',844',
    '--screenshot=/tmp/page.png','file:///work/index.html'],'ignore')
  artifact('/tmp/page.png',2500000)
} else if(android) {
  if(!existsSync('/opt/gradle/bin/gradle'))skip('Android SDK and offline Gradle image required')
  const task={run_build:'assembleDebug',run_tests:'testDebugUnitTest',run_lint:'lintDebug'}[action]
  if(!task)throw Error('Invalid Gradle task')
  await run('/opt/gradle/bin/gradle',['--offline','--no-daemon','--max-workers=2','--console=plain',task])
  if(action==='run_tests') {
    const passed=gradleTestCount()
    if(passed!==null)console.log('SPARK_TEST_RESULTS',passed)
  }
} else {
  const script={run_build:'build',run_tests:'test',run_lint:'lint'}[action]
  if(!script)throw Error('Invalid check')
  if(pkg.scripts?.[script]){
    await run('npm',['--offline','--ignore-scripts','run',script])
  } else if(action==='run_tests') {
    if(paths.some(p=>/(?:^|\/)(?:test\/.*|[^/]*[.-](?:spec|test))\.[cm]?js$/.test(p))) {
      await run('node',['--test','--test-concurrency=1'])
    } else if(hasPython && paths.some(p=>/(?:^|\/)test[^/]*\.py$/.test(p))) {
      await run('python3',['-m','unittest','discover','-v'])
    } else skip('No supported automated tests found')
  } else if(action==='run_lint') {
    skip('No lint script configured')
  } else if(hasPython) {
    await run('python3',['-m','compileall','-q','.'])
  } else if(web||js.length) {
    if(paths.some(p=>/\.(?:tsx?|jsx)$/.test(p)))skip('TypeScript or JSX requires a configured build')
    for(const file of js)await run('node',['--check','./'+file])
    if(web){
      if(!files['index.html'].trim())throw Error('Empty index.html')
      for(const m of files['index.html'].matchAll(/<(?:script|link|img)\b[^>]*?\b(?:src|href)=["']([^"']+)["']/gi)){
        if(/^(?:#|https?:|\/\/|data:)/.test(m[1]))continue
        const path=m[1].replace(/^\//,'').split(/[?#]/)[0]
        if(!existsSync(path))throw Error('Missing linked file '+path)
      }
    }
    console.log('Static validation complete:',js.length,'JavaScript files, index.html:',web)
  } else skip('No supported build target found')
}
