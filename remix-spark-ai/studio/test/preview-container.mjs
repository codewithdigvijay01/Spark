// Uses the real networkless renderer with small, trusted local fixtures.
// Does not submit code or screenshots to a model or an external service.
import {runContainer,compareScreens} from '../src/sandbox.mjs'
import {PNG} from 'pngjs'
import {writeFileSync,mkdirSync} from 'node:fs'
import {join} from 'node:path'
import assert from 'node:assert/strict'
const image=process.env.STUDIO_RENDER_IMAGE||'spark-runner:3'
const destination=process.env.STUDIO_SCREEN_OUTPUT
async function capture(label,color,width=390) {
  const files={'index.html':'<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><link rel="stylesheet" href="./theme.css"><title>Local test</title><main><h1>Preview check</h1><div></div><p id="status">Loading</p></main><script src="app.js"></script></html>',
    'theme.css':'body{margin:0;background:#fcfcfc;font:18px sans-serif}main{padding:32px}div{background:'+color+';width:132px;height:80px;border-radius:16px}',
    'app.js':"document.getElementById('status').textContent='Local assets loaded'"}
  const result=await runContainer({files,action:'capture_preview',width,image,onLog:console.log})
  assert.equal(result.skipped,false,'A Chromium-capable runner image is required')
  assert.equal(result.exit,0,result.output)
  const pixels=PNG.sync.read(result.png)
  assert.equal(pixels.width,width)
  assert.equal(pixels.height,844)
  const center=(160*width+90)*4
  assert.equal(pixels.data.subarray(center,center+3).toString('hex'),color.slice(1))
  if(destination){
    mkdirSync(destination,{recursive:true})
    writeFileSync(join(destination,label+'.png'),result.png)
  }
  console.log(label,width+'x844',result.png.length,'bytes')
  return result.png
}
const before=await capture('before','#242933')
const after=await capture('after','#525f76')
const metrics=compareScreens(before,after)
assert(metrics.changedPixels>9700 && metrics.changedPixels<12000)
assert.equal(compareScreens(before,before).changedPixels,0)
console.log('PASS',metrics,'unchanged pair = 0')
