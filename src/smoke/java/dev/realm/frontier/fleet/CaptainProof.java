package dev.realm.frontier.fleet;

import dev.realm.frontier.HarborManual;
import dev.realm.frontier.Panel;
import dev.realm.frontier.world.Port;
import dev.ryanhcode.sable.Sable;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import static dev.realm.frontier.fleet.DeepCargo.parse;

/** Proof worlds only. Supply terminals and a passenger. Never command motors, dock levers or transfers. */
public final class CaptainProof {
    private FreightRig rig;
    private UUID ship;
    private BlockPos a,b,helm,base,port;
    private Villager crew;
    private int setup,time,away,locks;
    private boolean locked;
    private String id;
    private volatile boolean clicked;
    private CaptainLine line;
    private ItemStack copper,iron;
    private double max;
    private static void check(boolean ok,String text){if(!ok)throw new IllegalStateException("CAPTAIN "+text);}
    private static void log(String text){System.out.println("REALM_CAPTAIN "+text);}
    private void quay(ServerPlayer p,BlockPos shore,ItemStack item){
        var w=p.serverLevel();var bin=shore.east(2).above();
        for(int x=0;x<3;x++)for(int y=-2;y<=2;y++){
            var pos=shore.offset(x,y,0);
            check(w.hasChunkAt(pos)&&w.isEmptyBlock(pos),"quay site "+pos+" "+w.getBlockState(pos));
        }
        for(int i=0;i<3;i++)w.setBlockAndUpdate(shore.below(2).east(i),parse("create:item_vault[axis=x,large=false]"));
        w.setBlockAndUpdate(shore.east().below(),Blocks.POLISHED_ANDESITE.defaultBlockState());
        w.setBlockAndUpdate(shore.below(),parse("create:chute[facing=down,shape=window,waterlogged=false]"));
        w.setBlockAndUpdate(shore.east(),Blocks.CYAN_CONCRETE.defaultBlockState());
        w.setBlockAndUpdate(shore,parse("simulated:docking_connector[facing=west,extended=false,powered=false]"));
        PortRegistry.placed(p,shore);
        w.setBlockAndUpdate(shore.east().above(),parse("minecraft:lever[face=floor,facing=north,powered=false]"));
        w.setBlockAndUpdate(bin,Blocks.BARREL.defaultBlockState());
        var container=(BarrelBlockEntity)w.getBlockEntity(bin);
        Port.commission(container,p.getUUID());
        container.setItem(0,item.copy());container.setChanged();
    }
    private static void press(ServerPlayer p,String prefix){
        var panel=(Panel)p.containerMenu;
        for(int i=0;i<panel.size();i++)if(panel.icon(i).getHoverName().getString().startsWith(prefix)){
            check(panel.clickMenuButton(p,i),"action "+prefix);return;
        }
        throw new IllegalStateException(prefix);
    }
    private static void stand(ServerPlayer p,Vec3 feet){
        p.fallDistance=0;p.teleportTo(feet.x,feet.y,feet.z);p.setDeltaMovement(Vec3.ZERO);
    }
    private void register(ServerPlayer p,BlockPos shore,boolean home){
        var bin=shore.east(2).above();
        stand(p,bin.getCenter().add(0,.51,0));
        HarborManual.open(p);press(p,"船长跑商");press(p,home?"登记母港":"登记北港");p.closeContainer();
        check(PortRegistry.authorized(p,shore,bin),"registration "+shore+" "+PortExchange.validate(p,shore,bin));
    }
    public boolean build(ServerPlayer p,String name,UUID vessel,BlockPos origin,BlockPos water){
        var w=p.serverLevel();
        if(++setup==1){
            ship=vessel;id=name;base=origin;rig=FreightRig.read(id,id);helm=base.offset(rig.helm());
            boolean large=id.equals("han_yue");
            a=water.offset(large?23:16,large?4:3,-17);b=a.north(60);port=base.offset(large?20:13,large?14:6,-17);
            copper=new ItemStack(Items.COPPER_INGOT,5);iron=new ItemStack(Items.IRON_INGOT,3);
            copper.set(DataComponents.CUSTOM_NAME,Component.literal("export "+ship));
            iron.set(DataComponents.CUSTOM_NAME,Component.literal("return "+ship));
            quay(p,a,copper);quay(p,b,iron);
            log("built A="+a+" B="+b+" tip="+Sable.HELPER.projectOutOfSubLevel(w,port.getCenter()));
        }
        if(setup==24)register(p,a,true);
        if(setup==32)register(p,b,false);
        return setup>=38;
    }
    public void client(Minecraft mc){
        if(clicked||mc.gameMode==null||mc.player==null||!(mc.player.containerMenu instanceof Panel panel))return;
        for(int i=0;i<panel.size();i++)if(panel.icon(i).getHoverName().getString().startsWith("船长跑商 · 往返")){
            clicked=true;mc.gameMode.handleInventoryButtonClick(panel.containerId,i);log("client ordered round trip");return;
        }
    }
    private static int vault(ServerLevel w,BlockPos pos,ItemStack expected){
        var inventory=w.getCapability(Capabilities.ItemHandler.BLOCK,pos,Direction.DOWN);
        check(inventory!=null&&inventory.getSlots()>0,"vault "+pos);
        int count=0;
        for(int i=0;i<inventory.getSlots();i++){
            var stack=inventory.getStackInSlot(i);
            if(stack.isEmpty())continue;
            check(expected!=null&&ItemStack.isSameItemSameComponents(stack,expected),"wrong stack "+stack);
            count+=stack.getCount();
        }
        return count;
    }
    private void board(ServerPlayer p){
        var w=p.serverLevel();var chair=helm.east().south();
        check(w.isEmptyBlock(chair)&&w.setBlockAndUpdate(chair,parse("create:red_seat")),"empty chair location "+w.getBlockState(chair));
        crew=new Villager(EntityType.VILLAGER,w);
        crew.moveTo(Sable.HELPER.projectOutOfSubLevel(w,chair.getCenter()));crew.setPersistenceRequired();
        check(w.addFreshEntity(crew),"village captain");
        com.simibubi.create.content.contraptions.actors.seat.SeatBlock.sitDown(w,chair,crew);
        check(crew.isPassenger(),"seated");
        p.getInventory().setItem(5,new ItemStack(Items.EMERALD,2));
        log("captain aboard "+crew.position()+" wheel="+Sable.HELPER.projectOutOfSubLevel(w,helm.getCenter()));
    }
    public boolean tick(ServerPlayer p,Runnable removeTestTickets){
        var w=p.serverLevel();
        if(++time==1)board(p);
        if(time==12){
            var hit=new BlockHitResult(helm.getCenter().add(0,.45,0),Direction.UP,helm,false);
            p.gameMode.useItemOn(p,w,p.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
            check(p.containerMenu instanceof Panel,"no helm menu");
        }
        var current=Fleet.line(p);
        if(line==null){
            if(current==null){check(time<110,"not dispatched clicked="+clicked+" passenger="+crew.isPassenger());return false;}
            if(current.tickets()==0)return false;
            line=current;
            var land=a.west(320).above(64);
            check(w.isEmptyBlock(land)&&w.setBlockAndUpdate(land,Blocks.GLASS.defaultBlockState()),"observation pad");
            stand(p,land.getCenter().add(0,.54,0));removeTestTickets.run();
            log("owner ashore "+p.blockPosition()+" removed all test tickets; production="+line.tickets());
        }
        check(++away<9000,"order timeout");
        var body=Sable.HELPER.getContaining(w,base);
        check(body!=null&&ship.equals(body.getUniqueId())&&!body.isRemoved(),"lost original body");
        var point=Sable.HELPER.projectOutOfSubLevel(w,port.getCenter());
        check(p.position().distanceTo(point)>250,"owner too close");
        max=Math.max(max,a.getZ()+.5-point.z);
        check(w.hasChunkAt(port)&&w.getBlockEntity(port) instanceof DockingConnectorBlockEntity,"port unloaded");
        var connector=(DockingConnectorBlockEntity)w.getBlockEntity(port);
        if(connector.isLocked()&&!locked){
            var shore=locks==1?b:a;
            check(shore.equals(connector.otherConnectorPosition),"wrong terminal");
            var dest=(DockingConnectorBlockEntity)w.getBlockEntity(shore);
            check(dest.isLocked()&&port.equals(dest.otherConnectorPosition),"missing reciprocal lock");
            log("lock="+(++locks)+" at="+point+" ownerDistance="+p.position().distanceTo(point));
        }
        locked=connector.isLocked();
        if(current!=null){
            if(away==260){
                dev.realm.frontier.Frontier.tab(p,0);
                press(p,"船长来报");
                check(p.containerMenu instanceof Panel,"no remote dispatch");
                press(p,"刷新 ·");
                p.closeContainer();
                check(Fleet.line(p)==line&&line.position().contains("船底中心"),"dispatch changed running order");
                log("remote folio dispatch with live position, order preserved");
            }
            check(line==current&&crew.isPassenger()&&crew.isAlive(),"changed crew or order");
            if(away%300==0)log("progress tip="+point+" owner="+p.blockPosition());
            return false;
        }
        check(locks==3&&max>59&&Math.abs(point.z-a.getZ()-.5)<.55,"incomplete route locks="+locks+" north="+max+" at="+point);
        check(line.tickets()==0&&rig.docking(w,base)==null&&crew.isPassenger(),"ticket, crew or release");
        check(p.getInventory().countItem(Items.EMERALD)==1,"fare");
        for(var shore:List.of(a,b)){
            check(((BarrelBlockEntity)w.getBlockEntity(shore.east(2).above())).isEmpty(),"stock remained");
            check(!w.hasNeighborSignal(shore)&&((DockingConnectorBlockEntity)w.getBlockEntity(shore)).isRetracted(),"not stowed");
        }
        check(vault(w,a.below(2),iron)==3&&vault(w,b.below(2),copper)==5&&vault(w,port.west().above(),null)==0,"delivery totals");
        log("PASS "+id+" nativeLocks=3 north="+max+" remoteTicks="+away+" A=3 named iron B=5 named copper hold=empty fare=1 tickets=0");
        return true;
    }
}
