import {createTwoFilesPatch} from 'diff'
import {check,hash,safePath,string,validateFiles,integer,redact,publicText} from './policy.mjs'

const categories=[
  ['test',/(?:\/|^)(?:test|tests|__tests__)\/|[.-](?:test|spec)\.|Test\.kt$/i],
  ['build',/(?:gradle|package\.json|makefile|tsconfig|requirements|pom\.xml|Dockerfile)/i],
  ['docs',/\.(?:md|rst|txt)$/i],
  ['database',/schema|migration|database|\.sql$|@Entity\b/i],
  ['navigation',/navgraph|navigation|NavHost|router|route[s]?\./i],
  ['api',/openapi|swagger|@(?:GET|POST|PUT)|\.route\(|endpoint/i],
  ['ui',/@Composable|\.(?:tsx|jsx|html|css|vue|svelte)$|Screen\.kt/i]
]
export function indexRepository(files,previous={}) {
  const entries={}
  let changed=0
  for(const [name,source] of Object.entries(files)){
    const digest=hash(source)
    if(previous[name]?.hash===digest){entries[name]=previous[name];continue}
    changed++
    const sample=source.slice(0,120000)
    const symbols=Array.from(sample.matchAll(/\b(?:class|interface|fun|function|def|object|enum|struct|type|const|export default)\s+([\w$]+)/g),m=>m[1]).slice(0,120)
    const dependencies=Array.from(sample.matchAll(/(?:\bfrom\s+|\bimport\s+|require\(\s*|implementation\(\s*)["']?([\w@.:/-]+)/g),m=>m[1]).slice(0,80)
    const kinds=categories.filter(([,r])=>r.test(name)||r.test(sample)).map(([label])=>label)
    entries[name]={hash:digest,chars:source.length,symbols,dependencies,kinds}
  }
  return {entries,changed}
}
export function diff(before,after) {
  const result=[]
  for(const path of new Set([...Object.keys(before),...Object.keys(after)])){
    if(before[path]===after[path])continue
    const patch=createTwoFilesPatch(path,path,before[path]??'',after[path]??'','','',{context:3,timeout:200})
    const lines=patch?.split('\n').slice(4)??[]
    result.push({path,kind:!(path in before)?'added':!(path in after)?'deleted':'modified',
      added:lines.filter(x=>x.startsWith('+')).length,removed:lines.filter(x=>x.startsWith('-')).length,
      incomplete:!patch||patch.length>24000,
      patch:patch?.slice(0,24000)??'Diff too large. Inspect the file.'})
  }
  return result
}

export function retrieve(index,files,query,owned=[],budget=16000) {
  const terms=new Set(query.toLowerCase().split(/[^\p{L}\p{N}_]+/u).filter(s=>s.length>=3).slice(0,64))
  const priority=new Set(owned)
  const rank=Object.entries(index).map(([path,entry])=>{
    const haystack=[path,...entry.symbols,...entry.dependencies,...entry.kinds].join(' ').toLowerCase()
    let score=priority.has(path)?1000:entry.kinds.includes('build')?2:0
    for(const term of terms)if(haystack.includes(term))score+=4
    if(/^(index.html|README.md|src\/main\.)/i.test(path))score+=3
    return {path,score}
  }).sort((a,b)=>b.score-a.score||a.path.localeCompare(b.path))
  const context=[]
  for(const {path} of rank.slice(0,32)) {
    if(budget<=0)break
    const source=files[path]
    if(typeof source!=='string')continue
    const text=source.slice(0,Math.min(priority.has(path)?9000:2700,budget))
    context.push({path,text,truncated:source.length>text.length,symbols:index[path].symbols.slice(0,18)})
    budget-=text.length+path.length+250
  }
  return {manifest:rank.slice(0,160).map(x=>x.path),files:context}
}

export const readTools=['list_files','read_file','search_code','inspect_symbols','inspect_diff','inspect_logs','search_documentation']
export function inspect(tool,args,t,original) {
  check(readTools.includes(tool),'Unknown inspection')
  const paths=Object.keys(t.files)
  if(tool==='list_files')return paths.filter(x=>x.startsWith(string(args.prefix??'',120,true))).sort().slice(integer(args.offset??0,0,1500), (args.offset??0)+100)
  if(tool==='inspect_logs')return t.checks.map(c=>({action:c.action,exit:c.exit,output:redact(c.output).slice(-2000)}))
  if(tool==='read_file'||tool==='inspect_symbols'||tool==='inspect_diff'){
    const path=safePath(args.path)
    check(Object.hasOwn(t.files,path),'File unavailable',404)
    if(tool==='inspect_symbols')return t.index[path]??{}
    const start=integer(args.offset??0,0,320000)
    if(tool==='read_file')return t.files[path].slice(start,start+8000)
    return (diff({[path]:original[path]??''},{[path]:t.files[path]})[0]?.patch??'').slice(start,start+8000)
  }
  const q=string(args.query,120).toLowerCase()
  const hits=[]
  for(const path of paths) {
    if(tool==='search_documentation'&&!t.index[path]?.kinds.includes('docs'))continue
    const lines=t.files[path].split('\n')
    for(let i=0;i<lines.length;++i){
      if(lines[i].toLowerCase().includes(q))hits.push({path,line:i+1,text:lines[i].slice(0,240)})
      if(hits.length===24)return hits
    }
  }
  return hits
}

// Strict single-occurrence patches avoid guessing on truncated, stale or ambiguous context.
export function applyChanges(files,changes,owned) {
  check(Array.isArray(changes)&&changes.length>0&&changes.length<=24,'Empty or oversized patch')
  const next={...files}
  for(const edit of changes) {
    const path=safePath(edit.path)
    check(owned.includes(path),'Edit outside the assigned file scope',403,'SCOPE')
    const value=publicText(edit.content,100000,true)
    if(edit.tool==='create_file'){
      check(!Object.hasOwn(next,path),'File already exists')
      next[path]=value
    } else {
      check(edit.tool==='apply_patch'&&Object.hasOwn(next,path),'Invalid edit tool or missing file')
      const find=string(edit.find,50000)
      const offset=next[path].indexOf(find)
      check(offset>=0 && offset===next[path].lastIndexOf(find),'Patch context missing or ambiguous',409,'STALE_PATCH')
      check(find!==value,'Patch has no effect')
      next[path]=next[path].slice(0,offset)+value+next[path].slice(offset+find.length)
      check(next[path].trim().length>0,'Deleting a file requires manual confirmation')
    }
  }
  validateFiles(next)
  return next
}

export function graph(raw,max) {
  check(Array.isArray(raw)&&raw.length>0&&raw.length<=max,'Invalid subtask count')
  const done=new Set(),owners=new Map()
  return raw.map((item,i)=>{
    const key='s'+(i+1)
    check(Array.isArray(item.paths)&&item.paths.length&&item.paths.length<=20,'Missing file ownership')
    const paths=[...new Set(item.paths.map(safePath))]
    check(Array.isArray(item.depends)&&item.depends.every(dep=>done.has(dep)),'Invalid dependency order')
    const depends=new Set(item.depends)
    for(const path of paths){
      if(owners.has(path))depends.add(owners.get(path))
      owners.set(path,key)
    }
    done.add(key)
    return {key,paths,depends:[...depends],title:publicText(item.title,160),role:publicText(item.role,80),
      acceptance:publicText(item.acceptance,1600),weight:integer(item.weight,1,10),status:'pending'}
  })
}

export function readyBatch(steps,max) {
  const done=new Set(steps.filter(x=>x.status==='done').map(x=>x.key))
  return steps.filter(x=>x.status!=='done'&&x.depends.every(id=>done.has(id))).slice(0,max)
}
