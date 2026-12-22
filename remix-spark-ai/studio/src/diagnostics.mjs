import {hash,redact} from './policy.mjs'

// The runner's messages are evidence, not instructions. Retain line numbers in
// reports but normalize durations, addresses and changing assertion values for retry IDs.
export function fingerprint(action,detail) {
  return hash(action+' '+redact(detail)
    .replace(/\b(?:\d+(?:\.\d+)?(?:ms|s)?|[0-9a-f]{12,})\b/gi,'#')
    .replace(/\s+/g,' ').trim().slice(0,3000)).slice(0,20)
}

function location(text,files) {
  const path = /(?:file:\/\/)?(?:\/work\/)?([\w@./()+\[\] -]+\.[a-z0-9]{1,8})(?::(\d+)(?::(\d+))?|["'], line (\d+))/ig
  for(const match of text.matchAll(path)) {
    const raw=match[1].trim()
    const name=Object.hasOwn(files,raw)?raw:raw.replace(/^(?:at\s+)?(?:.*\(|\.\/|.*\/work\/)/,'')
    if(Object.hasOwn(files,name))return {file:name,line:Number(match[2]??match[4]),column:Number(match[3]??0)}
  }
  return {file:'',line:0,column:0}
}

export function diagnostics(result,files) {
  if(result.skipped)return []
  const lines=redact(result.output).split('\n').map(x=>x.trim()).filter(Boolean).slice(-600)
  const reports=new Map()
  const failed=result.exit!==0
  const add=(line,severity,details)=>{
    const where=location(details,files)
    const id=fingerprint(result.action+' '+where.file,line)
    if(!reports.has(id)){
      reports.set(id,{id,severity,tool:result.action,exit:result.exit,...where,
        message:line.slice(0,450),evidence:details.slice(0,1200)})
    }
  }
  for(let i=0;i<lines.length && reports.size<12;i++){
    const line=lines[i]
    const warning=/^(?:w:|warning:)|\bwarning\b/i.test(line)
    if(!warning&&!/^(?:e:|✖|not ok|fail:)|(?:\w*error\b|error:|failed to|could not resolve|exception\b|ERESOLVE|FAILURE:)/i.test(line))continue
    if(/^(?:ℹ|#)\s*(?:fail|pass|tests?|skipped)/i.test(line))continue
    add(line,warning?'warning':'error',lines.slice(Math.max(0,i-2),i+6).join('\n'))
  }
  if(failed&&![...reports.values()].some(e=>e.severity==='error')){
    add(result.action+' exited with '+result.exit,'error',lines.slice(-6).join('\n'))
  }
  return [...reports.values()]
}
