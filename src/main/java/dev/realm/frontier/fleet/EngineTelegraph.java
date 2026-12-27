package dev.realm.frontier.fleet;

import dev.realm.frontier.Frontier;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;

/** A directional redstone output. Only a live server-side helm on the same physical vessel can refresh it. */
public final class EngineTelegraph extends Block implements EntityBlock {
    private static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(Frontier.ID);
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(Frontier.ID);
    private static final DeferredRegister<BlockEntityType<?>> TYPES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,Frontier.ID);
    static final DeferredBlock<EngineTelegraph> BLOCK=BLOCKS.register("engine_telegraph", EngineTelegraph::new);
    static final DeferredHolder<BlockEntityType<?>,BlockEntityType<Receiver>> TYPE=TYPES.register("engine_telegraph",
        ()->BlockEntityType.Builder.of(Receiver::new,BLOCK.get()).build(null));
    static final DirectionProperty FACING=BlockStateProperties.FACING;
    static final IntegerProperty POWER=BlockStateProperties.POWER;
    static final BooleanProperty IDLE=BooleanProperty.create("idle_high");
    public static void register(IEventBus bus){
        ITEMS.registerSimpleBlockItem("engine_telegraph",BLOCK);
        BLOCKS.register(bus);ITEMS.register(bus);TYPES.register(bus);
    }
    private EngineTelegraph(){
        super(Properties.of().mapColor(MapColor.METAL).strength(3,6).sound(SoundType.COPPER)
            .requiresCorrectToolForDrops().isRedstoneConductor((s,w,p)->false));
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(POWER,15).setValue(IDLE,true));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        b.add(FACING,POWER,IDLE);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        Direction out=c.getClickedFace().getOpposite();
        var target=c.getLevel().getBlockState(c.getClickedPos().relative(out)).getBlock();
        boolean high=!BuiltInRegistries.BLOCK.getKey(target).toString().equals("create:gearshift");
        return defaultBlockState().setValue(FACING,out).setValue(IDLE,high).setValue(POWER,high?15:0);
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return rotate(s,m.getRotation(s.getValue(FACING)));}
    @Override protected boolean isSignalSource(BlockState s){return true;}
    @Override protected int getSignal(BlockState s,BlockGetter w,BlockPos pos,Direction query){
        if(s.getValue(FACING)!=query.getOpposite())return 0;
        if(! (w instanceof net.minecraft.server.level.ServerLevel))return s.getValue(POWER);
        return w.getBlockEntity(pos) instanceof Receiver r && r.live()?s.getValue(POWER):idle(s);
    }
    static int idle(BlockState s){return s.getValue(IDLE)?15:0;}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState s){return new Receiver(pos,s);}
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level w,BlockState s,BlockEntityType<T> t){
        return w.isClientSide||t!=TYPE.get()?null:(level,pos,state,be)->((Receiver)be).watchdog(state);
    }
    /** Never serialize permission to run. A stale chunk, reassembly or lost owner returns to neutral. */
    static final class Receiver extends BlockEntity {
        private long until=Long.MIN_VALUE;
        private boolean first=true;
        Receiver(BlockPos p,BlockState s){super(TYPE.get(),p,s);}
        boolean live(){return level!=null&&level.getGameTime()<=until;}
        void command(int value){
            boolean expired=!live();
            until=level.getGameTime()+3;
            var state=getBlockState();
            if(state.getValue(POWER)!=value)level.setBlock(worldPosition,state.setValue(POWER,value),UPDATE_ALL);
            else if(expired)level.updateNeighborsAt(worldPosition,BLOCK.get());
        }
        void watchdog(BlockState s){
            if(first || !live()&&until!=Long.MIN_VALUE){
                first=false;
                if(!live()){
                    until=Long.MIN_VALUE;
                    if(s.getValue(POWER)!=idle(s))level.setBlock(worldPosition,s.setValue(POWER,idle(s)),UPDATE_ALL);
                    else level.updateNeighborsAt(worldPosition,BLOCK.get());
                }
            }
        }
    }
}
