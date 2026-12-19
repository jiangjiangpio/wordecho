package wm.test;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;

public class LocalSmoke implements ClientModInitializer {
 private int stage;
 private int attempts;
 private Object previousScreen;
 private boolean chat, status;
 public void onInitializeClient(){
  ClientLifecycleEvents.CLIENT_STARTED.register(client->{
   System.out.println("[LocalSmoke] client started");
   client.options.pauseOnLostFocus=false;
  });
  ClientReceiveMessageEvents.GAME.register((message,overlay)->{
   String text=message.getString();
   if(text.contains("WorldMind enabled=true"))status=true;
   if(text.contains("LOCAL-SMOKE"))chat=true;
  });
  ClientTickEvents.END_CLIENT_TICK.register(client->{
   if(previousScreen!=client.currentScreen){
    previousScreen=client.currentScreen;
    System.out.println("[LocalSmoke] screen "+previousScreen);
   }
   if(stage<4&&++attempts>2200){
    System.err.println("[LocalSmoke] timed out at "+stage+" on "+client.currentScreen);
    stage=4;
    client.scheduleStop();
   }
   if((stage==0||stage==2)&&client.getOverlay()==null&&attempts>20){
    stage++;
    System.out.println("[LocalSmoke] creating world "+stage);
    CreateWorldScreen.showTestWorld(client,()->client.setScreen(new TitleScreen()));
   }else if((stage==1||stage==3)&&client.currentScreen instanceof CreateWorldScreen screen){
    try{
     screen.getWorldCreator().setWorldName("WorldMindSmoke-"+stage);
     var create=CreateWorldScreen.class.getDeclaredMethod("method_2736");
     create.setAccessible(true);
     create.invoke(screen);
    }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
   }else if((stage==1||stage==3)&&client.world!=null&&client.player!=null&&client.currentScreen==null){
    if(client.player.age%120==0){
     if(!status)client.getNetworkHandler().sendChatCommand("wm status");
     if(!chat)client.getNetworkHandler().sendChatMessage("@AI Local smoke test");
    }
    if(chat&&status){
     System.out.println("[LocalSmoke] PASSED world "+stage);
     chat=false;status=false;
     if(stage==1){stage=2;client.disconnect(new TitleScreen(),false);}
     else {stage=4;client.scheduleStop();}
    }
   }
  });
 }
}
