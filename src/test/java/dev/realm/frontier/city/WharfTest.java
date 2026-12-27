package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static net.minecraft.world.level.block.Blocks.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.core.Direction;
import java.util.*;

/** Offline template verification. No game window, server, level, saves or players. */
public final class WharfTest {
    private static void expect(boolean v,String why){if(!v)throw new AssertionError(why);}
    public static void bootstrap(){
        net.neoforged.fml.loading.LoadingModList.of(List.of(),List.of(),List.of(),List.of(),Map.of());
        net.neoforged.fml.ModList.of(List.of(),List.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }
    public static void main(String[] args) throws Exception {
        bootstrap();
        BlueprintProof.verify("OFFLINE");
        WorkshopProof.verify();
        var at=new BlockPos(19,72,-5);
        int[] sizes={271,287,267,253,269,271};
        int checked=0;
        Set<Object> versions=new HashSet<>();
        for(var region:Architecture.Region.values()){
            for(int turn=0;turn<4;turn++){
                Works.Design previous=null;
                for(int stage=1;stage<=3;stage++){
                    var plan=Architecture.plan(Zone.WHARF,region.ordinal(),0,stage,turn,at);
                    var plot=new TownBook.Plot(Zone.WHARF);plot.quarterTurns=turn;
                    var blocks=plan.blocks();
                    Wharf.check(region,plan,previous);
                    if(turn==0)versions.add(blocks);
                    if(stage==1)expect(blocks.size()==sizes[region.ordinal()],"size "+region);
                    var r=Rotation.values()[turn];
                    var local=Wharf.design(region,stage);
                    local.blocks().forEach((p,state)->expect(blocks.get(at.offset(p.rotate(r)))==state.rotate(r),"rotation "+p));
                    expect(local.blocks().size()==blocks.size(),"missing parts");
                    expect(blocks.values().stream().filter(b->b.is(BARREL)).count()==2,"extra cargo bins");
                    expect(blocks.values().stream().filter(b->b.is(TORCH)).count()==stage*2,"yard lighting");
                    if(stage>=2){
                        expect(blocks.get(at.offset(new BlockPos(-7,1,0).rotate(r))).is(BLAST_FURNACE),"furnace");
                        expect(blocks.get(at.offset(new BlockPos(-7,1,3).rotate(r))).is(SMITHING_TABLE),"smithy");
                    }
                    if(stage>=3){
                        expect(blocks.get(at.offset(new BlockPos(7,1,0).rotate(r))).is(LOOM),"sail loft");
                        expect(blocks.get(at.offset(new BlockPos(7,1,3).rotate(r))).is(CARTOGRAPHY_TABLE),"charts");
                    }
                    for(int side:new int[]{-1,1}){
                        if(stage<(side<0?2:3))continue;
                        // Reach each workstation from the central aisle through the frame at Z=0.
                        for(int d=2;d<=6;d++)walk(blocks,at.offset(new BlockPos(d*side,0,0).rotate(r)));
                        for(int z=1;z<=3;z++)walk(blocks,at.offset(new BlockPos(6*side,0,z).rotate(r)));
                    }
                    for(int x=-3;x<=3;x++)walk(blocks,at.offset(new BlockPos(x,0,-8).rotate(r)));
                    var loose=new HashSet<>(blocks.keySet());
                    var queue=new ArrayDeque<BlockPos>();
                    queue.add(at);loose.remove(at);
                    while(!queue.isEmpty()){
                        var p=queue.removeFirst();
                        for(var dir:Direction.values())if(loose.remove(p.relative(dir)))queue.add(p.relative(dir));
                    }
                    expect(loose.isEmpty(),"unsupported "+region+" "+stage+" "+loose.stream().limit(3).toList());
                    for(int side:new int[]{-1,1}){
                        var b=Landing.bin(at,plot,side);
                        var state=blocks.get(b);
                        expect(state!=null&&state.is(BARREL)&&state.getValue(BarrelBlock.FACING)==Direction.UP
                            &&!blocks.containsKey(b.above()),"barrel "+region+turn);
                    }
                    for(int x=-1;x<=1;x++)for(int z=-8;z<=8;z++){
                        var b=at.offset(new BlockPos(x,0,z).rotate(r));
                        expect(blocks.containsKey(b)&&!blocks.containsKey(b.above())&&!blocks.containsKey(b.above(2))
                            &&!blocks.containsKey(b.above(3)),"blocked footpath "+b);
                    }
                    int y=Integer.MIN_VALUE;
                    for(var b:blocks.keySet()){
                        var delta=b.subtract(at);
                        expect(Math.abs(delta.getX())<=8&&Math.abs(delta.getZ())<=8&&delta.getY()>=0&&delta.getY()<=14,"parcel bounds");
                        expect(b.getY()>=y,"build order");y=b.getY();
                    }
                    checked++;
                    if(turn==0)testDebit(plan);
                    previous=plan;
                }
            }
        }
        expect(checked==72&&versions.size()==18,"regional diversity");
        testLedger(at);
        testWaterReturns();
        PlanCatalogue.write();
        HullWalk.verify();
        FleetSchematic.verify();
        System.out.println("WharfTest OK 72 layouts, dimensions, materials, barrels, approach, debit, building order and ledger roundtrip");
    }

    private static void walk(Map<BlockPos,net.minecraft.world.level.block.state.BlockState> blocks,BlockPos floor){
        expect(blocks.containsKey(floor)&&!blocks.containsKey(floor.above())&&!blocks.containsKey(floor.above(2)),
            "blocked shipyard aisle "+floor);
    }

    private static void testLedger(BlockPos at){
        var book=new TownBook();
        var town=new TownBook.Town(UUID.randomUUID(),UUID.randomUUID(),at,"石桥埠");
        book.towns.put(town.seal,town);
        var plot=new TownBook.Plot(Zone.WHARF);
        plot.quarterTurns=3;plot.rise=-1;plot.built=true;plot.stage=1;
        town.plots.put(7,plot);
        town.districts.put(23,Zone.WHARF);
        var nbt=book.save(new net.minecraft.nbt.CompoundTag(),null);
        expect(nbt.getInt("Version")==4,"ledger format");
        var copy=TownBook.load(nbt,null).towns.get(town.seal);
        var rebuilt=copy.plots.get(7);
        expect(rebuilt.built&&rebuilt.stage==1&&rebuilt.zone==Zone.WHARF&&rebuilt.quarterTurns==3
            &&copy.districts.get(23)==Zone.WHARF&&Works.grows(copy,rebuilt),"wharf plot roundtrip");
        var centre=copy.spot(7);
        expect(centre.equals(at.offset(0,-1,-17))&&front(7,rebuilt.quarterTurns)==8,"handbook lot");
        expect(Landing.bin(centre,rebuilt,-1).equals(at.offset(-7,0,-15))
            &&Landing.bin(centre,rebuilt,1).equals(at.offset(-7,0,-19)),"handbook bins");
        expect(Landing.inRange(copy,7,rebuilt),"guide berth within 28");
        var candidate=new TownBook.Plot(Zone.WHARF);
        expect(!Landing.inRange(copy,6,candidate),"north bank beyond trading radius");
        candidate.quarterTurns=1;
        expect(Landing.inRange(copy,6,candidate),"alternate east bank in reach");
        for(int step=1;step<=3;step++){
            plot.stage=step;plot.cached=null;
            plot.upgrading=step<3;
            if(plot.upgrading)plot.pad.add(centre.offset(7,-1,6));
            var extended=book.save(new net.minecraft.nbt.CompoundTag(),null);
            expect(extended.getInt("Version")==5,"upgraded wharf needs v5");
            var restored=TownBook.load(extended,null).towns.get(town.seal);
            var yard=restored.plots.get(7);
            expect(yard.stage==step&&yard.upgrading==plot.upgrading&&yard.pad.equals(plot.pad),"stage persistence");
            var completed=Works.completed(restored,7);
            if(yard.upgrading){
                var increment=Works.plan(restored,7,Zone.WHARF);
                expect(Collections.disjoint(completed.blocks().keySet(),increment.blocks().keySet()),"upgrade overwrote a part");
                var after=Architecture.plan(Zone.WHARF,town.region,0,step+1,3,centre);
                var expected=new HashMap<>(after.cost());expected.put(net.minecraft.world.item.Items.DIRT,1);
                expect(expected.equals(increment.cost())&&increment.blocks().size()+completed.blocks().size()==after.blocks().size()+1,
                    "increment plus footing");
                expect(Works.bill(restored,yard).contains("1 泥土"),"footing missing in quote");
            }
            plot.pad.clear();
        }
        plot.stage=1;plot.upgrading=false;plot.cached=null;
        for(int tile=0;tile<6;tile++){
            var p=new TownBook.Plot(new Zone[]{Zone.ROAD,Zone.HOME,Zone.FIELD,Zone.MILL,Zone.HOME,Zone.ROAD}[tile]);
            p.built=true;p.stage=1;town.plots.put(tile,p);
        }
        expect(Works.level(town)==2,"first shipyard promotion blocked");
        plot.stage=2;
        expect(Works.level(town)==3,"second shipyard promotion blocked");
        plot.ship=new Shipyard.Order("test",at,22);
        expect(Works.upgrade(null,town,7,null).contains("造船"),"active ship order did not block upgrade");
        plot.upgrading=true;
        var recovered=TownBook.load(book.save(new net.minecraft.nbt.CompoundTag(),null),null).towns.get(town.seal).plots.get(7);
        expect(recovered.ship!=null&&!recovered.upgrading,"conflicting ship order");
        town.plots.clear();town.districts.clear();
        for(int v=1;v<=3;v++){
            var legacy=book.save(new net.minecraft.nbt.CompoundTag(),null);legacy.putInt("Version",v);
            if(v==1)legacy.getList("Towns",10).getCompound(0).remove("ParcelSize");
            expect(TownBook.load(legacy,null).towns.get(town.seal).stride==(v==1?5:17),"old town layout "+v);
        }
    }
    private static void testWaterReturns(){
        // A return hatch with only one legal slot of capacity one can accept a farm's single
        // empty bucket. A six-source ship batch must fail preflight before any water is consumed.
        var water=net.minecraft.world.item.Items.WATER_BUCKET;
        var buckets=new Works.Design(Map.of(),Map.of(water,6),net.minecraft.world.item.Items.BUCKET);
        var restricted=new net.minecraft.world.SimpleContainer(6){
            @Override public int getMaxStackSize(){return 1;}
            @Override public boolean canPlaceItem(int slot,net.minecraft.world.item.ItemStack stack){return slot==0;}
        };
        var free=new net.minecraft.world.SimpleContainer(6);
        for(int i=0;i<6;i++){
            restricted.setItem(i,new net.minecraft.world.item.ItemStack(water));
            free.setItem(i,new net.minecraft.world.item.ItemStack(water));
        }
        // Flexible timber matching and strict material matching must both return every consumed bucket.
        var single=new Works.Design(Map.of(),Map.of(water,1),net.minecraft.world.item.Items.BUCKET);
        expect(Works.canAfford(restricted,single)&&Works.canAffordExact(restricted,single),"farm bucket preflight");
        expect(!Works.canAfford(restricted,buckets)&&!Works.canAffordExact(restricted,buckets)
            &&Works.canAfford(free,buckets)&&Works.canAffordExact(free,buckets)
            &&Works.stock(restricted,water)==6&&Works.stock(free,water)==6,"bulk bucket preflight");
        var lava=net.minecraft.world.item.Items.LAVA_BUCKET;
        var mixed=new Works.Design(Map.of(),Map.of(water,5,lava,1),net.minecraft.world.item.Items.BUCKET);
        for(var box:List.of(free,restricted))box.setItem(5,new net.minecraft.world.item.ItemStack(lava));
        expect(!Works.canAfford(restricted,mixed)&&!Works.canAffordExact(restricted,mixed)
            &&Works.canAfford(free,mixed)&&Works.canAffordExact(free,mixed)
            &&Works.stock(restricted,water)==5&&Works.stock(restricted,lava)==1,"mixed bucket preflight");
    }

    private static void testDebit(Works.Design plan){
        var box=new net.minecraft.world.SimpleContainer(27);
        int slot=0;
        for(var entry:plan.cost().entrySet()){
            int left=entry.getValue();
            while(left>0){
                int part=Math.min(left,entry.getKey().getDefaultMaxStackSize());
                box.setItem(slot++,new net.minecraft.world.item.ItemStack(entry.getKey(),part));
                left-=part;
            }
        }
        var last=box.removeItem(slot-1,1);
        int before=box.getItem(0).getCount();
        expect(!Works.canAfford(box,plan)&&!Works.trade(box,plan.cost(),null,0)
            &&box.getItem(0).getCount()==before,"partial debit");
        box.addItem(last);
        expect(Works.canAfford(box,plan)&&Works.trade(box,plan.cost(),null,0)&&box.isEmpty(),"exact debit");
        expect(!Works.trade(box,plan.cost(),null,0),"repeat debit");
    }
}
