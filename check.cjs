const {chromium}=require('playwright-core'),assert=require('assert/strict'),fs=require('fs')
;(async()=>{
const b=await chromium.launch({channel:'msedge',headless:true})
try{
const p=await b.newPage(),errors=[]
p.setDefaultTimeout(3000)
p.on('pageerror',e=>{console.log(e);errors.push(e)})
for(const path of ['release/WordEcho-Editor.html','WordEcho-Editor.html']){
await p.goto(require('url').pathToFileURL(require('path').resolve(path)).href)
await p.getByRole('heading',{name:'快捷配置'}).waitFor()
}
const click=name=>p.getByRole('button',{name,exact:true}).click()
await p.locator('[type=password]').fill('dummy-test-value')
await click('模型接口')
await click('OpenAI')
await click('人格设定')
await click('事件规则')
await click('条件组')
await p.getByRole('button',{name:'条件',exact:true}).last().click()
await click('运行策略')
await click('JSON')
await click('应用并校验')
await p.setInputFiles('#file','release/config.json')
await click('确认导入')
const [d]=await Promise.all([p.waitForEvent('download'),click('导出配置')])
assert.deepEqual(JSON.parse(fs.readFileSync(await d.path())),require('./release/config.json'))
for(const width of [1280,390]){
await p.setViewportSize({width,height:860})
for(const page of ['快捷配置','模型接口','人格设定','事件规则','运行策略','JSON']){
await click(page)
assert(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),page+' '+width)
if(page==='快捷配置'||page==='事件规则')await p.screenshot({path:`build/${page}${width}.png`})
}}
assert.equal(errors.length,0)
console.log('Editor OK')
}finally{await b.close()}
})()
