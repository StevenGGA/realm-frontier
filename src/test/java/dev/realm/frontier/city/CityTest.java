package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Plain Java tests for decisions shared by the menu and autonomous town scheduler. */
public final class CityTest {
    private static int cases;
    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        cases++;
    }

    public static void main(String[] args) {
        Set<String> footprint = new HashSet<>();
        for (int cell=0; cell<WINDOW; cell++) {
            for (int i=-2; i<=2; i++) for (int j=-2; j<=2; j++)
                if (!footprint.add((x(cell)+i) + ":" + (z(cell)+j))) throw new AssertionError("overlap");
        }
        check(footprint.size()==625 && footprint.contains("-12:-12") && footprint.contains("12:12"), "25 unique sites");
        for (int i=-12;i<=12;i++) for (int j=-12;j<=12;j++) {
            int tile=tileAt(i,j);
            if (Math.abs(x(tile)-i)>2 || Math.abs(z(tile)-j)>2) throw new AssertionError("wrong owner at boundary");
        }
        check(tileAt(-13,0)==-1 && tileAt(12,13)==-1 && tileAt(0,0)==CENTRE,"claim borders");
        check(x(CENTRE)==0 && z(CENTRE)==0 && !valid(CENTRE), "barrel reserved");
        check(!valid(-1) && !valid(SIZE) && valid(0) && valid(24), "index bounds");
        check(select(i -> true,i -> false)==7,"nearest stable choice");
        check(select(i -> true,i -> i==10)==11,"road frontage preferred");
        check(select(i -> i==CENTRE,i -> true)==-1,"full town never overwrites");
        check(select(i -> i==23,i -> false)==23,"skip obstructed lots");
        Map<Integer,Zone> zones=Map.of(7,Zone.FIELD,20,Zone.HOME,24,Zone.HOME);
        check(select(Zone.HOME,zones,i->i!=20,i->false)==24,"use only unobstructed designated housing");
        check(select(Zone.HOME,zones,i->i!=20&&i!=24,i->false)==-1,"respect zoning even when full");
        check(select(Zone.MILL,zones,i->true,i->false)==11,"do not steal a zoned plot");
        check(select(Zone.HOME,zones,i->true,i->i==23)==24,"prefer road within designated area");
        check(demand(0,0,0,0,0,0)==Zone.HOME,"start with house");
        check(demand(0,0,1,0,0,0)==Zone.FIELD,"do not order second house while pending");
        check(demand(2,4,0,1,0,9)==Zone.MILL,"workshop after food");
        check(demand(6,8,0,1,1,0)==Zone.FIELD,"shortage adds farm");
        check(demand(6,8,0,1,1,18)==null,"sufficient food no expansion");
        check(demand(1,1,0,0,0,0)==Zone.HOME,"one founder in camp needs a home");
        check(demand(1,1,1,0,0,0)==Zone.FIELD,"first home queued, proceed to food");
        check(demand(1,1,1,1,0,0)==Zone.MILL,"first farm queued, proceed to mill");
        check(demand(24,24,0,6,1,0)==null,"do not build excess beds at cap");
        check(priorities(true,false,false,false,0,0,1).equals(List.of(Job.BUILD)),"pioneer can build without mill");
        check(priorities(false,true,true,false,0,0,1).equals(List.of(Job.FARM)),"skip unfunded work");
        check(priorities(true,true,true,true,3,0,1).equals(List.of(Job.BAKE,Job.BUILD,Job.SAW,Job.FARM)),"urgent food once");
        check(priorities(false,false,true,true,3,1,1).equals(List.of(Job.SAW,Job.BAKE)),"stocked, supply lumber first");
        check(priorities(false,false,false,true,3,0,1).isEmpty(),"no milling without workshop");
        check(working(0,false) && !working(12000,false) && !working(12999,true),"day and break");
        check(working(13000,true) && !working(23000,true) && !working(24000,true),"night and wrap");
        for (long i=0; i<DAY; i++) if (working(i,true) && working(i,false)) throw new AssertionError("overlapping shifts");
        for (long i=-DAY; i<DAY; i++) for (boolean night:new boolean[]{false,true}) {
            long waiting=shiftDelay(i,night);
            if (waiting<0 || !working(i+waiting,night) || (waiting>0 && working(i+waiting-1,night))) throw new AssertionError("shift estimate");
        }
        check(shiftDelay(23000,true)==14000 && shiftDelay(12000,false)==12000,"next shift");
        check(topic("什么时候完工？")==Topic.PROGRESS && topic("工期")==Topic.PROGRESS,"progress questions");
        check(topic("仓库还缺什么材料")==Topic.STOCK && topic("库存")==Topic.STOCK,"stock questions");
        check(topic("家庭")==Topic.FAMILY && topic("孩子呢")==Topic.FAMILY,"family questions");
        check(topic("你在干什么")==Topic.WORK && topic("你在忙什么")==Topic.WORK,"work questions");
        check(topic("删掉所有房子")==Topic.HELP && topic("缺".repeat(97))==Topic.HELP,"unrecognized and overlong questions");
        check(YEAR==1152000L && age(0,-24*YEAR)==24,"migration preserves age");
        check(!adult(18*YEAR-1,0) && adult(18*YEAR,0),"adult boundary");
        check(childTrait(1,1,-1)==1 && childTrait(10,10,1)==10 && childTrait(4,8,1)==7,"traits bounded");
        UUID root=UUID.randomUUID(), a=UUID.randomUUID(), b=UUID.randomUUID();
        check(related(Set.of(root,a),Set.of(root,b)) && related(Set.of(root),Set.of(root,a)), "siblings and ancestors");
        check(!related(Set.of(root,a),Set.of(b)), "unrelated");
        Job role=Job.BUILD;
        for (int i=0;i<Job.values().length;i++) role=role.next();
        check(role==Job.BUILD, "job rotation");
        int[] coverage=new int[SIZE];
        for(int dx=-263;dx<=246;dx++)for(int dz=-263;dz<=246;dz++)coverage[parcel(dx,dz,17)]++;
        for(int area:coverage)check(area==289,"17x17 contiguous territory");
        check(parcel(-43,0,17)==cell(-3,0)&&parcel(-264,0,17)==-1&&parcel(247,0,17)==-1&&parcel(42,42,17)==24&&parcel(0,0,17)==12,"new town border");
        check(facing(16,i->i==17)==3&&facing(18,i->i==17)==1,"roadside orientation");
        check(facing(10,i->i==9)==3&&facing(7,i->false)==0&&facing(17,i->false)==2,"no row wrap, default centre");
        check(rank(1,1,0,1,false)==1&&rank(1,1,1,1,false)==2&&rank(2,2,1,1,false)==2&&rank(2,2,1,1,true)==3,"infrastructure unlocks without NPC requirement");
        for(int tile=0;tile<SIZE;tile++)for(int turn=0;turn<4;turn++){
            int road=front(tile,turn);
            int x=x(tile)/5+(turn==1?-1:turn==3?1:0),z=z(tile)/5+(turn==0?1:turn==2?-1:0);
            int next=cell(x,z);
            check(road==(valid(tile)&&x>=-15&&x<=14&&z>=-15&&z<=14&&valid(next)?next:-1),"no wrapping or store roads");
            if(road>=0)check(front(road,(turn+2)%4)==tile,"street reciprocity");
        }
        check(!levelAccess(2,1)&&levelAccess(2,2)&&levelAccess(2,3)&&!levelAccess(2,4),"walkable slab approaches");
        Map<Integer,Zone> shores=Map.of(10,Zone.HOME,17,Zone.WHARF,18,Zone.WHARF);
        check(wharfRequested(17,2,shores,i->i==18,true,false),"select a free marked shore");
        check(!wharfRequested(17,1,shores,i->false,true,false),"village lacks charter");
        check(!wharfRequested(17,2,shores,i->true,true,false),"all reserved");
        check(!wharfRequested(5,3,shores,i->false,true,false),"legacy plot");
        check(!wharfRequested(17,3,zones,i->false,true,false),"no unsolicited harbor");
        check(!wharfRequested(17,3,shores,i->false,false,false),"pending needs first");
        check(!wharfRequested(17,3,shores,i->false,true,true),"no automatic second harbor");
        check(select(Zone.WHARF,shores,i->i!=18,i->false)==17,"shore zoning");
        System.out.println("CityTest OK "+cases+" cases");
    }
}
