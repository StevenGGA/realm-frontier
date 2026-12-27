package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import dev.realm.frontier.city.Charter.Site;
import dev.realm.frontier.city.TownBook.Plot;
import dev.realm.frontier.city.TownBook.Town;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Offline check of the actual catalogue, parcel transforms, plan rows and persisted
 * reservations. No fake player, world, permissions, chunk loading or block placement.
 * Create machines need an in-game registry. Check their leases and vanilla halls here.
 */
public final class CharterTest {
    private static final int[] COUNTS={16,11,14,15,12,12,14,17,12,15,9};
    private static final List<String> BASIC=List.of("WAY","FOOD","SHOP","HOUSE","PORT","BANK","UNION");
    private static final Map<String,String> ROTATIONS=Map.of(
        "LIVING","H05 H04 H06 H03 H07 H08 H11 H12 K09",
        "RURAL","A01 B01 A07 A08 A09 A03 A02 A11 B03",
        "ACADEMY","G05 G13 G04 G02 G06 G11",
        "CIVIC","I01 H10 I03 K05 I10 H14",
        "DEFEND","J01 J02 J03 J15 J04 J08 J12 J13",
        "INDUSTRY","D14 A16 D03 D02 D05 D07 D08 D10 D11 D12");
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError("charter: "+why);
    }
    private static Town blank(){
        return new Town(UUID.randomUUID(),UUID.randomUUID(),new BlockPos(-509,72,180),"云川");
    }
    private static Site site(String brush,int count,int u,int v){
        String id=Borough.resolve(brush,count);
        check(Borough.names.containsKey(id),"unknown "+id+" from "+brush);
        return new Site(cell(u,v),id,brush,Borough.span(id,true),Borough.span(id,false));
    }
    private static Charter restore(Site... rows){
        Charter a=new Charter();
        for(Site s:rows)check(a.sites.put(s.key,s)==null,"test data duplicated a key");
        CompoundTag tag=new CompoundTag();
        a.save(tag);
        Charter out=new Charter();
        out.load(tag);
        return out;
    }
    private static void reject(String reason,Site... rows){
        try{restore(rows);}catch(IllegalStateException expected){return;}
        throw new AssertionError("accepted "+reason);
    }
    private static void coordinates(){
        Town t=blank();
        Set<Integer> seen=new HashSet<>();
        for(int z=-15;z<=14;z++)for(int x=-15;x<=14;x++){
            int k=cell(x,z);
            check(k>=0&&k<900&&seen.add(k)&&x(k)==5*x&&z(k)==5*z,"cell "+x+","+z);
            if(Math.abs(x)<=2&&Math.abs(z)<=2)check(k==(z+2)*5+x+2,"changed original lot "+k);
            check(t.origin(k).equals(t.centre.offset(17*x,0,17*z)),"origin "+k);
            for(int i=-8;i<=8;i+=8)for(int j=-8;j<=8;j+=8)
                check(parcel(17*x+i,17*z+j,17)==k,"floor division at "+k+" offset "+i+","+j);
        }
        check(seen.size()==900&&cell(0,0)==CENTRE&&!valid(CENTRE),"30x30 with one depot");
        check(cell(-16,0)==-1&&cell(15,0)==-1&&cell(0,-16)==-1&&cell(0,15)==-1,"edge wrap");
        reject("off-map",site("WAY",0,15,0));
        reject("depot",site("WAY",0,0,0));
        reject("footprint on depot",site("H10",0,-2,-2));
        reject("overlapping edges",site("H10",0,-8,-6),site("WAY",0,-5,-3));
        reject("damaged dimensions",new Site(cell(4,4),"G05","G05",2,3));
        Site broken=site("H05",0,7,4);
        broken.cursor=250001;
        reject("corrupt cursor",broken);
    }
    private static Set<String> catalogue(){
        Set<String> ids=new LinkedHashSet<>();
        for(int group=0;group<COUNTS.length;group++)for(int n=1;n<=COUNTS[group];n++){
            String id=""+(char)('A'+group)+(n<10?"0":"")+n;
            check(!Borough.names.getOrDefault(id,"").isBlank()&&ids.add(id),"missing "+id);
            check(Borough.resolve(id,1).equals(id),"explicit choice remapped "+id);
        }
        check(ids.size()==147&&ids.equals(new HashSet<>(Borough.names.keySet().stream()
            .filter(k->k.matches("[A-Z][0-9]{2}")).toList())),"catalogue entries");
        ROTATIONS.forEach((brush,sequence)->{
            String[] expected=sequence.split(" ");
            check(Borough.names.containsKey(brush),"missing brush "+brush);
            for(int i=0;i<expected.length*2;i++){
                Site s=site(brush,i,-15,-15);
                check(ids.contains(s.id)&&s.id.equals(expected[i%expected.length]),brush+" #"+i);
                Site copy=restore(s).at(s.key);
                check(copy.id.equals(s.id)&&copy.brush.equals(brush),"lost brush "+brush);
            }
        });
        ids.addAll(BASIC);
        return ids;
    }
    private static void footprint(String id){
        int w=Borough.span(id,true),d=Borough.span(id,false);
        check(w>=1&&w<=8&&d>=1&&d<=8&&Borough.unlock(id)>=1&&Borough.unlock(id)<=6,"limits "+id);
        Site s=site(id,0,15-w,15-d);
        check(s.goal()>=1&&s.goal()<=3,"cap "+id);
        if(w>1)reject("east edge "+id,site(id,0,16-w,15-d));
        if(d>1)reject("south edge "+id,site(id,0,15-w,16-d));
        for(int phase=0;phase<=s.goal();phase++){
            s.stage=phase;
            Charter a=restore(s);
            Site copy=a.at(cell(14,14));
            check(copy!=null&&copy==a.at(s.key)&&copy.stage==phase&&a.reservations.size()==w*d,
                "lease "+id+" phase "+phase);
            check(copy.locked()==(phase>0)&&a.complete()==(phase==s.goal()?1:0),"progress "+id);
            for(int i=0;i<w;i++)for(int j=0;j<d;j++){
                int k=cell(15-w+i,15-d+j);
                check(copy.inner(i,j)==k&&a.at(k)==copy,"wing "+id+" "+i+","+j);
            }
        }
    }
    // Check a single drawing at a time, with a non-zero base so leaked local coordinates fail.
    private static boolean drawing(String id,int stage){
        var region=Architecture.Region.RIVER;
        int width=Borough.span(id,true)*17,depth=Borough.span(id,false)*17;
        BlockPos base=new BlockPos(-316,69,127);
        Map<BlockPos,BlockState> blocks;
        Plant plant=Borough.plant(id);
        if(plant!=null){
            blocks=plant==Plant.IRONWORKS?IronHall.shell(stage):IndustrialHall.shell(region,plant,stage);
            base=new BlockPos(-8,0,-8);
            if(stage==1&&plant!=Plant.IRONWORKS)width=17;
        }else if(Borough.zone(id)!=null){
            blocks=Architecture.plan(Borough.zone(id),region.ordinal(),0,stage,0,base.offset(8,0,8)).blocks();
        }else if(Borough.trade(id)||id.equals("B01")){
            // TradePlans and the windmill dereference Create's deferred block registry.
            if(Borough.trade(id))check(width==TradePlans.width(id)*17&&depth==TradePlans.depth(id)*17,"guild "+id);
            else check(width==34&&depth==34,"windmill dimensions");
            return false;
        }else{
            blocks=Borough.draw(id,stage,base,width,depth,0);
        }
        check(!blocks.isEmpty()&&blocks.size()<=250000,"drawing size "+id+" #"+stage);
        for(var entry:blocks.entrySet()){
            BlockPos d=entry.getKey().subtract(base);
            if(entry.getValue()==null||d.getX()<0||d.getX()>=width||d.getZ()<0||d.getZ()>=depth
                ||d.getY()< -1||d.getY()>80)throw new AssertionError(id+" #"+stage+" outside "+width+"x"+depth+" at "+d);
        }
        return true;
    }
    private static void campus(Town t,Site s){
        check(s.w==6&&s.d==5&&s.chain().length==5,"five-hall site");
        Set<Integer> occupied=new HashSet<>();
        Plant[] plants={Plant.QUARRY,Plant.MILL,Plant.WASH,Plant.PACK,Plant.POWER};
        for(int n=0;n<plants.length;n++){
            int anchor=s.chain()[n],wing=PlantBuilding.wing(anchor,0);
            check(t.charter.at(anchor)==s&&t.charter.at(wing)==s&&occupied.add(anchor)&&occupied.add(wing),
                "colliding plant "+plants[n]);
            Plot lot=new Plot(Zone.MILL);
            lot.plant=plants[n];lot.stage=1;lot.built=true;lot.autoGrow=false;
            t.plots.put(anchor,lot);
            check(t.claim(wing)<0,"unbuilt wing");
            lot.upgrading=true;
            check(t.claim(wing)==anchor,"upgrade claim "+plants[n]);
            lot.upgrading=false;lot.stage=3;
            check(t.claim(wing)==anchor,"completed wing "+plants[n]);
        }
        // The overhead walkway can cross a factory only at y >= 17.
        var base=s.base(t);
        for(var p:UnionDesign.plan(base,0).keySet()){
            if(p.getY()-base.getY()>=17)continue;
            int k=parcel(p.getX()-t.centre.getX(),p.getZ()-t.centre.getZ(),17);
            if(occupied.contains(k))throw new AssertionError("walkway intersects a plant at "+p);
        }
        s.stage=1;s.routed=true;s.paid=true;s.cursor=23;
    }
    private static void capital(){
        Town t=blank();
        List<String[]> rows=CapitalPlan.plots();
        Set<List<String>> plan=new HashSet<>();
        for(String[] row:rows)plan.add(Arrays.asList(row));
        for(String[] ward:CapitalWards.plots())check(plan.contains(Arrays.asList(ward)),"omitted "+Arrays.toString(ward));
        Map<String,Integer> counts=new HashMap<>();
        Map<Integer,String> taken=new HashMap<>();
        List<Site> all=new ArrayList<>();
        for(String[] row:rows){
            String brush=row[0];
            int u=Integer.parseInt(row[1]),v=Integer.parseInt(row[2]);
            Site s=site(brush,counts.merge(brush,1,Integer::sum)-1,u,v);
            String label=s.id+" @ "+u+","+v;
            for(int i=0;i<s.w;i++)for(int j=0;j<s.d;j++){
                int k=cell(u+i,v+j);
                check(valid(k)&&s.inner(i,j)==k&&!t.occupied(k)&&!t.districts.containsKey(k),"invalid "+label);
                String before=taken.putIfAbsent(k,label);
                check(before==null,label+" overlaps "+before+" at "+(u+i)+","+(v+j));
                check(u+i<=2,label+" east of the last column of land");
            }
            all.add(s);
        }
        check(!all.isEmpty()&&!taken.containsKey(CENTRE),"empty layout or occupied depot");
        // Use save/load to rebuild the same reservation index used by Charter.paint.
        Charter draft=restore(all.toArray(Site[]::new));
        CompoundTag tag=new CompoundTag();
        draft.save(tag);t.charter.load(tag);
        check(t.charter.reservations.keySet().equals(taken.keySet())&&t.charter.sites.size()==all.size(),"capital lease map");
        check(t.charter.at(cell(2,2))!=null&&t.charter.at(cell(2,2)).harbor(),"east bank");
        Site works=t.charter.sites.values().stream().filter(Site::union).findFirst().orElseThrow();
        campus(t,works);
        Site civic=t.charter.sites.values().stream().filter(s->s.id.equals("H10")).findFirst().orElseThrow();
        civic.stage=1;civic.raised=2;civic.cursor=17;civic.paused=true;civic.paid=true;
        t.charter.running=true;t.charter.creative=true;t.charter.nextSettler=340;
        TownBook book=new TownBook();
        book.towns.put(t.seal,t);
        Town reopened=TownBook.load(book.save(new CompoundTag(),null),null).towns.get(t.seal);
        var after=reopened.charter;
        check(after.running&&after.creative&&after.nextSettler==340,"charter policy");
        check(after.reservations.equals(t.charter.reservations)
            &&List.copyOf(after.sites.keySet()).equals(List.copyOf(t.charter.sites.keySet())),"order or claims changed");
        var hall=after.at(civic.inner(civic.w-1,civic.d-1));
        check(hall.stage==1&&hall.raised==2&&hall.paused&&hall.paid&&hall.cursor==17&&hall.base(reopened).equals(civic.base(t)),
            "civic cursor or elevation");
        check(after.protectedAt(reopened,hall.base(reopened).below())&&!after.protectedAt(reopened,hall.base(reopened).below(2)),
            "foundation protection");
        var restored=after.at(works.key);
        check(restored.paid&&restored.routed&&restored.cursor==23,"union progress");
        for(int anchor:restored.chain()){
            int wing=PlantBuilding.wing(anchor,0);
            check(after.at(wing)==restored&&reopened.claim(wing)==anchor,"union sublease on reload");
        }
        System.out.println("CapitalPlan: "+rows.size()+" sites, "+taken.size()+" parcels, five merged plants");
    }
    public static void main(String[] args){
        WharfTest.bootstrap();
        coordinates();
        capital();
        int checked=0,drawn=0;
        for(String id:catalogue()){
            footprint(id);
            for(int stage=1;stage<=Borough.cap(id);stage++){
                try{if(drawing(id,stage))drawn++;}
                catch(RuntimeException issue){throw new AssertionError("failed drawing "+id+" #"+stage,issue);}
                checked++;
            }
        }
        System.out.println("Charter: 147 facilities, 6 rotating districts, "+BASIC.size()+" basic choices, "
            +checked+" stage leases, "+drawn+" vanilla drawings/halls, "+(checked-drawn)+" Create layouts require a live registry");
    }
}
