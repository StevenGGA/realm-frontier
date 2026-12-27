package dev.realm.frontier.fleet;

import com.simibubi.create.content.logistics.chute.ChuteBlockEntity;
import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import java.util.*;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;

/** Proof-world only. The chest is the sole injection point. The receiving path only observes inventories. */
public final class DeepCargo {
    private static final int N=5;
    private enum Phase { SETTLE, FEED, SAIL, APPROACH, PIER, PAIR, HOLD, EMPTY, RELEASE, PASS }
    private Phase phase=Phase.SETTLE;
    private ServerLevel world;
    private UUID vessel,owner;
    private String design;
    private BlockPos origin,box,gate,port,other,red,cyan,shore,landLever;
    private ItemStack token;
    private int ticks,still;
    private Vec3 last;
    private boolean sawChute;
    private String motion="",inventory="";

    private static void log(String s){System.out.println("REALM_DEEP_CARGO "+s);}
    private void check(boolean ok,String why){
        if(ok)return;
        String detail="FAIL "+design+" "+phase+" t="+ticks+" "+why+" "+motion+" "+inventory;
        log(detail);throw new AssertionError(detail);
    }
    private void step(Phase next,String why){
        log(design+" "+phase+" -> "+next+" t="+ticks+" "+why);
        phase=next;ticks=still=0;last=null;
    }
    private ServerSubLevel guard(ServerPlayer player,String id,UUID ship,BlockPos base){
        var server=player.server;
        check(Boolean.getBoolean("realm.smoke")&&id.equals(System.getProperty("realm.deep"))&&server.isSameThread()&&server.isSingleplayer()
            &&!server.isPublished()&&server.getPlayerCount()==1&&server.getWorldData().getLevelName().startsWith("Proof-")
            &&server.isSingleplayerOwner(player.getGameProfile())&&player.serverLevel()==server.overworld()
            &&player.isAlive()&&!player.isFakePlayer(),"private Proof world/owner required");
        var w=player.serverLevel();
        boolean big="han_yue".equals(id);
        check(big||"lu_jiang".equals(id),"unsupported design "+id);
        if(world==null){
            world=w;vessel=ship;owner=player.getUUID();origin=base.immutable();design=id;
            int beam=big?19:12,deck=big?15:7;
            gate=base.offset(beam,deck-1,-17);
            port=gate.east();other=base.offset(-beam-1,deck-1,-17);
            box=base.offset(beam-1,deck+1,-8);
            red=gate.north().above();cyan=port.north().above();
            token=new ItemStack(Items.COPPER_INGOT,N);
            token.set(DataComponents.CUSTOM_NAME,Component.literal("Deep cargo "+ship));
        }
        check(world==w&&vessel.equals(ship)&&owner.equals(player.getUUID())&&origin.equals(base)&&id.equals(design),
            "changed world, owner, ship or local origin");
        check(w.hasChunkAt(base),"unloaded local keel");
        var sub=Sable.HELPER.getContaining(w,base);
        check(sub instanceof ServerSubLevel&&!sub.isRemoved()&&ship.equals(sub.getUniqueId()),"wrong Sable keel "+base);
        for(var b:List.of(box,box.below(),gate,gate.above(),port,other,red,cyan)){
            check(w.hasChunkAt(b)&&Sable.HELPER.getContaining(w,b)==sub,"unloaded or foreign component "+b);
        }
        check(w.getBlockEntity(gate) instanceof CargoGate.Gate,"missing unloading gate "+gate);
        ticks++;
        return (ServerSubLevel)sub;
    }

