package dev.relay;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.*;

final class Factory {
    static RegistryObject<Block> OUTPUT;
    static RegistryObject<Item> ITEM,LINK;
    static SimpleChannel channel;
    static final String DEFAULT="when count(1, minecraft:iron_ingot) > 64 then stop(2) else run(2)";
    static final String GUIDE="Linking\nUse Factory Link on a computer, then on each machine in order. Range 32. Sneak-click a linked target to remove it. Select the PC again to finish.\n\nExample\n1. Link a vault or a belt.\n2. Link a Factory Output beside a clutch.\n3. Edit the item ID and threshold. Press Apply.\n\nDashboard\nOpen Dashboard and select a monitor. For a display-only check add a line such as watch count(1, iron_ingot) > 64. Watch lines do not need outputs.\n\nOne rule per line\n"+DEFAULT+"\nwhen fill(1) >= 90 then on(2)\nwhen fill(1) <= 25 then off(2)\nwhen rpm(1) > 32 then pulse(2, 10)\nwhen fluid(1, minecraft:water) > 500 then signal(2, 8)\n\nSensors\ncount = items, fluid = mB, fill = % of slots filled by stack size, tank = % of tank capacity, rpm = signed speed, stress = overloaded (1 or 0), redstone = input strength, present = item on linked belt segment. Omit the item ID to count all. Use full IDs for modded items.\n\nActions\nstop / on / reverse = 15. run / off / forward = 0. signal sets 0 to 15. pulse fires once on a rising edge, duration in ticks. No else holds the last level. Use separate lines for high and low thresholds. Later matching lines win.\n\nPython app (Create only)\nfrom factory import count, install\nprint(count(1, 'iron_ingot'))\ninstall('when count(1) > 64 then stop(2) else run(2)')\nReads use a snapshot at launch. Rules run every 4 ticks in loaded chunks. Stop, power loss or a missing device clears outputs. A normal clutch transmits rotation when the output is off.";
    static void register(){
        OUTPUT=Relay.BLOCKS.register("factory_output",Emitter::new);
        ITEM=Relay.ITEMS.register("factory_output",()->new BlockItem(OUTPUT.get(),new Item.Properties()));
        LINK=Relay.ITEMS.register("factory_link",Tool::new);
        channel=NetworkRegistry.newSimpleChannel(new ResourceLocation("relay","factory"),()->"1","1"::equals,"1"::equals);
        channel.registerMessage(0,Program.class,(p,b)->{b.writeBlockPos(p.pc);b.writeUtf(p.text,4096);},
            b->new Program(b.readBlockPos(),b.readUtf(4096)),(msg,ctx)->{
                var c=ctx.get();
                c.enqueueWork(()->{
                    var player=c.getSender();
                    if(player==null||!player.mayBuild()||!msg.pc.closerToCenterThan(player.position(),40))return;
                    Level level=player.level();
                    if(!level.hasChunkAt(msg.pc)||!(level.getBlockEntity(msg.pc) instanceof Port port)||!port.getBlockState().is(Relay.PC.get())||!port.powered())return;
                    if(!owns(port,player)){Cable.tell(player,"Only the linked owner can edit this factory");return;}
                    if(port.factory().owner==null){Cable.tell(player,"Link a device first");return;}
                    String result=apply(port,msg.text);
                    Cable.tell(player,result);
                });c.setPacketHandled(true);
            },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        channel.registerMessage(1,Pin.class,(p,b)->{b.writeBlockPos(p.origin);b.writeByte(p.port);},
            b->new Pin(b.readBlockPos(),b.readByte()),(msg,ctx)->{
                var c=ctx.get();
                c.enqueueWork(()->{
                    var player=c.getSender();
                    if(player==null||!player.mayBuild()||msg.port<0||msg.port>17||!msg.origin.closerToCenterThan(player.position(),64))return;
                    Level l=player.level();
                    if(!l.hasChunkAt(msg.origin)||!(l.getBlockEntity(msg.origin) instanceof Port tile)||!tile.getBlockState().is(Relay.MON.get()))return;
                    Wall wall=Wall.find(tile);
                    if(wall==null||!wall.error().isEmpty()||!wall.origin().equals(msg.origin)||!(l.getBlockEntity(wall.host()) instanceof Port pc))return;
                    if(!owns(pc,player)){Cable.tell(player,"Only the factory owner can change displays");return;}
                    if(msg.port<=16&&msg.port>0&&!pc.factory().links.containsKey(msg.port))return;
                    tile.board=msg.port;
                    tile.boardHost=msg.port==0?null:wall.host();
                    tile.sync();
                });c.setPacketHandled(true);
            },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    record Pin(BlockPos origin,int port){}
    static void pin(Wall wall,int port){channel.sendToServer(new Pin(wall.origin(),port));}
    record Program(BlockPos pc,String text){}
    static void send(BlockPos pc,String rules){channel.sendToServer(new Program(pc,rules));}
    static boolean owns(Port p,Player player){return p.factory().owner==null||player.getUUID().equals(p.factory().owner)||player.hasPermissions(2);}
    static class Data {
        final Map<Integer,BlockPos> links=new TreeMap<>();
        final Map<Integer,String> types=new TreeMap<>();
        final Map<Integer,Integer> levels=new HashMap<>();
        final Map<Integer,Long> pulses=new HashMap<>();
        List<Rule> rules=List.of();
        UUID owner;
        BlockPos master;
        long heartbeat;
        String text="",summary="",status="Stopped",snapshot="{}",checks="[]";
        boolean active;
        CompoundTag save(){
            var t=new CompoundTag();
            if(owner!=null)t.putUUID("owner",owner);
            if(master!=null)t.putLong("master",master.asLong());
            for(var e:links.entrySet()){
                t.putLong("p"+e.getKey(),e.getValue().asLong());
                t.putString("type"+e.getKey(),types.get(e.getKey()));
            }
            t.putString("program",text);t.putBoolean("active",active);
            t.putString("checks",checks);
            t.putString("summary",summary);t.putString("status",status);t.putString("snapshot",snapshot);
            return t;
        }
        static Data read(CompoundTag t){
            var d=new Data();
            if(t.hasUUID("owner"))d.owner=t.getUUID("owner");
            if(t.contains("master"))d.master=BlockPos.of(t.getLong("master"));
            for(int i=1;i<=16;i++)if(t.contains("p"+i)){
                d.links.put(i,BlockPos.of(t.getLong("p"+i)));d.types.put(i,t.getString("type"+i));
            }
            d.text=t.getString("program");d.summary=t.getString("summary");d.status=t.getString("status");d.snapshot=t.getString("snapshot");
            if(t.contains("checks"))d.checks=t.getString("checks");
            if(t.getBoolean("active"))try{d.rules=Rule.parse(d);d.active=true;}catch(Exception ex){d.status="Invalid saved rules";}
            return d;
        }
    }
    static class Emitter extends Block implements EntityBlock {
        Emitter(){
            super(BlockBehaviour.Properties.of().strength(2).sound(SoundType.METAL).lightLevel(s->s.getValue(BlockStateProperties.POWER)));
            registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.POWER,0));
        }
        public BlockEntity newBlockEntity(BlockPos pos,BlockState s){return new Port(pos,s);}
        protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(BlockStateProperties.POWER);}
        public List<ItemStack> getDrops(BlockState state,net.minecraft.world.level.storage.loot.LootParams.Builder loot){return List.of(new ItemStack(ITEM.get()));}
        public boolean isSignalSource(BlockState s){return true;}
        public int getSignal(BlockState s,BlockGetter l,BlockPos p,Direction d){return s.getValue(BlockStateProperties.POWER);}
        public void onRemove(BlockState s,Level l,BlockPos p,BlockState next,boolean moved){
            super.onRemove(s,l,p,next,moved);
            if(!next.is(this))l.updateNeighborsAt(p,this);
        }
        public InteractionResult use(BlockState s,Level l,BlockPos p,Player player,InteractionHand hand,net.minecraft.world.phys.BlockHitResult hit){
            if(!l.isClientSide)Cable.tell(player,"Factory output  "+s.getValue(BlockStateProperties.POWER)+" / 15");
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> type){
            if(l.isClientSide||type!=Relay.PORT.get())return null;
            return (level,pos,state,be)->{
                Port output=(Port)be;
                if(state.getValue(BlockStateProperties.POWER)>0&&level.getGameTime()-output.factory().heartbeat>12)set(output,0);
            };
        }
    }
    static void set(Port port,int value){
        var s=port.getBlockState();
        if(!s.is(OUTPUT.get()))return;
        if(s.getValue(BlockStateProperties.POWER)!=value)
            port.getLevel().setBlock(port.getBlockPos(),s.setValue(BlockStateProperties.POWER,value),3);
    }
    static String id(Level level,BlockPos pos){return ForgeRegistries.BLOCKS.getKey(level.getBlockState(pos).getBlock()).toString();}
    static class Tool extends Item {
        Tool(){super(new Properties().stacksTo(1));}
        public void appendHoverText(ItemStack s,Level level,List<Component> lines,TooltipFlag f){
            lines.add(Component.literal("Select computer, then machines. Range 32."));
            lines.add(Component.literal("Sneak-click target to unlink. Click PC to finish."));
            if(level!=null&&Cable.start(s,level)!=null)lines.add(Component.literal("Computer  "+Cable.start(s,level).toShortString()));
        }
        public InteractionResult onItemUseFirst(ItemStack stack,UseOnContext c){return connect(stack,c);}
        public InteractionResult useOn(UseOnContext c){return connect(c.getItemInHand(),c);}
        InteractionResult connect(ItemStack stack,UseOnContext c){
            Player p=c.getPlayer();Level l=c.getLevel();
            if(p==null||!p.mayBuild())return InteractionResult.FAIL;
            if(l.isClientSide)return InteractionResult.SUCCESS;
            Cable.tell(p,link(stack,p,l,c.getClickedPos()));
            return InteractionResult.CONSUME;
        }
    }
    static String link(ItemStack stack,Player player,Level l,BlockPos pos){
        var first=Cable.start(stack,l);
        if(l.getBlockState(pos).is(Relay.PC.get())){
            if(pos.equals(first)){stack.removeTagKey("Plug");stack.removeTagKey("World");return "Linking finished";}
            if(!(l.getBlockEntity(pos) instanceof Port pc)||!owns(pc,player))return "Computer already linked by another player";
            stack.getOrCreateTag().putLong("Plug",pos.asLong());
            stack.getOrCreateTag().putString("World",l.dimension().location().toString());
            return "Computer selected. Click inputs and outputs in order.";
        }
        if(first==null||first.distSqr(pos)>1024||!l.hasChunkAt(first)||!(l.getBlockEntity(first) instanceof Port pc)||!pc.getBlockState().is(Relay.PC.get()))return "Select a computer within 32 blocks first";
        if(!owns(pc,player)||!l.mayInteract(player,first)||!l.mayInteract(player,pos))return "Cannot link here";
        var d=pc.factory();
        for(var e:d.links.entrySet())if(e.getValue().equals(pos)){
            int key=e.getKey();
            if(!player.isShiftKeyDown())return "Port "+key+"  "+id(l,pos);
            stop(pc,"Link changed");
            if(l.getBlockEntity(pos) instanceof Port out&&first.equals(out.factory().master)){
                out.factory().master=null;out.sync();
            }
            d.links.remove(key);d.types.remove(key);if(d.links.isEmpty())d.owner=null;
            pc.sync();return "Unlinked port "+key;
        }
        if(player.isShiftKeyDown())return "Target is not linked";
        if(d.links.size()>=16)return "All 16 ports are in use";
        if(l.getBlockState(pos).is(OUTPUT.get())&&l.getBlockEntity(pos) instanceof Port out){
            BlockPos old=out.factory().master;
            if(old!=null&&!old.equals(first)&&(!l.hasChunkAt(old)||l.getBlockState(old).is(Relay.PC.get())))return "Output belongs to a different computer";
            out.factory().master=first;out.sync();
        }
        int key=1;while(d.links.containsKey(key))key++;
        if(d.owner==null)d.owner=player.getUUID();
        d.links.put(key,pos.immutable());d.types.put(key,id(l,pos));
        pc.sync();return "Port "+key+"  "+id(l,pos);
    }
    static String apply(Port pc,String text){
        Data d=pc.factory();
        if(text.isBlank()){stop(pc,"Stopped");pc.sync();return d.status;}
        String old=d.text;d.text=text;
        try{
            var rules=Rule.parse(d);
            stop(pc,"Running");
            d.rules=rules;d.active=true;
            pc.sync();return "Applied "+rules.size()+" factory rules";
        }catch(IllegalArgumentException ex){
            d.text=old;d.status=(d.active?"Old rules running. ":"")+ex.getMessage();pc.sync();return d.status;
        }
    }
    static void stop(Port pc,String message){
        Data d=pc.factory();d.active=false;d.status=message;
        d.levels.clear();d.pulses.clear();d.rules=List.of();d.checks="[]";
        drive(pc,d);
    }
    static void drive(Port pc,Data d){
        Level l=pc.getLevel();
        for(var e:d.links.entrySet()){
            int k=e.getKey();BlockPos pos=e.getValue();
            if(!"relay:factory_output".equals(d.types.get(k))||pc.getBlockPos().distSqr(pos)>1024||!l.hasChunkAt(pos))continue;
            if(l.getBlockEntity(pos) instanceof Port out&&pc.getBlockPos().equals(out.factory().master)){
                out.factory().heartbeat=l.getGameTime();
                set(out,d.pulses.getOrDefault(k,0L)>l.getGameTime()?15:d.levels.getOrDefault(k,0));
            }
        }
    }
    static void tick(Port pc){
        Data d=pc.data;
        if(d==null||d.links.isEmpty())return;
        var l=pc.getLevel();long now=l.getGameTime();
        if(now%(d.active?4:20)!=0){
            if(!d.pulses.isEmpty()&&d.pulses.values().removeIf(until->until<=now))drive(pc,d);
            return;
        }
        if(!pc.powered()){
            if(d.active){stop(pc,"Power lost");pc.sync();}
            return;
        }
        Map<Integer,Sample> samples=new TreeMap<>();
        for(var e:d.links.entrySet()){
            BlockPos pos=e.getValue();
            if(pc.getBlockPos().distSqr(pos)>1024||!l.hasChunkAt(pos)||!id(l,pos).equals(d.types.get(e.getKey())))continue;
            try{samples.put(e.getKey(),Sample.read(l,pos));}catch(RuntimeException ignored){}
        }
        if(d.active){
            for(Rule rule:d.rules)if(!samples.containsKey(rule.source)||!samples.get(rule.source).values.containsKey(rule.metric)||(rule.target!=0&&!samples.containsKey(rule.target))){
                stop(pc,"Sensor unavailable. Check links and apply again.");pc.sync();break;
            }
            for(Rule rule:d.rules)rule.execute(samples.get(rule.source),d,now);
            drive(pc,d);
        }
        if(now%20==0||d.active&&d.checks.equals("[]")){
            var results=new com.google.gson.JsonArray();
            for(Rule rule:d.rules){
                var result=new com.google.gson.JsonObject();
                result.addProperty("value",rule.reading);
                result.addProperty("truth",rule.last);
                results.add(result);
            }
            StringBuilder sb=new StringBuilder();var snapshot=new com.google.gson.JsonObject();
            for(var e:d.links.entrySet()){
                int k=e.getKey();Sample sample=samples.get(k);
                sb.append(k).append("   ").append(d.types.get(k)).append("   ").append(e.getValue().toShortString()).append("\n");
                sb.append(sample==null?"  Offline":sample.describe()).append("\n");
                if(sample!=null)snapshot.add(""+k,sample.json());
            }
            String next=sb.toString(),json=snapshot.toString();
            if(!d.summary.equals(next)||!d.snapshot.equals(json)||!d.checks.equals(results.toString())){
                d.checks=results.toString();
                d.summary=next;d.snapshot=json;pc.sync();
            }
        }
    }
}



