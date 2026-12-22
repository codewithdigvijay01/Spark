import {test} from 'node:test'
import assert from 'node:assert/strict'
import {summarize} from '../ops/device-profile.mjs'

test('Android profiling retains measured fields only and leaves missing measurements empty',()=>{
  const report=summarize({build:'versionName=1.4\n unrelated',startup:'TotalTime: 422',
    memory:'TOTAL PSS: 123,456',graphics:'Total frames rendered: 120\nJanky frames: 2 (1.67%)\nFlags,IntendedVsync,FrameCompleted,\n0,15000000,22000000,\n1,0,40000000,\n0,35000000,52000000,\n0,100,0,\n'})
  assert.deepEqual(report,{version:'1.4',launchMs:422,pssKiB:123456,reportedFrames:120,reportedJankyFrames:2,
    sampledWindowFrames:2,frameMsP50:7,frameMsP95:17,frameMsP99:17,framesWithDeadlines:0,missedDeadlines:null,worstOverruns:[]})
  const unavailable=summarize({})
  assert.equal(unavailable.frameMsP50,null)
  assert.equal(unavailable.pssKiB,null)
  assert.equal(unavailable.reportedJankyFrames,null)
  assert.equal(unavailable.launchMs,null)
})

test('Mixed frame budgets use actual per-frame deadlines without guessing a display rate',()=>{
  const report=summarize({build:'versionName=1.4.1-cp1',graphics:[
    'Flags,IntendedVsync,FrameDeadline,FrameCompleted,',
    '0,1000000,17666667,13000000,',
    '0,20000000,28333333,32000000,',
    '0,,28333333,32000000,',
    '0,31000000,9223372036854775807,39000000,',
    'Flags,FrameCompleted,IntendedVsync,FrameDeadline,',
    '0,59000000,40000000,51000000,',
    '1,99000000,60000000,70000000,'
  ].join('\n')})
  assert.equal(report.version,'1.4.1-cp1')
  assert.equal(report.sampledWindowFrames,4)
  assert.equal(report.frameMsP99,19)
  assert.equal(report.framesWithDeadlines,3)
  assert.equal(report.missedDeadlines,2)
  assert.deepEqual(report.worstOverruns,[{sample:4,overrunMs:8},{sample:2,overrunMs:3.67}])
  assert.equal(report.fps,undefined)
})
