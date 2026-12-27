package dev.realm.frontier.fleet;

import com.simibubi.create.content.logistics.chute.AbstractChuteBlock;
import com.simibubi.create.content.logistics.chute.ChuteBlockEntity;
import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import dev.realm.frontier.Frontier;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/** One stop, called by the server's neutral helm. No tickets, movement, or virtual item storage. */
final class PortExchange {
    private enum Phase { SETTLE, PAIR, UNLOAD, LOAD, RELEASE, DONE, FAILED }
    private final ServerLevel w;
    private final UUID owner,shipId;
    private final FreightRig rig;
    private final BlockPos origin,port,other,gatePos,red,cyan,shore,barrel;
    private final boolean unload,load;
    private final Object key=new Object();
    private Phase phase=Phase.SETTLE;
    private String message="等待停稳";
    private int unloaded,loaded,stable,waiting;
    private long lastTick=Long.MIN_VALUE,nextBatch;
    private Vec3 lastTip;
    private Hardware hardware;
    // Evidence only. Neither an interrupted job nor a restart can insert this copy into an inventory.
    private ItemStack receipt=ItemStack.EMPTY;
    private int before;

    PortExchange(ServerPlayer player,FreightRig rig,BlockPos origin,BlockPos shore,BlockPos barrel,boolean unload,boolean load){
        this.w=player.serverLevel();owner=player.getUUID();
        this.rig=rig;this.origin=origin.immutable();this.shore=shore.immutable();this.barrel=barrel.immutable();
        this.unload=unload;this.load=load;
        var body=w.hasChunkAt(origin)?Sable.HELPER.getContaining(w,origin):null;
        shipId=body==null?null:body.getUniqueId();
        port=origin.offset(rig.docks().stream().filter(p->p.getX()>0).findFirst().orElseThrow());
        other=origin.offset(rig.docks().stream().filter(p->p.getX()<0).findFirst().orElseThrow());
        gatePos=port.west();red=gatePos.north().above();cyan=port.north().above();
    }
    String message(){return message;}
    boolean failed(){return phase==Phase.FAILED;}
    int unloaded(){return unloaded;}
    int loaded(){return loaded;}

    static boolean outlet(BlockPos shore,BlockPos barrel){return shore.east(2).above().equals(barrel);}
    static boolean aligned(double tipDistance,double east,double north){
        return tipDistance>=0&&tipDistance<.5&&east>.95&&north>.95;
    }
    private static boolean lever(ServerLevel w,BlockPos at){
        var s=w.getBlockState(at);
        return s.is(Blocks.LEVER)&&s.getValue(BlockStateProperties.ATTACH_FACE)==AttachFace.FLOOR;
    }
    private static BlockPos shoreLever(ServerLevel w,BlockPos shore){
        var old=shore.above();var pad=shore.east().above();
        boolean top=lever(w,old),side=lever(w,pad);
        if(top==side)return null;
        return top?old:w.getBlockState(pad.below()).is(Blocks.CYAN_CONCRETE)?pad:null;
    }
    private static DockingConnectorBlockEntity connector(ServerLevel w,BlockPos at,Direction face){
        return w.hasChunkAt(at)&&w.getBlockEntity(at) instanceof DockingConnectorBlockEntity d&&!d.isRemoved()
            &&d.getBlockState().getOptionalValue(BlockStateProperties.FACING).orElse(null)==face?d:null;
    }
    /** Registration geometry only. The registry separately authenticates the owner and exact endpoint. */
    static String validate(ServerPlayer p,BlockPos shore,BlockPos barrel){
        var w=p.serverLevel();
        if(w.dimension()!=Level.OVERWORLD||!outlet(shore,barrel))return "发货桶须在岸端向东两格、向上一格";
        if(w.isOutsideBuildHeight(shore.below(2))||w.isOutsideBuildHeight(barrel)
            ||!w.hasChunksAt(shore.offset(-2,0,-2),shore.offset(4,0,2)))return "岸端及周边未加载";
        var arm=shoreLever(w,shore);
        if(arm==null)return "岸杆须在岸端上方，或东侧青色混凝土上方，且只装一支";
        for(var at:new BlockPos[]{shore,arm,barrel,shore.below(),shore.below(2)})
            if(Sable.HELPER.getContaining(w,at)!=null||!Frontier.allowed(p,at))return "岸端必须固定在有权使用的陆地上";
        if(connector(w,shore,Direction.WEST)==null)return "岸端缺少西向对接器";
        var chute=w.getBlockState(shore.below());
        var bank=CargoGate.controller(w,shore.below(2));
        if(!BuiltInRegistries.BLOCK.getKey(chute.getBlock()).toString().equals("create:chute")
            ||AbstractChuteBlock.getChuteFacing(chute)!=Direction.DOWN
            ||!(w.getBlockEntity(shore.below()) instanceof ChuteBlockEntity c)||c.isRemoved()
            ||bank==null)return "岸端正下方须有竖直溜槽和已加载的收货保险库";
        if(Sable.HELPER.getContaining(w,bank.getBlockPos())!=null||!Frontier.allowed(p,bank.getBlockPos()))
            return "收货保险库主控须在有权限的固定岸端";
        if(!w.getBlockState(barrel).is(Blocks.BARREL)||!(w.getBlockEntity(barrel) instanceof BarrelBlockEntity b)
            ||b.isRemoved()||b.getLootTable()!=null||!b.canOpen(p))return "发货桶须为独立且可访问的普通木桶";
        return null;
    }

