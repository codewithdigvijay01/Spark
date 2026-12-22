import {randomUUID} from 'node:crypto'

const known = new Set(['/health','/ready','/v1/models','/v1/tasks','/v1/chat','/v1/chat/status'])
function route(path) {
  if(known.has(path)) return path
  if(path.startsWith('/v1/tasks/')) return path.endsWith('/events')?'/v1/tasks/:id/events':'/v1/tasks/:id'
  if(path==='/v1/github'||path.startsWith('/v1/github/')) return '/v1/github/…'
  return 'unmatched'
}

// Only allow a canonical UUID. Never log headers, UID, URL parameters, operator
// traffic, dynamic path fragments, provider text or request/response bodies.
export function traceApi(req,res,path,record) {
  const supplied=req.headers['x-request-id']
  const requestId=/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(supplied)
    ?supplied:randomUUID()
  res.setHeader('X-Request-ID',requestId)
  if (!record) return
  const began=performance.now()
  res.once('close',()=>{
    const row={requestId,method:['GET','POST'].includes(req.method)?req.method:'other',route:route(path),
      status:res.headersSent?res.statusCode:null,finished:res.writableFinished,
      elapsedMs:Math.round(performance.now()-began)}
    try{record(row)}catch{/* a logging outage must not terminate the API */}
  })
}
