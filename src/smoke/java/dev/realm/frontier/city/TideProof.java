package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.nbt.*;

import dev.realm.frontier.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

final class TideProof {
    static final BlockPos O=new BlockPos(0,-41,0);
    int phase,row=-202,photo,report,step,click,clock;
    volatile boolean ui;
    long mark;
    Town t;
    void log(String line){
        System.out.println("REALM_TIDE "+line);
        try{java.nio.file.Files.writeString(java.nio.file.Path.of("tide-diagnostics.txt"),line+"\n",
          java.nio.charset.StandardCharsets.UTF_8,java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);}
        catch(java.io.IOException failure){throw new java.io.UncheckedIOException(failure);}
    }
    boolean bench;
    boolean menus(Minecraft mc){
        if(!ui)return false;
        if(++clock>240)throw new AssertionError("planning menu "+click);
        if(clock<14||!(mc.screen instanceof LedgerScreen screen)||mc.gameMode==null)return true;
        String[] labels={"消耗1木桶","领地规划",
            "向西平移","直线画路","(-7, -2) · 空地","(-6, -2) · 空地","确认规划",
            "批量划区","农林牧区","(-5, -1) · 空地","(-5, -1) · 空地","确认规划",
            "橡皮擦","(-5, -1) · 口粮田","确认撤销选址","(-7, -2) · 道路","确认撤销选址",
            "(-6, -2) · 道路","确认撤销选址","结束绘制","回到镇仓",
            "导入王都蓝图","确认导入蓝图","领主营造","创造自动供料"};
        if(click==labels.length){
            if(clock<28)return true;
            mc.player.closeContainer();ui=false;log("UI PASS");return true;
        }
        var panel=screen.getMenu();
        if(click==2||click==12||click==labels.length-2)Screenshot.grab(mc.gameDirectory,"tide-map"+(click==labels.length-2?4:click)+".png",mc.getMainRenderTarget(),s->{});
        for(int i=0;i<panel.size();i++)if(panel.icon(i).getHoverName().getString().contains(labels[click])){
            log("MENU "+click+" slot="+i);
            mc.gameMode.handleInventoryButtonClick(panel.containerId,i);clock=0;click++;return true;
        }
        if(clock==85)for(int i=0;i<panel.size();i++)log("AVAILABLE "+panel.icon(i).getHoverName().getString());
        return true;
    }
    static BlockPos point(int x,int z){return O.offset(x,0,z);}
    static void enter(ServerPlayer p,int x,int y,int z){
        p.getAbilities().flying=true;p.onUpdateAbilities();p.fallDistance=0;
        p.connection.teleport(x+.5,O.getY()+y,z+.5,180,15);
    }
    void coast(ServerLevel w,int z){
        for(int x=-236;x<=66;x++){
            double out=Math.hypot(Math.max(0,-197-x),Math.max(0,Math.abs(z)-181));
            int edge=Math.abs(z)<159?42:42+(int)(8*Math.sin(z*.094)+3*Math.sin(z*.21));
            if(out>15+6*Math.cos(z*.13-x*.09)+3*Math.sin(z*.17+x*.23)||x>edge)continue;
            var b=point(x,z);
            w.setBlock(b.below(),Blocks.GRASS_BLOCK.defaultBlockState(),18);
            for(int i=2;i<=4;i++)w.setBlock(b.below(i),Blocks.DIRT.defaultBlockState(),18);
            if(out>5&&Math.floorMod(x*7211-z*113,23)==0){
                for(int i=1;i<=5;i++)w.setBlock(b.above(i-1),Blocks.SPRUCE_LOG.defaultBlockState(),18);
                for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++)for(int y=3;y<8;y++)
                    if(Math.hypot(i,j)<(8-y)*.55+.4)w.setBlock(b.offset(i,y,j),Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true),18);
            }
        }
    }
    private int belt(ServerLevel w,int i,int x,String key){
        if(w.getBlockEntity(PlantMachines.at(t,i,x,1,4)) instanceof BarrelBlockEntity b)return b.getPersistentData().getInt(key);
        return -1;
    }
    private String speed(ServerLevel w,int i,int x){
        var pos=PlantMachines.at(t,i,x,2,5);
        if(!(w.getBlockEntity(pos) instanceof com.simibubi.create.content.kinetics.belt.BeltBlockEntity b))return "?";
        return b.getSpeed()+"-"+b.getMovementFacing()+"-"+b.beltLength;
    }
    void progress(ServerLevel w,long dt){
        var c=t.charter;
        var works=c.at(cell(-8,0));
        log("t="+dt+" tier="+Works.level(t)+" citizens="+t.living()+" plans="+c.complete()+"/"+c.sites.size()+" native="+t.plots.size()+" pier="+HarborSteward.status(t,24)+" works="+works.status+" notice="+c.note);
        int i=0;
        for(var s:c.sites.values()){
            if(s.stage>=s.goal()&&(!s.harbor()||HarborSteward.complete(t,s.key)))continue;
            if(i++<8||s.harbor()||!s.status.equals("待开工")&&!s.status.contains("在路上")||dt>6000)log("LOT "+s.id+" #"+s.key+" stage="+s.stage+" cursor="+s.cursor+" "+s.status+(s.crew!=null&&w.getEntity(s.crew)!=null?" pos="+w.getEntity(s.crew).blockPosition().toShortString():""));
        }
        if(works.routed){
            var ids=works.chain();
            var m=ValleyProof.barrel(w,PlantMachines.input(t,ids[1]));
            var wash=ValleyProof.barrel(w,PlantMachines.input(t,ids[2])).getPersistentData();
            var press=ValleyProof.barrel(w,PlantMachines.input(t,ids[3]));
            var power=ValleyProof.barrel(w,PlantMachines.input(t,ids[4])).getPersistentData();
            log("STOCK "+CentralStores.summary(w,t,ids[4],ValleyProof.barrel(w,PlantMachines.input(t,ids[4]))).replace('\n',' '));
            var drive=PlantMachines.at(t,ids[3],-2,1,-5);
            if(w.getBlockEntity(drive) instanceof com.simibubi.create.content.kinetics.belt.BeltBlockEntity bb)
                log("BILLET turn="+bb.getSpeed()+" "+bb.getMovementFacing()+" length="+bb.beltLength+" millReturn="+speed(w,ids[1],4));
            log("BELTS t="+dt+" raw="+belt(w,ids[0],20,"RawBelt")+" entry="+speed(w,ids[0],4)+" mill="+MillShop.conveyed(m)+" wheels="+MillShop.crushed(m)+" wheelBelt="+belt(w,ids[1],20,"WheelBelt")+" plateBelt="+belt(w,ids[3],13,"PlateBelt")+" plateSpeed="+speed(w,ids[3],4)+" iron="+wash.getInt("WashedIron")+" fans="+java.util.stream.IntStream.range(0,7).mapToObj(j->Integer.toString(wash.getInt("FanGoods"+j))).toList()+" billets="+PressShop.fed(press)+"/"+PressShop.conveyed(press)+" rolled="+PressShop.sheets(press)+" exit="+speed(w,ids[4],-3)+" discharged="+power.getInt("OutputBelt")+" RPM="+Arrays.stream(ids).map(j->PlantMachines.rpm(w,t,j)).boxed().toList());
            log("SHIPPING links="+FrogLine.links(w,t)+" stone="+ValleyProof.sent(w,t,ids[0])+" mill="+ValleyProof.arrivals(w,t,ids[1])+" wash="+ValleyProof.arrivals(w,t,ids[2])+" press="+ValleyProof.arrivals(w,t,ids[3])+" vault="+CentralStores.stock(w,t,ids[4],Plant.item("create:iron_sheet")));
        }
    }
    void registryPlans(){
        int designs=0;
        for(String id:Borough.names.keySet())if(Borough.trade(id)&&id.matches("[CDEF][0-9]{2}")||id.equals("B01")){
            int width=Borough.span(id,true)*17,depth=Borough.span(id,false)*17;
            for(int stage=1;stage<=Borough.cap(id);stage++){
                var plan=Borough.draw(id,stage,O,width,depth,0);
                if(plan.isEmpty())throw new AssertionError("no design "+id);
                for(var pos:plan.keySet()){
                    var d=pos.subtract(O);
                    if(d.getX()<0||d.getX()>=width||d.getZ()<0||d.getZ()>=depth||d.getY()< -1||d.getY()>80)
                        throw new AssertionError("overrun "+id+" "+stage+" "+d);
                }
                designs++;
            }
        }
        log("REGISTRY DRAWINGS "+designs);
    }
    boolean run(FoundryProof f,ServerPlayer p,long now){
        var w=p.serverLevel();
        if(phase==0){
            registryPlans();enter(p,-50,42,0);w.setDayTime(3200);phase++;mark=now;log("fresh ocean");return false;
        }
        if(phase==1){
            if(now-mark<65)return false;
            if(!w.hasChunksAt(point(-235,-202),point(130,202))&&now-mark<450)return false;
            if(row==-202&&!w.getBlockState(point(65,64).below()).is(Blocks.WATER))throw new AssertionError("sea");
            if(row<=202){for(int i=0;i<9&&row<=202;i++)coast(w,row++);return false;}
            if(!TownBook.get(p.server).towns.isEmpty())throw new AssertionError("existing town");
            p.addItem(new ItemStack(Items.BARREL));
            if(!p.getInventory().contains(new ItemStack(Frontier.FOLIO.get())))p.addItem(new ItemStack(Frontier.FOLIO.get()));
            w.setDefaultSpawnPos(O.south(3),180);
            f.view(p,"tide-empty",29,26,32,0,0,0,54);phase++;return false;
        }
        if(phase==2){enter(p,0,0,2);phase++;mark=now;return false;}
        if(phase==3){
            if(now-mark<25)return false;
            log("NO_BUILDINGS "+TownBook.get(p.server).towns.size());
            Panel.open(p,"自由镇",City::page);ui=true;phase++;return false;
        }
        if(phase==4){
            t=TownBook.get(p.server).towns.values().iterator().next();
            log("PLAN "+t.centre+" area="+t.charter.reservations.size()+" orders="+t.charter.sites.size()+" running="+t.charter.running+" "+t.notice);
            if(!t.charter.running||t.charter.sites.isEmpty()||!t.centre.equals(O))throw new AssertionError("charter rejected "+t.charter.note);
            phase++;mark=now;enter(p,-18,30,20);w.getServer().tickRateManager().setTickRate(65);return false;
        }
        if(phase==5){
            long dt=now-mark;
            if(dt/480>=report){report++;progress(w,dt);}
            if(!bench&&dt>=3600){bench=true;log("BENCHMARK "+dt);progress(w,dt);}
            var a=t.charter;
            if(dt>12600||java.nio.file.Files.exists(java.nio.file.Path.of("end-tide-test.flag"))||dt>1450&&Works.level(t)<2||dt>3700&&Works.level(t)<3)throw new AssertionError("stalled "+a.note);
            if(step==0&&t.living()>0){step++;f.view(p,"tide-camp",12,8,11,0,1,0,9);return false;}
            if(step==1&&Works.level(t)>=2){step++;f.view(p,"tide-hamlet",27,23,33,-4,1,-2,12);return false;}
            if(step==2&&Works.level(t)>=3){step++;f.view(p,"tide-town",39,38,40,-4,2,-4,16);return false;}
            if(step==3&&Works.level(t)>=5){step++;f.view(p,"tide-build",-24,59,63,-45,0,-9,21);return false;}
            if(step==4&&dt>3050){step++;f.view(p,"tide-growing",-34,85,83,-63,2,-12,25);return false;}
            if(step==5&&dt>3400){step++;enter(p,-65,95,-4);return false;}
            if(step==6&&dt>4600&&dt<=6500&&a.at(cell(-8,0)).routed){
                step=8;f.view(p,"tide-testview",-94,28,71,-94,12,21,39);return false;
            }
            if(step==8){step=9;f.view(p,"tide-testcut",-89,24,57,-94,7,32,35);return false;}
            if(step==9){step=10;enter(p,-65,95,-4);return false;}
            if(step==6&&dt>6500){step++;f.view(p,"tide-expansion",-49,138,98,-80,5,-45,40);return false;}
            if(step==7&&dt>6700){step++;enter(p,-65,95,-4);return false;}
            if(dt<5750||a.complete()<a.sites.size()||Works.level(t)!=6||!HarborSteward.complete(t,24))return false;
            var u=a.at(cell(-8,0));
            if(FrogLine.links(w,t)!=9||CentralStores.stock(w,t,u.chain()[4],Plant.item("create:iron_sheet"))<2)return false;
            if(belt(w,u.chain()[0],20,"RawBelt")<16||belt(w,u.chain()[1],20,"WheelBelt")<1
                    ||belt(w,u.chain()[3],13,"PlateBelt")<2||PressShop.conveyed(ValleyProof.barrel(w,PlantMachines.input(t,u.chain()[3])))<2
                    ||ValleyProof.barrel(w,PlantMachines.input(t,u.chain()[4])).getPersistentData().getInt("OutputBelt")<2)return false;
            var fault=HarborSteward.verify(w,t,24);if(fault!=null)throw new AssertionError(fault);
            progress(w,dt);
            w.getServer().tickRateManager().setTickRate(20);phase++;
            log("ACCEPT tier=6 all="+a.complete()+" residents="+t.living()+" ship="+HarborSteward.status(t,24));return false;
        }
        switch(photo++){
        case 0:f.view(p,"tide-all",-94,34,112,-94,13,29,114);break;
        case 1:f.view(p,"tide-city",-37,90,92,-67,9,-27,88);break;
        case 2:f.view(p,"tide-port",94,44,106,39,6,17,85);break;
        case 3:f.view(p,"tide-union",-94,26,72,-94,12,23,92);break;
        case 4:f.view(p,"tide-academy",-126,62,-45,-147,9,-133,90);break;
        case 5:f.view(p,"tide-court",-45,54,-69,-96,10,-141,80);break;
        case 6:f.view(p,"tide-quay",45,24,69,35,3,34,92);break;
        case 7:f.view(p,"tide-drive",-110,12,66,-79,4,38,86);break;
        case 8:f.view(p,"tide-roofs",-113,66,124,-137,6,45,96);break;
        case 9:f.view(p,"tide-boulevard",-17,10,-99,-105,2,-102,90);break;
        case 10:f.view(p,"tide-farms",-90,54,177,-116,4,115,95);break;
        case 11:w.setDayTime(11600);f.view(p,"tide-sunset",80,79,41,-95,12,-17,135);break;
        case 12:w.setDayTime(13100);f.view(p,"tide-night",-19,62,-42,-102,11,-117,110);break;
        case 13:w.setDayTime(3200);f.view(p,"tide-shop",-77,17,31,-76,10,15,64);break;
        case 14:f.view(p,"tide-press",-112,11,45,-119,5,32,64);break;
        case 15:f.view(p,"tide-canal",33,6,-51,-31,2,-51,74);break;
        case 16:f.view(p,"tide-square",-68,9,-60,-59,3,-84,64);break;
        case 17:f.view(p,"tide-bay",85,110,19,-99,22,-15,144);break;
        case 18:f.view(p,"tide-balcony",-128,18,50,-100,9,27,62);break;
        case 19:f.view(p,"tide-wash",-74,17,47,-77,9,31,62);break;
        case 20:f.view(p,"tide-intake",-109,21,29,-111,14,19,60);break;
        case 21:f.view(p,"tide-stock",-79,7,64,-78,2,55,64);break;
        case 22:f.view(p,"tide-cut",-89,26,57,-94,7,32,64);break;
        case 23:f.clip(p,"tide-in-motion",-107,17,28,-109,14,22,54);break;
        case 24:f.clip(p,"tide-mill-motion",-72,17,25,-73,11,18,54);break;
        case 25:f.clip(p,"tide-fan-motion",-72,13,42,-73,8,33,54);break;
        case 26:f.clip(p,"tide-ingots",-114,8,25,-114,4,31,87);break;
        case 27:f.clip(p,"tide-roll",-109,8,43,-110,5,35,87);break;
        case 28:f.clip(p,"tide-last-motion",-78,5,63,-80,2,56,54);break;
        case 29:f.view(p,"tide-gallery",-126,14,28,-103,8,35,46);break;
        case 30:f.view(p,"tide-smith",-104,9,26,-114,5,32,42);break;
        case 31:f.view(p,"tide-west",-126,24,62,-92,10,31,58);break;
        case 32:f.view(p,"tide-cranes",-92,17,52,-105,11,25,50);break;
        case 33:progress(w,now-mark);f.view(p,"tide-home",22,44,23,-76,3,-40,90);break;
        default:return true;
        }
        return false;
    }
}