    private record Hardware(CargoGate.Gate gate,DockingConnectorBlockEntity ship,DockingConnectorBlockEntity land,
                            ChuteBlockEntity chute,ItemVaultBlockEntity hold,ItemVaultBlockEntity receiving,
                            BarrelBlockEntity box,BlockPos arm){
        boolean idle(){
            return ship.inventory.getItem(0).isEmpty()&&land.inventory.getItem(0).isEmpty()&&chute.getItem().isEmpty();
        }
        boolean locked(){
            return ship.powered&&land.powered&&ship.isLocked()&&land.isLocked()
                &&ship.getBlockPos().equals(land.otherConnectorPosition)&&land.getBlockPos().equals(ship.otherConnectorPosition);
        }
    }
    private static boolean retracted(DockingConnectorBlockEntity dock){
        return !dock.powered&&!dock.hasOtherConnector()&&!dock.isLocked()&&dock.isRetracted();
    }
    private boolean powered(BlockPos lever){return w.getBlockState(lever).getValue(BlockStateProperties.POWERED);}
    private boolean pull(ServerPlayer owner,BlockPos at,boolean on){
        if(!lever(w,at))return false;
        var state=w.getBlockState(at);
        if(powered(at)!=on)((LeverBlock)state.getBlock()).pull(state,w,at,owner);
        return lever(w,at)&&powered(at)==on;
    }
    private boolean aboard(ServerSubLevel body,BlockPos p){
        return w.hasChunkAt(p)&&Sable.HELPER.getContaining(w,p)==body;
    }
    private Hardware inspect(ServerPlayer player,ServerSubLevel body){
        if(!rig.matches(w,origin)||!w.hasChunksAt(gatePos.offset(-2,0,-3),gatePos.offset(3,0,2)))return null;
        for(var at:new BlockPos[]{port,other,gatePos,red,cyan,gatePos.above()})if(!aboard(body,at))return null;
        if(!lever(w,red)||!lever(w,cyan)||!w.getBlockState(red.below()).is(Blocks.RED_CONCRETE)
            ||!w.getBlockState(cyan.below()).is(Blocks.CYAN_CONCRETE)
            ||!(w.getBlockEntity(gatePos) instanceof CargoGate.Gate gate)||gate.isRemoved()
            ||gate.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING)!=Direction.EAST)return null;
        for(var at:new BlockPos[]{red,cyan,gatePos,port,gatePos.above()})
            if(!Frontier.allowed(player,BlockPos.containing(body.logicalPose().transformPosition(at.getCenter()))))return null;
        var left=connector(w,other,Direction.WEST);
        var ship=connector(w,port,Direction.EAST);
        var land=connector(w,shore,Direction.WEST);
        var hold=CargoGate.controller(w,gatePos.above());
        var receiving=CargoGate.controller(w,shore.below(2));
        if(left==null||!retracted(left)||ship==null||land==null||hold==null||receiving==null||hold==receiving
            ||!hold.getBlockPos().equals(gatePos.west(2).above())||hold.getMainConnectionAxis()!=Direction.Axis.Z
            ||hold.getWidth()!=3||hold.getHeight()!=9||!aboard(body,hold.getBlockPos())
            ||Sable.HELPER.getContaining(w,receiving.getBlockPos())!=null)return null;
        return new Hardware(gate,ship,land,(ChuteBlockEntity)w.getBlockEntity(shore.below()),hold,receiving,
            (BarrelBlockEntity)w.getBlockEntity(barrel),shoreLever(w,shore));
    }
    private boolean fail(String why){
        if(hardware!=null)hardware.gate.release(w,key);
        phase=Phase.FAILED;message=why+" · 已中止，请复查红杆和缓存";
        return false;
    }
    void stop(ServerPlayer player){
        if(!failed()&&phase!=Phase.DONE)fail("自动换货取消");
    }
    private void enter(Phase next,String status){
        phase=next;message=status;waiting=stable=0;
    }
    boolean tick(ServerPlayer player){
        if(failed()||phase==Phase.DONE)return phase==Phase.DONE;
        if(player==null||player.serverLevel()!=w||!owner.equals(player.getUUID())
            ||w.getServer().getPlayerList().getPlayer(owner)!=player||!player.isAlive()||player.isSpectator()
            ||!PortRegistry.authorized(player,shore,barrel))return fail("船主离线或泊位授权失效");
        long now=w.getGameTime();
        if(now==lastTick)return false;
        lastTick=now;
        if(++waiting>1200)return fail("等待超时 · "+message);
        if(!w.hasChunkAt(origin)||!(Sable.HELPER.getContaining(w,origin) instanceof ServerSubLevel body)
            ||body.isRemoved()||!body.getUniqueId().equals(shipId))return fail("原船已离线");
        var problem=validate(player,shore,barrel);
        if(problem!=null)return fail(problem);
        var h=inspect(player,body);
        if(h==null||hardware!=null&&!hardware.equals(h))return fail("设备、船仓、权限或接头状态已变化");
        if(!h.gate.renew(key,now))return fail("卸货闸已占用或复锁中");
        hardware=h;
        boolean redOn=phase!=Phase.UNLOAD;
        if(powered(red)!=redOn||w.hasNeighborSignal(gatePos)!=redOn)return fail("红杆或卸货闸被干预");
        if(h.ship.hasOtherConnector()&&!shore.equals(h.ship.otherConnectorPosition)
            ||h.land.hasOtherConnector()&&!port.equals(h.land.otherConnectorPosition))return fail("接头已连接其他泊位");
        if(phase==Phase.SETTLE)return settle(player,body,h);
        if(phase==Phase.RELEASE){
            if(powered(cyan)||powered(h.arm)||!h.idle())return fail("离港时接头重新通电或缓存未空");
            stable=retracted(h.ship)&&retracted(h.land)&&!w.hasNeighborSignal(port)&&!w.hasNeighborSignal(shore)?stable+1:0;
            if(stable<12)return false;
            h.gate.release(w,key);
            enter(Phase.DONE,"接头已收回 · 卸 "+unloaded+" 件 · 装 "+loaded+" 件");
            return true;
        }
        if(!powered(cyan)||!powered(h.arm))return fail("对接拉杆被关闭");
        if(phase==Phase.PAIR){
            stable=h.locked()?stable+1:0;
            if(stable<8)return false;
            if(!h.idle())return fail("接头或溜槽有上批货物，请先清空");
            if(unload){
                if(!pull(player,red,false)||w.hasNeighborSignal(gatePos))return fail("红杆无法解锁");
                enter(Phase.UNLOAD,"已双锁 · 卸货中，请锁住岸仓提货漏斗");
            }else enter(Phase.LOAD,"已双锁 · 保留原货，开始装船");
            return false;
        }
        if(!h.locked())return fail("双向锁定丢失");
        if(now<nextBatch)return false;
        var hold=w.getCapability(Capabilities.ItemHandler.BLOCK,gatePos.above(),Direction.DOWN);
        var dock=w.getCapability(Capabilities.ItemHandler.BLOCK,port,Direction.WEST);
        var quay=w.getCapability(Capabilities.ItemHandler.BLOCK,shore,Direction.EAST);
        if(!(hold instanceof IItemHandlerModifiable store)||!(dock instanceof IItemHandlerModifiable pair)
            ||pair.getSlots()!=2||quay==null||quay.getSlots()!=2)return fail("货仓或双向接头失联");
        if(phase==Phase.UNLOAD)return discharge(player,h,store,pair);
        if(!load)return release(player,h);
        if(!receipt.isEmpty()){
            var arrived=pair.getStackInSlot(1);
            if(!ItemStack.matches(arrived,receipt))return fail("船端缓存货物变动");
            int n=CargoTransfer.drain(pair,store);
            if(n==0){message="船仓已满，返货留在船端接头";return false;}
            h.ship.setChanged();h.land.setChanged();
            receipt.shrink(n);
            loaded+=n;waiting=0;
            message="已装回 "+loaded+" 件";
            return false;
        }
        if(!h.idle())return fail("接头出现非本批货物");
        var box=new InvWrapper(h.box);
        int slot=CargoTransfer.first(box);
        if(slot<0)return release(player,h);
        var sample=box.extractItem(slot,64,true);
        nextBatch=lastTick+8;
        if(!CargoTransfer.fits(store,sample)){message="船仓不足，返货仍在发货桶";return false;}
        int n=CargoTransfer.move(box,slot,quay);
        if(n==0){message="等待船端接收";return false;}
        h.ship.setChanged();h.land.setChanged();h.box.setChanged();
        receipt=sample.copyWithCount(n);
        waiting=0;
        return false;
    }
    private boolean settle(ServerPlayer player,ServerSubLevel body,Hardware h){
        if(powered(cyan)||powered(h.arm)||!retracted(h.ship)||!retracted(h.land)
            ||w.hasNeighborSignal(port)||w.hasNeighborSignal(shore))return fail("停靠前须关闭两端接头并等其收回");
        if(!h.idle())return fail("停靠前须清空两端缓存及岸端溜槽");
        if(!w.isEmptyBlock(shore.west())||!w.isEmptyBlock(shore.west(2)))return fail("岸端前方需两格空气");
        var pose=body.logicalPose();
        var tip=pose.transformPosition(h.ship.getTipPosition());
        double gap=tip.distanceTo(h.land.getTipPosition());
        double east=pose.transformNormal(new Vec3(1,0,0)).x;
        double north=-pose.transformNormal(new Vec3(0,0,-1)).z;
        var rb=RigidBodyHandle.of(body);
        boolean steady=rb!=null&&rb.isValid()&&rb.getLinearVelocity().length()<.22
            &&rb.getAngularVelocity().length()<.018&&lastTip!=null&&lastTip.distanceTo(tip)<.018;
        lastTip=tip;
        stable=steady&&aligned(gap,east,north)?stable+1:0;
        if(stable<12){
            message=String.format(Locale.ROOT,"等待船首向北并停稳 · 尖点距 %.3f 格，须小于 0.50",gap);
            return false;
        }
        if(!pull(player,h.arm,true)||!pull(player,cyan,true))return fail("对接拉杆未能通电");
        enter(Phase.PAIR,"接头伸出 · 等待原生双锁");
        return false;
    }
    private boolean discharge(ServerPlayer player,Hardware h,IItemHandlerModifiable hold,IItemHandlerModifiable dock){
        var bank=w.getCapability(Capabilities.ItemHandler.BLOCK,shore.below(2),Direction.UP);
        if(bank==null||bank==hold)return fail("岸库未就绪");
        if(!receipt.isEmpty()){
            if(!h.idle()){message="等待岸端缓存及溜槽排空";return false;}
            if(CargoTransfer.count(bank,receipt)<before+receipt.getCount()){
                message="岸库未足额确认，暂停发货。请锁住提货漏斗并核对同批货物";
                return false;
            }
            unloaded+=receipt.getCount();receipt=ItemStack.EMPTY;
            waiting=0;message="岸库已收 "+unloaded+" 件";
        }
        if(!h.idle())return fail("接头出现非本批货物");
        int slot=CargoTransfer.first(hold);
        if(slot<0){
            if(!pull(player,red,true)||!w.hasNeighborSignal(gatePos))return fail("红杆未能复锁");
            enter(Phase.LOAD,load?"卸货完成 · 红杆复锁，检查返货":"卸货完成 · 红杆复锁");
            return false;
        }
        nextBatch=lastTick+8;
        var sample=hold.extractItem(slot,64,true);
        if(!CargoTransfer.fits(bank,sample)){message="岸仓不足，货物保留在船上";return false;}
        before=CargoTransfer.count(bank,sample);
        int n=h.gate.send(key,w,hold,slot,dock,h.ship,h.land);
        if(n==0){message=h.gate.message;return false;}
        receipt=sample.copyWithCount(n);
        waiting=0;
        return false;
    }
    private boolean release(ServerPlayer player,Hardware h){
        if(!receipt.isEmpty()||!h.idle()||!powered(red)||!w.hasNeighborSignal(gatePos))return fail("离港前未清账或未锁货");
        if(!pull(player,cyan,false)||!pull(player,h.arm,false))return fail("对接拉杆未能断电");
        enter(Phase.RELEASE,"已复锁 · 等待两端完全收回");
        return false;
    }
}
