const fs=require('fs')
const events={talk:'主动提问',mention:'呼叫 AI',chat:'公共聊天',death:'玩家死亡',gain:'获得物品',move:'长途移动',join:'进入服务器',leave:'离开服务器',respawn:'复活',damage:'受伤',kill:'击杀生物',pvp:'玩家击杀',dimension:'切换维度',weather:'天气变化',time:'昼夜交替',idle:'冷场',break:'破坏方块',use:'使用物品',interact:'方块交互',entity:'实体交互',attack:'发动攻击',loss:'物品减少',biome:'跨群系',low:'生命垂危',team:'队伍变化',equipment:'更换装备',advancement:'获得进度',place:'放置方块',craft:'合成物品',trade:'村民交易'}
const provider={protocol:'deepseek',baseUrl:'https://api.deepseek.com',model:'deepseek-v4.1-flash',window:1000000,keyRef:'DEEPSEEK_API_KEY',stream:false,timeout:40,retries:1,maxOutput:512,temperature:-1,topP:-1,headers:{},extra:{}}
const config={schemaVersion:1,enabled:true,prefix:'@AI',observeChat:true,coordinates:false,blocked:'',primary:'DeepSeek',fallback:'',active:'观察者',cooldown:45,playerCooldown:6,moveDistance:200,sampleTicks:20,idleSeconds:600,mergeSeconds:4,queue:24,expiry:60,context:8192,history:100,keepDays:30,memoryLimit:500,maxChars:180,dailyCalls:300,dailyTokens:500000,debug:false,
providers:{DeepSeek:provider,OpenAI:{...provider,protocol:'responses',baseUrl:'https://api.openai.com/v1',model:'gpt-6.2-sol',window:512000,keyRef:'OPENAI_API_KEY'}},
personas:Object.fromEntries(Object.entries({观察者:'你是世界的意识。用简短自然的中文参与玩家聊天，留意共同经历。',损友:'你是幽默的老朋友，善意调侃，别嘲笑新手。',向导:'你是生存向导，给出准确可行的建议，未知就直说。',史官:'用古风短句记录冒险者的故事。'}).map(([name,prompt])=>[name,{prompt,provider:'',chance:100}])),
rules:Object.keys(events).map((event,i)=>({name:events[event],event,enabled:'talk mention death gain move join pvp dimension idle advancement'.split(' ').includes(event),priority:i<2?100:60-i,chance:i<2?100:event=='move'?10:event=='chat'?5:70,cooldown:i<2?0:90,persona:'',scope:'all',action:'ai',text:'',remember:['death','pvp','dimension','advancement','gain'].includes(event),when:{op:'and',children:event=='gain'?[{field:'detail',op:'contains',value:'diamond'}]:[]}}))}
Object.assign(config.rules.find(r=>r.event==='chat'),{enabled:true,priority:80,chance:25,cooldown:15,text:'自然参与公屏发言。若明显是玩家间的闲聊且无需你参与，可以仅输出 [SKIP]。'})
Object.assign(config,{keywords:'小麦,WordEcho',serverSummary:true,serverNotes:'',playerCooldown:5,expiry:120})
config.providers['第三方 Flash']={...provider,baseUrl:'https://example.invalid/v1'}
provider.model='deepseek-flash'
config.providers.OpenAI.window=1050000
for(const p of Object.values(config.providers))Object.assign(p,{effort:'low',web:false,maxOutput:2048,timeout:90})
for(let name of ['resources/default.json','release/config.json'])fs.writeFileSync(name,JSON.stringify(config,null,2))
module.exports={config,events}
