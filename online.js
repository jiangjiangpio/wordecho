tabs[0]='简单配置';tabs.push('对话历史','行为与调用','服务器终端','用户管理','Web 设置');symbols.push('history','scroll-text','terminal','users','globe')
let revision='',page=0,generation=0,refreshing=false
const roles={admin:'管理员',user:'普通用户',readonly:'只读用户'},types={player:'玩家发言',reply:'AI 回复',event:'触发事件',action:'AI 行为',call:'API 请求',command:'终端命令',config:'配置修改',account:'账号活动',audit:'管理操作'}
const timestamp=t=>new Date(t).toLocaleString('zh-CN',{hour12:false}),empty='<div class=empty>暂无记录</div>',ownerName=id=>id==='server'?'服务器 AI':accounts.find(x=>x.id===id)?.username||me.username
async function api(path,method='GET',data,who=owner){
 const res=await fetch('/api/'+path+(path.includes('?')?'&':'?')+'owner='+encodeURIComponent(who),{method,headers:{'Content-Type':'application/json','X-WordEcho':'1'},body:data===undefined?undefined:JSON.stringify(data)})
 if(res.status===401){dirty=false;location.replace('/');throw Error('登录已过期')}
 const x=await res.json();if(!res.ok)throw Error(x.error||'操作失败');return x
}
async function boot(){
 me=await api('me','GET',undefined,'');readonly=me.role==='readonly';if(me.role==='admin')accounts=await api('users');else owner=me.id
 await loadOwner(owner);setInterval(poll,3500)
}
async function loadOwner(id){
 let gen=++generation;const result=await api('config','GET',undefined,id);if(gen!==generation)return
 owner=id;personal=id!=='server';state={};refs=result.keys;revision=result.revision;keys=Object.create(null);dirty=false
 if(personal){result.config.coordinates=false;result.config.serverSummary=false}
 reset(result.config)
}
function topbar(){return `<span id=who class="row statusbar">${icons['shield-check']} ${esc(me.username)} · ${roles[me.role]}</span>`+(me.role==='admin'?`<select aria-label="切换工作区" onchange="switchOwner(this)">${options({server:'服务器 AI',...Object.fromEntries(accounts.map(u=>[u.id,u.username+' 的 AI']))},owner)}</select>`:'')+`<span class="tag wait" id=connection>连接中</span>`}
async function switchOwner(el){if(dirty&&!confirm('切换将放弃未保存的修改，继续吗？')){el.value=owner;return}try{await loadOwner(el.value)}catch(e){el.value=owner;report(e)}}
async function publish(){
 if(!applyRaw()||!valid(c))return
 if(personal){c.coordinates=false;c.serverSummary=false}
 const target=owner;let sentKeys=Object.fromEntries(Object.entries(keys).filter(([k,v])=>v&&Object.values(c.providers).some(p=>p.keyRef===k)))
 $('#desk').inert=true;$('#rail').inert=true
 try{await api('config','PUT',{config:c,revision,keys:sentKeys});await loadOwner(target);note(personal&&!accounts.find(a=>a.id===target)?.player&&!state.player?'已保存，绑定游戏玩家后生效':'配置已保存并热加载')}
 finally{$('#desk').inert=false;$('#rail').inert=false}
}
async function logout(){if(dirty&&!confirm('有未保存的配置，仍要退出吗？'))return;await api('logout','POST');dirty=false;location.replace('/')}
function passwordDialog(){modal('修改密码','<label>原密码<input id=old type=password required autocomplete=current-password></label><br><label>新密码<input id=newpw type=password minlength=8 required autocomplete=new-password></label>',async()=>{await api('password','POST',{old:$('#old').value,password:$('#newpw').value});dirty=false;location.replace('/')},'修改并重新登录')}
async function refreshStatus(){
 let current=view,x=await api('state');if(current!==view)return;state=x
 $('#connection').className='tag';$('#connection').textContent='已连接 · '+x.port
 if($('#runtime'))$('#runtime').innerHTML=`<b>${x.enabled?(x.busy?'正在请求':'待命'):'未运行'}</b>　队列 ${x.queue}<p>${esc(x.stats)}</p><small>${x.shared?'共用游戏端口':'独立 Web 端口'} · ${x.port}</small>`+(personal?`<p>${x.player?'绑定玩家 · '+esc(x.player):'请联系管理员绑定玩家'}</p>`:'')
 if($('#world'))$('#world').textContent=`第 ${x.day} 天 · ${x.weather} · ${x.players.length} 人在线　${x.players.join('、')}`
 if($('#tasks'))$('#tasks').innerHTML=x.tasks.map(t=>`<div class=line>${esc(ownerName(t.id))} · ${t.busy?'请求中':'空闲'} · 队列 ${t.queue}　${esc(t.stats)}</div>`).join('')
}
async function poll(){if(refreshing||document.hidden)return;refreshing=true;try{await refreshStatus();if(tab===6||tab===7)await rows();if(tab===8)await refreshTerm()}catch(e){if($('#connection')){$('#connection').className='tag bad';$('#connection').textContent='连接中断'}}finally{refreshing=false}}
async function openView(){
 if(tab===6||tab===7){page=0;const kinds=tab===6?['player','reply']:['call','event','action','command','config','audit','account'];$('#content').innerHTML=panel(`<div class="row filter"><select id=kind>${options({[kinds.join(',')]:'全部类型',...Object.fromEntries(kinds.map(k=>[k,types[k]]))},kinds.join(','))}</select><input type=date id=date aria-label="按日期筛选"><input id=query placeholder="搜索内容 / 模型 / 人格"><button onclick="page=0;rows()">查询</button>${readonly?'':'<button class=danger onclick="clearRecords()">清除记录</button>'}</div><div id=records></div><div class="row mini"><button id=prev onclick="page--;rows()">上一页</button><span id=pagenum></span><button id=next onclick="page++;rows()">下一页</button></div>`);$('#kind').onchange=$('#date').onchange=()=>{page=0;rows()};$('#query').onkeydown=e=>{if(e.key==='Enter'){page=0;rows()}};return rows()}
 if(tab===8)return terminal();if(tab===9)return userAdmin();if(tab===10)return webSettings()
}
let rowsVersion=0
async function rows(){
 let gen=++rowsVersion,current=view;let list=await api('history?'+new URLSearchParams({page,date:$('#date').value,types:$('#kind').value,q:$('#query').value}));if(current!==view||gen!==rowsVersion)return
 $('#records').innerHTML=table(list.slice(0,30));$('#prev').disabled=page<=0;$('#next').disabled=list.length<=30;$('#pagenum').textContent=`第 ${page+1} 页`
}
function table(list){return !list.length?empty:`<div class=scroll><table><thead><tr><th>时间</th><th>类型</th><th>内容与结果</th></tr></thead><tbody>${list.map(x=>`<tr><td>${timestamp(x.start||x.at)}</td><td><span class="tag ${x.success===false?'bad':''}">${esc(types[x.type]||x.type)}</span></td><td class=text>${x.type==='call'?`<b>${esc(x.persona)} · ${esc(x.model)}</b><br><small>${x.http?'HTTP '+x.http:'无 HTTP 状态'} · ${x.ms} ms · ${x.tokens||'未报告'} Token</small><br>`:''}${esc(x.detail)}</td></tr>`).join('')}</tbody></table></div>`}
async function clearRecords(){let date=$('#date').value;if(!confirm(`清除「${ownerName(owner)}」${date||'全部日期'}的所有对话、调用和行为记录？此操作不按关键词或类型筛选。`))return;await api('history?date='+date,'DELETE');page=0;await rows();note('记录已清除')}
function terminal(){
 $('#content').innerHTML=panel(head('terminal','Minecraft 控制台')+'<div id=world class=hint></div><pre class=log id=logs></pre><form id=run class="row filter"><input required id=cmd maxlength=2048 placeholder="输入 Minecraft 命令，如 list" autocomplete=off><button class=primary>执行</button></form><pre id=feedback>等待命令</pre>')+panel(group('任务与队列','<div id=tasks></div>')+group('命令历史 · 全服','<div id=commands></div>')+group('AI 请求 · 当前工作区','<div id=calls></div>'))
 $('#run').onsubmit=async e=>{e.preventDefault();let command=$('#cmd').value,box=$('#feedback');e.submitter.disabled=true;box.textContent='正在执行…';try{let r=await api('terminal','POST',{command});if(!box.isConnected)return;box.textContent=r.result;$('#cmd').value='';await refreshTerm()}catch(e){box.textContent=e.message}finally{if($('#run button'))$('#run button').disabled=false}}
 return refreshTerm()
}
async function refreshTerm(){let current=view,r=await api('terminal');if(current!==view)return;let el=$('#logs'),bottom=el.scrollTop+el.clientHeight>=el.scrollHeight-25;el.textContent=r.logs.join('\n');if(bottom)el.scrollTop=el.scrollHeight;$('#commands').innerHTML=table(r.commands);$('#calls').innerHTML=table(r.calls)}
async function userAdmin(){
 let current=view,list=await api('users');if(current!==view)return;accounts=list
 $('#content').innerHTML=panel(`<div class=row>${head('users','本地账号')}<div class=spacer></div>${btn('plus','创建用户',createUser,'primary')}</div><p class=hint>绑定玩家后，该玩家的聊天和游戏事件由个人 AI 接管，回复仅本人可见。留空则使用服务器 AI。修改权限会使该用户重新登录。</p><div class=scroll><table><tr><th>账号</th><th>角色</th><th>游戏玩家名</th><th>启用</th><th>操作</th></tr>${list.map((x,i)=>`<tr id="u${i}"><td>${esc(x.username)}${x.id===me.id?'（我）':''}<br><small>${timestamp(x.createdAt)}</small></td><td><select ${x.id===me.id?'disabled':''}>${options(roles,x.role)}</select></td><td><input type=text value="${esc(x.player)}" placeholder="未绑定" maxlength=32></td><td><input type=checkbox ${x.active?'checked':''} ${x.id===me.id?'disabled':''}></td><td><div class=row>${btn('check','保存',()=>accountChange(i,false))}${x.id!==me.id?btn('trash-2','',()=>accountChange(i,true),'danger','删除账号'):''}</div></td></tr>`).join('')}</table></div>`)
}
function createUser(){modal('创建账号',grid(`<label>用户名<input id=uname required minlength=3 maxlength=32></label><label>角色<select id=urole>${options(roles,'user')}</select></label><label class=wide>密码<input type=password required minlength=8 maxlength=256 id=upw autocomplete=new-password></label>`),async()=>{await api('users','POST',{action:'create',username:$('#uname').value,role:$('#urole').value,password:$('#upw').value});accounts=await api('users');draw();note('账号已创建')})}
async function accountChange(i,del){let x=accounts[i],r=$('#u'+i);if(del&&!confirm(`删除账号 ${x.username}？将注销会话，数据目录保留。`))return
 await api('users','POST',{action:del?'delete':'update',id:x.id,role:r.querySelector('select').value,player:r.querySelector('input[type=text]').value,active:r.querySelector('input[type=checkbox]').checked});if(del&&owner===x.id)owner='server';accounts=await api('users');if(del)await loadOwner(owner);else draw();note('账号已更新')}
