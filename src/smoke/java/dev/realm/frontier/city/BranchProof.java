package dev.realm.frontier.city;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import static dev.realm.frontier.city.PlantMachines.*;
import static dev.realm.frontier.city.TownBook.Town;

final class BranchProof {
    private static long start=-1,last=-1;
    private static int phase;
    private static final Map<Integer,PlantLogistics.Policy> before=new LinkedHashMap<>();
    private static BarrelBlockEntity in(ServerLevel w,Town t,int i){
        return (BarrelBlockEntity)w.getBlockEntity(input(t,i));
    }
    private static BarrelBlockEntity out(ServerLevel w,Town t,int i){
        return (BarrelBlockEntity)w.getBlockEntity(output(t,i));
    }
    private static void raw(BarrelBlockEntity b,Item item,int n){
        if(item==Items.AIR||!Works.tradeBundle(b,Map.of(),List.of(new ItemStack(item,n))))throw new IllegalStateException("sample input "+item);
    }
    private static void wind(BarrelBlockEntity b,int mode){
        b.getPersistentData().putInt(WindShop.MODE,mode);b.setChanged();
    }
    private static void pause(BarrelBlockEntity b,boolean off){
        b.getPersistentData().putBoolean("PlantOff",off);b.setChanged();
    }
    static boolean step(ServerLevel w,Town t){
        if(phase==4)return true;
        var q=in(w,t,6);var m=in(w,t,8);var f=in(w,t,3);var a=in(w,t,1);
        var fo=out(w,t,3);var ao=out(w,t,1);
        long now=w.getGameTime();
        if(phase==0){
            if(CentralStores.stock(w,t,13,Plant.item("create:iron_sheet"))<=0)throw new IllegalStateException("main line incomplete");
            start=now;
            pause(q,true);
            for(int i:new int[]{8,3,1}){
                var b=out(w,t,i);var policy=PlantLogistics.Policy.read(b.getPersistentData().getCompound("RealmPlantDispatch"));
                before.put(i,policy);
                var test=new PlantLogistics.Policy();test.target=PlantLogistics.HOLD;test.store(b);
            }
            System.out.println("REALM_BRANCH MAIN_COMPLETE samples=gravel:8,sand:2,andesite:2,zinc_nugget:2,crushed_raw_iron:2");
            raw(m,Items.GRAVEL,8);raw(a,Items.ANDESITE,2);raw(a,Plant.item("create:zinc_nugget"),2);
            wind(f,1);raw(f,Items.SAND,2);phase=1;
        }
        if(phase==1&&Works.stock(fo,Items.GLASS)>=2){
            wind(f,2);raw(f,Items.SAND,2);phase=2;
            System.out.println("REALM_BRANCH glass=2 soul_sand_input=sand:2");
        }
        if(phase==2&&Works.stock(fo,Items.SOUL_SAND)>=2){
            wind(f,0);raw(f,Plant.item("create:crushed_raw_iron"),2);phase=3;
            System.out.println("REALM_BRANCH soul_sand=2");
        }
        int alloy=Works.stock(ao,Plant.item("create:andesite_alloy")), iron=Works.stock(fo,Items.IRON_INGOT);
        boolean ok=phase==3&&iron>=2&&alloy>=2&&PressShop.alloys(a)>=2&&MillShop.crushed(m)>0&&MillShop.crushingInputs(m)>0;
        if(now-start>1800)throw new IllegalStateException("Branch timeout stage "+phase);
        if(last<0||now-last>=120||ok){
            System.out.println("REALM_BRANCH "+(ok?"PASS ":"")+"dt="+(now-start)+" phase="+phase+
                " crusher="+MillShop.crushingInputs(m)+"/"+MillShop.crushed(m)+" "+state(m)+
                " heat="+f.getPersistentData().getInt("FanGoods1")+" soul="+f.getPersistentData().getInt("FanGoods2")+
                " iron="+iron+" "+state(f)+" alloy="+alloy+" mixed="+PressShop.alloys(a)+" "+state(a));
            last=now;
        }
        if(!ok)return false;
        before.forEach((i,r)->r.store(out(w,t,i)));
        pause(q,false);phase=4;return true;
    }
}
