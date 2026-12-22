import {test} from 'node:test'
import assert from 'node:assert/strict'
import {Provider,priceBound} from '../src/provider.mjs'
import {primaries,reviewer,chatModel} from '../src/policy.mjs'

const [first,second]=primaries.keys()
const free={prompt:'0',completion:'0'}
const meta={prompt:'0.00000007',completion:'0.00000035',input_cache_read:'0.000000002'}
function service({id=first,price=free,endpoint=price,health=0,reply={},remaining=1}={}) {
  const calls=[]
  const client=new Provider({chat:'text-test',coding:'studio-test'},async(url,init)=>{
    calls.push(url)
    assert.equal(init.redirect,'error')
    if(url.endsWith('/models'))return Response.json({data:[{id,pricing:price}]})
    if(url.endsWith('/endpoints'))return Response.json({data:{endpoints:[{status:health,pricing:endpoint}]}})
    if(url.endsWith('/key'))return Response.json({data:{limit_remaining:remaining}})
    assert(url.endsWith('/chat/completions'))
    const request=JSON.parse(init.body)
    assert.equal(request.provider.data_collection,'deny')
    assert.equal(request.model,id)
    assert.equal(request.models,undefined)
    return Response.json({model:id,choices:[{finish_reason:'stop',message:{content:'Reply'}}],...reply})
  })
  return {client,calls}
}
test('A route with unavailable, malformed or nonzero free pricing cannot be enabled',async()=>{
  for(const price of [null,{}, {...free,prompt:null},{...free,completion:false},{...free,completion:''},
    {...free,prompt:'1e-999'},{...free,prompt:'-1'},{...free,prompt:'1e-12'},{...free,request:'unknown'},
    {...free,internal_reasoning:'0.001'},{...free,image:'0.000004'}]){
    for(const config of [{price},{endpoint:price}]){
      const {client,calls}=service(config)
      assert.equal((await client.describe(first)).enabled,false)
      assert(!calls.some(s=>s.endsWith('/key')))
    }
  }
  assert.equal((await service({health:-2}).client.describe(first)).enabled,false)
  assert.equal((await service({price:free}).client.describe(first)).enabled,true)
})
test('Paid endpoints require a budget and the configured price ceiling on both catalog and route',async()=>{
  assert.equal((await service({id:reviewer,price:meta}).client.describe(reviewer)).enabled,true)
  for(const extra of [{remaining:0},{endpoint:{...meta,prompt:'0.000000071'}},{endpoint:{...meta,request:0.05}}]){
    const {client}=service({id:reviewer,price:meta,...extra})
    assert.equal((await client.describe(reviewer)).enabled,false)
  }
  const lite={prompt:'0.0000001',completion:'0.0000004',image:'0.0000001'}
  assert.equal((await service({id:chatModel,price:lite}).client.describe(chatModel)).enabled,true)
  const bound=priceBound(reviewer,[{role:'user',content:'हिन्दी'}],10)
  assert(bound.tokens>=Buffer.byteLength('हिन्दी')+10)
  assert(bound.usd>0)
})
test('A completion must confirm the same model and must be complete before delivery',async()=>{
  const args={id:first,messages:[{role:'user',content:'Hi'}],maxTokens:100}
  for(const [reply,code] of [
    [{model:null},'MODEL'],[{model:second},'MODEL'],[{usage:{cost:0.001}},'BUDGET'],
    ...['length','error','content_filter',null].map(finish_reason=>[{choices:[{finish_reason,message:{content:'partial'}}]},'INVALID_OUTPUT'])
  ]){
    const {client,calls}=service({reply})
    await assert.rejects(client.complete(args),err=>err.code===code)
    assert.equal(calls.filter(x=>x.endsWith('/chat/completions')).length,1)
  }
  const {client}=service({reply:{model:first.replace(/:free$/,''),usage:{total_tokens:7,cost:0}}})
  assert.deepEqual(await client.complete(args),{answer:'Reply',tokens:7,usd:0})
})
