const { test } = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const { readFileSync } = require('node:fs');
// From the extracted project root, run node --test /path/to/isolated-functions.test.cjs.
// Firebase Admin, HTTP, storage and Cloud Functions registration are all local stubs.
// These are focused behavior checks. They do not exercise deployed services or the Android client.
const code = readFileSync('functions/index.js', 'utf8');
function setup(){
  const sent = [], store = new Map();
  const auth = { verifyIdToken: async () => ({ uid: 'demo-user' }) };
  const db = {
    getAll(...refs){ return Promise.all(refs.map(ref=>ref.get())); },
    collection: name => doc(name),
    collectionGroup(name){ this.group = name; return this; },
    where(){ return this; }, limit(){ return this; },
    async get(){ const docs = this.due || []; return { docs, empty: !docs.length }; },
    async runTransaction(operations){ await operations({ set: (ref, data) => ref.set(data), update: (ref, data) => ref.set(data, { merge: true }) }); }
  };
  function doc(path, parent) {
    return {
      id: path.split('/').at(-1), parent, path,
      doc(name){ return doc(path+'/'+name, this); },
      collection(name){ return doc(path+'/'+name, this); },
      get(){ return { exists: store.has(path), data: () => store.get(path) }; },
      set(data, opts){ store.set(path, { ...(opts?.merge ? store.get(path) : {}), ...data }); },
      delete(){ store.delete(path); }
    };
  }
  const modules = {
    'node:crypto': require('node:crypto'),
    './navigation.cjs': require('../navigation.cjs'),
    'firebase-admin/app': { initializeApp: () => ({}) },
    'firebase-admin/auth': { getAuth: () => auth },
    'firebase-admin/firestore': { getFirestore: () => db, FieldValue: {serverTimestamp: () => 123}},
    'firebase-functions/v2/https': { onRequest: (_, fn) => fn },
    'firebase-functions/v2/scheduler': { onSchedule: (_, fn) => fn },
    'firebase-functions/v2': { setGlobalOptions: () => {} }
  };
  const ctx = {
    require: name => { assert(name in modules); return modules[name]; },
    exports: {}, process: { env: {TOKEN_ENCRYPTION_KEY:'dummy-key', GOOGLE_OAUTH_CLIENT_SECRET:'dummy-secret'} },
    AbortController, Buffer, URLSearchParams, setTimeout, clearTimeout,
    fetch: async (url,opts) => { sent.push(url); throw Error('no network'); },
    dbStub: db, store, sent
  };
  vm.runInNewContext(code, ctx, {filename:'functions/index.js'});
  ctx.invoke = async function(name,body,authorization='Bearer demo'){
    const res = { status(n){this.code=n;return this;},json(obj){this.jsonBody=obj;}};
    await ctx.exports[name]({method:'POST',headers:{authorization},body},res);
    return res;
  };
  return ctx;
}
test('functions load and register seven exports',()=>assert.equal(Object.keys(setup().exports).length,7));
test('five OAuth / proxy endpoints reject unauthenticated requests before fetch',async()=>{
  const c=setup();
  for(const name of Object.keys(c.exports).filter(s=>s.startsWith('google'))){
    const r=await c.invoke(name,{},'');
    assert.equal(r.code,401);assert.equal(r.jsonBody.errorCode,'UNAUTHENTICATED');
  }
  assert.equal(c.sent.length,0);
});
test('token encryption roundtrip',()=>{
  const c=setup(); const data={some:'value'};
  assert.equal(JSON.stringify(c.decryptSecretJson(c.encryptSecretJson(data))),JSON.stringify(data));
});
test('image service rejects empty requests',async()=>{
  const c=setup();
  assert.equal((await c.invoke('searchImages',{})).code,400);
  assert.equal(c.sent.length,0);
});
test('weekly recurrence advances by seven days',()=>{
  const c=setup();assert.equal(c.computeNextRecurringEpochMs(0,'WEEKLY'),604800000);
});
test('scheduled approval enters pending status', async()=>{
 const c=setup();
 const task=c.dbStub.collection('users').doc('demo-user').collection('scheduled_tasks').doc('t1');
 task.set({requiresUserApprovalBeforeSend:true,nextExecutionAt:123,executionStatus:'SCHEDULED'});
 c.dbStub.due=[{...task,ref:task,data:()=>task.get().data()}];
 await c.exports.runDueCloudSchedules();
 assert.equal(task.get().data().executionStatus,'AWAITING_USER_APPROVAL');
 assert.equal(c.sent.length,0);
});
test('image search deduplicates repeated URLs and caches identical queries',async()=>{
  const c=setup();let calls=0;
  c.fetch=async()=>{calls++;return {ok:true,json:async()=>({results:[{url:'https://example.invalid/p.jpg'},{url:'https://example.invalid/p.jpg?x=1'}]})}};
  const res=await c.invoke('searchImages',{query:'tree'});
  assert.equal(res.jsonBody.items.length,1);
  assert.equal((await c.invoke('searchImages',{query:'TREE'})).jsonBody.cached,true);
  assert.equal(calls,2);
});
test('Gmail preserves unformatted sender address',()=>{
  const c=setup();
  const m=c.mapGmailMessageToRecord({payload:{headers:[{name:'From',value:'alice@example.test'}]}},'user@example.test');
  assert.equal(m.senderEmail,'alice@example.test');
});
test('Gmail prefers plain-text part to an inline attachment',()=>{
  const c=setup();
  const parts=[
    {mimeType:'image/png',filename:'logo.png',body:{data:'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8_x8AAwMCAO-avWQAAAAASUVORK5CYII'}},
    {mimeType:'text/plain',body:{data:Buffer.from('Plain text message').toString('base64url')}}
  ];
  assert.equal(c.extractPlainBodyFromPayload({parts}),'Plain text message');
});
test('scheduler polls collection named by Android app and Firestore rules',async()=>{
  const c=setup();
  const repository=readFileSync('app/src/main/java/com/example/data/schedule/ScheduleRepository.kt','utf8');
  const rules=readFileSync('firestore.rules','utf8');
  assert.ok(repository.includes('.collection("scheduledTasks")'));
  assert.ok(rules.includes('match /scheduledTasks/{taskId}'));
  await c.exports.runDueCloudSchedules();
  assert.equal(c.dbStub.group,'scheduledTasks');
});
test('Android recurrence format remains scheduled after first occurrence',async()=>{
  const c=setup();const task=c.dbStub.collection('users').doc('demo-user').collection('scheduledTasks').doc('t1');
  // Inject a task snapshot directly to test recurrence independently of the query path.
  task.set({recurrence:'{"frequency":"DAILY","daysOfWeek":[],"intervalValue":1,"intervalUnit":"HOURS","endDateMillis":0}',scheduleType:'RECURRING',nextExecutionAt:123,executionStatus:'SCHEDULED'});
  c.dbStub.due=[{...task,ref:task,data:()=>task.get().data()}];
  await c.exports.runDueCloudSchedules();assert.equal(task.get().data().executionStatus,'SCHEDULED');
});
test('calendar title-only update reports the actual event duration',async()=>{
  const c=setup();
  c.store.set('users/demo-user/private_google_tokens/google_calendar',{...c.encryptSecretJson({accessToken:'demo',expiresAtMs:Date.now()+600000}),grantedScopes:['calendar.events']});
  c.fetch=async()=>({ok:true,status:200,text:async()=>JSON.stringify({id:'demo',start:{dateTime:'2027-01-10T12:00:00Z'},end:{dateTime:'2027-01-10T13:30:00Z'}})});
  const r=await c.invoke('googleCalendarProxy',{action:'updateEvent',params:{eventId:'demo',title:'Project'}});
  assert.equal(r.code,200);assert.equal(r.jsonBody.event.durationMinutes,90);
});
test('owner eligibility blocks real privileged routes before provider requests', async()=>{
  const c=setup();
  c.store.set('spark_access/demo-user',{schema:1, cohort:'public', denied:['plugins','images','schedule']});
  for(const name of ['googleOAuthExchange','googleConnectionStatus','googleGmailProxy','googleCalendarProxy','searchImages']){
    const r=await c.invoke(name,{query:'sample'});
    assert.equal(r.code,403,name+': '+JSON.stringify(r.jsonBody));
  }
  const task=c.dbStub.collection('users').doc('demo-user').collection('scheduled_tasks').doc('t1');
  task.set({requiresUserApprovalBeforeSend:true,nextExecutionAt:123,executionStatus:'SCHEDULED'});
  c.dbStub.due=[{...task,ref:task,data:()=>task.get().data()}];
  await c.exports.runDueCloudSchedules();
  assert.equal(task.get().data().executionStatus,'SCHEDULED');
  assert.equal(c.sent.length,0);
});
test('policy lookup failures are not permissions',async()=>{
  const c=setup();
  c.dbStub.getAll=async()=>{ throw new Error('offline') };
  assert.equal((await c.invoke('googleGmailProxy',{})).code,503);
  assert.equal((await c.invoke('searchImages',{query:'sample'})).code,503);
  assert.equal((await c.invoke('searchImages',{query:'sample'},'')).code,401);
  assert.equal(c.sent.length,0);
});
