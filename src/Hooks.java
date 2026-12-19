package wordecho.hooks;
import wordecho.WordEcho;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.advancement.*;
import net.minecraft.item.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.*;

@Mixin(targets="net.minecraft.class_3242$1",remap=false)
abstract class HttpHook{
 @Inject(method="initChannel(Lio/netty/channel/Channel;)V",at=@At("RETURN"),remap=false,require=0)
 private void wordecho$detect(io.netty.channel.Channel channel,CallbackInfo ci){
  wordecho.WebGate.install(channel);
 }
}

@Mixin(PlayerAdvancementTracker.class)
abstract class ProgressHook {
 @Inject(method="method_12878",at=@At("RETURN"),remap=false)
 private void completed(AdvancementEntry a,String criterion,CallbackInfoReturnable<Boolean> result){
  if(!result.getReturnValueZ()||a.value().display().isEmpty()||WordEcho.server==null)return;
  for(var p:WordEcho.server.getPlayerManager().getPlayerList())
   if(p.getAdvancementTracker()==(Object)this&&p.getAdvancementTracker().getProgress(a).isDone())WordEcho.event(p,"advancement",a.id().toString(),1);
 }
}
@Mixin(ItemStack.class)
abstract class CraftHook{
 @Inject(method="method_7982",at=@At("RETURN"),remap=false)
 private void crafted(PlayerEntity player,int n,CallbackInfo ci){
  if(player instanceof ServerPlayerEntity p)WordEcho.event(p,"craft",WordEcho.item((ItemStack)(Object)this),n);
 }
}
@Mixin(BlockItem.class)
abstract class PlaceHook{
 @Inject(method="method_7712",at=@At("RETURN"),remap=false)
 private void placed(ItemPlacementContext c,CallbackInfoReturnable<ActionResult> result){
  if(result.getReturnValue().isAccepted()&&c.getPlayer() instanceof ServerPlayerEntity p)WordEcho.event(p,"place",net.minecraft.registry.Registries.ITEM.getId((BlockItem)(Object)this).toString(),1);
 }
}
