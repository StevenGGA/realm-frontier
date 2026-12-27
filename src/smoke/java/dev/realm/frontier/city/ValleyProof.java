package dev.realm.frontier.city;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.MotorEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.levelgen.Heightmap;
import static dev.realm.frontier.city.PlantMachines.*;
import static dev.realm.frontier.city.TownBook.*;

/** Disposable integrated-client exhibit. Never registered or compiled for a normal play build. */
public final class ValleyProof {
    static final BlockPos C=new BlockPos(-32,71,-32);
    static final int[] LINE={6,8,3,1,13};
    private CompletableFuture<Boolean> pending;
    private int phase,row=-50,frames,photo,finalCount;
    private long mark,last=-1;
    private volatile View picture;
    private int menu,elapsed;
    public boolean visitPhotos(Minecraft mc){
        if(pending!=null){if(!pending.isDone())return false;pending.join();pending=null;}
        if(picture!=null){
            mc.options.hideGui=true;mc.player.setYRot(picture.yaw);mc.player.setXRot(picture.pitch);
            if(++frames<54)return false;
            Screenshot.grab(mc.gameDirectory,"visit-"+picture.label+".png",mc.getMainRenderTarget(),s->{});
            log("VISIT PHOTO "+picture.label);picture=null;frames=0;mc.options.hideGui=false;
            return photo==7;
        }
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();int index=++photo;
        pending=server.submit(()->{
            var p=server.getPlayerList().getPlayer(id);
            switch(index){
                case 1 -> view(p,"quarry",-17,4,-9,-17,2,-19);
                case 2 -> view(p,"grind",21,3,-15,19,2,-18);
                case 3 -> view(p,"crush",32,3,-12,34,3,-16);
                case 4 -> view(p,"rinse",21,2,-31,19,2,-36);
                case 5 -> view(p,"forge",-20,2,-31,-17,2,-36);
                case 6 -> view(p,"fires",35,2,-30,34,2,-36);
                default -> view(p,"avenue",-33,26,21,7,4,-15);
            }
            return true;
        });
        return false;
    }
    public boolean menuTest(Minecraft mc,String name){
        if(++elapsed>350)throw new AssertionError("manual navigation stuck "+menu);
        if(menu==0){
            if(mc.screen!=null||mc.gameMode==null)return false;
            mc.options.hideGui=false;
            for(int s=0;s<9;s++)if(mc.player.getInventory().getItem(s).is(Frontier.FOLIO.get())){
                mc.player.getInventory().selected=s;mc.gameMode.useItem(mc.player,net.minecraft.world.InteractionHand.MAIN_HAND);
                menu=1;elapsed=0;return false;
            }
            throw new AssertionError("manual missing from hotbar");
        }
        if(elapsed<18||!(mc.screen instanceof dev.realm.frontier.LedgerScreen screen))return false;
        var panel=screen.getMenu();
        log("MANUAL step="+menu+" entries="+panel.size());
        if(menu>=2)Screenshot.grab(mc.gameDirectory,"valley-menu"+menu+"-"+name+".png",mc.getMainRenderTarget(),s->{});
        boolean works=name.equals("Shiliang");
        if(works&&menu>=3){
            String expected=menu==4?"传动 · 0 RPM":"传动 · 128 RPM";
            boolean found=false;
            for(int k=0;k<panel.size();k++)found|=panel.icon(k).getHoverName().getString().equals(expected);
            if(!found)throw new AssertionError("drive indicator "+expected);
            log("PANEL RPM "+(menu==4?0:128));
        }
        if(menu==(works?5:4)){
            if(works){
                boolean restored=false;
                for(int i=0;i<panel.size();i++)restored|=panel.icon(i).getHoverName().getString().contains("切断动力");
                if(!restored)throw new AssertionError("restart button not restored");
            }
            mc.player.closeContainer();log("MANUAL PASS");menu++;return true;}
        String key=switch(menu){case 1->"工业 · 工厂";case 2->(works?Plant.IRONWORKS:Plant.QUARRY).title+" #7 ";case 3->works?"切断动力":"物流 · 线路";default->"接通动力";};
        for(int i=0;i<panel.size();i++)if(panel.icon(i).getHoverName().getString().contains(key)){
            log("CLICK "+key);mc.gameMode.handleInventoryButtonClick(panel.containerId,i);menu++;elapsed=0;return false;
        }
        throw new AssertionError("button missing "+key);
    }
    private record View(String label,float yaw,float pitch){}
    static void check(boolean ok,String reason){if(!ok)throw new IllegalStateException(reason);}
    static void log(String s){System.out.println("REALM_VALLEY "+s);}
    public boolean step(Minecraft mc,String name,boolean reopen){
        if(mc.player==null||mc.getSingleplayerServer()==null)return false;
        if(reopen&&menu<5){menuTest(mc,name);return false;}
        if(mc.screen!=null)return false;
        if(pending!=null){
            if(!pending.isDone())return false;
            boolean complete=pending.join();pending=null;
            if(complete){mc.options.hideGui=false;return true;}
        }
        if(picture!=null){
            mc.options.hideGui=true;
            mc.player.setYRot(picture.yaw);mc.player.setXRot(picture.pitch);
            if(++frames>=(picture.label.equals("town")?95:55)){
                Screenshot.grab(mc.gameDirectory,"valley-"+picture.label+"-"+name+".png",mc.getMainRenderTarget(),s->{});
                log("PHOTO "+picture.label);picture=null;frames=0;
            }
            return false;
        }
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
        pending=server.submit(()->{
            var p=server.getPlayerList().getPlayer(id);
            check(p!=null&&Boolean.getBoolean("realm.valley")&&name.equals(BuildProof.isolated(p)),"not private owner");
            return run(p,reopen);
        });
        return false;
    }
    private void view(ServerPlayer p,String name,int x,int y,int z,int tx,int ty,int tz){
        p.getAbilities().flying=true;p.onUpdateAbilities();
        p.teleportTo(C.getX()+x+.5,C.getY()+y,C.getZ()+z+.5);
        picture=new View(name,(float)Math.toDegrees(Math.atan2(x-tx,tz-z)),
            (float)Math.toDegrees(Math.atan2(y+1.62-ty,Math.hypot(tx-x,tz-z))));
    }
    static void grade(ServerLevel w,int z){grade(w,z,C,true);}
    static void grade(ServerLevel w,int z,BlockPos C,boolean pave){
        for(int x=-50;x<=50;x++){
            var a=C.offset(x,0,z);
            int top=w.getHeight(Heightmap.Types.WORLD_SURFACE,a.getX(),a.getZ())-a.getY();
            for(int y=top-1;y>=0;y--){
                if(!w.isEmptyBlock(a.above(y)))w.setBlock(a.above(y),Blocks.AIR.defaultBlockState(),18);
            }
            for(int y=Math.max(-25,Math.min(-4,top-1));y<0;y++){
                int u=Math.abs(x),v=Math.abs(z);
                boolean kerb=(u==8||u==9||u==25||u==26||u==42||v==8||v==9||v==25||v==26||v==42)&&z<=25&&z>=-42&&u<=42;
                boolean plaza=u<=6&&v<=6;
                Block b=y==-1?pave&&(kerb||plaza)?((u+v)%5==0?Blocks.ANDESITE:Blocks.COBBLESTONE):Blocks.GRASS_BLOCK
                     :u>=49||v>=49?Blocks.STONE_BRICKS:y>=-3?Blocks.DIRT:Blocks.STONE;
                w.setBlock(a.above(y),b.defaultBlockState(),18);
            }
        }
    }
    static Town town(ServerPlayer p){return TownBook.get(p.server).towns.values().iterator().next();}
    private long visitStart=-1;
    private int before,deliveryStart;
    private net.minecraft.world.level.block.state.BlockState shaft;
    private int reports;
    static BarrelBlockEntity barrel(ServerLevel w,BlockPos pos){
        if(w.getBlockEntity(pos) instanceof BarrelBlockEntity b)return b;
        throw new IllegalStateException("missing barrel "+pos);
    }
    static int arrivals(ServerLevel w,Town t,int i){
        return barrel(w,input(t,i)).getPersistentData().getInt("FrogReceived");
    }
    static int sent(ServerLevel w,Town t,int i){
        return barrel(w,output(t,i)).getPersistentData().getInt("FrogSent");
    }
    static int sheets(ServerLevel w,Town t){
        return CentralStores.stock(w,t,13,Plant.item("create:iron_sheet"));
    }
    static void inspect(ServerLevel w,Town t,int i){
        if(PlantBuilding.working(w,t,i))return;
        for(var e:Works.completed(t,i).blocks().entrySet()){
            var state=w.getBlockState(e.getKey());
            check(PlantBuilding.aligned(e.getValue(),state),"tile="+i+" at "+e.getKey()+" expected "+e.getValue()+" got "+state);
        }
        throw new IllegalStateException("inactive factory "+i);
    }
    static boolean connected(ServerLevel w,Town t){
        if(FrogLine.links(w,t)<9)return false;
        for(int i:LINE)if(!FrogLine.linked(w,t,i))return false;
        return true;
    }
    static boolean spinning(ServerLevel w,Town t,boolean active){
        for(int i:LINE){
            if(i!=13&&((rpm(w,t,i)>0)!=active))return false;
            for(int x:new int[]{0,17}){
                if(!(w.getBlockEntity(at(t,i,x,12,0)) instanceof com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorBlockEntity wheel)
                    ||(wheel.getSpeed()!=0)!=active)return false;
            }
        }
        // The station's own machinery below the cut must stay powered during the outage.
        return rpm(w,t,13)>0;
    }
    static void inspectLine(ServerLevel w,Town t){
        check(connected(w,t)&&spinning(w,t,true),"missing power or links");
        for(int i:LINE){
            var plot=t.plots.get(i);
            check(plot!=null&&plot.stage==3&&plot.quarterTurns==0&&t.claim(i+1)==i,"merged parcel "+i);
            inspect(w,t,i);
        }
        check(w.getBlockEntity(drive(t,13)) instanceof MotorEntity motor&&motor.runningStation(),"lost station");
        var millIn=barrel(w,input(t,8));
        var wash=barrel(w,input(t,3)).getPersistentData();
        var press=barrel(w,input(t,1));
        int belt=MillShop.conveyed(millIn),fan=wash.getInt("FanGoods0"),iron=wash.getInt("WashedIron");
        int ingots=PressShop.ingots(press),plates=PressShop.sheets(press);
        check(count(barrel(w,input(t,6)))>0&&sent(w,t,6)>0&&arrivals(w,t,8)>0&&belt>0,"unproven quarry or belt");
        check(sent(w,t,8)>0&&arrivals(w,t,3)>0&&fan>0&&iron>=9,"unproven gravel or washed iron");
        check(sent(w,t,3)>=9&&arrivals(w,t,1)>=9&&ingots>0&&plates>0,"unproven press");
        check(sent(w,t,1)>0&&arrivals(w,t,13)>0&&sheets(w,t)>0,"no central vault sheets");
        log("EVIDENCE links="+FrogLine.links(w,t)+" belt="+belt+" fan="+fan+" washed="+iron+" ingots="+ingots
            +" pressed="+plates+" vaultSheets="+sheets(w,t));
    }
    public boolean visitTick(ServerPlayer p){
        var t=town(p);var w=p.serverLevel();long now=w.getGameTime();
        if(visitStart<0)visitStart=now;
        check(now-visitStart<2500,"export flow stalled");
        if(!connected(w,t)||!spinning(w,t,true))return false;
        if(before==0){
            verifyDemo(p);
            before=count(barrel(w,input(t,6)));
            deliveryStart=arrivals(w,t,8);
            return false;
        }
        int made=count(barrel(w,input(t,6)))-before;
        int received=arrivals(w,t,8)-deliveryStart;
        if(made<1||received<1)return false;
        log("VISIT FLOW PASS window="+(now-visitStart)+" made="+made+" received="+received);
        return true;
    }
    public static void verifyDemo(ServerPlayer p){
        var t=town(p);var w=p.serverLevel();
        check(t.name.equals("云川")&&t.owner.equals(p.getUUID())&&City.local(p,t)&&t.centre.equals(C),"town lost or not owned");
        inspectLine(w,t);
        log("VISIT PASS owner="+p.getName().getString()+" residents="+t.living()+" factories=5 links="+FrogLine.links(w,t));
    }
    static void report(ServerLevel w,Town t,long dt){
        for(int i:LINE){
            var a=barrel(w,input(t,i));var c=FrogLine.chain(w,t,i);
            if(!ready(w,t,i))inspect(w,t,i);
            log("t="+dt+" #"+i+" ready="+ready(w,t,i)+" rpm="+rpm(w,t,i)+" chain="+c.getSpeed()
                +" routes="+c.routingTable.entriesByDistance.size()+" recv="+arrivals(w,t,i)+" use="+taken(a)
                +" made="+count(a)+" sent="+sent(w,t,i)+" "+state(a)+" "+PlantLogistics.status(t,i));
        }
        var wash=barrel(w,input(t,3)).getPersistentData();var press=barrel(w,input(t,1));
        log("METRICS links="+FrogLine.links(w,t)+" belt="+MillShop.conveyed(barrel(w,input(t,8)))
            +" fan0="+wash.getInt("FanGoods0")+" washed="+wash.getInt("WashedIron")
            +" ingots="+PressShop.ingots(press)+" plates="+PressShop.sheets(press)+" vault="+sheets(w,t));
    }
    static void connect(ServerLevel w,Town t){
        LineSetup.configure(w,t);
        for(int i:LINE){
            inspect(w,t,i);
            check(barrel(w,input(t,i)).isEmpty()&&(i==6||barrel(w,output(t,i)).isEmpty())
                &&arrivals(w,t,i)==0&&sent(w,t,i)==0,"seeded inventory "+i);
            check(rpm(w,t,i)==0,"unexpected active drive "+i);
        }
        var box=Works.depot(w,t);
        check(Works.stock(box,Items.CHAIN)==0&&FrogLine.links(w,t)==0,"unexpected existing chain");
        check(Works.tradeBundle(box,Map.of(),List.of(new ItemStack(Items.CHAIN,64))),"provide chains");
        log("WAIT AUTO LINK 64 chains, zero seeded inputs");
    }
    static void power(ServerLevel w,Town t){
        int paid=64-Works.stock(Works.depot(w,t),Items.CHAIN);
        check(paid>0,"unpaid link");
        var crystal=new ItemStack(Frontier.CRYSTAL.get());
        CustomData.update(DataComponents.CUSTOM_DATA,crystal,d->d.putInt("rpm",32));
        check(w.getBlockEntity(drive(t,13)) instanceof MotorEntity m&&m.turbine(t.owner,crystal,8)
            &&crystal.isEmpty()&&m.runningStation(),"station charge");
        log("CABLES links="+FrogLine.links(w,t)+" paid="+paid+" turbines=1 rpm=32 scale=8");
    }
    private boolean run(ServerPlayer p,boolean reopen){
        ServerLevel w=p.serverLevel();long now=w.getGameTime();
        if(last==now)return false;
        last=now;
        if(reopen){
            if(phase<10){phase=10;mark=now;return false;}
            var t=town(p);
            if(now-mark<70)return false;
            if(now-mark<400&&(!connected(w,t)||!spinning(w,t,true)))return false;
            BuildProof.reload(p);
            inspectLine(w,t);
            check(sheets(w,t)>=finalCount,"lost vault iron sheet");
            check(City.local(p,t),"reloaded town outside manual range");
            log("RELOAD PASS vaultSheets="+sheets(w,t)+" owner="+p.getName().getString()+" center="+C);
            return true;
        }
        if(phase==0){
            w.setDayTime(2550);p.getAbilities().flying=true;p.onUpdateAbilities();
            p.teleportTo(C.getX()+.5,C.getY()+20,C.getZ()+4.5);
            log("START center="+C+" biome="+w.getBiome(C).unwrapKey());phase=1;return false;
        }
        if(phase==1){
            if(!w.hasChunksAt(C.offset(-50,0,-50),C.offset(50,0,50)))return false;
            for(int i=0;i<4&&row<=50;i++)grade(w,row++);
            if(row>50){
                p.teleportTo(C.getX()+.5,C.getY()+2,C.getZ()+4.5);
                w.setDefaultSpawnPos(C.south(4),180);mark=now;phase=2;
            }
            return false;
        }
        if(phase==2){
            if(now-mark<26)return false;
            Terrace.dress(w,C);ExhibitTown.build(p,C);BuildProof.prepare(p);phase=3;mark=now;
            return false;
        }
        if(phase==3){
            if(now-mark<5)return false;
            mark=now;
            if(BuildProof.step(p)){phase=4;MarketSquare.dress(w,C);connect(w,town(p));}
            return false;
        }
        var t=town(p);long dt=now-mark;
        var joint=at(t,13,0,6,0);
        if(phase==4){
            if(!connected(w,t)){
                if(dt>=400){report(w,t,dt);throw new IllegalStateException("automatic roof links="+FrogLine.links(w,t));}
                return false;
            }
            power(w,t);mark=now;phase=5;return false;
        }
        if(phase==5){
            if(dt<40)return false;
            if(!spinning(w,t,true)){
                if(dt>=320){report(w,t,dt);throw new IllegalStateException("station failed to drive all ten wheels");}
                return false;
            }
            report(w,t,dt);
            shaft=w.getBlockState(joint);
            check(com.simibubi.create.AllBlocks.SHAFT.has(shaft)&&w.setBlockAndUpdate(joint,Blocks.AIR.defaultBlockState()),"cut station shaft");
            t.plots.get(13).lastInspection=Long.MIN_VALUE;
            mark=now;phase=6;return false;
        }
        if(phase==6){
            if(dt<30)return false;
            boolean stopped=spinning(w,t,false);
            if(!stopped&&dt<200)return false;
            check(w.isEmptyBlock(joint)&&w.setBlockAndUpdate(joint,shaft),"restore station shaft");
            t.plots.get(13).lastInspection=Long.MIN_VALUE;
            check(stopped,"shaft disconnected yet network still turning");
            log("CUT PASS ten roof wheels and four consumer plants stopped, station base rpm="+rpm(w,t,13));
            phase=7;mark=now;return false;
        }
        if(phase==7){
            if(dt<40)return false;
            if(!connected(w,t)||!spinning(w,t,true)){
                if(dt>=320){report(w,t,dt);throw new IllegalStateException("network failed to restart");}
                return false;
            }
            log("RESTORE PASS links="+FrogLine.links(w,t));phase=8;mark=now;return false;
        }
        if(phase==8){
            if(dt/320>=reports){reports++;report(w,t,dt);}
            check(dt<11200,"no iron sheet in central vault");
            if(dt>1600&&arrivals(w,t,8)==0)throw new IllegalStateException("no cobble after restart");
            if(sheets(w,t)==0)return false;
            inspectLine(w,t);
            finalCount=sheets(w,t);report(w,t,dt);
            log("LINE PASS no intermediate inputs, vault sheets="+finalCount+" ticks="+dt);
            phase=9;mark=now;return false;
        }
        if(phase==9){
            if(!BranchProof.step(w,t))return false;
            phase=10;photo=0;
        }
        if(phase==10){
            switch(photo++){
                case 0->view(p,"town",8,66,42,1,3,-3);
                case 1->view(p,"power",24,12,13,20,6,0);
                case 2->view(p,"works",5,28,10,4,3,-25);
                case 3->view(p,"market",-12,6,12,3,2,-4);
                case 4->view(p,"parcels",10,15,-7,16,10,-18);
                case 5->view(p,"quarry",-17,4,-9,-17,2,-19);
                case 6->view(p,"avenue",-36,27,23,4,3,-7);
                case 7->view(p,"square",3,10,31,-1,2,0);
                default->{
                    p.connection.teleport(C.getX()+.5,C.getY()+24,C.getZ()+34.5,180,31);
                    p.getAbilities().flying=true;p.onUpdateAbilities();
                    phase=11;mark=now;return true;
                }
            }
        }
        return false;
    }
}
