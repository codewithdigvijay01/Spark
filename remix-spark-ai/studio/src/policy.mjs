import {createHash} from 'node:crypto'
import {PNG} from 'pngjs'

export const primaries = new Map([
  ['z-ai/glm-5.3:free', 'GLM 5.3 Free'],
  ['recursive/flint-v1.1:free', 'Recursive Flint 1.1 Free'],
  ['nvidia/nemotron-3-ultra-550b-a55b:free', 'NVIDIA Nemotron 3 Ultra Free']
])
export const reviewer = 'meta/muse-ember-1.1'
export const chatModel = 'google/gemini-2.5-flash-lite'
export const limits = {
  quick: {minutes: 15, tokens: 36000, nodes: 2},
  standard: {minutes: 60, tokens: 120000, nodes: 8},
  deep: {minutes: 120, tokens: 260000, nodes: 16},
  autonomous: {minutes: 240, tokens: 480000, nodes: 36}
}
export const terminal = new Set(['verified','warnings','partial','blocked','failed','cancelled'])
export class Fault extends Error {
  constructor(message, status=400, code='INVALID_REQUEST', delay=0) {
    super(message)
    Object.assign(this, {status, code, delay})
  }
}
export function check(ok, message, status, code) {
  if (!ok) throw new Fault(message, status, code)
}
export const hash = text => createHash('sha256').update(text).digest('hex')
export function integer(value, min, max, name='value') {
  check(Number.isSafeInteger(value) && value >= min && value <= max, 'Invalid '+name)
  return value
}
export function id(name) {
  check(typeof name==='string' && /^[a-zA-Z0-9_-]{1,96}$/.test(name) &&
    !Object.hasOwn(Object.prototype,name), 'Invalid identifier')
  return name
}
export function string(value, max=8000, empty=false) {
  check(typeof value==='string' && (empty || value.trim()) && value.length<=max &&
    !value.includes('\0'), 'Invalid or oversized text')
  return value
}

