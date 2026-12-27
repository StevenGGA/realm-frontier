package dev.realm.frontier;

import dev.realm.frontier.fleet.*;
import dev.realm.frontier.city.SlipProof;
import static dev.realm.frontier.fleet.HelmPackets.*;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Isolated live acceptance. No gameplay code or production save uses these fixtures. */
final class FleetProbe {
    private static void log(String m){System.out.println("REALM_PROOF FLEET "+m);}
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError("fleet: "+why);}
    private static String fmt(Vec3 v){return String.format(Locale.ROOT,"(%.2f,%.2f,%.2f)",v.x,v.y,v.z);}
    private CompletableFuture<Boolean> task;
    private int stage,frame,rows,half,phase=-1;
    private long since;
    private UUID ship;
    private BlockPos water,local,helm,hold,goal;
    private Hulls.Design d;
    private Vec3 start,stopped;
    private double heading;
    private static final boolean COMPASS=Boolean.getBoolean("realm.testCompass");
    private boolean snapshot,exitDone,oldHud;
    private net.minecraft.world.entity.npc.Villager crew;
    private void next(int target,long t){stage=target;since=t;}
    boolean step(Minecraft mc,String name,boolean reload){
        if(task!=null){
            if(!task.isDone())return false;
            boolean done=task.join();task=null;
            if(done){HelmProof.release();return true;}
        }
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null)return false;
        var server=mc.getSingleplayerServer();
        var uuid=mc.player.getUUID();
        check(name.startsWith("Proof-")&&Boolean.getBoolean("realm.smoke")&&!server.isPublished()
            &&mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith("smoke-game-dev4"),"private test only");
        if(phase!=stage){phase=stage;frame=0;}
        frame++;
        if(stage==4){
            if(frame==1){oldHud=mc.options.hideGui;mc.options.hideGui=true;mc.player.setYRot(45);mc.player.setXRot(14);}
            if(frame<28)return false;
            if(!snapshot){
                snapshot=true;Screenshot.grab(mc.gameDirectory,"ship-"+d.id()+"-"+name+".png",mc.getMainRenderTarget(),s->{});
            }
            mc.options.hideGui=oldHud;
        }
        if(stage==5||stage==12||stage==14||stage==17){
            if(frame<10)return false;
            if(frame==10){
                mc.player.setYRot(180);mc.player.setXRot(32);
                check(mc.level.getBlockState(helm).is(Blocks.LECTERN),"helm not visible to client "+helm);
                if(stage!=12&&stage!=17)HelmProof.keys(0);
                var hit=new BlockHitResult(helm.getCenter().add(0,.3,0),Direction.UP,helm,false);
                log("client use "+stage+" "+mc.player.getMainHandItem()+" result="+mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit));
            }
            if(stage==12||stage==17){
                if(mc.screen instanceof LedgerScreen screen){
                    Panel ui=screen.getMenu();
                    for(int i=0;i<ui.size();i++){
                        var label=ui.icon(i).getHoverName().getString();
                        if(stage==17?label.startsWith("自动返航"):crew!=null?label.startsWith("雇船长"):COMPASS?label.contains("磁石指针"):label.startsWith("自动航行")&&label.contains("个航点")){
                            log("select "+label);
                            mc.gameMode.handleInventoryButtonClick(ui.containerId,i);
                            break;
                        }
                        if(i==ui.size()-1)throw new AssertionError("missing automatic route");
                    }
                }else{check(frame<60,"no helm menu");return false;}
            }else if(!HelmProof.active()){check(frame<60,"no client helm ack, screen="+mc.screen);return false;}
        }
        if(stage>=6&&stage<=10){
            check(HelmProof.active(),"manual session lost at "+stage);
            HelmProof.keys(switch(stage){case 6->FORWARD;case 8->RIGHT;case 10->BACK;default->BRAKE;});
            if(stage==6&&frame==24)Screenshot.grab(mc.gameDirectory,"helm-"+d.id()+"-"+name+".png",mc.getMainRenderTarget(),s->{});
        }
        if(stage==11||stage==15&&!exitDone){
            if(frame==1)HelmProof.keys(EXIT);
            if(!HelmProof.exitConfirmed()){check(frame<55,"exit not acknowledged");return false;}
            HelmProof.release();if(stage==15)exitDone=true;
        }
        if(stage==13&&frame==34)Screenshot.grab(mc.gameDirectory,"pilot-"+d.id()+"-"+name+".png",mc.getMainRenderTarget(),s->{});
        task=server.submit(()->{
            check(name.equals(server.getWorldData().getLevelName())&&!server.isPublished()&&server.getPlayerCount()==1,"foreign world");
            var p=server.getPlayerList().getPlayer(uuid);
            check(p!=null&&server.isSingleplayerOwner(p.getGameProfile())&&p.serverLevel()==server.overworld()&&p.isAlive(),"owner");
            try{return tick(p,reload);}catch(Throwable e){throw new RuntimeException("stage="+stage+" "+e,e);}
        });
        return false;
    }
    private void setup(ServerPlayer p){
        var w=p.serverLevel();
        d=Objects.requireNonNull(FleetPlans.get(System.getProperty("realm.fleet")));
        half=FleetPlans.size(d).halfLength()+21;
        water=new BlockPos(p.getBlockX(),230,p.getBlockZ());
        check(w.getMaxBuildHeight()>350,"headroom");
        for(int x=-half-4;x<=half+16;x+=16)for(int z=-half-4;z<=half+16;z+=16)w.getChunkAt(water.offset(x,0,z));
        if(d.id().equals("lu_ying")){
            var here=water.above(82);
            for(int x=-10;x<=12;x+=8)for(int z=-56;z<=6;z+=8)w.getChunkAt(here.offset(x,0,z));
            SlipProof.verify(p,here);
        }
        int range=FleetPlans.size(d).halfLength()+8;
        var dock=water.offset(range,(int)(range*.55),-range);
        w.setBlock(dock.below(),Blocks.SPRUCE_PLANKS.defaultBlockState(),18);
        move(p,dock.getBottomCenter());
        var book=p.getInventory().items.stream().filter(s->s.is(Frontier.FOLIO.get())).findFirst().orElseThrow();
        var originalBook=book.copy();
        p.getInventory().clearContent();
        p.getInventory().setItem(8,originalBook);
        p.getInventory().setItem(1,new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("create:super_glue"))));
        log("fixture "+d.id()+" centre="+water+" size="+half);
    }
    private static void move(ServerPlayer p,Vec3 feet){
        p.fallDistance=0;
        p.teleportTo(feet.x,feet.y,feet.z);
        p.setDeltaMovement(Vec3.ZERO);
    }
    private void buildTank(ServerLevel w){
        // Seal the entire basin before water can spread into a not-yet-built row.
        // Fill each horizontal layer before starting the next, including natural spread at a chunk seam.
        int width=2*half+1;
        for(int count=0;count<20&&rows<width*6;rows++,count++){
            int z=rows%width-half,y=rows/width-5;
            for(int x=-half;x<=half;x++){
                boolean edge=Math.abs(x)==half||Math.abs(z)==half;
                if(y==-5){
                    for(int j=-5;j<=(edge?0:-5);j++){
                        var b=water.offset(x,j,z);
                        check(w.isEmptyBlock(b)&&w.setBlock(b,Blocks.PRISMARINE.defaultBlockState(),18),"occupied basin "+b+" "+w.getBlockState(b));
                    }
                }else if(!edge){
                    var b=water.offset(x,y,z);
                    check(w.isEmptyBlock(b)||w.getBlockState(b).is(Blocks.WATER),"unexpected block "+w.getBlockState(b)+" "+b);
                    w.setBlock(b,Blocks.WATER.defaultBlockState(),18);
                    check(w.getFluidState(b).isSource(),"missing source "+b);
                }
            }
        }
    }
    private void locate(ServerLevel w,SubLevel body){
        BlockPos lectern=null;
        for(var holder:body.getPlot().getLoadedChunks())for(var b:holder.getChunk().getBlockEntitiesPos())
            if(w.getBlockState(b).is(Blocks.LECTERN)&&Sable.HELPER.getContaining(w,b)==body){
                check(lectern==null,"double helm");lectern=b.immutable();
            }
        check(lectern!=null,"no lectern");
        helm=lectern;local=helm.subtract(d.helm());
        for(var e:FleetPlans.blocks(d).entrySet()){
            var b=local.offset(e.getKey());
            check(w.getBlockState(b).is(e.getValue().getBlock()),"lost part "+e.getKey()+" "+w.getBlockState(b));
        }
        hold=local.offset(d.blocks().entrySet().stream().filter(e->e.getValue().is(Blocks.BARREL)&&!e.getKey().equals(d.fuelLeft())
            &&!e.getKey().equals(d.fuelRight())).findFirst().orElseThrow().getKey());
    }
    private static Container bin(ServerLevel w,BlockPos pos){return (Container)w.getBlockEntity(pos);}
    private void checkCargo(ServerLevel w){
        check(bin(w,hold).countItem(Items.COPPER_INGOT)==7&&bin(w,hold).countItem(Items.COAL)==3,"cargo missing");
    }
    private Vec3 world(ServerLevel w,BlockPos b){return Sable.HELPER.projectOutOfSubLevel(w,b.getCenter());}
    private void board(ServerPlayer p){
        var w=p.serverLevel();
        for(var b:new BlockPos[]{helm.south(),helm.north(),helm.west(),helm.east()}){
            if(w.isEmptyBlock(b)&&w.isEmptyBlock(b.above())&&!w.isEmptyBlock(b.below())){
                var feet=world(w,b).add(0,-.3,0);
                log("board "+fmt(feet)+" at "+b);
                move(p,feet);return;
            }
        }
        throw new AssertionError("blocked helm");
    }
    private void mark(ServerPlayer p,BlockPos b){
        move(p,b.above().getBottomCenter());
        Chart.open(p);
        var ui=(Panel)p.containerMenu;
        check(ui.clickMenuButton(p,0),"chart write");
        p.closeContainer();
    }
    private boolean tick(ServerPlayer p,boolean reload){
        var w=p.serverLevel();
        var container=SubLevelContainer.getContainer(w);
        long t=w.getGameTime(),dt=t-since;
        if(stage==0){
            check(!reload&&container.getAllSubLevels().isEmpty(),"fresh only");
            setup(p);next(1,t);return false;
        }
        if(stage==1){
            buildTank(w);
            if(rows<6*(2*half+1))return false;
            var old=p.position();
            goal=water.offset(10,0,-11);
            mark(p,water.north(11));mark(p,goal);
            move(p,old);
            for(var e:FleetPlans.blocks(d).entrySet()){
                var b=water.above(2).offset(e.getKey());
                check(w.isEmptyBlock(b)&&w.setBlock(b,e.getValue(),18),"dry hull "+b);
            }
            log("ready "+FleetPlans.blocks(d).size()+" blocks, water chart recorded");
            next(2,t);return false;
        }
        if(stage==2){
            if(dt<24)return false;
            String problem=Fleet.launch(p,water.above(2),d);
            log("launch result="+problem+" count="+container.getAllSubLevels().size());
            check(problem==null&&container.getAllSubLevels().size()==1,"assembly "+problem);
            var body=container.getAllSubLevels().getFirst();
            ship=body.getUniqueId();locate(w,body);
            var cargo=bin(w,hold);
            cargo.setItem(0,new ItemStack(Items.COPPER_INGOT,7));
            cargo.setItem(1,new ItemStack(Items.COAL,3));cargo.setChanged();
            var fuel=bin(w,local.offset(d.fuelLeft()));
            fuel.setItem(0,new ItemStack(Items.COAL,16));fuel.setChanged();
            log("assembled uuid="+ship+" helm="+helm+" hull="+fmt(world(w,local))+" cargo=7 copper+3 coal, fuel=16");
            next(3,t);return false;
        }
        if(stage==16){
            check(reload,"must reopen");
            if(container.getSubLevel(ship)==null)return false;
            locate(w,container.getSubLevel(ship));
            checkCargo(w);
            var here=world(w,local);
            log("reopened uuid="+ship+" position="+fmt(here)+" cargo=7 copper+3 coal, fuel="+bin(w,local.offset(d.fuelLeft())).countItem(Items.COAL));
            check(here.distanceTo(stopped)<1.5,"reload changed position");
            return true;
        }
        var s=MarineDrive.sample(w,helm,local);
        check(s!=null&&s.id().equals(ship),"lost physical handle");
        Vec3 pos=world(w,local);
        var speed=s.velocity().horizontalDistance();
        if(dt%50==0&&dt>=4)log("stage="+stage+" dt="+dt+" centre="+fmt(pos)+" vel="+fmt(s.velocity())
            +" facing="+fmt(s.forward())+" wet="+s.wet()+" player="+fmt(p.position()));
        switch(stage){
            case 3 -> {
                check(dt<270,"did not settle "+fmt(pos));
                if(dt<45||!s.wet()||Math.abs(s.velocity().y)>.12)return false;
                log("afloat "+fmt(pos)+" wet="+s.wet());
                checkCargo(w);next(4,t);
            }
            case 4 -> {
                board(p);next(5,t);
            }
            case 5 -> { start=pos;next(6,t); }
            case 6 -> {
                if(dt<42)return false;
                double travel=start.z-pos.z;
                log("forward distance="+travel+" vel="+fmt(s.velocity()));
                check(travel>.65&&speed>.35,"no propulsion");next(7,t);
            }
            case 7 -> {
                if(dt<30)return false;
                check(speed<.35,"brake speed="+speed);
                heading=s.forward().x;next(8,t);
            }
            case 8 -> {
                if(dt<29)return false;
                log("right turn from="+heading+" to "+fmt(s.forward()));
                check(s.forward().x-heading>.12,"no turn");next(9,t);
            }
            case 9 -> {if(dt>=21){start=pos;next(10,t);}}
            case 10 -> {
                if(dt<28)return false;
                double reverse=start.subtract(pos).dot(s.forward());
                log("reverse distance="+reverse);
                check(reverse>.2,"no reverse");next(11,t);
            }
            case 11 -> {
                checkCargo(w);int coal=bin(w,local.offset(d.fuelLeft())).countItem(Items.COAL);
                check(coal>0&&coal<16,"coal consumption");
                log("manual PASS cargo intact fuel="+coal);
                if(!FleetPlans.advanced(d)){
                    var chair=helm.east().south();
                    var seat=BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("create:red_seat")).orElseThrow();
                    check(w.isEmptyBlock(chair)&&w.setBlockAndUpdate(chair,seat.defaultBlockState()),"seat install");
                    crew=new net.minecraft.world.entity.npc.Villager(net.minecraft.world.entity.EntityType.VILLAGER,w);
                    crew.moveTo(world(w,chair));crew.setPersistenceRequired();
                    check(w.addFreshEntity(crew),"village captain");
                    com.simibubi.create.content.contraptions.actors.seat.SeatBlock.sitDown(w,chair,crew);
                    check(crew.isPassenger(),"crew sitting");
                    p.getInventory().setItem(2,new ItemStack(Items.EMERALD,2));
                    log("crew placed at "+fmt(crew.position())+" chair="+chair);
                }
                if(COMPASS){
                    check(FleetPlans.advanced(d),"compass requires an advanced vessel");
                    goal=water.north(9).below(5);
                    check(w.setBlockAndUpdate(goal,Blocks.LODESTONE.defaultBlockState()),"seabed lodestone");
                    var compass=new ItemStack(Items.COMPASS);
                    compass.set(net.minecraft.core.component.DataComponents.LODESTONE_TRACKER,
                        new net.minecraft.world.item.component.LodestoneTracker(Optional.of(GlobalPos.of(w.dimension(),goal)),true));
                    p.getInventory().setItem(0,compass);
                    var table=helm.east(2);
                    var hit=new BlockHitResult(table.getCenter(),Direction.UP,table,false);
                    var action=p.gameMode.useItemOn(p,w,compass,InteractionHand.MAIN_HAND,hit);
                    check(action.consumesAction()&&p.getMainHandItem().isEmpty(),"compass did not transfer "+action);
                    log("magnetic table accepted compass; lodestone "+goal);
                }
                p.getInventory().setItem(0,new ItemStack(Items.STICK));p.inventoryMenu.broadcastChanges();
                next(12,t);
            }
            case 12 -> {start=pos;next(13,t);}
            case 13 -> {
                check(dt<1100,"pilot timed out "+fmt(pos));
                if(dt>10&&p.containerMenu instanceof Panel)throw new AssertionError("helm menu did not close");
                if(dt>38&&pos.distanceTo(start)<.1&&Math.abs(s.yawRate())<.01)throw new AssertionError("pilot stationary");
                if(pos.subtract(goal.getCenter()).horizontalDistance()<2.3&&speed<.25){
                    log("pilot PASS displacement="+fmt(pos.subtract(start))+" goal="+goal+" actual="+fmt(pos)+" fuel="+bin(w,local.offset(d.fuelLeft())).countItem(Items.COAL));
                    if(COMPASS){
                        check(pos.subtract(start).horizontalDistance()>4,"magnetic target too close");
                        log("compass PASS horizontal distance to submerged lodestone="+pos.subtract(goal.getCenter()).horizontalDistance());
                        p.getInventory().setItem(0,ItemStack.EMPTY);p.inventoryMenu.broadcastChanges();next(14,t);
                    }else if(crew!=null){
                        check(crew.isPassenger()&&p.getInventory().countItem(Items.EMERALD)==1,"captain + fare");
                        log("captain PASS seated and one emerald paid");
                        p.getInventory().setItem(0,ItemStack.EMPTY);p.inventoryMenu.broadcastChanges();next(14,t);
                    }else next(17,t);
                }
            }
            case 17 -> {start=pos;next(18,t);}
            case 18 -> {
                if(dt>14&&p.containerMenu instanceof Panel)throw new AssertionError("return rejected");
                check(dt<650,"return stalled");
                if(start.x-pos.x>1.5&&s.velocity().x<-.15){
                    log("return under power "+fmt(pos.subtract(start))+" vel="+fmt(s.velocity())+" requesting manual takeover");
                    p.getInventory().setItem(0,ItemStack.EMPTY);p.inventoryMenu.broadcastChanges();next(14,t);
                }
            }
            case 14 -> {log("takeover accepted");next(15,t);}
            case 15 -> {
                if(dt<22)return false;
                checkCargo(w);stopped=pos;next(16,t);
                log("round 1 saved "+fmt(pos));return true;
            }
        }
        return false;
    }
}
