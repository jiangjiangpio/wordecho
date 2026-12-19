package wordecho;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.stat.Stats;
import net.minecraft.entity.EquipmentSlot;
import java.util.*;
import static wordecho.WordEcho.*;
class Sample {
 String world,biome,team,gear;
 Map<String,Integer> inv;
 double x,y,z,distance;
 int trades;boolean low;
 void read(ServerPlayerEntity p,Mind mind){
  var items=new HashMap<String,Integer>();
  for(int i=0;i<p.getInventory().size();i++){
   var s=p.getInventory().getStack(i);
   if(!s.isEmpty())items.merge(item(s),s.getCount(),Integer::sum);
  }
  String w=dim(p),b=p.getEntityWorld().getBiome(p.getBlockPos()).getKey().map(k->k.getValue().toString()).orElse(""),t=p.getScoreboardTeam()==null?"":p.getScoreboardTeam().getName();
  String g=item(p.getEquippedStack(EquipmentSlot.HEAD))+","+item(p.getEquippedStack(EquipmentSlot.CHEST))+","+item(p.getEquippedStack(EquipmentSlot.LEGS))+","+item(p.getEquippedStack(EquipmentSlot.FEET));
  int n=p.getStatHandler().getStat(Stats.CUSTOM.getOrCreateStat(Stats.TRADED_WITH_VILLAGER));
  if(inv!=null){
   if(!world.equals(w)){mind.event(p,"dimension",w,1);distance=0;}
   else{
    distance+=Math.sqrt(p.squaredDistanceTo(x,y,z));
    if(distance>=mind.cfg.moveDistance()){
     mind.event(p,"move",p.isGliding()?"glide":p.isSwimming()?"swim":p.isSprinting()?"sprint":"travel",(int)distance);distance=0;
    }
    if(!b.equals(biome))mind.event(p,"biome",b,1);
   }
   if(!t.equals(team))mind.event(p,"team",t,1);
   if(!g.equals(gear))mind.event(p,"equipment",g,1);
   if(n>trades)mind.event(p,"trade","villager",n-trades);
   if(!low&&p.getHealth()<=6&&p.isAlive())mind.event(p,"low","",1);
   items.forEach((k,v)->{int diff=v-inv.getOrDefault(k,0);if(diff>0)mind.event(p,"gain",k,diff);});
   inv.forEach((k,v)->{int diff=v-items.getOrDefault(k,0);if(diff>0)mind.event(p,"loss",k,diff);});
  }
  world=w;biome=b;team=t;gear=g;trades=n;inv=items;x=p.getX();y=p.getY();z=p.getZ();low=p.getHealth()<=6;
 }
}
