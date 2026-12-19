let me=null,owner='server',refs=[],dirty=false,personal=false,readonly=false,accounts=[],state={},view=0
const group=(title,s,open=true)=>`<details ${open?'open':''}><summary>${esc(title)}</summary>${s}</details>`
const options=(dict,value)=>Object.entries(dict).map(([k,t])=>`<option value="${esc(k)}" ${value===k?'selected':''}>${esc(t)}</option>`).join('')
function report(e){if($('dialog').open){let m=$('dialog .err');if(m){m.textContent=e.message;return}}note(e.message||String(e))}
window.addEventListener('unhandledrejection',e=>report(e.reason));window.addEventListener('error',e=>report(e));window.addEventListener('beforeunload',e=>{if(dirty){e.preventDefault();e.returnValue=''}})
function draw(){
 view++;actions=[];let d=$('dialog');if(d.open)d.close()
 let navItem=(n)=>btn(symbols[n],tabs[n],()=>go(n),tab===n?'on':'')
 $('#rail').innerHTML=`<strong>${icons.blocks}WordEcho</strong><small>工作台</small>${navItem(0)}<small>高级设置</small>${[1,2,3,4,5].map(navItem).join('')}${online?`<small>记录与管理</small>${(me.role==='admin'?[6,7,8,9,10]:[6,7]).map(navItem).join('')}<div class=spacer></div>${btn('key-round','修改密码',passwordDialog)}${btn('log-out','退出登录',logout)}`:'<div class=spacer></div>'}<div class=foot>Fabric 1.21.11　·　0.1.2</div>`
 const exportBtn=btn('download',online?'导出':'导出配置',()=>{if(applyRaw()&&valid(c)){download(c,'config.json');if(!online)dirty=false;note('已导出 config.json，不含独立密钥')}},online?'':'primary')
 $('header').innerHTML=(online?topbar():`<span class="row statusbar">${icons.file?icons.file:icons['file-check-2']} 离线配置编辑器</span>`)+`<div class=spacer></div>`+(tab<6?((readonly?'':btn('upload','导入',()=>$('#file').click()))+exportBtn+(online&&!readonly?btn('save','保存并生效',publish,'primary'):'')):'')
 $('main').innerHTML=`<div class=row><h1>${esc(tabs[tab])}</h1><div class=spacer></div>${tab<6?`<span class=tag>${c.rules.filter(x=>x.enabled).length} / ${c.rules.length} 条规则启用</span>`+(readonly?'':btn('rotate-ccw','',()=>{if(confirm('恢复全部默认配置？')){dirty=true;reset(structuredClone(defaults))}},'','恢复默认配置')):'<small>自动刷新</small>'}</div><div id=content></div>`
 if(tab<6){$('#content').innerHTML=[quick,providers,personas,rules,settings,source][tab]();if(readonly)$('#content').querySelectorAll('input,textarea,select,button:not(.list button)').forEach(x=>x.disabled=true)}
 else openView().catch(report)
 if(online)refreshStatus().catch(report)
}
function quick(){
 const r=c.rules.find(r=>r.event==='chat'),p=c.providers[c.primary],a=c.personas[c.active]
 let persona=grid(field(c,'active','默认人格',choices(c.personas),true)+field(a,'provider','人格专用模型',{'':'跟随主模型',...choices(c.providers)})+field(a,'prompt','人格提示词','area',false,'wide'))+`<div class=mini>${btn('plus','新建',()=>editPersona('add'))}${btn('pencil','编辑',()=>editPersona('edit'))}${btn('copy','复制',()=>editPersona('copy'))}${btn('trash-2','删除',deletePersona)}</div>`
 let model=grid(field(c,'primary','主模型',choices(c.providers),true)+field(p,'model','模型 ID')+field(p,'baseUrl','Base URL',null,false,'wide')+field(p,'keyRef',personal?'密钥引用':'密钥引用 / 环境变量',null,true)+field(p,'window','模型上下文上限')+secret(p))
 let chat=grid(field(c,'keywords','唤醒关键词（逗号分隔）')+field(c,'prefix','可选呼叫前缀')+(r?field(r,'chance','普通聊天触发率 (%)'):'')+field(c,'playerCooldown','点名冷却（秒）')+field(c,'enabled','启用 AI')+field(c,'observeChat','读取公共聊天')+(personal?'':field(c,'serverSummary','自动整理服务器概况')+field(c,'serverNotes','服务器背景与规则','area',false,'wide')))
 let budget=grid(fields(c,{context:'单次输入预算（Token）',maxChars:'回复字数上限',dailyCalls:'每日调用上限',dailyTokens:'每日 Token 预算'}))
 let events=['mention','chat','death','gain','move','join','leave','respawn','damage','kill','advancement']
 return `<div class=layout><div>${panel(group('当前 AI · '+c.active,persona))}${panel(group('模型连接',model))}${panel(group('聊天与唤醒',chat)+group('上下文与每日预算',budget))}</div><aside><div class=scene><small>聊天预览 · 示例</small><p>Alex　这里适合建家吗？</p><p><b>[${esc(c.active)}]</b> 旁边有河，留块地种小麦吧。</p></div>${online?panel(head('radio','运行状态')+'<div id=runtime></div>'):''}${panel(head('workflow','常用触发器')+events.map(key=>c.rules.find(x=>x.event===key)).filter(Boolean).map(rule=>field(rule,'enabled',rule.name,null,true)).join('')+'<hr>'+btn('sliders-horizontal','编辑全部规则',()=>go(3)))}</aside></div>`
}
function modal(title,body,submit,ok='确定'){
 let d=$('dialog');d.innerHTML=`<h2>${esc(title)}</h2><form>${body}<p class=err style="color:#ae412e"></p><div class=row><div class=spacer></div><button type=button id=cancel>取消</button><button class=primary>${esc(ok)}</button></div></form>`
 $('#cancel').onclick=()=>d.close();d.querySelector('form').onsubmit=async e=>{e.preventDefault();const b=e.submitter;b.disabled=true;try{await submit();d.close()}catch(err){report(err)}finally{b.disabled=false}};d.showModal()
}
function editPersona(mode){
 const old=c.active,x=mode==='add'?{prompt:'',provider:'',chance:100}:structuredClone(c.personas[old]);let name=mode==='add'?'':mode==='copy'?old+' 副本':old
 modal({add:'新建人格',edit:'编辑人格',copy:'复制人格'}[mode],grid(`<label>名称<input id=pname required maxlength=64 value="${esc(name)}"></label><label>专用模型<select id=pmodel>${options({'':'跟随主模型',...choices(c.providers)},x.provider)}</select></label><label class=wide>人格提示词<textarea id=pprompt required rows=6>${esc(x.prompt)}</textarea></label><label>事件发言率 (%)<input type=number min=0 max=100 id=pchance required value="${x.chance}"></label><label class=toggle><input type=checkbox id=pdefault checked>设为默认人格</label>`),()=>{
  let k=$('#pname').value.trim(),prompt=$('#pprompt').value.trim();if(!k||!prompt||k in c.personas&&!(mode==='edit'&&k===old))throw Error('名称重复，或名称与提示词为空')
  if(mode==='edit'&&old!==k){delete c.personas[old];c.rules.forEach(r=>{if(r.persona===old)r.persona=k})}
  c.personas[k]={prompt,provider:$('#pmodel').value,chance:+$('#pchance').value};if($('#pdefault').checked||mode==='edit')c.active=k;person=k;dirty=true;draw();note('人格已更新，请保存或导出配置')
 },'应用人格')
}
function deletePersona(){let k=c.active,remaining=Object.keys(c.personas).filter(x=>x!==k);if(!remaining.length)return note('请至少保留一个人格');if(!confirm(`删除「${k}」并让引用它的规则跟随新默认人格「${remaining[0]}」？`))return;delete c.personas[k];c.rules.forEach(r=>{if(r.persona===k)r.persona=''});person=c.active=remaining[0];dirty=true;draw()}
