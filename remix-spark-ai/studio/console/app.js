'use strict'
// No provider key is available to this script. Secret updates use a separate,
// script-free page. All data from the API is inserted as text, never markup.
const $=id=>document.getElementById(id)
const paths={
  overview:'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
  agents:'M12 2v5m0 10v5M2 12h5m10 0h5M5 5l3.5 3.5M15.5 15.5 19 19M5 19l3.5-3.5m7-7L19 5',
  tasks:'M7 3H5a2 2 0 0 0-2 2v15a1 1 0 0 0 1 1h16a1 1 0 0 0 1-1V5a2 2 0 0 0-2-2h-2M8 2h8v4H8zm-1 9 2 2 3-3m3 2h2m-10 5h10',
  builds:'M6 3a3 3 0 1 0 0 6 3 3 0 0 0 0-6M6 9v6m0 0a3 3 0 1 0 0 6 3 3 0 0 0 0-6m12-12a3 3 0 1 0 0 6 3 3 0 0 0 0-6m0 6c0 5-9 2-10 7',
  keys:'M13 11a6 6 0 1 1-2-2L3 17v4h4v-3h3l4-5m3-6h.01',
  access:'M13 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0zM2 21v-2a6 6 0 0 1 6-5h2a6 6 0 0 1 6 5v2m3-13v6m-3-3h6',
  activity:'M2 12h5l3-8 4 16 3-8h5',
  refresh:'M20 6v5h-5m5-1a8.5 8.5 0 1 0-1 7',
  out:'M10 3H4v18h6m-1-9h13l-5-5m5 5-5 5',
  arrow:'M5 12h14m-6-6 6 6-6 6',
  server:'M3 3h18v7H3zM3 14h18v7H3zM7 6.5h.1M7 17.5h.1',
  time:'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0m-9-5v5l3 2'
}
const names={overview:'Overview',agents:'Agents',tasks:'Tasks',builds:'GitHub builds',keys:'API keys',access:'Access',activity:'Activity'}
const icon=name=>{
  const create=tag=>document.createElementNS('http://www.w3.org/2000/svg',tag)
  const svg=create('svg'),path=create('path')
  svg.setAttribute('viewBox','0 0 24 24')
  svg.setAttribute('aria-hidden','true')
  path.setAttribute('d',paths[name])
  svg.append(path)
  return svg
}
function el(tag,cls,...children){
  const obj=document.createElement(tag)
  if(cls)obj.className=cls
  obj.append(...children.filter(x=>x!==null&&x!==undefined))
  return obj
}
function button(text,fn,cls){
  const b=el('button',cls,text)
  b.type='button'
  b.onclick=async()=>{
    b.disabled=true
    try{await fn()}catch(e){notice(e.message,true)}finally{b.disabled=false}
  }
  return b
}
function link(text,href,cls='button'){
  const a=el('a',cls,text)
  a.href=href
  return a
}
const div=(cls,...children)=>el('div',cls,...children)
const card=(...children)=>el('section','card',...children)
const between=(...children)=>div('between',...children)
const actions=(...children)=>div('buttons',...children)
const title=t=>el('h2',null,t)
const hint=t=>el('p','muted',t)
const note=t=>el('p','fine',t)
const pill=(t,cls='')=>el('span','pill '+cls,t)
const age=ms=>ms?new Date(ms).toLocaleString(undefined,{dateStyle:'medium',timeStyle:'short'}):'No activity'
const number=n=>Number(n||0).toLocaleString()
const currency=n=>'$'+Number(n||0).toFixed(4)
const label=s=>String(s).replaceAll('_',' ').replace(/^\w/,c=>c.toUpperCase())
const tone=s=>['verified','completed','success','running','succeeded'].includes(s)?'good':
  ['failed','failure','blocked','rejected','error'].includes(s)?'bad':['waiting_approval','paused','partial','warnings'].includes(s)?'attention':''
