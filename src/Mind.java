package wordecho;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.WorldSavePath;
import net.minecraft.text.Text;
import static wordecho.WordEcho.*;
import static wordecho.Config.*;
import wordecho.Brain.Job;
import java.nio.file.*;
import java.util.*;
final class Mind {
 final String owner;
 final Brain brain;
 final boolean personal;
 final Journal log;
 Config cfg;
 Map<String,String> keys;
 boolean enabled;
  long last,chatAt;
 final List<Job> queue=new ArrayList<>();
 final ArrayDeque<String> history=new ArrayDeque<>();
 final Map<String,Long> cooldown=new HashMap<>();
 final Map<UUID,Sample> samples=new HashMap<>();
 final Map<String,Job> pending=new LinkedHashMap<>();
 String weather="",time="",lastMessage="";

 Mind(String id,Path state,Journal journal)throws Exception{
  owner=id;personal=!owner.equals("server");log=journal;
  Files.createDirectories(state);
  brain=new Brain(state,owner,log);
 }
 void apply(Config next,Map<String,String> secrets){
  cfg=next;keys=secrets;enabled=cfg.enabled();queue.clear();pending.clear();cooldown.clear();samples.clear();history.clear();chatAt=System.currentTimeMillis();
  brain.worker.execute(brain.failures::clear);summarize();
 }
 void close(){enabled=false;brain.close();}
 void chat(ServerPlayerEntity p,String text){
  if(!enabled)return;
  chatAt=System.currentTimeMillis();
  if(text.regionMatches(true,0,cfg.prefix(),0,cfg.prefix().length()))event(p,"mention",text.substring(cfg.prefix().length()).strip(),1);
  else if(cfg.called(text))event(p,"mention",text,1);
  else if(cfg.observeChat())event(p,"chat",text,1);
 }
 void summarize(){
  if(personal||!cfg.serverSummary()){brain.summary="";return;}
  var w=server.getOverworld();
  var data=new LinkedHashMap<String,Object>();
  data.put("版本","1.21.11");data.put("世界天数",w.getTimeOfDay()/24000+1);
  data.put("难度",w.getDifficulty().getName());data.put("人数上限",server.getMaxPlayerCount());
  data.put("维度",server.getWorldRegistryKeys().stream().limit(20).map(k->k.getValue().toString()).toList());
  data.put("在线",server.getPlayerManager().getPlayerList().stream().limit(40).map(WordEcho::name).filter(n->Arrays.stream(cfg.blocked().split(",")).noneMatch(v->v.strip().equalsIgnoreCase(n))).toList());
  data.put("服务器说明",Brain.clip(cfg.serverNotes(),500));
  data.keySet().retainAll(policy.summaryFields());
  brain.snapshot(data,server.getSavePath(WorldSavePath.STATS),policy.summaryFields().contains("历史统计"));
 }
 void remember(String s){history.add(s);while(history.size()>cfg.history())history.removeFirst();}
 public void event(ServerPlayerEntity p,String type,String detail,int count){
  var current=server;
  if(current==null||!current.isOnThread()||!enabled)return;
  String who=p==null?"World":name(p);
  if(p!=null&&Arrays.stream(cfg.blocked().split(",")).anyMatch(x->x.strip().equalsIgnoreCase(who)))return;
  boolean direct=type.equals("talk")||type.equals("mention")||type.equals("chat");
  long now=System.currentTimeMillis();
  if(direct)log.add(owner,"player",who+": "+Brain.clip(detail,500));
  if(type.equals("chat"))remember(who+": "+detail);
  if(mute&&!direct)return;
  var data=new HashMap<String,String>();
  data.put("player",who);data.put("event",type);data.put("detail",Brain.clip(detail,500));data.put("count",""+count);
  data.put("online",""+server.getCurrentPlayerCount());data.put("weather",weather);data.put("time",time);
  data.put("dimension",p==null?"minecraft:overworld":dim(p));
  if(p!=null){data.put("health",""+p.getHealth());if(cfg.coordinates()&&!personal)data.put("pos",p.getBlockPos().toShortString());}
  for(var r:cfg.rules()){
   if(!r.enabled()||!r.event().equals(type)||!r.when().test(data))continue;
   String persona=r.persona().isEmpty()?cfg.active():r.persona();
   Job j=new Job(now,r.priority(),p==null?null:p.getUuid(),data,r,persona,direct);
   if(cfg.mergeSeconds()>0&&Set.of("gain","loss","damage","attack","break","place","craft","kill","trade").contains(type)){
    String k=who+":"+type+":"+detail;
    var old=pending.get(k);
    if(old!=null)old.data().put("count",""+(Integer.parseInt(old.data().get("count"))+count));
    else if(pending.size()<cfg.queue()*4)pending.put(k,j);
   }else offer(j);
   return;
  }
 }
 void offer(Job j){
  long now=System.currentTimeMillis();
  String key=j.direct()&&!j.rule().event().equals("chat")?"direct:"+j.id():j.rule().name()+":"+j.id();
  if(cooldown.getOrDefault(key,0L)>now){
   if(j.direct()&&!j.rule().event().equals("chat"))privateMsg(j,"提问冷却中");return;
  }
  if(Math.random()*100>=j.rule().chance()||!j.direct()&&Math.random()*100>=cfg.personas().get(j.persona()).chance())return;
  if(!j.direct()&&(mute||last+cfg.cooldown()*1000L>now))return;
  cooldown.put(key,now+1000L*Math.max(j.rule().cooldown(),j.direct()?cfg.playerCooldown():0));
  log.add(owner,"event",j.data().get("player")+" · "+j.rule().name()+" · "+j.data().get("detail")+" ×"+j.data().get("count"));
  queue.add(j);
  queue.sort(Comparator.comparing(Job::direct).thenComparingInt(Job::rank).reversed());
  if(queue.size()>cfg.queue()){var lost=queue.removeLast();if(lost.direct())privateMsg(lost,"队列已满");}
 }
 void privateMsg(Job j,String msg){
  var p=j.id()==null?null:server.getPlayerManager().getPlayer(j.id());
  if(p!=null)p.sendMessage(Text.literal(msg));
 }
 void tick(MinecraftServer s){
  long now=System.currentTimeMillis();
  if(s.getTicks()%1200==0)summarize();
  if(s.getTicks()%cfg.sampleTicks()==0){
   cooldown.values().removeIf(t->t<=now);
   for(var p:s.getPlayerManager().getPlayerList())if(route(p)==this)samples.computeIfAbsent(p.getUuid(),k->new Sample()).read(p,this);
   var w=s.getOverworld();
   String sky=w.isThundering()?"thunder":w.isRaining()?"rain":"clear",phase=w.getTimeOfDay()%24000<13000?"day":"night";
   if(s.getPlayerManager().getPlayerList().stream().anyMatch(p->route(p)==this)){
    if(!sky.equals(weather)&&!weather.isEmpty())event(null,"weather",sky,1);
    if(!phase.equals(time)&&!time.isEmpty())event(null,"time",phase,1);
    if(cfg.idleSeconds()>0&&now-chatAt>=cfg.idleSeconds()*1000L){event(null,"idle","",1);chatAt=now;}
   }else chatAt=now;
   time=phase;weather=sky;
  }
  pending.values().removeIf(j->{if(now-j.at()<cfg.mergeSeconds()*1000L)return false;offer(j);return true;});
  if(brain.busy||queue.isEmpty())return;
  Job j=queue.removeFirst();
  if(now-j.at()>cfg.expiry()*1000L||s.getCurrentPlayerCount()==0||!j.direct()&&(mute||now<last+cfg.cooldown()*1000L))return;
  if(j.id()!=null&&s.getPlayerManager().getPlayer(j.id())==null&&!j.rule().event().equals("leave"))return;
  if(!j.direct())last=now;
  var config=cfg;
  brain.submit(cfg,j,List.copyOf(history),keys,v->s.execute(()->{
   if(server!=s||!enabled||paused||config!=cfg||!j.direct()&&mute)return;
   if(v==null){if(j.direct()&&!j.rule().event().equals("chat")&&j.rule().action().equals("ai"))privateMsg(j,"AI 暂不可用，请检查密钥、接口和预算");return;}
   if(v.equals("[SKIP]"))log.add(owner,"action","模型选择跳过");
   if(v.isBlank()||v.equals("[SKIP]")||!j.direct()&&v.equals(lastMessage)||System.currentTimeMillis()-j.at()>cfg.expiry()*1000L)return;
   String line="["+j.persona()+"] "+v;
   if(personal){for(var target:s.getPlayerManager().getPlayerList())if(route(target)==this)target.sendMessage(Text.literal(line));remember(line);}
   else if(j.rule().scope().equals("self"))privateMsg(j,line);
   else{
    for(var p:s.getPlayerManager().getPlayerList())if(j.rule().scope().equals("all")||dim(p).equals(j.data().get("dimension")))p.sendMessage(Text.literal(line));
    if(j.rule().scope().equals("all")){if(!j.rule().event().equals("chat"))remember(G.toJson(j.data()));remember(line);}
   }
   lastMessage=v;
   log.add(owner,"reply",line);
  }));
 }
}
