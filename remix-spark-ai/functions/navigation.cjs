'use strict'
// Shared by Firebase Functions and the Studio API/worker. The mobile client cannot
// write either authorization document. A pin is a preference, never an entitlement.
const catalog = ['chat','projects','code','hub','settings','schedule','plugins','customize','images','research','share']
const safe = ['chat','hub','settings']
const defaultPolicy = Object.freeze({
  schema: 1, revision: 0, available: catalog, defaults: ['chat','projects','code','hub'], audiences: {}
})
const isMap = x => !!x && typeof x === 'object' && !Array.isArray(x)
const slug = x => typeof x === 'string' && /^[a-z0-9_-]{1,40}$/.test(x)
const list = (x,max,test) => Array.isArray(x) && x.length <= max && x.every(test) && new Set(x).size === x.length
function validPolicy(p){
  return isMap(p) && p.schema === 1 && Number.isSafeInteger(p.revision) && p.revision >= 0 &&
    list(p.available, catalog.length, id => catalog.includes(id)) && safe.every(id => p.available.includes(id)) &&
    list(p.defaults,5,id => p.available.includes(id)) && p.defaults.length > 0 &&
    isMap(p.audiences) && Object.entries(p.audiences).every(([id,groups]) =>
      catalog.includes(id) && !safe.includes(id) && list(groups,32,slug))
}
function validAccess(a){
  return isMap(a) && a.schema === 1 && slug(a.cohort) &&
    list(a.denied,catalog.length,id => catalog.includes(id) && !safe.includes(id))
}
function allowed(id,policy,access){
  if (safe.includes(id)) return true
  if (!catalog.includes(id)) return false
  const p = policy === undefined ? defaultPolicy : policy
  const a = access === undefined ? {schema:1,cohort:'public',denied:[]} : access
  if (!validPolicy(p) || !validAccess(a) || !p.available.includes(id) || a.denied.includes(id)) return false
  return !Object.hasOwn(p.audiences,id) || p.audiences[id].includes(a.cohort)
}
async function eligible(db,uid,id){
  if (typeof uid !== 'string' || !uid || uid.length > 128 || uid.includes('/')) return false
  const policy = db.collection('spark_config').doc('navigation')
  const access = db.collection('spark_access').doc(uid)
  // Read together on each privileged operation. Never trust a previously cached
  // client document or a cohort supplied in an HTTP body.
  const [p,a] = await db.getAll(policy,access)
  return allowed(id,p.exists ? p.data() : undefined,a.exists ? a.data() : undefined)
}
module.exports = {catalog,defaultPolicy,validPolicy,validAccess,allowed,eligible}
