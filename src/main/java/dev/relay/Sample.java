package dev.relay;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.registries.ForgeRegistries;
import com.google.gson.JsonObject;

class Sample {
    final Map<String,Long> items=new TreeMap<>(),fluids=new TreeMap<>();
    final Map<String,Double> values=new TreeMap<>();
    static Sample read(Level l,BlockPos pos){
        var s=new Sample();var be=l.getBlockEntity(pos);
        var state=l.getBlockState(pos);
        s.values.put("redstone",(double)l.getBestNeighborSignal(pos));
        if(state.is(Factory.OUTPUT.get()))s.values.put("output",(double)state.getValue(BlockStateProperties.POWER));
        if(be==null)return s;
        if(Factory.id(l,pos).startsWith("create:")){
            try{
                double speed=((Number)be.getClass().getMethod("getSpeed").invoke(be)).doubleValue();
                s.values.put("rpm",speed);
                s.values.put("stress",Boolean.TRUE.equals(be.getClass().getMethod("isOverStressed").invoke(be))?1d:0d);
            }catch(ReflectiveOperationException ignored){}
        }
        if(state.is(Relay.PC.get()))return s;
        if(Factory.id(l,pos).equals("create:belt")){
            try{
                Object controller=be.getClass().getMethod("getControllerBE").invoke(be);
                if(controller==null)throw new IllegalStateException();
                Object inv=controller.getClass().getMethod("getInventory").invoke(controller);
                var transported=(Iterable<?>)inv.getClass().getMethod("getTransportedItems").invoke(inv);
                int segment=be.getClass().getField("index").getInt(be);
                Object local=inv.getClass().getMethod("getStackAtOffset",int.class).invoke(inv,segment);
                if(local!=null)s.local=(ItemStack)local.getClass().getField("stack").get(local);
                for(Object t:transported)s.item((ItemStack)t.getClass().getField("stack").get(t));
                s.values.put("present",s.local.isEmpty()?0d:1d);
                s.values.put("count",s.total(s.items));
            }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
        }else{
            var handler=be.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null);
            if(handler==null)handler=be.getCapability(ForgeCapabilities.ITEM_HANDLER,Direction.UP).resolve().orElse(null);
            if(handler!=null){
                int slots=handler.getSlots();
                if(slots>65536)throw new IllegalArgumentException();
                double occupied=0;
                int usedSlots=0;
                for(int i=0;i<slots;i++){
                    var stack=handler.getStackInSlot(i);
                    if(stack.isEmpty())continue;
                    usedSlots++;
                    s.item(stack);
                    occupied+=Math.min(1,stack.getCount()/(double)Math.max(1,Math.min(stack.getMaxStackSize(),handler.getSlotLimit(i))));
                }
                s.values.put("count",s.total(s.items));
                s.values.put("slots",(double)slots);
                s.values.put("free",(double)(slots-usedSlots));
                s.values.put("types",(double)s.items.size());
                s.values.put("fill",slots==0?0:100*occupied/slots);
            }
        }
        var tank=be.getCapability(ForgeCapabilities.FLUID_HANDLER).resolve().orElse(null);
        if(tank!=null){
            long capacity=0;
            for(int i=0;i<tank.getTanks();i++){
                var fluid=tank.getFluidInTank(i);
                capacity+=tank.getTankCapacity(i);
                if(!fluid.isEmpty())s.fluids.merge(ForgeRegistries.FLUIDS.getKey(fluid.getFluid()).toString(),(long)fluid.getAmount(),Long::sum);
            }
            s.values.put("fluid",s.total(s.fluids));
            s.values.put("tank",capacity==0?0:100*s.total(s.fluids)/capacity);
        }
        return s;
    }
    ItemStack local=ItemStack.EMPTY;
    void item(ItemStack stack){
        if(!stack.isEmpty())items.merge(ForgeRegistries.ITEMS.getKey(stack.getItem()).toString(),(long)stack.getCount(),Long::sum);
    }
    double total(Map<String,Long> map){return map.values().stream().mapToLong(Long::longValue).sum();}
    double value(String metric,String filter){
        if(filter.isEmpty())return values.get(metric);
        if(metric.equals("present"))return !local.isEmpty()&&filter.equals(ForgeRegistries.ITEMS.getKey(local.getItem()).toString())?1:0;
        return (metric.equals("count")?items:fluids).getOrDefault(filter,0L);
    }
    JsonObject json(){
        var o=new JsonObject();values.forEach(o::addProperty);
        for(var map:List.of(items,fluids)){
            var counts=new JsonObject();
            map.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(8).forEach(e->counts.addProperty(e.getKey(),e.getValue()));
            o.add(map==items?"items":"fluids",counts);
        }
        return o;
    }
    String describe(){
        StringBuilder s=new StringBuilder("  ");
        values.forEach((name,n)->s.append(name).append(" ").append(Math.round(n*10)/10.0).append("  "));
        for(var map:List.of(items,fluids))map.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(8).forEach(e->s.append("\n  ").append(e.getValue()).append(" x ").append(e.getKey()));
        return s.toString();
    }
}