// All files use a portable relative namespace. No links, hidden credentials, devices or
// output folders are accepted, even when the path came from a model or a checkpoint.
export function safePath(input) {
  string(input, 240)
  check(redact(input)===input,'Remove private information from the path.',422,'SENSITIVE_DATA')
  const parts=input.split('/')
  check(parts.length<=25 && parts.every(p=>/^[\w.@+()\[\] -]{1,100}$/.test(p) &&
    !p.startsWith(' ') && !/[ .]$/.test(p) && !Object.hasOwn(Object.prototype,p) &&
    !/^(?:con|prn|aux|nul|com\d|lpt\d)(?:\.|$)/i.test(p) &&
    (!p.startsWith('.') || ['.gitignore','.editorconfig'].includes(p)) &&
    !/^(?:node_modules|vendor|dist|target|build|__pycache__|coverage|local\.properties|gradle\.properties|google-services\.json|GoogleService-Info\.plist|id_(?:dsa|ecdsa|rsa|ed25519)(?:\.pub)?|kubeconfig|keystore\.properties|users\.json)$/i.test(p) &&
    !/(?:credential|service[-_]?account|secrets?|password|private[-_]?key|auth[-_]?token|\.env(?:\.|$)|\.(?:pem|der|crt|key|jks|keystore|pfx|p12|sqlite|db|log|csv|tsv|zip|jar|apk|bin|class|so|exe|bat|cmd)$)/i.test(p)), 'Unsafe or sensitive project path')
  return input
}
const patterns = [
  /-----BEGIN [^-]*PRIVATE KEY-----[\s\S]*?(?:-----END [^-]*PRIVATE KEY-----|$)/gi,
  /(?:\bsk-(?:or-v1-|proj-)?|AIza|gh[pousr]_|github_pat_|xox[baprs]-|ya29\.|AKIA|ASIA|sk_live_|rk_live_|glpat-|npm_)[a-zA-Z0-9_\-.]{12,}/g,
  /(?:^|[\s"'=])(?:ssh-rsa|ssh-ed25519)\s+\S+/gi,
  /(?:cookie|set-cookie|proxy-authorization)\s*:\s*[^\n\r]{4,}/gi,
  /(?:[?&](?:token|access_token|key|signature|password|client_secret)=)[^&#\s]{5,}/gi,
  /(?:Bearer\s+|eyJ[A-Za-z0-9_-]{5,}\.)(?:[\w._+\-/=]){8,}/gi,
  /(?:password|passphrase|api[_-]?key|client[_-]?secret|private[_-]?key|access[_-]?token|refresh[_-]?token|authorization|secret|credential)["']?\s*[:=]\s*["'`][^"'\n`]{4,}/gi,
  /(?:password|api[_-]?key|secret|token)\s*=\s*[a-zA-Z0-9_\-.]{12,}/gi,
  /[\w.+-]{1,80}@[\w.-]{1,250}\.[a-z]{2,24}/gi,
  /(?:https?|mongodb(?:\+srv)?|postgres(?:ql)?|mysql):\/\/[^\s/]+:[^\s/]+@/gi,
  /\+\d[\d ()-]{8,15}\d\b/g
]
export function redact(value) {
  let result=String(value ?? '').replace(/\x1b\[[\d;]*[A-Za-z]/g,'').replace(/[\u0000-\u0008\u000b-\u001f\u007f]/g,'')
  for (const pattern of patterns) result=result.replace(pattern,'[redacted]')
  return result
}
export function publicText(value, max, empty=false) {
  string(value,max,empty)
  check(redact(value)===value.replace(/\r\n/g,'\n'),'Remove credentials, personal data or control characters before sharing.',422,'SENSITIVE_DATA')
  return value.replace(/\r\n/g,'\n')
}
export function validateFiles(files) {
  check(files && typeof files==='object' && !Array.isArray(files),'Expected a file map')
  const names=Object.keys(files)
  check(names.length<=1500, 'Repository exceeds 1500 files',413)
  let bytes=0
  const seen=new Set()
  for(const name of names) {
    safePath(name)
    const folded=name.toLowerCase()
    check(!seen.has(folded),'Duplicate path')
    seen.add(folded)
    const content=publicText(files[name],320000,true)
    files[name]=content
    bytes+=Buffer.byteLength(content)
    check(bytes<=6*1024*1024,'Repository exceeds 6 MiB',413)
  }
  for(const path of seen) {
    const parts=path.split('/')
    while(parts.length>1) {
      parts.pop()
      check(!seen.has(parts.join('/')),'File conflicts with directory')
    }
  }
  return files
}
export function screenshot(value) {
  if (!value) return null
  check(typeof value==='string' && value.length<1800000 && /^[A-Za-z0-9+/]+=*$/.test(value),'Invalid reference image')
  const bytes=Buffer.from(value,'base64')
  check(bytes.length>=33 && bytes.subarray(0,8).toString('hex')==='89504e470d0a1a0a' &&
    bytes.readUInt32BE(16)<=1600 && bytes.readUInt32BE(20)<=1600,'Only resized PNG reference images are supported')
  check(bytes.readUInt32BE(16)>0 && bytes.readUInt32BE(20)>0 && bytes[24]===8 && bytes[28]===0,'Invalid screenshot dimensions')
  try {
    // Verify the decoded pixels and drop text chunks, location data and trailing bytes.
    let cursor=8,finished=false
    const parts=[bytes.subarray(0,8)]
    while(cursor+12<=bytes.length && parts.length<=2048){
      const length=bytes.readUInt32BE(cursor)
      const tag=bytes.toString('ascii',cursor+4,cursor+8)
      const end=cursor+length+12
      check(end<=bytes.length,'Invalid image block',422)
      if(cursor===8)check(tag==='IHDR'&&length===13,'Missing image header',422)
      else check(tag!=='IHDR','Duplicate image header',422)
      if(['IHDR','IDAT','PLTE','tRNS','IEND'].includes(tag))parts.push(bytes.subarray(cursor,end))
      cursor=end
      if(tag==='IEND'){finished=true;break}
    }
    check(finished,'Incomplete image',422)
    const decoded=PNG.sync.read(Buffer.concat(parts))
    const clean=PNG.sync.write({width:decoded.width,height:decoded.height,data:decoded.data})
    check(clean.length<1350000,'Resize the reference image.',413)
    return clean.toString('base64')
  } catch(e) {
    if(e instanceof Fault)throw e
    throw new Fault('Could not read the reference image.',422)
  }
}
export function intake(body) {
  const depth=body.depth
  check(Object.hasOwn(limits,depth),'Select a valid build depth')
  check(primaries.has(body.modelId),'Unsupported coding model')
  check(body.shareApproved===true,'Review the files and confirm sharing with the selected models.',403)
  check(body.qaEnabled===undefined||typeof body.qaEnabled==='boolean','Choose whether to request independent review')
  check(body.qaEnabled!==false||!body.reference,'Remove the reference image or enable visual QA',409)
  const limit=limits[depth]
  const minutes=integer(body.minutes??limit.minutes,1,limit.minutes,'execution window')
  const tokens=integer(body.tokens??limit.tokens,2000,limit.tokens,'token budget')
  const files=validateFiles(body.files??{})
  const parent=body.parentTaskId==null?{}:{parentTaskId:id(body.parentTaskId),parentSeq:integer(body.parentSeq,1,Number.MAX_SAFE_INTEGER)}
  // Omission retains the legacy reviewed task contract and request digest.
  return {...parent,...(body.qaEnabled===false?{qaEnabled:false}:{}),projectId:id(body.projectId), name:publicText(body.name,100),
    prompt:publicText(body.prompt,16000), modelId:body.modelId,depth,minutes,tokens,
    rules:publicText(body.rules??'',4000,true),reference:screenshot(body.reference),files}
}