    private boolean settled(ServerSubLevel body){
        var handle=RigidBodyHandle.of(body);
        if(handle==null||!handle.isValid())return false;
        var at=Sable.HELPER.projectOutOfSubLevel(world,port.getCenter());
        var portSide=Sable.HELPER.projectOutOfSubLevel(world,other.getCenter());
        double v=handle.getLinearVelocity().length(),spin=handle.getAngularVelocity().length();
        double delta=last==null?Double.POSITIVE_INFINITY:at.distanceTo(last);
        still=v<.22&&spin<.018&&delta<.018?still+1:0;
        last=at;
        motion=String.format(Locale.ROOT,"port=%s speed=%.4f spin=%.5f stable=%d",at,v,spin,still)+" starboardMinusPort="+(at.y-portSide.y);
        if(ticks%60==0)log(phase+" "+motion);
        return still>=12;
    }
    private DockingConnectorBlockEntity connector(BlockPos pos){
        check(world.hasChunkAt(pos)&&world.getBlockEntity(pos) instanceof DockingConnectorBlockEntity,"missing dock "+pos);
        return (DockingConnectorBlockEntity)world.getBlockEntity(pos);
    }
    private int marked(ItemStack stack){
        if(stack.isEmpty())return 0;
        check(ItemStack.isSameItemSameComponents(stack,token),"unexpected cargo "+stack);
        return stack.getCount();
    }
    private Container container(BlockPos p){
        check(world.getBlockEntity(p) instanceof Container,"missing container "+p);
        return (Container)world.getBlockEntity(p);
    }
    private int count(Container c){
        int n=0;
        for(int i=0;i<c.getContainerSize();i++)n+=marked(c.getItem(i));
        return n;
    }
    private boolean ready(BlockPos at,int width,int length){
        if(!(world.getBlockEntity(at) instanceof ItemVaultBlockEntity vault))return false;
        var c=vault.getControllerBE();
        return c!=null&&c.getWidth()==width&&c.getHeight()==length;
    }
    private String dimensions(BlockPos at){
        if(!(world.getBlockEntity(at) instanceof ItemVaultBlockEntity v))return "absent "+at;
        var c=v.getControllerBE();
        return c==null?"no controller":c.getWidth()+"x"+c.getHeight()+" @"+c.getBlockPos();
    }
    private int vault(BlockPos at){
        var items=world.getCapability(Capabilities.ItemHandler.BLOCK,at,Direction.DOWN);
        check(items!=null&&items.getSlots()>0,"no vault capability "+at);
        int n=0;
        for(int i=0;i<items.getSlots();i++)n+=marked(items.getStackInSlot(i));
        return n;
    }
    private record Totals(int loading,int source,int link,int chute,int destination){}
    private Totals audit(int expected){
        int loading=count(container(box))+count(container(box.below()));
        int source=vault(gate.above());
        // Each paired capability exposes both inventories. Read the two physical buffers just once.
        int link=marked(connector(port).inventory.getItem(0)),chute=0,destination=0;
        if(shore!=null){
            link+=marked(connector(shore).inventory.getItem(0));
            check(world.getBlockEntity(shore.below()) instanceof ChuteBlockEntity,"chute missing "+shore.below());
            chute=marked(((ChuteBlockEntity)world.getBlockEntity(shore.below())).getItem());
            destination=vault(shore.below(2));
        }
        var totals=new Totals(loading,source,link,chute,destination);
        inventory=totals+" gate="+((CargoGate.Gate)world.getBlockEntity(gate)).message;
        check(loading+source+link+chute+destination==expected,"named item count must be "+expected);
        check(!connector(other).hasOtherConnector()&&connector(other).isRetracted(),"unexpected port-side connection");
        return totals;
    }
    private void lever(ServerPlayer p,BlockPos at,boolean on){
        var s=world.getBlockState(at);
        check(s.is(Blocks.LEVER),"missing lever "+at);
        if(s.getValue(BlockStateProperties.POWERED)!=on)((LeverBlock)s.getBlock()).pull(s,world,at,p);
        check(world.getBlockState(at).getValue(BlockStateProperties.POWERED)==on,"lever failed "+at);
    }

    /** Call on successive server ticks after assembly, before leaving the departure mark. */
    public boolean load(ServerPlayer p,String id,UUID ship,BlockPos base,BlockPos water){
        var body=guard(p,id,ship,base);
        if(phase==Phase.SAIL)return true;
        check(phase==Phase.SETTLE||phase==Phase.FEED,"loading after departure");
        check(ticks<=480,"load timeout; ship vault "+dimensions(gate.above()));
        if(phase==Phase.SETTLE){
            if(!settled(body)||!ready(gate.above(),3,9))return false;
            check(world.hasNeighborSignal(gate)&&!world.hasNeighborSignal(port)&&connector(port).isRetracted(),
                "ship must start locked and retracted");
            audit(0);
            check(world.getBlockState(box).is(Blocks.CHEST)&&world.getBlockState(box.below()).is(Blocks.HOPPER),
                "unexpected deck intake");
            var chest=container(box);
            check(chest.isEmpty(),"deck chest occupied");
            chest.setItem(0,token.copy());chest.setChanged();
            step(Phase.FEED,"marked copper="+N+" chest="+box+" "+motion);
            return false;
        }
        var t=audit(N);
        check(world.hasNeighborSignal(gate)&&t.link==0,"gate open during loading");
        if(t.source!=N)return false;
        build(body,water);
        step(Phase.SAIL,"chest -> hopper -> ship vault "+inventory);
        return true;
    }

