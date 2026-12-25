package dev.relay;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.*;

@Mod("relay")
public class Relay {
    static boolean create;
    static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(ForgeRegistries.BLOCKS,"relay");
    static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,"relay");
    static final RegistryObject<Block> PC=BLOCKS.register("computer",Computer::new);
    static final RegistryObject<Item> ITEM=ITEMS.register("computer",()->new BlockItem(PC.get(),new Item.Properties()));
    static final RegistryObject<Block> MON=BLOCKS.register("monitor",Computer::new);
    static final RegistryObject<Item> DISPLAY=ITEMS.register("monitor",()->new BlockItem(MON.get(),new Item.Properties()));
    static final RegistryObject<Block> OUTLET=BLOCKS.register("outlet",Computer::new);
    static final RegistryObject<Item> SOCKET=ITEMS.register("outlet",()->new BlockItem(OUTLET.get(),new Item.Properties()));
    static final RegistryObject<Item> HDMI=ITEMS.register("hdmi",()->new Cable(false));
    static final RegistryObject<Item> POWER=ITEMS.register("power",()->new Cable(true));
    static final DeferredRegister<BlockEntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES,"relay");
    static final RegistryObject<BlockEntityType<Port>> PORT=TYPES.register("port",()->BlockEntityType.Builder.of(Port::new,create?new Block[]{PC.get(),MON.get(),OUTLET.get(),Factory.OUTPUT.get()}:new Block[]{PC.get(),MON.get(),OUTLET.get()}).build(null));
    static final DeferredRegister<CreativeModeTab> TABS=DeferredRegister.create(Registries.CREATIVE_MODE_TAB,"relay");
    static final RegistryObject<CreativeModeTab> COMPUTERS=TABS.register("computers",()->CreativeModeTab.builder()
        .title(Component.translatable("itemGroup.relay.computers"))
        .icon(()->new ItemStack(ITEM.get()))
        .displayItems((parameters,output)->{
            output.accept(ITEM.get());
            output.accept(DISPLAY.get());
            output.accept(HDMI.get());
            output.accept(SOCKET.get());
            output.accept(POWER.get());
            if(create){output.accept(Factory.LINK.get());output.accept(Factory.ITEM.get());}
        })
        .build());
    public Relay(){
        create=net.minecraftforge.fml.ModList.get().isLoaded("create");
        if(create)Factory.register();
        var bus=FMLJavaModLoadingContext.get().getModEventBus();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
        TABS.register(bus);
    }
    static class Computer extends HorizontalDirectionalBlock implements EntityBlock {
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> type){
            if(!create||l.isClientSide||type!=PORT.get()||!s.is(PC.get()))return null;
            return (level,pos,state,be)->Factory.tick((Port)be);
        }
        public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new Port(pos,state);}
        Computer(){
            super(BlockBehaviour.Properties.of().strength(2).sound(SoundType.METAL).lightLevel(s->5));
            registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH));
        }
        protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING);}
        public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
        public InteractionResult use(BlockState s,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit){
            ItemStack held=player.getItemInHand(hand);
            if(held.getItem() instanceof Cable || (held.getItem() instanceof BlockItem bi && bi.getBlock() instanceof Computer))return InteractionResult.PASS;
            if(s.is(OUTLET.get())){
                if(!level.isClientSide && level.getBlockEntity(pos) instanceof Port port){
                    port.on=!port.on;
                    port.sync();
                    Cable.tell(player,port.on?"Outlet on":"Outlet off");
                }
            }else if(level.isClientSide && hand==InteractionHand.MAIN_HAND) {
                if(s.is(MON.get()))Panels.control(pos,hit);
                else Terminal.open(pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}