const row=(symbol,name,sub,...extra)=>div('row',div('tile',icon(symbol)),div('copy',el('h3',null,name),hint(sub)),...extra)
const empty=(symbol,name,text)=>div('empty',div('tile',icon(symbol)),el('h3',null,name),note(text))
const metric=(name,value,sub,symbol)=>el('div','card stat',between(hint(name),icon(symbol)),el('b',null,value),note(sub))
const route=()=>Object.hasOwn(names,location.hash.slice(1))?location.hash.slice(1):'overview'
let data,checks,loading=false,dirty=false,sequence=0
function notice(message,error=false){
  $('notice').hidden=!message
  $('notice').className='notice'+(error?' fail':'')
  $('notice').textContent=message
}
function showLogin(){
  data=undefined
  checks=undefined
  $('view').replaceChildren()
  $('dialog').close()
  $('shell').hidden=true
  $('gate').hidden=false
  $('code').value=''
  $('error').textContent=''
}
async function api(endpoint,body){
  const headers={'Accept':'application/json'}
  if(body){headers['Content-Type']='application/json';if(data)headers['X-Spark-CSRF']=data.csrf}
  const response=await fetch('/console/api/'+endpoint,{method:body?'POST':'GET',headers,
    body:body?JSON.stringify(body):undefined,cache:'no-store',redirect:'error',credentials:'same-origin'})
  const json=await response.json()
  if(!response.ok){
    if(response.status===401&&endpoint!=='login')showLogin()
    throw Error(json.error||'The server did not accept this request.')
  }
  return json
}
function modal(heading,body,submit,fn){
  $('dialogTitle').textContent=heading
  $('detail').replaceChildren(body)
  $('dismiss').textContent=fn?'Cancel':'Close'
  $('confirm').hidden=!fn
  $('confirm').textContent=submit||'OK'
  $('confirm').onclick=async()=>{
    $('confirm').disabled=true
    try{await fn();$('dialog').close()}catch(e){$('detail').append(el('p','warning',e.message))}
    finally{$('confirm').disabled=false}
  }
  $('dialog').showModal()
}
async function save(path,body,message){
  await api(path,body)
  dirty=false
  checks=undefined
  notice(message)
  await sync()
}
function overview(){
  const counts=Object.fromEntries(data.counts.map(c=>[c.state,c.n]))
  const todo=['running','queued','waiting_approval','paused','pausing','cancelling'].reduce((n,s)=>n+(counts[s]||0),0)
  const ready=data.keys.find(k=>k.scope==='coding').configured
  const summary=div('metrics',
    metric('Active queue',number(todo),number(counts.running)+' running · '+number(counts.queued)+' queued','tasks'),
    metric('Workers',number(data.workers),data.workers?'Reporting heartbeats':'No worker online','server'),
    metric('Coding usage',number(data.usage.tokens),number(data.usage.calls)+' calls · '+currency(data.usage.usd)+' reserved or spent','activity'))
  const setup=card(between(title('Service status'),button('Run checks',runChecks)),div('list',
    row('server','Task intake',data.policy.accepting?'Accepting tasks when dependencies are ready':'New tasks are paused',pill(data.policy.accepting?'Open':'Paused',data.policy.accepting?'':'attention')),
    row('agents','Primary model',ready?'Select one per task in Spark':'Add a separate OpenRouter key for coding',link(ready?'Manage':'Add key',ready?'#agents':'#keys')),
    row('builds','GitHub Actions',data.github?'Connect a user account from Spark Studio':'Set up GitHub App device authorization',link(data.github?'View builds':'Set up','#builds'))))
  if(checks)setup.append(note((checks.issue||'The local sandbox passed its preflight.')+' · '+age(checks.at)))
  const latest=card(between(title('Recent tasks'),link('View all','#tasks','button plain')),
    data.tasks.length?div('list',...data.tasks.slice(0,5).map(t=>row('tasks',t.name,label(t.stage)+' · '+age(t.touched),pill(label(t.state),tone(t.state))))):
      empty('tasks','No tasks yet','Tasks from connected Spark accounts will appear here.'))
  return [summary,setup,latest]
}
function switchFor(name,checked){
  const c=document.createElement('input')
  c.type='checkbox'
  c.checked=checked
  c.setAttribute('aria-label',name)
  c.onchange=()=>{dirty=true}
  return el('label','switch',c)
}
function agents(){
  const p=data.policy
  const accepting=switchFor('Allow new tasks',p.accepting)
  const modelToggles={}
  const group=card(between(title('Model access'),button('Check providers',runChecks)),
    hint('Each task keeps one primary. Turning a model off prevents its next call. Meta QA stays read-only.'))
  const rows=div('list')
  for(const [id,name] of Object.entries(data.models)){
    const qa=id===data.reviewer,chat=id===data.chatModel
    const toggle=switchFor('Allow '+name,!p.disabled.includes(id))
    modelToggles[id]=toggle.querySelector('input')
    const status=checks?.models.find(m=>m.id===id)
    const extra=status?' · '+(status.enabled?'Available':status.reason):''
    const text=qa?'Independent review · approval up to $'+data.qaCap:chat?'Optional chat relay · '+(data.allowChat?'host enabled':'host disabled'):'Primary developer'
    rows.append(row('agents',name,text+extra,toggle))
  }
  group.append(rows)
  const limits={}
  const inputs=div('formGrid')
  for(const [key,text,max] of [['parallel','Parallel subtasks',4],['rpm','Requests per minute',30],['repairs','Repairs per failure',5]]){
    const field=document.createElement('input')
    Object.assign(field,{type:'number',required:true,min:'1',max:String(max),value:String(p[key])})
    field.oninput=()=>{dirty=true}
    inputs.append(el('label',null,text,field))
    limits[key]=field
  }
  const savePolicy=button('Save settings',()=>{
    const body={version:p.version,accepting:accepting.querySelector('input').checked,
      disabled:Object.keys(modelToggles).filter(id=>!modelToggles[id].checked)}
    for(const [key,field] of Object.entries(limits)){
      if(!field.reportValidity())return
      body[key]=Number(field.value)
    }
    modal('Update agent settings?',hint('Disabled models will pause on the next call. Scheduling limits apply at the next worker claim.'),'Save settings',
      ()=>save('policy',body,'Agent settings saved.'))
  },'primary')
  return [group,card(title('Execution limits'),row('tasks','New tasks','Existing work keeps its current authorization.',accepting),
    inputs,actions(savePolicy,button('Reset edits',()=>{dirty=false;render()})))]
}
async function runChecks(){
  if(dirty)throw Error('Save or reset changes before checking providers.')
  notice('Checking the provider catalog and worker configuration…')
  try{checks=await api('checks');render();notice('Checks finished. No model inference was requested.')}
  catch(e){notice(e.message,true)}
}
function tasks(){
  return data.tasks.length?data.tasks.map(t=>{
    const buttons=actions(button('Events',async()=>{
      const result=await api('events?task='+encodeURIComponent(t.id))
      modal(t.name,div('list',...result.entries.map(e=>row('time',e.seq+' · '+e.type,age(e.atMs)+' · '+label(e.stage)))))
    }))
    const possible={running:['pause','cancel'],queued:['pause','cancel'],paused:['resume','cancel'],pausing:['cancel'],
      waiting_approval:['cancel'],blocked:['retry'],failed:['retry']}
    for(const action of possible[t.state]||[]){
      const text=action==='cancel'?'Stop':label(action)
      buttons.append(button(text,()=>modal(text+' task?',hint(t.name+' · '+t.id.slice(0,8)),text,
        ()=>save('task',{taskId:t.id,action,seq:t.seq,confirm:true},'Task control accepted.')),action==='cancel'?'danger':''))
    }
    const entry=card(between(title(t.name),pill(label(t.state),tone(t.state))),
      hint((data.models[t.model]||t.model)+' · '+label(t.stage)+' · '+age(t.touched)),
      note(number(t.tokens)+' tokens · '+number(t.calls)+' requests · '+currency(t.spent)+' reserved or spent'),buttons)
    entry.classList.add('task')
    return entry
  }):[card(empty('tasks','No tasks yet','Start a task in the Android app. This view shows task status without revealing prompts or code.'))]
}
function builds(){
  const connection=card(between(title('GitHub Actions'),pill(data.github?'App configured':'Setup required',data.github?'good':'attention')),
    hint('Each user connects GitHub from Spark Studio. The app asks before creating a private repository, writing a branch or running an APK build.'))
  const config=data.githubSettings
  if(config&&data.vault){
    const fields=div('pair')
    const client=el('input'),slug=el('input')
    for(const [input,key,text,placeholder] of [[client,'clientId','Public client ID','Iv…'],[slug,'slug','GitHub App slug','your-spark-app']]){
      Object.assign(input,{value:config[key],maxLength:key==='slug'?60:92,placeholder,autocomplete:'off',spellcheck:false})
      input.oninput=()=>{dirty=true}
      fields.append(el('label',null,text,input))
    }
    const change=disable=>{
      const body={clientId:disable?'':client.value.trim(),slug:disable?'':slug.value.trim(),version:config.version,confirm:true}
      if(!disable&&(!/^Iv[.a-zA-Z0-9_-]{8,90}$/.test(body.clientId)||!/^[a-zA-Z0-9-]{1,60}$/.test(body.slug)))throw Error('Use the public client ID and app slug shown on GitHub.')
      modal(disable?'Disconnect the GitHub App?':'Save the GitHub App?',hint('Changing this connection clears saved user authorizations. Each user will need to reconnect. Existing repositories stay on GitHub.'),
        disable?'Disconnect':'Save',()=>save('github',body,disable?'GitHub disconnected.':'GitHub App updated.'))
    }
    connection.append(hint('Enable device flow on your GitHub App. Enter only public fields. Never paste a private key or client secret.'),fields,
      actions(button('Save GitHub App',()=>change(false),'primary'),config.clientId?button('Disconnect',()=>change(true),'danger'):null,
        link('GitHub settings','https://github.com/settings/apps','button plain')))
    connection.append(note('Grant Contents, Workflows and Actions write access. Repository creation also needs the repository creation or administration permission. Limit installation access to intended repositories.'))
  }
  return [connection,
    card(title('Build history'),data.builds.length?div('list',...data.builds.map(b=>row('builds',b.runId?'Run '+b.runId:'Build '+b.id.slice(0,8),
      b.sha+' · '+age(b.atMs),pill(label(b.state),tone(b.state))))):empty('builds','No GitHub runs','Builds appear after a user approves a workflow.'))]
}
function keys(){
  return [card(between(title('Provider credentials'),pill(data.vault?'Encrypted vault':'Storage setup',data.vault?'good':'attention')),
    hint('Saved keys cannot be revealed. Replace an exposed key only after revoking it in OpenRouter. Each slot is used for one purpose.')),
    div('pair',...data.keys.map(slot=>{
      const group=card(between(title(slot.scope==='coding'?'Vibe Coding':'Normal chat'),pill(slot.configured?'Configured':'Empty',slot.configured?'good':'')),
        hint(slot.scope==='coding'?'Selected primary and Meta QA.':'Optional paid Gemini retry. Firebase chat works separately.'),
        note(slot.updated?'Last change · '+age(slot.updated):slot.source==='host'?'Managed by host credentials':'No change recorded'))
      if(data.vault)group.append(actions(link(slot.configured?'Replace key':'Add key','/console/credential/'+slot.scope,'button primary'),
        slot.configured?button('Disable',()=>modal('Disable the '+slot.scope+' key?',hint('This slot will stop sending new requests. Revoke the key separately at the provider.'),
          'Disable',()=>save('disable',{scope:slot.scope,revision:slot.revision,confirm:true},'Credential disabled.')),'danger'):null))
      return group
    })),card(between(title('Provider status'),button('Check now',runChecks)),checks?div('list',...checks.models.map(m=>row('agents',m.label,
      (m.reason||'Eligible endpoint')+(m.remainingUsd!=null?' · '+currency(m.remainingUsd)+' key budget left':''),pill(m.enabled?'Available':'Unavailable',m.enabled?'good':'')))):hint('Check endpoint health, pricing and credential access without sending prompts.'))]
}
// A separate allowlist controls operator writes. Inviting a user is independent
// of the catalog, cohort and the user's own pinned destinations.
function navigationPanel(){
  const box=card(between(title('App destinations'),pill(data.manageNavigation?'Firestore':'Setup required',data.manageNavigation?'good':'')))
  if(!data.manageNavigation){
    box.append(hint('Manage defaults in Firestore under spark_config/navigation. Account limits live in spark_access under each Firebase UID.'),
      note('The optional editor requires a permanent server with policy writes enabled.'))
    return box
  }
  const editing=div('policyEditor')
  const id=el('input')
  Object.assign(id,{type:'text',autocomplete:'off',placeholder:'Account UID for cohort settings',maxLength:128})
  id.setAttribute('aria-label','Account UID for cohort settings')
  const load=async scope=>{
    const target=scope==='catalog'?{scope}:{scope,uid:id.value.trim()}
    if(scope==='account'&&!/^[\w-]{1,128}$/.test(target.uid))throw Error('Enter one Firebase UID.')
    if(editing.childElementCount&&editing.dataset.changed==='yes')throw Error('Save or discard the current changes first.')
    const connection=data
    const result=await api('navigation',{...target,action:'read'})
    if(data!==connection||!box.isConnected)return
    const changed=()=>{dirty=true;editing.dataset.changed='yes'}
    const close=()=>{dirty=false;editing.dataset.changed='';editing.replaceChildren();id.value='';notice('')}
    const submit=(value,review)=>{
      const heading=scope==='catalog'?'Apply to all signed-in accounts?':'Update this account?'
      modal(heading,review,'Apply changes',async()=>{
        await api('navigation',{...target,action:'save',version:result.version,confirm:true,value})
        close()
        notice('Saved to Firestore. Devices refresh as they reconnect.')
        await sync()
      })
    }
    notice('')
    editing.dataset.changed=''
    editing.replaceChildren(scope==='catalog'?catalogEditor(result,submit,changed,close):
      accountEditor(result,target.uid,submit,changed,close))
  }
  box.append(hint('Set the default tabs and feature eligibility. Personal pin orders are preserved.'),
    actions(button('Manage destinations',()=>load('catalog'))),
    div('policyLookup',id,button('Load account',()=>load('account'))),editing)
  return box
}
const placeLabel={chat:'Spark Chat',projects:'Projects',code:'Spark Code',hub:'Spark Hub',settings:'Settings',
  schedule:'Schedule',plugins:'Connections',customize:'Personalise',images:'Image Studio',research:'Research',share:'Share card'}
