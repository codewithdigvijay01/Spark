import {unzipSync} from 'fflate'
import {createHash} from 'node:crypto'
import {check,hash,redact,validateFiles,safePath,Fault} from '../policy.mjs'
import {commitSha} from './transport.mjs'

const decoder=new TextDecoder('utf-8',{fatal:true})
const excluded=/\.(?:png|jpe?g|gif|bmp|webp|avif|ico|pdf|ttf|otf|woff2?|mp[34]|avi|mov|dex|aab|dll|tgz|tar|gz|bz2|xz|wasm|db3|eot|pack|apk|bin|dat)$/i
function extract(archive,max,count,include){
  let total=0,n=0
  const seen=new Set()
  try {
    const result=unzipSync(new Uint8Array(archive),{filter:entry=>{
      check(++n<=count,'Too many archive entries.',413)
      if(entry.name.endsWith('/')||!include(entry.name,entry.originalSize))return false
      check(!seen.has(entry.name)&&entry.name!=='__proto__','Duplicate archive entry.',422)
      seen.add(entry.name)
      total+=entry.originalSize
      check(total<=max,'Expanded archive exceeds the allowed size.',413)
      return true
    }})
    check(Object.values(result).reduce((n,b)=>n+b.length,0)===total,'Invalid archive size.',422)
    return result
  } catch(e) {
    if(e instanceof Fault)throw e
    throw new Fault('Could not open the GitHub archive.',422)
  }
}
export function checkTree(tree){
  check(tree.truncated===false&&Array.isArray(tree.tree)&&tree.tree.length<=12000,'The repository tree is incomplete or too large.',413)
  const files=new Map()
  for(const item of tree.tree) {
    check(item&&typeof item.path==='string'&&!files.has(item.path),'Invalid repository tree.',422)
    files.set(item.path,item)
  }
  return files
}
function sourcePath(path) {
  try{return !excluded.test(path)&&safePath(path)===path}
  catch{return false}
}
export async function importSources(call,full,sha,tree){
  const allowed=new Map()
  let count=0,total=0,archiveSize=0
  for(const [path,item] of tree) {
    if(item.type!=='blob')continue
    count++
    archiveSize+=item.size||0
    if(!['100644','100755'].includes(item.mode)||!sourcePath(path)||item.size>320000)continue
    commitSha(item.sha)
    allowed.set(path,item)
    total+=item.size
  }
  check(archiveSize<48*1024*1024 && total<=6*1024*1024 && allowed.size<=1500,'Import a smaller repository or use a reviewed source ZIP.',413)
  if(!count)return {files:{},skipped:0}
  const archive=await call('/repos/'+full+'/zipball/'+sha,{binary:'source',limit:24*1024*1024})
  const relative=name=>name.slice(name.indexOf('/')+1)
  let root=null
  const result=extract(archive,6*1024*1024,14000,(name,size)=>{
    const prefix=name.split('/')[0]
    if(!prefix || prefix==='..'||!name.includes('/'))return false
    root??=prefix
    if(root!==prefix)return false
    return allowed.get(relative(name))?.size===size
  })
  const files={}
  for(const [name,bytes] of Object.entries(result)){
    const path=relative(name)
    // Exclude export substitutions. Only the exact reviewed Git blob may enter a workspace.
    const oid=createHash('sha1').update('blob '+bytes.length+'\0').update(bytes).digest('hex')
    if(allowed.get(path)?.sha!==oid)continue
    let text
    try {text=decoder.decode(bytes)} catch{continue}
    if(text.includes('\u0000')||text.startsWith('version https://git-lfs.github.com/spec/v1'))continue
    const normalized=text.replace(/\r\n/g,'\n')
    if(redact(normalized)!==normalized)continue
    files[path]=normalized
  }
  return {files:validateFiles(files),skipped:count-Object.keys(files).length}
}
export const fileHashes=files=>Object.fromEntries(Object.entries(files).map(([path,content])=>[path,hash(content)]))
export function selectWrites(files,known,tree) {
  const changes=[]
  const lower=new Map([...tree.keys()].map(p=>[p.toLowerCase(),p]))
  for(const [path,content] of Object.entries(files)){
    if(known[path]===hash(content))continue
    const previous=tree.get(path)
    const parts=path.split('/')
    for(let i=1;i<=parts.length;i++){
      const segment=parts.slice(0,i).join('/')
      const key=lower.get(segment.toLowerCase())
      check(!key||key===segment,'A path differs from GitHub only by case.',409)
      if(key&&i<parts.length)check(tree.get(key).type==='tree','A folder overlaps a GitHub file.',409)
    }
    check(!previous||Object.hasOwn(known,path)&&previous.type==='blob'&&['100644','100755'].includes(previous.mode),
      'A destination file was excluded during import. Use a new repository or rename it.',409)
    changes.push({path,mode:previous?.mode||'100644',type:'blob',content})
  }
  check(changes.length<=1500,'Too many changed files.',413)
  return changes
}
export function checkedApk(bytes,expected) {
  check(typeof expected==='string'&&expected.startsWith('sha256:')&&expected==='sha256:'+hash(bytes),
    'GitHub artifact digest could not be verified.',502,'ARTIFACT')
  const files=extract(bytes,108*1024*1024,4,name=>name==='spark-debug.apk')
  const file=files['spark-debug.apk']
  check(file&&file.length>100&&file[0]===80&&file[1]===75,'The build did not return an APK.',422)
  const parts=extract(file,4000000,30000,name=>name==='AndroidManifest.xml')
  check(parts['AndroidManifest.xml']?.length>0,'APK manifest missing.',422)
  return Buffer.from(file)
}
export function failureLog(archive){
  const files=extract(archive,4500000,220,name=>/\.txt$/.test(name)&&!name.includes('..'))
  const lines=Object.values(files).flatMap(b=>Buffer.from(b).toString('utf8').split(/\r?\n/))
  const important=lines.filter(s=>/\b(error|failed|failure|exception|unresolved reference|could not|missing|warning)\b|(?:^|\s)e:\s/i.test(s))
  return redact((important.length?important:lines).slice(-60).map(l=>l.slice(0,320)).join('\n')).slice(-9000)
}
