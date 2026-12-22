import {zipSync,strToU8} from 'fflate'
import {hash,validateFiles} from './policy.mjs'

// A fixed ZIP timestamp and stable order make an export independently verifiable
// after reconnect, restart, or restoration to the same revision.
export function sourceArchive(files) {
  validateFiles(files)
  const entries=Object.fromEntries(Object.keys(files).sort().map(name=>[name,strToU8(files[name])]))
  return zipSync(entries,{level:1,mtime:new Date(2000,0,1,0,0,0)})
}
export function artifactSummary(files,preview) {
  const summary=(name,data)=>({name,bytes:data.byteLength,sha256:hash(data)})
  return [
    summary('spark-project.zip',sourceArchive(files)),
    ...(preview?[summary('preview.png',Buffer.from(preview,'base64'))]:[])
  ]
}