const essential=new Set(['chat','settings','hub'])
function catalogEditor({value,catalog,exists},submit,changed,close){
  const draft=structuredClone(value)
  const list=div('policyPlaces'), pinned=div('policyPlaces')
  const labelOf=id=>placeLabel[id]||id
  const pinButtons=new Map()
  const renderPins=()=>{
    pinned.replaceChildren()
    draft.defaults.forEach((id,i)=>{
      function move(by){
        const other=i+by
        if(other<0||other>=draft.defaults.length)return
        ;[draft.defaults[i],draft.defaults[other]]=[draft.defaults[other],id]
        changed();renderPins()
      }
      const up=button('↑',()=>move(-1)),down=button('↓',()=>move(1))
      const remove=button('Remove',()=>{draft.defaults.splice(i,1);changed();renderPins()})
      up.disabled=i===0;down.disabled=i===draft.defaults.length-1
      remove.disabled=draft.defaults.length===1
      for(const [b,text] of [[up,'Move up'],[down,'Move down'],[remove,'Remove']])b.setAttribute('aria-label',text+' '+labelOf(id))
      pinned.append(between(el('strong',null,(i+1)+' · '+labelOf(id)),actions(up,down,remove)))
    })
    for(const [id,b] of pinButtons){
      b.hidden=draft.defaults.includes(id)||!draft.available.includes(id)
      b.disabled=draft.defaults.length>=5
    }
  }
  for(const id of [...draft.available,...catalog.filter(x=>!draft.available.includes(x))]){
    const toggle=el('input')
    toggle.type='checkbox'
    toggle.checked=draft.available.includes(id)
    toggle.disabled=essential.has(id)
    const pin=button('Pin',()=>{
      if(!draft.available.includes(id)||draft.defaults.includes(id)||draft.defaults.length>=5)return
      draft.defaults.push(id);changed();renderPins()
    })
    pin.setAttribute('aria-label','Pin '+labelOf(id))
    pinButtons.set(id,pin)
    const choice=el('select')
    choice.setAttribute('aria-label',labelOf(id)+' audience')
    for(const [key,text] of [['all','All cohorts'],['some','Selected cohorts'],['none','No cohorts']]){
      const o=el('option',null,text);o.value=key;choice.append(o)
    }
    const groups=el('input')
    Object.assign(groups,{placeholder:'pilot, staff',maxLength:1400,autocomplete:'off'})
    groups.setAttribute('aria-label',labelOf(id)+' cohort names')
    choice.value=!Object.hasOwn(draft.audiences,id)?'all':draft.audiences[id].length?'some':'none'
    groups.value=(draft.audiences[id]||[]).join(', ')
    const refresh=()=>{
      choice.hidden=!toggle.checked
      groups.hidden=!toggle.checked||choice.value!=='some'
      if(choice.value==='all')delete draft.audiences[id]
      else draft.audiences[id]=choice.value==='none'?[]:groups.value.split(',').map(x=>x.trim()).filter(Boolean)
    }
    groups.oninput=choice.onchange=()=>{refresh();changed()}
    toggle.onchange=()=>{
      if(toggle.checked)draft.available.push(id)
      else{
        draft.available=draft.available.filter(x=>x!==id)
        draft.defaults=draft.defaults.filter(x=>x!==id)
        if(!draft.defaults.length)draft.defaults=['chat']
      }
      refresh();changed();renderPins()
    }
    const line=div('policyPlace',between(el('label','checkLine',toggle,labelOf(id)),pin))
    if(!essential.has(id)){
      line.append(choice,groups)
      line.read=()=>{
        if(toggle.checked&&choice.value==='some'&&!draft.audiences[id].length)
          throw Error('Enter at least one cohort for '+labelOf(id)+'.')
      }
      refresh()
    }
    list.append(line)
  }
  renderPins()
  const review=()=>{
    for(const line of list.children)line.read?.()
    const summary=div('stack',hint('Default tabs · '+draft.defaults.map(labelOf).join(' → ')))
    for(const id of catalog){
      const audience=policy=>!policy.available.includes(id)?'Unavailable':
        policy.audiences[id]?.join(', ')??'All cohorts'
      const before=audience(value)||'No cohorts',after=audience(draft)||'No cohorts'
      if(before!==after)summary.append(note(labelOf(id)+' · '+before+' → '+after))
    }
    summary.append(note('Revision '+(value.revision+1)+' applies to everyone. Existing personal pin choices stay separate.'))
    submit({...draft,revision:value.revision+1},summary)
  }
  return div('stack',title('Default tab bar'),note(exists?'Revision '+value.revision:'Built-in defaults'),
    pinned,title('Availability'),hint('Chat, Settings and Hub stay available for recovery. Cohort names are visible to signed-in accounts.'),
    list,actions(button('Review destinations',review,'primary'),button('Discard',close)))
}
function accountEditor({value,catalog,exists},uid,submit,changed,close){
  const cohort=el('input')
  Object.assign(cohort,{value:value.cohort,maxLength:40,autocomplete:'off'})
  cohort.oninput=changed
  const list=div('policyPlaces'),names=[]
  for(const id of catalog.filter(id=>!essential.has(id))){
    const field=el('input')
    field.type='checkbox';field.checked=value.denied.includes(id);field.onchange=changed
    list.append(el('label','checkLine',field,placeLabel[id]||id))
    names.push([id,field])
  }
  const review=()=>{
    const next={schema:1,cohort:cohort.value.trim(),denied:names.filter(([,f])=>f.checked).map(([id])=>id)}
    if(!/^[a-z0-9_-]{1,40}$/.test(next.cohort))throw Error('Use lowercase letters, numbers, hyphens or underscores for a cohort.')
    const labels=ids=>ids.map(x=>placeLabel[x]||x).join(', ')||'None'
    submit(next,div('stack',hint('Account · '+uid),note('Cohort · '+value.cohort+' → '+next.cohort),
      note('Denied before · '+labels(value.denied)),note('Denied after · '+labels(next.denied))))
  }
  return div('stack',title('Account eligibility'),note(uid+(exists?' · Current membership':' · Default membership')),
    el('label',null,'Cohort',cohort),hint('Deny access to selected features. These limits override a cohort grant.'),list,
    actions(button('Review membership',review,'primary'),button('Discard',close)))
}

