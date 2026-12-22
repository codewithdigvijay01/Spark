import {readFileSync,openSync,closeSync,constants,fstatSync} from 'node:fs'
import {join} from 'node:path'
import {chatModel,primaries,reviewer,Fault,check,redact,hash} from './policy.mjs'

const origin='https://openrouter.ai/api/v1'
export const qaCap=0.05
const allowed=new Set([...primaries.keys(),reviewer,chatModel])
const prices=new Map([[reviewer,[0.07,0.35]],[chatModel,[0.10,0.40]]]) // USD per million tokens
const cap=id=>prices.get(id)??[0,0]
export function loadCredentials() {
  const read=(path,name)=>{
    const managed=process.env.CREDENTIALS_DIRECTORY
    const target=path || (managed?join(managed,name):'')
    if(!target)return ''
    let fd
    try{
      fd=openSync(target,constants.O_RDONLY|constants.O_NOFOLLOW|constants.O_NONBLOCK)
      const stat=fstatSync(fd)
      check(stat.isFile() && stat.size<=512 && (stat.mode&0o077)===0,
        'Credential must be an owner-only secret file.')
      const secret=readFileSync(fd,'utf8').trim()
      check(/^sk-or-v1-[A-Za-z0-9_-]{32,200}$/.test(secret),'Invalid server credential format.')
      return secret
    }catch(error){
      if(!path && error.code==='ENOENT')return ''
      if(error instanceof Fault)throw error
      throw new Fault('Unable to read protected server credentials.',500)
    }finally{if(fd!==undefined)closeSync(fd)}
  }
  const chat=read(process.env.SPARK_CHAT_KEY_FILE,'chat')
  const coding=read(process.env.SPARK_CODING_KEY_FILE,'coding')
  check(!chat||!coding||chat!==coding,'Separate credentials required')
  return {chat,coding}
}
export function backoff(header,attempt=0) {
  const hinted=header ? (Number.isFinite(+header)?Math.max(0,+header*1000):Date.parse(header)-Date.now()) : 0
  return Math.max(Number.isFinite(hinted)?hinted:0,Math.min(60000,1000*2**Math.min(6,attempt))+Math.floor(Math.random()*950))
}
function withinPrice(raw,perMillion) {
  // OpenRouter returns prices in USD per token as decimal strings. A missing
  // or null price must never be coerced to a free route.
  if(typeof raw!=='number' && !(typeof raw==='string' && /^(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?$/.test(raw)))return false
  const n=Number(raw)
  if(!Number.isFinite(n)||n<0)return false
  if(n===0)return typeof raw==='number'||/^0(?:\.0+)?(?:[eE][+-]?\d+)?$/.test(raw)
  return perMillion>0 && n<=perMillion/1e6
}
function affordable(p,id) {
  const [input,output]=cap(id)
  return p && typeof p==='object' && withinPrice(p.prompt,input) && withinPrice(p.completion,output) &&
    Object.entries({request:0,image:id===chatModel?input:0,internal_reasoning:output,input_cache_read:input})
      .every(([key,ceiling])=>!Object.hasOwn(p,key)||withinPrice(p[key],ceiling))
}
export function priceBound(id,messages,maxTokens) {
  // Conservative UTF-8 input byte bound plus overhead for chat framing and resized images.
  const [input,output]=cap(id)
  let tokens=1024
  for(const message of messages){
    tokens+=64
    if(Array.isArray(message.content))for(const p of message.content)tokens+=p.type==='text'?Buffer.byteLength(p.text):8192
    else tokens+=Buffer.byteLength(message.content)
  }
  return {tokens:tokens+maxTokens,usd:(tokens*input+maxTokens*output)/1e6}
}
function providerFault(status,header) {
  if(status===429||status>=500||status===408)return new Fault(status===429?'Provider rate limit':'Provider temporarily unavailable',503,'TRANSIENT',backoff(header))
  if(status===402)return new Fault('Provider budget exhausted',402,'BUDGET')
  if(status===401||status===403)return new Fault('Provider access denied. Check the server credential and provider privacy policy.',503,'PROVIDER_ACCESS')
  if(status===404)return new Fault('Selected model has no eligible provider',503,'MODEL')
  return new Fault('Provider rejected the request (HTTP '+status+')',422,'PROVIDER_REJECTED')
}
export class Provider {
  #keys
  constructor(keys,transport=fetch) {
    this.#keys=keys
    this.fetch=transport
    this.catalog=new Map()
    this.health=new Map()
    this.credentials=new Map()
  }
  #credential(scope) {
    return this.#keys.credential ? this.#keys.credential(scope) : this.#keys[scope]
  }
  async request(path,init={},external) {
    try {
      const timeout=AbortSignal.timeout(init.method==='POST'?105000:12000)
      const signal=external?AbortSignal.any([external,timeout]):timeout
      const response=await this.fetch(origin+path,{...init,signal,redirect:'error'})
      if(!response.ok){
        await response.body?.cancel()
        const failure=providerFault(response.status,response.headers.get('retry-after'))
        failure.notBilled=[400,401,402,403,404,413,422,429].includes(response.status)
        throw failure
      }
      const chunks=[]
      let bytes=0
      for await (const chunk of response.body){
        bytes+=chunk.length
        check(bytes<=6000000,'Provider response exceeded its size limit.',502,'INVALID_OUTPUT')
        chunks.push(chunk)
      }
      const result=JSON.parse(Buffer.concat(chunks).toString('utf8'))
      if(result.error)throw providerFault(Number(result.error.code)||502,null)
      return result
    } catch(error) {
      external?.throwIfAborted()
      if(error instanceof Fault)throw error
      throw new Fault('Provider connection interrupted',503,'TRANSIENT',backoff(null))
    }
  }
  async cached(cache,key,ttl,load){
    const old=cache.get(key)
    if(old&&old.until>Date.now())return old.value
    const value=load()
    cache.set(key,{until:Date.now()+ttl,value})
    try{return await value}catch(e){cache.delete(key);throw e}
  }
  async describe(id) {
    check(allowed.has(id),'Model outside policy')
    const scope=id===chatModel?'chat':'coding'
    const key=this.#credential(scope)
    const result={id,label:primaries.get(id)??(id===reviewer?'Meta Muse Ember 1.1':'Gemini 2.5 Flash-Lite'),
      paid:prices.has(id),enabled:false,vision:false}
    try {
      if(this.#keys.policy?.().disabled.includes(id))return {...result,reason:'Disabled by operator'}
      const circuit=this.health.get(id)
      if(circuit?.until>Date.now())return {...result,reason:'Provider cooldown',retryAt:circuit.until}
      const catalog=await this.cached(this.catalog,'all',180000,()=>this.request('/models'))
      const entry=catalog.data.find(x=>x.id===id)
      if(!entry||!affordable(entry.pricing,id))return {...result,reason:'Model missing or price above configured limit'}
      result.vision=entry.architecture?.input_modalities?.includes('image')===true
      result.json=entry.supported_parameters?.includes('response_format')===true
      const details=await this.cached(this.catalog,id,60000,()=>this.request('/models/'+id+'/endpoints'))
      if(!details.data.endpoints.some(x=>x.status===0&&affordable(x.pricing,id)))return {...result,reason:'No healthy endpoint at the approved price'}
      if(!key)return {...result,reason:'Server key required'}
      const account=await this.cached(this.credentials,scope+':'+hash(key),60000,()=>this.request('/key',{headers:{Authorization:'Bearer '+key}}))
      if(key!==this.#credential(scope))return {...result,reason:'Credential changed. Refresh status.'}
      if(account.data.limit_remaining!=null) {
        result.remainingUsd=Number(account.data.limit_remaining)
        if(result.paid && !(result.remainingUsd>0))return {...result,reason:'Key budget exhausted'}
      }
      return {...result,enabled:true}
    }catch(e){return {...result,reason:e instanceof Fault?e.message:'Model availability unknown'}}
  }
  async models(){
    return Promise.all([...allowed].map(id=>this.describe(id)))
  }
  async complete({id,messages,maxTokens,signal,structured=true}) {
    const scope=id===chatModel?'chat':'coding'
    const key=this.#credential(scope)
    const info=await this.describe(id)
    if(!info.enabled||key!==this.#credential(scope)||this.#keys.policy?.().disabled.includes(id)){
      const error=new Fault(info.reason||'Provider configuration changed.',503,'MODEL')
      error.notBilled=true
      throw error
    }
    const [prompt,completion]=cap(id)
    const body={model:id,messages,max_tokens:maxTokens,stream:false,
      provider:{data_collection:'deny',max_price:{prompt,completion,request:0,image:id===chatModel?0.1:0}},
      ...(structured&&info.json?{response_format:{type:'json_object'}}:{})}
    try {
      const response=await this.request('/chat/completions',{method:'POST',headers:{
        'Content-Type':'application/json',Authorization:'Bearer '+key
      },body:JSON.stringify(body)},signal)
      if(response.model!==id && response.model!==id.replace(/:free$/,'')){
        throw new Fault('Provider did not confirm the selected model.',503,'MODEL')
      }
      const choice=response.choices?.[0]
      const answer=choice?.message?.content
      check(typeof answer==='string'&&answer.trim()&&choice.finish_reason==='stop',
        'Provider returned an empty or truncated response',502,'INVALID_OUTPUT')
      const estimate=priceBound(id,messages,maxTokens)
      const used=response.usage?.total_tokens
      const cost=response.usage?.cost
      if(!info.paid && Number(cost)>0)throw new Fault('A free endpoint reported a charge. Review the provider account.',402,'BUDGET')
      this.health.delete(id)
      return {answer:redact(answer),tokens:Number.isSafeInteger(used)&&used>=0?used:estimate.tokens,
        usd:Number.isFinite(cost)&&cost>=0?cost:estimate.usd}
    } catch(error) {
      if(error.code==='TRANSIENT'){
        const count=(this.health.get(id)?.count??0)+1
        const delay=Math.max(error.delay,count>=3?60000:0)
        this.health.set(id,{count,until:Date.now()+delay})
        error.delay=delay
      }
      throw error
    }
  }
}
