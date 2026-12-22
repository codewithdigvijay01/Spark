import {randomUUID} from 'node:crypto'
import {check, hash, validateFiles} from './policy.mjs'
import {diff} from './repository.mjs'

// The host decides which changes need more than ordinary scoped ownership.
// Never let a generated summary stand in for the exact patch to be authorized.
const checks=/(?:^|\/)(?:__tests__|tests?|androidTest|testFixtures)\/|(?:\.test|\.spec|Test|Tests)\.[\w]+$|(?:^|\/)test_[^/]*\.py$/i
const config=/(?:^|\/)(?:package(?:-lock)?\.json|yarn\.lock|pnpm-lock\.yaml|pyproject\.toml|requirements[^/]*\.txt|.*\.gradle(?:\.kts)?|gradle\.lockfile|libs\.versions\.toml|pom\.xml|Dockerfile[^/]*|Makefile|firestore\.rules|AndroidManifest\.xml|[^/]*\.(?:sh|ps1|bash))$/i
const infrastructure=/(?:^|\/)(?:firebase\.json|firestore\.indexes\.json|storage\.rules|database\.rules\.json|network_security_config\.xml|Info\.plist|[^/]*\.entitlements|(?:docker-)?compose(?:\.[\w-]+)?\.ya?ml|Jenkinsfile|Procfile|vercel\.json|netlify\.toml|app\.ya?ml|[^/]*\.(?:tf|tfvars|service)|gradlew|gradle-wrapper\.properties|setup\.py|setup\.cfg|Pipfile(?:\.lock)?|Gemfile(?:\.lock)?|Cargo\.(?:toml|lock)|go\.(?:mod|sum)|composer\.(?:json|lock)|bun\.lock|npm-shrinkwrap\.json|tsconfig(?:\.[\w-]+)?\.json|(?:webpack|vite|rollup|eslint|vitest|jest)\.config\.[cm]?[jt]s)$/i

export function protectedReason(before, file, change) {
  const path=change.path
  if(change.kind==='deleted') return 'File deletion'
  if(change.kind==='modified' && checks.test(path))return 'Changes an existing test'
  if(config.test(path)||infrastructure.test(path))return 'Changes build, dependency or permission settings'
  if(change.kind==='modified' && before.length>=200 && (
    file.trim().length < before.trim().length*0.6 ||
    change.removed>=40 && change.removed>=before.split('\n').length/2
  ))return 'Replaces or removes a large part of a file'
  return null
}

export function prepareEdits(t,files,progress) {
  const changes=diff(t.files,files)
  check(changes.length>0,'Patch does not change the project',409,'STALE_PATCH')
  const reasons=changes.flatMap(c=>{
    const reason=protectedReason(t.files[c.path],files[c.path],c)
    return reason?[{path:c.path,reason}]:[]
  })
  if(!reasons.length)return null
  const patch=changes.map(x=>x.patch).join('\n')
  check(!changes.some(x=>x.incomplete) && patch.length<=48000,
    'The protected patch is too large to review. Split it into smaller edits.',409,'SCOPE')
  const staged={taskId:t.taskId,stage:t.stage,base:hash(JSON.stringify(t.files)),progress,
    replacements:Object.fromEntries(changes.map(c=>[c.path,files[c.path]]))}
  const digest=hash(JSON.stringify(staged))
  return {pendingChange:{staged,digest,approved:false},approval:{
    id:randomUUID(),kind:'protected_edit',digest,patch,reasons,files:changes.length
  }}
}

export function confirmEdits(t,digest) {
  const pending=t.pendingChange
  check(pending && t.approval.kind==='protected_edit' && pending.digest===digest &&
    digest===t.approval.digest && digest===hash(JSON.stringify(pending.staged)),
    'Review the current patch before approval.',409)
  pending.approved=true
}

export function approvedEdits(t) {
  const {staged,digest,approved}=t.pendingChange
  check(approved && digest===hash(JSON.stringify(staged)) && staged.taskId===t.taskId &&
    staged.stage===t.stage && staged.base===hash(JSON.stringify(t.files)),
    'Approved changes do not match this workspace revision.',409,'SCOPE')
  const files=validateFiles({...t.files,...staged.replacements})
  return {files,progress:staged.progress}
}
