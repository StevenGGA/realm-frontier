package dev.realm.frontier.fleet;

import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import dev.realm.frontier.Frontier;
import dev.ryanhcode.sable.Sable;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.registries.*;

/** A one-way feed into Simulated's own paired slot. Never opens barrels, players, or remote containers. */
public final class CargoGate extends Block implements EntityBlock {
    private static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(Frontier.ID);
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(Frontier.ID);
    private static final DeferredRegister<BlockEntityType<?>> TYPES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,Frontier.ID);
    private static final DeferredBlock<CargoGate> BLOCK=BLOCKS.register("cargo_gate",CargoGate::new);
    private static final DeferredHolder<BlockEntityType<?>,BlockEntityType<Gate>> TYPE=TYPES.register("cargo_gate",
        ()->BlockEntityType.Builder.of(Gate::new,BLOCK.get()).build(null));
    private static final DirectionProperty FACE=BlockStateProperties.HORIZONTAL_FACING;
    public static void register(IEventBus bus){
        ITEMS.registerSimpleBlockItem("cargo_gate",BLOCK);
        BLOCKS.register(bus);ITEMS.register(bus);TYPES.register(bus);
    }
    private CargoGate(){
        super(Properties.of().mapColor(MapColor.METAL).strength(3,6).sound(SoundType.COPPER)
            .requiresCorrectToolForDrops().isRedstoneConductor((s,w,p)->false));
        registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return rotate(s,m.getRotation(s.getValue(FACE)));}
    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new Gate(p,s);}
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level w,BlockState s,BlockEntityType<T> t){
        return w.isClientSide||t!=TYPE.get()?null:(level,pos,state,be)->((Gate)be).tick((ServerLevel)level,state);
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player player,BlockHitResult hit){
        if(!w.isClientSide&&w.getBlockEntity(p) instanceof Gate gate)
            player.displayClientMessage(Component.literal("卸货闸 · "+gate.message),true);
        return InteractionResult.sidedSuccess(w.isClientSide);
    }
    /** Create will resolve every member while constructing a combined handler. Check the extent first. */
    static ItemVaultBlockEntity controller(ServerLevel w,BlockPos at){
        if(!w.hasChunkAt(at)||!(w.getBlockEntity(at) instanceof ItemVaultBlockEntity v)||v.isRemoved())return null;
        var low=v.getController();
        if(low==null||!w.hasChunkAt(low)||!(w.getBlockEntity(low) instanceof ItemVaultBlockEntity c)
            ||c.isRemoved()||!c.isController())return null;
        int side=c.getWidth(),length=c.getHeight();
        if(side<1||side>3||length<1||length>9)return null;
        boolean z=c.getMainConnectionAxis()==Direction.Axis.Z;
        var high=low.offset((z?side:length)-1,side-1,(z?length:side)-1);
        if(at.getX()<low.getX()||at.getX()>high.getX()||at.getY()<low.getY()||at.getY()>high.getY()
            ||at.getZ()<low.getZ()||at.getZ()>high.getZ()||!w.hasChunksAt(low,high))return null;
        return c;
    }
    static final class Gate extends BlockEntity {
        int cursor;
        String message="待命";
        private Object session;
        private long until;
        private boolean managed;
        Gate(BlockPos p,BlockState s){super(TYPE.get(),p,s);}
        // Persist only the need to re-lock. A world restart never grants permission to resume a job.
        @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider provider){
            super.saveAdditional(tag,provider);
            if(managed)tag.putBoolean("NeedsRedLock",true);
        }
        @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider provider){
            super.loadAdditional(tag,provider);
            managed=tag.getBoolean("NeedsRedLock");
            session=null;
        }
        boolean renew(Object key,long now){
            if(key==null||managed&&(session!=key||now>until))return false;
            if(!managed){managed=true;session=key;setChanged();}
            until=now+3;
            return true;
        }
        void release(ServerLevel w,Object key){
            if(managed&&session==key)park(w);
        }
        private void park(ServerLevel w){
            session=null;
            message="航线暂停 · 等待红杆复锁";
            var p=worldPosition;
            var red=p.north().above();
            if(isRemoved()||!w.hasChunksAt(p.offset(-2,0,-3),p.offset(2,0,2))||w.getBlockEntity(p)!=this
                ||getBlockState().getValue(FACE)!=Direction.EAST||!w.getBlockState(red.below()).is(Blocks.RED_CONCRETE))return;
            var vessel=Sable.HELPER.getContaining(w,p);
            if(vessel==null||Sable.HELPER.getContaining(w,red)!=vessel)return;
            var s=w.getBlockState(red);
            if(!s.is(Blocks.LEVER)||s.getValue(BlockStateProperties.ATTACH_FACE)!=AttachFace.FLOOR)return;
            if(!s.getValue(BlockStateProperties.POWERED))((LeverBlock)s.getBlock()).pull(s,w,red,null);
            var locked=w.getBlockState(red);
            if(!locked.is(Blocks.LEVER)||!locked.getValue(BlockStateProperties.POWERED)||!w.hasNeighborSignal(p))return;
            managed=false;
            setChanged();
            message="红石锁定";
        }
        private void tick(ServerLevel w,BlockState state){
            if(managed){
                if(session==null||w.getGameTime()>until)park(w);
                return;
            }
            if(((w.getGameTime()+worldPosition.asLong())&7L)==0)transfer(w,state);
        }
        int send(Object key,ServerLevel w,IItemHandlerModifiable store,int slot,IItemHandler sink,
                 DockingConnectorBlockEntity ship,DockingConnectorBlockEntity land){
            if(session!=key||managed!=(key!=null)||w.hasNeighborSignal(worldPosition))return 0;
            int n=CargoTransfer.move(store,slot,sink);
            if(n!=0){ship.setChanged();land.setChanged();message="已移交 "+n+" 件";}
            else message="岸端暂不接收";
            return n;
        }
        void transfer(ServerLevel w,BlockState state){
            var p=worldPosition;
            if(w.hasNeighborSignal(p)){message="红石锁定";return;}
            var side=state.getValue(FACE);
            var outlet=p.relative(side);
            var vessel=Sable.HELPER.getContaining(w,p);
            if(vessel==null||!w.hasChunkAt(outlet)||Sable.HELPER.getContaining(w,outlet)!=vessel
                ||Sable.HELPER.getContaining(w,p.above())!=vessel
                ||!(w.getBlockEntity(outlet) instanceof DockingConnectorBlockEntity ship)
                ||!ship.isLocked()||!ship.powered||!ship.hasOtherConnector()||!w.hasChunkAt(ship.otherConnectorPosition)){
                message="等待对接";return;
            }
            var land=ship.getOtherConnector();
            if(land==null||land.isRemoved()||!land.isLocked()||!land.powered||!outlet.equals(land.otherConnectorPosition)
                ||Sable.HELPER.getContaining(w,land.getBlockPos())!=null){
                message="等待岸端锁定";return;
            }
            var chute=land.getBlockPos().below();
            if(!BuiltInRegistries.BLOCK.getKey(w.getBlockState(chute).getBlock()).toString().equals("create:chute")
                ||controller(w,chute.below())==null){message="请检查岸端溜槽和货仓";return;}
            if(controller(w,p.above())==null){
                message="未连接船仓";return;
            }
            // Simulated 1.3.3 enables input on the local SoloInventory when its own
            // getInventory() resolves the pair. The ship's slot 0 inserts into the peer.
            // A passive chute may have cached its earlier, disconnected one-slot view.
            if(land.getInventory().getContainerSize()!=2){message="等待岸端接收口";return;}
            // Fetch the ship endpoint afresh. Never put cargo directly into the shore vault.
            var source=w.getCapability(Capabilities.ItemHandler.BLOCK,p.above(),Direction.DOWN);
            var sink=w.getCapability(Capabilities.ItemHandler.BLOCK,outlet,side.getOpposite());
            if(!(source instanceof IItemHandlerModifiable store)||sink==null||sink.getSlots()!=2||store.getSlots()==0){
                message="等待库存就绪";return;
            }
            if(!sink.getStackInSlot(0).isEmpty()){message="等待岸端腾空";return;}
            cursor=Math.floorMod(cursor,store.getSlots());
            int count=Math.min(store.getSlots(),64);
            for(int i=0;i<count;i++){
                if(!store.getStackInSlot(cursor).isEmpty()){
                    send(null,w,store,cursor,sink,ship,land);
                    return;
                }
                cursor=(cursor+1)%store.getSlots();
            }
            message="巡检货仓";
        }
    }
}
