package dev.relay;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

record Wall(BlockPos origin,Direction right,int width,int height,BlockPos host,String error) {
    static final Map<BlockPos,Wall> tiles=new HashMap<>();
    static Level scene;
    static long tick;
    static void clear(){tiles.clear();scene=null;}
    int column(BlockPos pos){return (pos.getX()-origin.getX())*right.getStepX()+(pos.getZ()-origin.getZ())*right.getStepZ();}
    int row(BlockPos pos){return origin.getY()-pos.getY();}
    static Wall find(Port port){
        if(!port.getLevel().isClientSide)return scan(port,new HashMap<>());
        Level l=port.getLevel();
        if(l!=scene||tick!=l.getGameTime()){tiles.clear();scene=l;tick=l.getGameTime();}
        return scan(port,tiles);
    }
    static Wall scan(Port port,Map<BlockPos,Wall> tiles){
        Level l=port.getLevel();
        BlockPos at=port.getBlockPos();
        if(tiles.containsKey(at))return tiles.get(at);
        Direction front=port.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        Direction east=front.getCounterClockWise();
        Set<BlockPos> group=new HashSet<>();
        ArrayDeque<BlockPos> q=new ArrayDeque<>();
        q.add(at);
        while(!q.isEmpty()){
            BlockPos p=q.remove();
            if(group.contains(p)||!l.hasChunkAt(p))continue;
            var state=l.getBlockState(p);
            if(!state.is(Relay.MON.get())||state.getValue(HorizontalDirectionalBlock.FACING)!=front)continue;
            group.add(p);
            if(group.size()>256)return new Wall(at,east,1,1,null,"Wall limit is 256 panels");
            q.add(p.above());q.add(p.below());q.add(p.relative(east));q.add(p.relative(east.getOpposite()));
        }
        Comparator<BlockPos> order=Comparator.comparingInt((BlockPos p)->p.getY()).reversed().thenComparingInt(p->p.getX()*east.getStepX()+p.getZ()*east.getStepZ());
        while(!group.isEmpty()){
            BlockPos start=Collections.min(group,order);
            int w=1,h=1;
            while(group.contains(start.relative(east,w)))w++;
            outer:while(true){
                for(int i=0;i<w;i++)if(!group.contains(start.below(h).relative(east,i)))break outer;
                h++;
            }
            List<BlockPos> rect=new ArrayList<>();
            BlockPos auto=null,hdmi=null,power=null;
            boolean shared=false;
            for(int j=0;j<h;j++)for(int i=0;i<w;i++){
                BlockPos pos=start.below(j).relative(east,i);
                group.remove(pos);rect.add(pos);
                if(l.getBlockEntity(pos) instanceof Port tile){
                    if(tile.hdmi!=null && hdmi==null)hdmi=tile.hdmi;
                    if(tile.power!=null && power==null)power=tile.power;
                    if(auto==null)for(var d:Direction.values()){
                        if(tile.is(pos.relative(d),Relay.PC.get())){auto=pos.relative(d);break;}
                    }
                }
            }
            BlockPos host=hdmi!=null?hdmi:auto;
            if(host!=null)for(BlockPos p:rect)if(p.distManhattan(host)==1)shared=true;
            String error="";
            if(host==null)error="Place beside a computer or connect HDMI";
            else if(!l.hasChunkAt(host)||!(l.getBlockEntity(host) instanceof Port pc)||!pc.getBlockState().is(Relay.PC.get()))error="HDMI source missing";
            else if(!pc.powered())error="Computer has no power";
            else if(power!=null&&(!l.hasChunkAt(power)||!(l.getBlockEntity(power) instanceof Port socket)||!socket.getBlockState().is(Relay.OUTLET.get())||!socket.on))error="Check outlet power";
            else if(power==null&&!shared)error="Connect power to an outlet";
            Wall wall=new Wall(start,east,w,h,host,error);
            for(BlockPos p:rect)tiles.put(p,wall);
        }
        return tiles.get(at);
    }
}