async function webSettings(){
 const current=view,w=await api('web'),info=await api('state');if(current!==view)return
 const labels=['版本','世界天数','难度','人数上限','维度','在线','服务器说明','历史统计'];let flags=Object.fromEntries(labels.map(x=>[x,w.summaryFields.includes(x)]))
 const input=(key,label,type='text')=>`<label>${esc(label)}<input id="w-${key}" type="${type}" required value="${esc(w[key])}"></label>`,check=(k,l,on)=>`<label class=toggle><input id="w-${k}" type=checkbox ${on?'checked':''}>${esc(l)}</label>`
 $('#content').innerHTML=panel(head('globe','访问与登录')+`<p class=hint>当前：${info.shared?'与游戏共用端口':'独立监听'} ${info.port}。端口设为 -1 时，勾选共用则使用游戏端口，取消则加一；正数固定为独立端口。监听变更将重启 Web 服务。</p>`+grid(input('bind','监听地址')+input('port','Web 端口','number')+input('singleplayerFallbackPort','未开放 LAN 的回退端口','number')+input('sessionMinutes','登录有效期（分钟）','number')+input('historyDays','记录保留天数','number')+check('shareGamePort','共用游戏端口',w.shareGamePort)+check('registration','开放注册',w.registration)+check('enabled','启用 Web 服务',w.enabled)))+panel(group('服务器 AI 可读取的摘要字段',grid(labels.map((k,i)=>check('s'+i,k,flags[k])).join(''))+`<p class=hint>个人 AI 不发送服务器原始摘要。坐标在服务器 AI 的运行策略中单独控制。</p><details><summary>查看当前摘要</summary><pre>${esc(info.summary||'未生成')}</pre></details>`)+group('个人 AI 允许使用的 Base URL',`<label>每行填写一个完整接口地址，保留所有使用中的档案地址。<textarea id=bases>${esc(w.allowedApiBases.join('\n'))}</textarea></label>`))+`<div class=mini>${btn('save','保存 Web 设置',()=>save(false),'primary')}${btn('rotate-ccw','保存并重启 Web',()=>save(true))}</div>`
 async function save(restart){let next={...w};for(let key of Object.keys(w)){let el=$('#w-'+key);if(el)next[key]=el.type==='checkbox'?el.checked:el.type==='number'?+el.value:el.value.trim()}
  if(!next.enabled&&!confirm('停用 Web 后需在本地修改 web.json 并执行 /wm reload 才能恢复。继续吗？'))return
  next.summaryFields=labels.filter((k,i)=>$('#w-s'+i).checked);next.allowedApiBases=$('#bases').value.split('\n').map(s=>s.trim()).filter(Boolean);if(restart)next.restart=true
  let result=await api('web','PUT',next);if(result.restart){$('#content').innerHTML=panel('<h2>Web 正在重启</h2><p>请根据游戏日志中的实际端口重新访问并登录。</p>');refreshing=true}else{note('Web 设置已更新');await webSettings()}
 }
}
