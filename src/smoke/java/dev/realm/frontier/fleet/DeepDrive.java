package dev.realm.frontier.fleet;

import static dev.realm.frontier.fleet.HelmPackets.*;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.realm.frontier.*;
import dev.realm.frontier.boiler.ArcaneHeating;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;

/** Smoke-world only. Fixture moves the test player between work stations, never the ship. */
public final class DeepDrive {
    private enum Phase { FLOAT, PUMPS, FIRE, BOARD, MANUAL, BRAKE, LEAVE, MENU, AUTO, STOP, DONE }
    private volatile Phase phase=Phase.FLOAT;
    private volatile boolean left;
    private Phase clientPhase;
    private int frames;
    private boolean clicked,selected;
    private long since=-1,last=-1;
    private UUID vessel;
    private BlockPos keel,helm,goal;
    private FreightRig rig;
    private ItemStack original;
    private Vec3 start,autoStart;
    private int off,h,y,settled;
    private boolean manualPower,autoPower,stoodMidships;
    private double manualPeak,autoPeak;
    private static void log(String s){System.out.println("REALM_DEEP_DRIVE "+s);}
    private static void check(boolean ok,String msg){
        if(!ok){log("FAIL "+msg);throw new AssertionError("REALM_DEEP_DRIVE "+msg);}
    }
    private static String fmt(Vec3 v){return String.format(Locale.ROOT,"(%.3f,%.3f,%.3f)",v.x,v.y,v.z);}
    private void step(Phase next,long now){since=now;log("phase="+next+" tick="+now);phase=next;}
    private static boolean privateWorld(IntegratedServer server){
        String name=server.getWorldData().getLevelName();
        return Boolean.getBoolean("realm.smoke")&&server.isSingleplayer()&&!server.isPublished()
            &&server.getPlayerCount()==1&&name.startsWith("Proof-")
            &&server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().endsWith(Path.of("smoke-game-dev4","saves",name));
    }
    public void client(Minecraft mc){
        var state=phase;
        if(state.ordinal()<Phase.BOARD.ordinal()||state.ordinal()>Phase.MENU.ordinal())return;
        var server=mc.getSingleplayerServer();
        check(server!=null&&privateWorld(server)&&mc.isSameThread()&&mc.player!=null&&mc.level!=null
            &&server.isSingleplayerOwner(mc.player.getGameProfile()),"foreign client");
        if(clientPhase!=state){clientPhase=state;frames=0;clicked=false;selected=false;}
        frames++;
        if(state==Phase.MANUAL){HelmProof.keys(FORWARD);return;}
        if(state==Phase.BRAKE){HelmProof.keys(BRAKE);return;}
        if(state==Phase.LEAVE){
            if(!left){
                if(HelmProof.exitConfirmed()){HelmProof.release();left=true;}
                else HelmProof.keys(EXIT);
            }
            return;
        }
        boolean menu=state==Phase.MENU;
        if(!menu)HelmProof.keys(0);
        if(!clicked&&frames>=8&&mc.gameMode!=null&&mc.screen==null&&mc.getOverlay()==null
                &&mc.level.getBlockState(helm).is(Blocks.LECTERN)
                &&(menu?mc.player.getMainHandItem().is(Items.STICK):mc.player.getMainHandItem().isEmpty())){
            mc.player.setYRot(180);mc.player.setXRot(27);
            clicked=true;
            log("client helm "+state+" result="+mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit(helm,Direction.UP)));
        }
        if(menu&&clicked&&!selected&&mc.screen instanceof LedgerScreen ui){
            var panel=ui.getMenu();
            for(int i=0;i<panel.size();i++){
                String label=panel.icon(i).getHoverName().getString();
                if(label.startsWith("自动航行")&&label.contains("1 个航点")){
                    selected=true;log("client select "+label);
                    mc.gameMode.handleInventoryButtonClick(panel.containerId,i);return;
                }
            }
        }
    }

    private static Vec3 world(ServerLevel w,BlockPos local){return Sable.HELPER.projectOutOfSubLevel(w,local.getCenter());}
    private static void move(ServerPlayer p,Vec3 feet){
        p.fallDistance=0;p.teleportTo(feet.x,feet.y,feet.z);p.setDeltaMovement(Vec3.ZERO);
    }
    private static BlockHitResult hit(BlockPos pos,Direction face){
        return new BlockHitResult(pos.getCenter().relative(face,.45),face,pos,false);
    }
    private static void hand(ServerPlayer p,ItemStack stack){
        p.setItemInHand(InteractionHand.MAIN_HAND,stack);p.inventoryMenu.broadcastChanges();
    }
    private static void use(ServerPlayer p,BlockPos pos,Direction face){
        var result=p.gameMode.useItemOn(p,p.serverLevel(),p.getMainHandItem(),InteractionHand.MAIN_HAND,hit(pos,face));
        check(result.consumesAction(),"interaction "+pos+" result="+result);
    }
    private void stand(ServerPlayer p,BlockPos b){
        var w=p.serverLevel();
        check(w.isEmptyBlock(b)&&w.isEmptyBlock(b.above())&&!w.isEmptyBlock(b.below()),"no footing "+b.subtract(keel));
        move(p,world(w,b).add(0,-.32,0));
    }
    private void fuel(ServerPlayer p,int side,boolean heat){
        var w=p.serverLevel();
        var b=heat?keel.offset(side*(off-3),y-2,h-21):keel.offset(side*(off+1),y+1,h-22);
        stand(p,heat?b.offset(-side,-1,0):b.offset(side,0,-3));
        var stack=heat?new ItemStack(Frontier.CRYSTAL.get()):new ItemStack(Items.COAL,8);
        if(heat)CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.putInt("rpm",32));
        int initial=stack.getCount();
        hand(p,stack);
        use(p,b,heat?(side<0?Direction.EAST:Direction.WEST):Direction.NORTH);
        int used=initial-p.getMainHandItem().getCount();
        log("fuel local="+b.subtract(keel)+" consumed="+used+" heat="+heat);
        check(used>0,"no fuel accepted at "+b);
        hand(p,ItemStack.EMPTY);
        if(heat)for(int u:new int[]{-3,-1})for(int z:new int[]{-21,-19})
            check(ArcaneHeating.seconds(w,keel.offset(side*(off+u),y-2,h+z))>0,"unlit plate side="+side);
    }
    private void chart(ServerPlayer p,BlockPos water,Vec3 centre){
        check(Chart.marks(p).isEmpty(),"nonempty proof chart");
        // Place the endpoint past the berth by the pilot's stopping radius.
        goal=water.north(h==100?20:17);
        check(centre.z-goal.getCenter().z>rig.size().halfLength()*.07+1,"already past planned berth");
        // Record through the regular chart button and immediately return to the wheel.
        move(p,goal.above(14).getBottomCenter());
        Chart.open(p);
        check(p.containerMenu instanceof Panel ui&&ui.clickMenuButton(p,0),"chart button");
        p.closeContainer();
        check(Chart.marks(p).equals(List.of(goal)),"chart target "+goal+" got "+Chart.marks(p));
        stand(p,helm.south());
        use(p,helm.east(),Direction.UP);
        check(rig.automatic(p.serverLevel(),helm),"permission lever failed");
        hand(p,new ItemStack(Items.STICK));
        log("chart="+goal+" lever=on");
    }
    // Read only diagnostics from Fleet. All commands go through the actual client key / menu paths.
    private static Object field(Object source,String name){
        try{
            var f=(source==null?Fleet.class:source.getClass()).getDeclaredField(name);
            f.setAccessible(true);
            return f.get(source);
        }catch(ReflectiveOperationException ex){throw new AssertionError(name,ex);}
    }
    private Object voyage(){return ((Map<?,?>)field(null,"voyages")).get(vessel);}
    private static float rpm(ServerLevel w,BlockPos pos){
        return w.getBlockEntity(pos) instanceof KineticBlockEntity k?k.getSpeed():Float.NaN;
    }
    private static int tankWidth(ServerLevel w,BlockPos pos){
        if(!(w.getBlockEntity(pos) instanceof FluidTankBlockEntity part))return -1;
        var controller=part.getControllerBE();
        return controller==null?-1:controller.getWidth();
    }
    private boolean power(ServerLevel w,boolean report){
        boolean good=true;
        for(int s:new int[]{-1,1}){
            var b=keel.offset(s*off,y,h);
            var be=w.getBlockEntity(b);
            float shaft=rpm(w,b);
            double thrust=be instanceof BlockEntityPropeller prop&&prop.isActive()?prop.getScaledThrust():0;
            boolean running=be instanceof MechanicalBearingBlockEntity m&&m.isRunning();
            if(running&&report){
                float sails=((Number)field(be,"totalSailPower")).floatValue();
                check(sails==(h==100?168:126),"wrong blade count "+sails+" at "+b);
            }
            if(report){
                var pump=keel.offset(s*(off-1),y,h-23);
                var engine=keel.offset(s*(off+2),y,h-21);
                var plate=keel.offset(s*(off-3),y-2,h-21);
                int tank=tankWidth(w,plate.above());
                log("side="+s+" heat="+ArcaneHeating.seconds(w,plate)+" tankWidth="+tank
                    +" motorRPM="+rpm(w,keel.offset(s*(off+1),y+1,h-22))+" pumpRPM="+rpm(w,pump)
                    +" steamRPM="+rpm(w,engine)+" regulator="+rpm(w,keel.offset(s*(off+2),y-1,h-17))
                    +" clutch="+rpm(w,keel.offset(s*off,y,h-15))+" shaft="+shaft+" running="+running
                    +" thrust="+thrust+" fault="+(be instanceof MechanicalBearingBlockEntity m?m.getLastAssemblyException():"missing")
                    +" stress="+(be instanceof KineticBlockEntity k&&k.isOverStressed()));
            }
            good&=running&&shaft>0&&Double.isFinite(thrust)&&thrust<-.01;
        }
        return good;
    }
    private boolean ready(ServerLevel w,boolean steam){
        for(int side:new int[]{-1,1}){
            var b=keel.offset(side*(off-3),y-1,h-21);
            if(tankWidth(w,b)!=3)return false;
            if(!(Math.abs(rpm(w,keel.offset(side*(off-1),y,h-23)))>=160))return false;
            if(steam&&!(Math.abs(rpm(w,keel.offset(side*(off+2),y,h-21)))>=32))return false;
        }
        return true;
    }
    private boolean neutral(ServerLevel w){
        for(var port:rig.ports()){
            var state=w.getBlockState(keel.offset(port.pos()));
            if(!state.hasProperty(EngineTelegraph.POWER)
                ||state.getValue(EngineTelegraph.POWER)!=TelegraphOrder.NEUTRAL.signal(port.drive(),port.action(),port.inverted()))return false;
        }
        return true;
    }
    private boolean shaftsStopped(ServerLevel w){
        for(int side:new int[]{-1,1}){
            if(rpm(w,keel.offset(side*off,y,h))!=0
                ||rpm(w,keel.offset(side*(h==100?19:12),y+1,h-10))!=0)return false;
        }
        return true;
    }
    private void amidships(ServerPlayer p){
        var w=p.serverLevel();
        for(int yy=rig.size().top()+1;yy>1;yy--){
            var b=keel.above(yy);
            if(w.isEmptyBlock(b)&&w.isEmptyBlock(b.above())&&w.getBlockState(b.below()).isFaceSturdy(w,b.below(),Direction.UP)){
                stand(p,b);stoodMidships=true;log("player goes amidships for lookout "+b.subtract(keel));return;
            }
        }
        throw new AssertionError("no midship deck");
    }
    public boolean tick(ServerPlayer p,String id,UUID ship,BlockPos base,BlockPos water){
        var w=p.serverLevel();
        check(p.server instanceof IntegratedServer server&&privateWorld(server)&&server.isSameThread()
            &&server.isSingleplayerOwner(p.getGameProfile())&&w==server.overworld()&&p.isAlive()
            &&("lu_jiang".equals(id)||"han_yue".equals(id))&&id.equals(System.getProperty("realm.deep")),"foreign test");
        long time=w.getGameTime();
        if(time==last)return phase==Phase.DONE;
        last=time;
        if(since<0){
            vessel=ship;keel=base.immutable();since=time;
            boolean big=id.equals("han_yue");
            h=big?100:59;off=big?10:6;y=big?18:12;
            rig=FreightRig.read(id,id);helm=keel.offset(rig.helm());
            log("start "+id+" ship="+ship+" keel="+keel+" water="+water);
        }
        check(vessel.equals(ship)&&keel.equals(base),"changed sublevel");
        var s=MarineDrive.freighterSample(w,helm,keel,rig.draftLimit());
        long dt=time-since;
        if(s==null&&phase==Phase.FLOAT&&dt<250)return false;
        check(s!=null&&ship.equals(s.id()),"lost Sable body "+phase);
        Vec3 pos=world(w,keel);
        double speed=s.velocity().horizontalDistance(),north=start==null?0:start.z-pos.z;
        var v=voyage();
        String mode=v==null?"none":field(v,"mode").toString();
        int timeout=switch(phase){case MANUAL->1300;case AUTO->2600;case FIRE,FLOAT,STOP->600;default->300;};
        boolean report=dt%100==0||dt>=timeout||north>24;
        if(report){
            log("state="+phase+" elapsed="+dt+" mode="+mode+" centre="+fmt(pos)+" north="+north
                +" velocity="+fmt(s.velocity())+" speed="+speed+" forward="+fmt(s.forward())+" wet="+s.wet()
                +" yawRate="+s.yawRate()+" neutral="+neutral(w)+" player="+fmt(p.position()));
            power(w,true);
        }
        check(dt<timeout&&north<=24,"limit "+phase+" elapsed="+dt+" north="+north+" mode="+mode);
        if(phase!=Phase.FLOAT)check(s.wet(),"keel left water "+fmt(pos));
        switch(phase){
            case FLOAT -> {
                if(dt<25||!s.wet()||Math.abs(s.velocity().y)>.2)return false;
                check(rig.matches(w,keel)&&rig.connected(w,keel)&&rig.docking(w,keel)==null,"bridge, controls or berth");
                check(rig.seconds(w,keel)==0&&neutral(w),"hot or engaged before ignition");
                original=p.getMainHandItem().copy();
                fuel(p,-1,false);fuel(p,1,false);step(Phase.PUMPS,time);
            }
            case PUMPS -> {
                if(!ready(w,false))return false;
                fuel(p,-1,true);fuel(p,1,true);
                check(rig.seconds(w,keel)>0,"cold boiler");
                step(Phase.FIRE,time);
            }
            case FIRE -> {
                if(dt<32||!ready(w,true))return false;
                power(w,true);
                stand(p,helm.south());hand(p,ItemStack.EMPTY);
                if(Boolean.getBoolean("realm.captain")){
                    use(p,helm.east(),Direction.UP);
                    check(rig.automatic(w,helm),"auto permission");
                    hand(p,new ItemStack(Items.STICK));
                    step(Phase.DONE,time);return true;
                }
                step(Phase.BOARD,time);
            }
            case BOARD -> {
                if(!mode.equals("HAND"))return false;
                start=pos;step(Phase.MANUAL,time);
            }
            case MANUAL -> {
                check(mode.equals("HAND"),"lost manual control");
                manualPeak=Math.max(manualPeak,-s.velocity().z);
                if(!manualPower&&((int)field(v,"bits")&FORWARD)!=0&&power(w,false)){
                    power(w,true);manualPower=true;
                }
                if(manualPower&&manualPeak>.02&&north>=2){
                    log("manual north="+north+" peak="+manualPeak);step(Phase.BRAKE,time);
                }
            }
            case BRAKE -> {
                check(mode.equals("HAND"),"lost brake control");
                if(dt>=10&&((int)field(v,"bits")&BRAKE)!=0)step(Phase.LEAVE,time);
            }
            case LEAVE -> {
                if(!left||v!=null||!neutral(w))return false;
                chart(p,water,pos);step(Phase.MENU,time);
            }
            case MENU -> {
                if(!mode.equals("CHART"))return false;
                autoStart=pos;step(Phase.AUTO,time);
            }
            case AUTO -> {
                double distance=goal.getCenter().subtract(pos).horizontalDistance();
                autoPeak=Math.max(autoPeak,-s.velocity().z);
                if(v!=null){
                    check(mode.equals("CHART"),"unexpected mode "+mode);
                    if(!stoodMidships&&!Lookout.loadedAhead(w,pos,s.forward(),rig.size()))amidships(p);
                    if(!autoPower&&!neutral(w)&&power(w,false)){power(w,true);autoPower=true;}
                    return false;
                }
                log("route ended distance="+distance+" north="+(autoStart.z-pos.z)+" speed="+speed+" autoPeak="+autoPeak);
                check(autoPower&&autoPeak>.01&&autoStart.z-pos.z>1&&speed<.35&&distance<=rig.size().halfLength()*.07+.2
                    &&neutral(w)&&rig.automatic(w,helm)&&rig.docking(w,keel)==null,"automatic route interrupted");
                stand(p,helm.south());hand(p,ItemStack.EMPTY);use(p,helm.east(),Direction.UP);
                check(!rig.automatic(w,helm),"failed to revoke automatic permission");
                hand(p,original);step(Phase.STOP,time);
            }
            case STOP -> {
                check(v==null&&neutral(w)&&rig.docking(w,keel)==null,"not ready to dock");
                if(speed<.3&&Math.abs(s.yawRate())<.035&&shaftsStopped(w))settled++;else settled=0;
                if(settled>=30){
                    power(w,true);
                    log("PASS "+id+" north="+north+" autoNorth="+(autoStart.z-pos.z)+" finalSpeed="+speed
                        +" manualPeak="+manualPeak+" autoPeak="+autoPeak+" heat="+rig.seconds(w,keel)+" neutral=true shafts=0x4");
                    step(Phase.DONE,time);return true;
                }
            }
            case DONE -> {return true;}
        }
        return false;
    }
}

