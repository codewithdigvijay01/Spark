// ADB measurements for the already installed Spark app. No credentials, logs,
// screenshots, content, switches of account or APK installation are collected.
import {execFileSync} from 'node:child_process'
import {createInterface} from 'node:readline/promises'
import {stdin,stdout,stderr} from 'node:process'
import {fileURLToPath} from 'node:url'
import {resolve} from 'node:path'

const app='com.aistudio.applet.eshvtv'
const integer=(text,pattern)=>{
  const match=pattern.exec(text)
  return match?Number(match[1].replaceAll(',','')):null
}
export function summarize({startup='',graphics='',memory='',build=''}){
  const samples=[],overruns=[]
  let deadlines=0
  let keys
  for(const line of graphics.split(/\r?\n/)){
    const row=line.trim().split(',')
    if(row[0]==='Flags'){keys=row;continue}
    if(!keys||row[0]!=='0')continue
    const at=name=>{
      const value=row[keys.indexOf(name)]?.trim()
      return value && /^\d+$/.test(value) ? Number(value) : NaN
    }
    const elapsed=(at('FrameCompleted')-at('IntendedVsync'))/1e6
    if(!(elapsed>0&&elapsed<60000)||at('IntendedVsync')<=0)continue
    samples.push(elapsed)
    // Only compare timestamps when the OS supplied a plausible absolute
    // deadline for this frame. Never infer a refresh mode from sample count.
    const deadline=at('FrameDeadline')
    const budget=(deadline-at('IntendedVsync'))/1e6
    if(budget>0 && budget<1000){
      deadlines++
      if(elapsed>budget)overruns.push({sample:samples.length,overrunMs:Number((elapsed-budget).toFixed(2))})
    }
  }
  samples.sort((a,b)=>a-b)
  const percentile=f=>samples.length?Number(samples[Math.ceil(samples.length*f)-1].toFixed(2)):null
  const rawVersion=/versionName=([a-zA-Z0-9_.+-]+)/.exec(build)?.[1]??null
  return {
    version:rawVersion,
    launchMs:integer(startup,/^\s*TotalTime:\s*(\d+)/m),
    pssKiB:integer(memory,/TOTAL PSS:\s*([\d,]+)/)??integer(memory,/^\s*TOTAL\s+([\d,]+)/m),
    reportedFrames:integer(graphics,/Total frames rendered:\s*(\d+)/),
    reportedJankyFrames:integer(graphics,/Janky frames:\s*(\d+)/),
    sampledWindowFrames:samples.length,frameMsP50:percentile(.50),frameMsP95:percentile(.95),
    frameMsP99:percentile(.99),framesWithDeadlines:deadlines,
    missedDeadlines:deadlines?overruns.length:null,
    worstOverruns:overruns.sort((a,b)=>b.overrunMs-a.overrunMs).slice(0,10)
  }
}
async function main(){
  if(!process.argv.slice(2).every(v=>v==='--cold'))throw Error('Expected only the optional --cold flag.')
  const adb=(...args)=>execFileSync('adb',args,{encoding:'utf8',timeout:45000,maxBuffer:8000000,stdio:['ignore','pipe','pipe']})
  const devices=adb('devices').split(/\r?\n/).filter(line=>/\tdevice\s*$/.test(line))
  if(devices.length!==1)throw Error('Connect one authorized Android device over ADB.')
  if(!adb('shell','pm','path',app).includes('package:'))throw Error('Install the intended Spark build on the test device first.')
  const cold=process.argv.includes('--cold')
  const session=createInterface({input:stdin,output:stderr})
  let startup=''
  try{
    if(cold){
      const answer=await session.question('A cold launch stops Spark and can interrupt drafts. Save work and type START to proceed. ')
      if(answer!=='START')throw Error('Cancelled before changing Spark.')
      startup=adb('shell','am','start','-S','-W','-n',app+'/com.example.MainActivity')
      if(!/Status:\s*ok/.test(startup))throw Error('The Spark launcher did not report a successful startup.')
    }
    await session.question('Open the first screen of the test on the phone, then press Enter to reset frame counters. ')
    adb('shell','dumpsys','gfxinfo',app,'reset')
    await session.question('Exercise the same scrolling, navigation and keyboard sequence on this build. Press Enter when finished. ')
    const output=summarize({startup,
      graphics:adb('shell','dumpsys','gfxinfo',app,'framestats'),
      memory:adb('shell','dumpsys','meminfo',app),
      build:adb('shell','dumpsys','package',app)})
    stdout.write(JSON.stringify(output,null,2)+'\n')
  }finally{session.close()}
}
if(resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  main().catch(err=>{
    console.error(err.name==='Error'&&!err.code&&!err.cmd?err.message:'Could not read Android diagnostics. Check ADB and device permissions.')
    process.exitCode=1
  })
}