function access(){
  const form=el('form','stack')
  const uid=el('input')
  Object.assign(uid,{required:true,pattern:'[A-Za-z0-9_\\-]{1,128}',placeholder:'Firebase UID',maxLength:128,autocomplete:'off'})
  uid.oninput=()=>{dirty=!!uid.value}
  const change=enabled=>{
    if(!uid.reportValidity())return
    const value=uid.value
    modal(enabled?'Grant workspace access?':'Revoke workspace access?',hint('Firebase UID '+value+'. Existing tasks remain available to the operator.'),
      enabled?'Grant':'Revoke',()=>save('access',{uid:value,enabled},'Access updated.'))
  }
  form.onsubmit=e=>{e.preventDefault();change(true)}
  form.append(el('label',null,'Spark account',uid),actions(button('Grant access',()=>change(true),'primary'),button('Revoke access',()=>change(false),'danger')))
  return [card(title('Workspace access'),hint('Use a verified Firebase account ID. Do not enter an email, password or provider key.'),form),
    navigationPanel(),
    card(title('Access changes'),hint(number(data.initialUsers)+' initial host invitations. New entries are listed by a one-way account reference.'),
      div('list',...data.access.map(a=>row('access',a.ref,'Firebase account',pill(a.enabled?'Granted':'Revoked',a.enabled?'good':'')))))]
}
function activity(){
  return [card(title('Operator activity'),hint('Latest management events. No secret values, prompts or project source.'),div('list',
    ...data.activity.map(a=>row('time',label(a.action.replaceAll('.',' ')),a.subject+' · '+age(a.atMs)))))]
}
const sections={overview,agents,tasks,builds,keys,access,activity}
function render(animated=false){
  const current=route()
  for(const child of $('nav').children){
    if(child.hash==='#'+current)child.setAttribute('aria-current','page')
    else child.removeAttribute('aria-current')
  }
  $('crumb').textContent=['overview','agents','tasks','builds'].includes(current)?'Workspace':'Administration'
  $('title').textContent=names[current]
  document.title=names[current]+' · Spark Studio'
  $('view').replaceChildren(...sections[current]())
  $('temporary').hidden=!data.preview
  $('view').classList.toggle('show',animated)
  $('synced').textContent='Updated '+new Date(data.now).toLocaleTimeString()
  $('connection').classList.add('live')
  $('health').textContent='Server connected'
}
async function sync(animated=false){
  if(loading||dirty)return
  const current=++sequence
  loading=true
  $('refresh').disabled=true
  try{
    const state=await api('state')
    if(current!==sequence||dirty)return
    data=state
    $('gate').hidden=true
    $('shell').hidden=false
    render(animated)
  }catch(e){
    $('connection').classList.remove('live')
    $('health').textContent='Connection lost'
    if(data)notice('Could not refresh. Showing last saved data.',true)
    else if(!e.message.includes('Sign in'))$('error').textContent=e.message
  }finally{loading=false;$('refresh').disabled=false}
}
for(const [id,name] of Object.entries(names)){
  const a=link('','#'+id,'')
  a.append(icon(id),name)
  $('nav').append(a)
}
$('refresh').append(icon('refresh'))
$('mobileOut').append(icon('out'))
$('logout').prepend(icon('out'))
$('refresh').onclick=()=>{if(dirty)notice('Save changes before refreshing.',true);else{notice('');sync()}}
$('dismiss').onclick=()=>$('dialog').close()
$('login').onsubmit=async e=>{
  e.preventDefault()
  const b=$('login').querySelector('button')
  b.disabled=true
  $('error').textContent=''
  try{
    const login=api('login',{password:$('code').value})
    $('code').value=''
    await login
    dirty=false
    notice('')
    await sync(true)
  }catch(e){$('error').textContent=e.message}
  finally{b.disabled=false}
}
$('logout').onclick=$('mobileOut').onclick=async()=>{
  try{await api('logout',{});sequence++;dirty=false;showLogin()}catch(e){notice(e.message,true)}
}
window.addEventListener('hashchange',()=>{
  if(data){notice('');dirty=false;render(true);$('nav').querySelector('[aria-current]')?.scrollIntoView({inline:'nearest',block:'nearest'});window.scrollTo(0,0)}
})
setInterval(()=>{if(data&&!document.hidden&&!$('dialog').open&&!dirty&&!['agents','access','keys'].includes(route()))sync()},20000)
window.addEventListener('pageshow',e=>{if(e.persisted){dirty=false;sync()}})
sync(true)
