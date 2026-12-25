package dev.relay;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import java.util.List;

class Cable extends Item {
    final boolean power;
    Cable(boolean power){super(new Properties().stacksTo(1));this.power=power;}
    static void tell(Player p,String s){p.displayClientMessage(Component.literal(s),true);}
    static BlockPos start(ItemStack stack,Level l){
        var t=stack.getTag();
        return t!=null && t.contains("Plug") && t.getString("World").equals(l.dimension().location().toString())?BlockPos.of(t.getLong("Plug")):null;
    }
    void reset(ItemStack stack){stack.removeTagKey("Plug");stack.removeTagKey("World");}
    public void appendHoverText(ItemStack s,Level level,List<Component> lines,TooltipFlag flag){
        lines.add(Component.literal(power?"Outlet to monitor or computer":"Computer to monitor"));
        lines.add(Component.literal("Right-click both ends in either order. Range 16."));
        lines.add(Component.literal("Sneak + use on device to unplug. Reusable."));
        if(level!=null && start(s,level)!=null)lines.add(Component.literal("First end  "+start(s,level).toShortString()));
    }
    public InteractionResultHolder<ItemStack> use(Level l,Player p,InteractionHand hand){
        ItemStack stack=p.getItemInHand(hand);
        if(!l.isClientSide){
            if(start(stack,l)!=null){reset(stack);tell(p,"Connection cancelled");}
            else tell(p,power?"Click an outlet and a device":"Click a computer and a monitor");
        }
        return InteractionResultHolder.sidedSuccess(stack,l.isClientSide);
    }
    public InteractionResult useOn(UseOnContext c){
        Level l=c.getLevel();
        Player p=c.getPlayer();
        if(p==null)return InteractionResult.PASS;
        if(l.isClientSide)return InteractionResult.SUCCESS;
        ItemStack stack=c.getItemInHand();
        BlockPos b=c.getClickedPos(),a=start(stack,l);
        Block supply=power?Relay.OUTLET.get():Relay.PC.get();
        if(!(l.getBlockEntity(b) instanceof Port port)||(!power&&port.getBlockState().is(Relay.OUTLET.get()))){
            tell(p,power?"Select an outlet, computer or monitor":"Select a computer or monitor");return InteractionResult.CONSUME;
        }
        boolean first=port.getBlockState().is(supply);
        if(p.isShiftKeyDown()){
            reset(stack);
            if(first)tell(p,power?"Unplug at the computer or monitor":"Unplug at the monitor");
            else{
                if(power)port.power=null;else port.hdmi=null;
                port.sync();tell(p,power?"Power cable removed":"HDMI removed");
            }
        }else if(a==null){
            stack.getOrCreateTag().putLong("Plug",b.asLong());
            stack.getOrCreateTag().putString("World",l.dimension().location().toString());
            tell(p,"Now click "+(first?(power?"a computer or monitor":"a monitor"):(power?"an outlet":"a computer"))+" within 16 blocks");
        }else if(a.equals(b)){
            reset(stack);tell(p,"Connection cancelled");
        }else if(a.distSqr(b)>256){
            tell(p,"Too far. Maximum cable length is 16 blocks.");
        }else if(!l.hasChunkAt(a)||!(l.getBlockEntity(a) instanceof Port other)||(!power&&other.getBlockState().is(Relay.OUTLET.get()))){
            reset(stack);tell(p,"First device missing. Start again.");
        }else if(first==other.getBlockState().is(supply)){
            tell(p,power?"Connect one outlet and one device":"Connect one computer and one monitor");
        }else{
            Port target=first?other:port;
            BlockPos from=first?b:a;
            if(power)target.power=from;else target.hdmi=from;
            target.sync();reset(stack);
            String issue=target.problem();
            tell(p,(power?"Power connected":"HDMI connected")+(issue.isEmpty()?"  /  Ready":"  /  "+issue));
        }
        return InteractionResult.CONSUME;
    }
}
