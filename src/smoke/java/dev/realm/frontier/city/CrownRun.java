package dev.realm.frontier.city;

import net.minecraft.server.level.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemStack;
import dev.realm.frontier.Frontier;
import static dev.realm.frontier.city.ValleyProof.*;

public final class CrownRun {
    private int stage,z=-135,photo,reports;
    private long mark;
    private CrownMap city;
    private TownBook.Town t;
    private static final BlockPos CENTER=new BlockPos(47,-39,50);
    private static void enter(ServerPlayer p,double x,double y,double z){
        p.getAbilities().flying=true;p.onUpdateAbilities();p.fallDistance=0;
        p.connection.teleport(x+.5,y-40,z+.5,138,26);
    }
    static void note(String s){System.out.println("REALM_CROWN "+s);}
    boolean run(FoundryProof f,ServerPlayer p,long now){
        var w=p.serverLevel();
        switch(stage){
        case 0:
            enter(p,0,45,0);w.setDayTime(2850);city=new CrownMap(w);
            mark=now;stage++;note("generating archipelago");return false;
        case 1:
            if(now-mark<55)return false;
            if(!w.hasChunksAt(city.at(-226,0,-135),city.at(211,0,135))&&now-mark<450)return false;
            check(w.getBlockState(city.at(64,-2,64)).is(Blocks.WATER)&&w.isEmptyBlock(city.at(64,-1,64)),"sea level");
            note("coast");stage++;return false;
        case 2:
            for(int n=0;n<7&&z<=135;z++,n++)city.land(z);
            if(z>135)stage++;return false;
        case 3:city.wall();city.avenue();stage++;note("walls");return false;
        case 4:CrownTown.build(city);stage++;note("town");return false;
        case 5:CrownFarms.build(city);city.animals();stage++;note("farms");return false;
        case 6:CrownAcademy.build(city);stage++;note("academy");return false;
        case 7:CrownHarbor.build(city);stage++;note("port");
            enter(p,47,23,50);mark=now;return false;
        case 8:
            if(now-mark<70||!w.isPositionEntityTicking(CENTER))return false;
            t=CrownIndustry.build(p,CENTER);
            if(!p.getInventory().contains(new ItemStack(Frontier.FOLIO.get())))p.addItem(new ItemStack(Frontier.FOLIO.get()));
            CrownGuide.give(p);
            w.setDefaultSpawnPos(CENTER.offset(0,0,2),180);
            connect(w,t);mark=now;stage++;return false;
        case 9:
            check(now-mark<800,"missing connections");
            if(!connected(w,t))return false;
            power(w,t);stage++;mark=now;w.getServer().tickRateManager().setTickRate(65);return false;
        case 10:
            long dt=now-mark;
            if(dt/540>=reports){reports++;report(w,t,dt);}
            check(dt<8800,"flow timeout");
            if(dt<200||sheets(w,t)<1||!spinning(w,t,true))return false;
            w.getServer().tickRateManager().setTickRate(20);
            report(w,t,dt);inspectLine(w,t);
            note("LINE PASS ticks="+dt+" sheets="+sheets(w,t));
            stage++;return false;
        case 11:
            switch(photo++){
            case 0:f.view(p,"steel",85,36,64,41,4,24,70);break;
            case 1:f.view(p,"machinery",79,3,38,81,3,34,32);break;
            case 2:f.view(p,"market",50,2,52,42,2,55,36);break;
            case 3:f.view(p,"hero",5,191,91,5,0,-29,220);break;
            case 4:f.view(p,"bay",46,137,146,2,1,-28,100);break;
            case 5:f.view(p,"atlas",0,208,0,0,0,-0.01,146);break;
            case 6:f.view(p,"ward",-9,48,79,-47,7,-12,60);break;
            case 7:f.view(p,"street",-36,3,16,-36,14,-55,40);break;
            case 8:f.view(p,"court",-15,31,-25,-37,14,-72,44);break;
            case 9:f.view(p,"river",-61,6,-3,1,5,-3,34);break;
            case 10:f.view(p,"west",-117,48,56,-157,2,-12,80);break;
            case 11:f.view(p,"farm",-117,9,55,-141,12,29,43);break;
            case 12:f.view(p,"ranch",-132,6,-66,-137,4,-82,40);break;
            case 13:f.view(p,"spire",11,43,5,51,11,-55,76);break;
            case 14:f.view(p,"pier",82,18,-37,111,7,-17,50);break;
            case 15:f.view(p,"harbor",64,76,125,125,9,-15,95);break;
            case 16:f.view(p,"fleet",206,51,-138,130,8,-30,117);break;
            case 17:f.view(p,"capital",183,94,83,32,13,-12,110);break;
            case 18:w.setDayTime(11900);f.view(p,"sunset",146,65,101,-26,10,-27,80);break;
            case 19:w.setDayTime(13600);f.view(p,"night",-36,12,42,-36,15,-66,85);break;
            case 20:w.setDayTime(3000);f.view(p,"books",-70,19,-44,-87,4,-78,63);break;
            case 21:f.view(p,"vendor",-37,1,29,-42,2,24,60);break;
            case 22:f.view(p,"city",86,85,86,-26,6,-20,102);break;
            case 23:f.view(p,"coast",129,69,-75,17,7,18,90);break;
            case 24:w.setDayTime(3200);f.view(p,"arrival",59,34,62,-28,10,-43,80);break;
            default:mark=now;stage++;
            }return false;
        default:
            check(now-mark<1200,"lost connections after tour");
            if(now-mark<45||!connected(w,t)||!spinning(w,t,true))return false;
            inspectLine(w,t);check(Works.level(t)==6&&City.local(p,t),"rank");
            note("TOUR PASS level="+Works.level(t)+" living="+t.living()+" sheets="+sheets(w,t));return true;
        }
    }
    private int made=-1,received;
    public boolean visitTick(ServerPlayer p){
        var t=town(p);var w=p.serverLevel();
        if(!connected(w,t)||!spinning(w,t,true))return false;
        if(made<0){
            check(t.name.equals("澄港")&&t.owner.equals(p.getUUID())&&City.local(p,t)&&t.centre.equals(CENTER)&&Works.level(t)==6,"save owner or level");
            inspectLine(w,t);
            made=sent(w,t,6);received=arrivals(w,t,8);
            note("RELOAD rank="+Works.level(t)+" residents="+t.living()+" links="+FrogLine.links(w,t)+" sheets="+sheets(w,t));
            return false;
        }
        if(sent(w,t,6)<=made||arrivals(w,t,8)<=received)return false;
        note("FLOW PASS new dispatch="+(sent(w,t,6)-made)+" arrived="+(arrivals(w,t,8)-received));return true;
    }
}