    static BlockState parse(String text){
        try{return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),text,false).blockState();}
        catch(Exception e){throw new AssertionError("REALM_DEEP_CARGO unknown fixture state "+text,e);}
    }

    private void build(ServerSubLevel body,BlockPos water){
        Vec3 centre=body.logicalPose().transformPosition(port.getCenter());
        Vec3 outward=body.logicalPose().transformNormal(new Vec3(1,0,0));
        Direction away=Math.abs(outward.x)>=Math.abs(outward.z)
            ?(outward.x>0?Direction.EAST:Direction.WEST):(outward.z>0?Direction.SOUTH:Direction.NORTH);
        Vec3 normal=new Vec3(away.getStepX(),0,away.getStepZ());
        check(outward.dot(normal)>.90,"ship too oblique for quay "+outward);
        // The quay is fixed before ignition. These berth heights are relative to the
        // actual sea surface. They include the settling of the hull during the approach.
        // A 17/20 block chart leg with a 4.55/7.56 block stopping circle leaves ~12.5 blocks of travel.
        check(shore==null&&away==Direction.EAST,"unexpected departure orientation");
        boolean large=design.equals("han_yue");
        centre=centre.add(0,0,-12.5);
        shore=water.offset(large?23:16,large?4:3,large?-30:-29);
        Vec3 gap=shore.getCenter().subtract(centre);
        check(gap.dot(normal)>=2.2&&gap.dot(normal)<=3.8,"bad dock separation "+gap);
        check(water.getY()==world.getSeaLevel()-1&&shore.getY()>water.getY()&&shore.getY()<=water.getY()+18,
            "submerged or excessive freeboard "+shore+" at water "+water);
        var pad=shore.relative(away);
        landLever=pad.above();
        var plan=new LinkedHashMap<BlockPos,BlockState>();
        // One 1 x 1 x 3 Create vault, fed only by the standard window chute under the native connector.
        String axis=away.getAxis()==Direction.Axis.X?"x":"z";
        for(int i=0;i<3;i++)
            plan.put(shore.below(2).relative(away,i),parse("create:item_vault[axis="+axis+",large=false]"));
        plan.put(pad.below(),Blocks.POLISHED_ANDESITE.defaultBlockState());
        plan.put(shore.below(),parse("create:chute[facing=down,shape=window,waterlogged=false]"));
        plan.put(pad,Blocks.CYAN_CONCRETE.defaultBlockState());
        plan.put(shore,parse("simulated:docking_connector[facing="+away.getOpposite().getName()+",extended=false,powered=false]"));
        plan.put(landLever,parse("minecraft:lever[face=floor,facing=north,powered=false]"));
        for(int i=1;i<=2;i++){
            var b=shore.relative(away.getOpposite(),i);
            check(world.hasChunkAt(b)&&world.isEmptyBlock(b),"dock gap occupied "+b);
        }
        for(var pos:plan.keySet()){
            int x=pos.getX()-water.getX(),z=pos.getZ()-water.getZ();
            check(Math.abs(x)<(large?64:45)&&z>-(large?164:123)&&z<(large?118:76)
                &&world.hasChunkAt(pos)&&world.isPositionEntityTicking(pos)&&!world.isOutsideBuildHeight(pos)
                &&world.getWorldBorder().isWithinBounds(pos)&&Sable.HELPER.getContaining(world,pos)==null,
                "outside active trial basin "+pos);
            var old=world.getBlockState(pos);
            check((old.isAir()||pos.getY()<=water.getY()&&old.is(Blocks.WATER))&&world.getBlockEntity(pos)==null,
                "quay site occupied "+pos+" "+old);
        }
        plan.forEach((pos,state)->check(world.setBlockAndUpdate(pos,state),"cannot place "+state+" at "+pos));
        log("PREBUILT quay="+shore.toShortString()+" local="+port.toShortString()+" predicted="+centre+" normal="+outward+" gap="+gap);
    }

    private boolean paired(){
        var a=connector(port);var b=connector(shore);
        return a.isLocked()&&b.isLocked()&&a.powered&&b.powered&&a.getOtherConnector()==b&&b.getOtherConnector()==a;
    }
    private static String describe(DockingConnectorBlockEntity d){
        return "power="+d.powered+" retracted="+d.isRetracted()+" peer="+d.hasOtherConnector()+" locked="+d.isLocked();
    }

    /** Call after propulsion has stopped. Neither the rigid body nor its constraints are set by the probe. */
    public boolean tick(ServerPlayer p,String id,UUID ship,BlockPos base,BlockPos water){
        var body=guard(p,id,ship,base);
        if(phase==Phase.PASS)return true;
        if(phase==Phase.SAIL){
            step(Phase.APPROACH,"checking residual motion");
            return false;
        }
        if(phase==Phase.APPROACH){
            check(ticks<=600,"ship did not settle");
            if(!settled(body))return false;
            check(audit(N).source==N&&world.hasNeighborSignal(gate)&&connector(port).isRetracted(),
                "locked cargo did not survive voyage");
            var separation=shore.getCenter().subtract(body.logicalPose().transformPosition(port.getCenter()));
            check(separation.x>2.2&&separation.x<3.8&&separation.length()<4.0,"missed fixed berth "+separation);
            step(Phase.PIER,motion+" fixed berth="+shore+" separation="+separation);
            return false;
        }
        check(shore!=null,"departure load not complete");
        var shipDock=connector(port);var landDock=connector(shore);
        if(ticks%60==0||ticks>480){
            var actual=Sable.HELPER.projectOutOfSubLevel(world,port.getCenter());
            var axis=body.logicalPose().transformNormal(new Vec3(1,0,0));
            var tips=shore.getCenter().add(-1.5,0,0).subtract(actual.add(axis.scale(1.5)));
            String diagnostic=phase+" t="+ticks+" ship("+describe(shipDock)+") land("+describe(landDock)
                +") gap="+shore.getCenter().subtract(actual)+" tipDistance="+tips.length()+" receiving="+dimensions(shore.below(2))+" "+inventory;
            log(diagnostic);
            if(phase==Phase.EMPTY&&ticks==60){
                var target=world.getCapability(Capabilities.ItemHandler.BLOCK,port,Direction.WEST);
                var from=world.getCapability(Capabilities.ItemHandler.BLOCK,gate.above(),Direction.DOWN);
                int extract=0;
                if(from!=null)for(int i=0;i<from.getSlots();i++)extract+=from.extractItem(i,64,true).getCount();
                log("SIMULATE ONLY extracted="+extract+" dock="+(target==null?"none":target.getClass().getName()+
                    " slots="+target.getSlots()+" returned="+target.insertItem(0,token.copy(),true).getCount()));
            }
            check(ticks<=480,"timeout "+diagnostic);
        }
        if(phase==Phase.PIER){
            if(ticks<10||!ready(shore.below(2),1,3))return false;
            check(audit(N).source==N&&world.hasNeighborSignal(gate)&&!shipDock.powered&&!landDock.powered,
                "unexpected initial gate or dock state");
            lever(p,landLever,true);
            lever(p,cyan,true);
            step(Phase.PAIR,"both docking levers engaged; red lock ON");
            return false;
        }
        if(phase==Phase.PAIR){
            check(world.hasNeighborSignal(gate),"red lock lost before pairing");
            if(!paired())return false;
            step(Phase.HOLD,"native reciprocal lock "+shore);
            return false;
        }
        if(phase==Phase.HOLD){
            check(paired()&&world.hasNeighborSignal(gate),"lost coupling or red lock");
            var totals=audit(N);
            check(totals.source==N,"locked ship leaked cargo");
            if(ticks<24)return false;
            lever(p,red,false);
            check(!world.hasNeighborSignal(gate),"unloading lever did not free gate");
            step(Phase.EMPTY,"locked hold verified; released red lever "+inventory);
            return false;
        }
        if(phase==Phase.EMPTY){
            check(paired()&&!world.hasNeighborSignal(gate),"dock lost or gate relocked");
            var t=audit(N);
            if(t.chute>0&&!sawChute){sawChute=true;log("window chute observed "+inventory);}
            if(t.destination!=N)return false;
            lever(p,red,true);
            check(world.hasNeighborSignal(gate),"gate failed to relock");
            lever(p,cyan,false);
            lever(p,landLever,false);
            step(Phase.RELEASE,"all named cargo ashore "+inventory);
            return false;
        }
        check(phase==Phase.RELEASE,"unexpected phase");
        if(shipDock.powered||landDock.powered||shipDock.hasOtherConnector()||landDock.hasOtherConnector()
            ||shipDock.isLocked()||landDock.isLocked()||!shipDock.isRetracted()||!landDock.isRetracted()){
            still=0;
            return false;
        }
        if(++still<12)return false;
        check(world.hasNeighborSignal(gate)&&audit(N).destination==N,"release failed conservation");
        step(Phase.PASS,"PASS "+id+" named="+N+" reciprocal lock, red interlock, delivery and release; chuteObserved="+sawChute+" "+inventory);
        return true;
    }
}
