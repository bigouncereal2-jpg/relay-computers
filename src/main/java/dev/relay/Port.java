package dev.relay;

import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

class Port extends BlockEntity {
    Factory.Data data;
    Factory.Data factory(){if(data==null)data=new Factory.Data();return data;}
    BlockPos hdmi,power;
    BlockPos boardHost;
    int board;
    boolean on=true;
    Port(BlockPos pos,BlockState state){super(Relay.PORT.get(),pos,state);}
    public AABB getRenderBoundingBox(){return new AABB(worldPosition).inflate(17);}
    void sync(){
        setChanged();
        level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);
    }
    boolean is(BlockPos p,net.minecraft.world.level.block.Block b){
        return p!=null && worldPosition.distSqr(p)<=256 && level.hasChunkAt(p) && level.getBlockState(p).is(b);
    }
    BlockPos source(){
        if(getBlockState().is(Relay.PC.get()))return worldPosition;
        if(hdmi!=null)return is(hdmi,Relay.PC.get())?hdmi:null;
        for(Direction d:Direction.values()){
            BlockPos p=worldPosition.relative(d);
            if(is(p,Relay.PC.get()))return p;
        }
        return null;
    }
    boolean powered(){
        if(power!=null)return is(power,Relay.OUTLET.get()) && level.getBlockEntity(power) instanceof Port outlet && outlet.on;
        return getBlockState().is(Relay.PC.get()) || (source()!=null && worldPosition.distManhattan(source())==1);
    }
    String problem(){
        BlockPos pc=source();
        if(pc==null)return hdmi==null?"Place beside a computer or connect HDMI":"HDMI source missing";
        if(!powered())return power==null?"Connect power to an outlet":"Check outlet power";
        if(!(level.getBlockEntity(pc) instanceof Port host)||!host.powered())return "Computer has no power";
        return "";
    }
    protected void saveAdditional(CompoundTag tag){
        super.saveAdditional(tag);
        if(boardHost!=null){tag.putLong("BoardHost",boardHost.asLong());tag.putInt("Board",board);}
        if(data!=null)tag.put("Factory",data.save());
        if(hdmi!=null)tag.putLong("HDMI",hdmi.asLong());
        if(power!=null)tag.putLong("Power",power.asLong());
        tag.putBoolean("On",on);
    }
    public void load(CompoundTag tag){
        super.load(tag);
        boardHost=tag.contains("BoardHost")?BlockPos.of(tag.getLong("BoardHost")):null;
        board=tag.getInt("Board");
        if(Relay.create&&tag.contains("Factory"))data=Factory.Data.read(tag.getCompound("Factory"));
        hdmi=tag.contains("HDMI")?BlockPos.of(tag.getLong("HDMI")):null;
        power=tag.contains("Power")?BlockPos.of(tag.getLong("Power")):null;
        on=!tag.contains("On")||tag.getBoolean("On");
    }
    public CompoundTag getUpdateTag(){return saveWithoutMetadata();}
    public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
}
