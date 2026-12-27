package dev.realm.frontier.city;

import dev.realm.frontier.fleet.YardPlans;
import net.minecraft.resources.ResourceLocation;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;

/** Registry-only export and physical ship wiring audit. No client or server is started. */
public final class FreighterTest {
    private static final Path OUT=Path.of("build/reports/realm/freighters");
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception {
        WharfTest.bootstrap();
        Files.createDirectories(OUT);
        var sample=NbtIo.readCompressed(Path.of("profiles/dev4/schematics/beixi_01.nbt"),NbtAccounter.create(2097152));
        var glue=sample.getList("entities",Tag.TAG_COMPOUND).getCompound(0).getCompound("nbt");
        run("lu_jiang",CoastalFreighter.plan(),59,12,6,12,glue);
        run("han_yue",HeavyFreighter.plan(),100,19,10,18,glue);
        var silk=new LinkedHashMap<>(CoastalFreighter.plan());
        RiverJunk.decorate(silk);
        run("lu_jiang_silk",silk,59,12,6,12,glue);
        var tea=new LinkedHashMap<>(HeavyFreighter.plan());
        OceanTramp.decorate(tea);
        run("han_yue_tea",tea,100,19,10,18,glue);
        terminal(glue);
        for(var ship:List.of("lu_jiang.csv","han_yue.csv")){
            var variant=ship.replace(".csv",ship.startsWith("lu_")?"_silk.csv":"_tea.csv");
            check(Files.mismatch(OUT.resolve("wiring").resolve(ship),OUT.resolve("wiring").resolve(variant))==-1,"variant wiring "+ship);
            var wiring=OUT.resolve("wiring").resolve(ship);
            var packaged=Path.of("src/main/resources/shipping").resolve(ship);
            check(Files.exists(packaged)&&Files.mismatch(wiring,packaged)==-1,"refresh matching freighter wiring "+wiring);
        }
    }
    private static void run(String name,Map<BlockPos,String> plan,int h,int beam,int off,int y,CompoundTag glue)throws Exception{
        var helm=h==100?new BlockPos(0,32,57):new BlockPos(0,16,25);
        var assembler=h==100?new BlockPos(0,16,51):new BlockPos(0,8,0);
        check(plan.get(helm).startsWith("minecraft:lectern")&&plan.get(assembler).startsWith("simulated:physics_assembler"),"bridge "+helm);
        check(plan.putIfAbsent(helm.east(),"minecraft:lever[face=floor,facing=south,powered=false]")==null,"autopilot lever");
        CargoHold.install(plan,h);
        var plant=SteamPlant.install(plan,h,off,y);
        check(plan.size()<128000,"assembly limit");
        var remaining=new HashSet<>(plan.keySet());
        var todo=new ArrayDeque<BlockPos>();
        var first=remaining.iterator().next();remaining.remove(first);todo.add(first);
        while(!todo.isEmpty()){
            var pos=todo.remove();
            for(var dir:Direction.values()){
                var next=pos.relative(dir);
                if(remaining.remove(next))todo.add(next);
            }
        }
        check(remaining.isEmpty(),"disconnected "+remaining.size()+" sample "+remaining.stream().limit(3).toList());
        for(int x:new int[]{-off,off}){
            var main=new BlockPos(x,y,h);
            var side=new BlockPos(Integer.signum(x)*beam,y+1,h-10);
            for(var p:List.of(main,side))check(plan.get(p).startsWith("aeronautics:propeller_bearing"),"missing propeller "+p);
        }
        var cache=new HashMap<String,CompoundTag>();
        var counts=new TreeMap<String,Integer>();
        var supplies=new TreeMap<String,Integer>();
        var charges=new HashMap<String,String>();
        var cells=new TreeMap<BlockPos,CompoundTag>();
        for(var entry:plan.entrySet()){
            var pos=entry.getKey();
            int stern=(h==100?108:65);
            check(pos.getZ()<=stern&&(pos.getZ()<stern-5||pos.getY()<=(h==100?20:14)),
                "refresh BerthPilot stern profile for "+name+" at "+pos);
            var raw=entry.getValue();
            check(Math.abs(pos.getX())<=beam+4&&pos.getZ()>=-h&&pos.getZ()<=h+8&&pos.getY()>=0,"bounds "+pos);
            if(!cache.containsKey(raw))cache.put(raw,parse(raw));
            var state=cache.get(raw);
            var id=state.getString("Name");
            if(!charges.containsKey(raw)){
                if(id.startsWith("minecraft:")){
                    var vanilla=BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),raw,false);
                    charges.put(raw,BuiltInRegistries.ITEM.getKey(YardPlans.material(vanilla.blockState())).toString());
                }else{
                    var alternate=YardPlans.alternateItem(ResourceLocation.parse(id));
                    charges.put(raw,alternate!=null?alternate:id);
                }
            }
            var charge=charges.get(raw);
            if(!charge.equals("minecraft:air"))supplies.merge(charge,1,Integer::sum);
            if(id.equals("minecraft:ladder")||id.equals("minecraft:wall_torch")){
                var facing=Direction.byName(state.getCompound("Properties").getString("facing"));
                check(plan.containsKey(pos.relative(facing.getOpposite())),"backing "+pos);
            }
            if(id.equals("minecraft:lantern")||id.equals("simulated:physics_assembler")||id.equals("simulated:navigation_table")){
                boolean hanging=state.getCompound("Properties").getString("hanging").equals("true");
                check(plan.containsKey(hanging?pos.above():pos.below()),"unsupported "+id+" "+pos);
            }
            counts.merge(id,1,Integer::sum);
            cells.put(pos,id.equals("realmfrontier:engine_telegraph")?state.copy():state);
        }
        check(counts.getOrDefault("simulated:physics_assembler",0)==1&&counts.getOrDefault("simulated:navigation_table",0)==1,"bridge");
        check(counts.getOrDefault("minecraft:barrel",0)==(h==100?288:130),"cargo count");
        if(h==100){
            for(int b=0;b<7;b++)for(int side:new int[]{-1,1})for(int j=-4;j<=4;j++){
                int z=-58+17*b+j;
                for(int yy=4;yy<=5;yy++){
                    check(plan.get(new BlockPos(side*7,yy,z)).startsWith("minecraft:barrel"),"missing rack");
                    check(!plan.containsKey(new BlockPos(side*6,yy,z)),"blocked rack");
                }
                check(plan.containsKey(new BlockPos(side*6,3,z)),"missing walkway");
            }
        }
        check(counts.getOrDefault("create:item_vault",0)==162&&counts.getOrDefault("realmfrontier:cargo_gate",0)==2
            &&counts.getOrDefault("simulated:docking_connector",0)==2,"dual cargo path");
        int base=h==100?14:6;
        for(int side:new int[]{-1,1}){
            var gate=new BlockPos(side*beam,base,-17);
            var out=gate.offset(side,0,0);
            for(int x=0;x<3;x++)for(int dy=1;dy<=3;dy++)for(int z=0;z<9;z++)
                check(plan.get(gate.offset(-x*side,dy,z)).equals("create:item_vault[axis=z,large=true]"),"split ship vault");
            var load=gate.offset(-side,1,9);
            check(plan.get(load.above()).startsWith("minecraft:chest")&&!plan.containsKey(load.above(2))
                &&plan.get(load).startsWith("minecraft:hopper[facing=north"),"cargo intake");
            var dir=side<0?"west":"east";
            check(plan.get(gate).equals("realmfrontier:cargo_gate[facing="+dir+"]")&&plan.get(out).startsWith("simulated:docking_connector[facing="+dir)
                &&!plan.containsKey(out.offset(side,0,0))&&!plan.containsKey(out.offset(2*side,0,0)),"cargo discharge");
            check(plan.get(gate.north().above()).contains("powered=true")&&plan.get(out.north().above()).contains("powered=false"),"unsafe lock");
        }
        walk(cells,h==100?new BlockPos(0,32,58):new BlockPos(0,16,26));
        var file=OUT.resolve(name+".nbt");
        check(counts.getOrDefault("realmfrontier:arcane_heater",0)==8&&counts.getOrDefault("create:steam_engine",0)==16,"boilers");
        check(counts.getOrDefault("create:mechanical_pump",0)==2&&counts.getOrDefault("minecraft:water",0)==6,"feed");
        FreightSchematic.writeShip(cells,glue,file,plant,helm,assembler);
        try(var stream=FreighterTest.class.getResourceAsStream("/shipyard/"+name+".nbt")){
            check(stream!=null&&Arrays.equals(stream.readAllBytes(),Files.readAllBytes(file)),
                "Refresh matching shipyard drawing "+file);
        }
        check(Files.size(file)<=256000,"Create schematic too large "+Files.size(file));
        var rows=new ArrayList<String>();rows.add("block,occupied_cells");
        counts.forEach((id,n)->rows.add(id+","+n));
        Files.write(OUT.resolve(name+".csv"),rows);
        check(supplies.get("minecraft:water_bucket")==6&&!supplies.containsKey("create:powered_shaft")
            &&!supplies.containsKey("simulated:black_symmetric_sail")&&supplies.get("simulated:white_symmetric_sail")
            .equals(counts.get("simulated:black_symmetric_sail")),"technical charges "+name);
        check(supplies.values().stream().mapToInt(n->n).sum()==plan.size()-(h==100?12:0),"bed overcharge "+name);
        var order=new ArrayList<String>();order.add("item,required");
        supplies.forEach((id,n)->order.add(id+","+n));
        Files.write(OUT.resolve(name+".items.csv"),order);
        System.out.println("FREIGHT "+name+" blocks="+plan.size()+" barrels="+counts.get("minecraft:barrel")
            +" connected=true empty=true controls="+plant.controls().size());
    }
    // Coarse walking geometry. This models a two-cell player, ladder shafts and one-block steps,
    // not actual Minecraft collision shapes or a live player's mouse targeting.
    private static void walk(Map<BlockPos,CompoundTag> cells,BlockPos bridge){
        var passable=Set.of("minecraft:ladder","minecraft:lever","minecraft:repeater","simulated:physics_assembler");
        var targets=Set.of("minecraft:chest","minecraft:barrel","minecraft:lectern","simulated:navigation_table",
            "simulated:physics_assembler","minecraft:lever","simulated:red_portable_engine",
            "minecraft:blast_furnace","minecraft:furnace","minecraft:crafting_table",
            "realmfrontier:arcane_heater","create:mechanical_pump","create:rotation_speed_controller","realmfrontier:engine_telegraph");
        var solid=new HashSet<BlockPos>();
        var ladders=new HashSet<BlockPos>();
        var devices=new HashSet<BlockPos>();
        cells.forEach((at,tag)->{
            var type=tag.getString("Name");
            if(!passable.contains(type))solid.add(at);
            if(type.equals("minecraft:ladder"))ladders.add(at);
            if(targets.contains(type))devices.add(at);
        });
        var seen=new HashSet<BlockPos>();var todo=new ArrayDeque<BlockPos>();
        check(!solid.contains(bridge)&&!solid.contains(bridge.above())&&solid.contains(bridge.below()),"bridge floor");
        seen.add(bridge);todo.add(bridge);
        while(!todo.isEmpty()){
            var b=todo.remove();
            for(var dir:Direction.values())for(int dy=-1;dy<=1;dy++){
                boolean climb=dir.getAxis().isVertical();
                if(climb&&(dy!=dir.getStepY()||!ladders.contains(dy<0?b.below():b)))continue;
                var q=climb?b.relative(dir):b.relative(dir).above(dy);
                if(seen.contains(q)||solid.contains(q)||solid.contains(q.above()))continue;
                if(!solid.contains(q.below())&&!ladders.contains(q)&&!ladders.contains(q.below()))continue;
                if(dy>0&&solid.contains(b.above(2))||dy<0&&solid.contains(q.above(2)))continue;
                seen.add(q);todo.add(q);
            }
        }
        for(var q:devices)check(reachable(q,seen,solid),"no route to "+cells.get(q)+" at "+q);
        System.out.println("FREIGHT walking estimate devices="+devices.size()+" reachable="+devices.size());
    }
    private static boolean reachable(BlockPos target,Set<BlockPos> seen,Set<BlockPos> solid){
        var aims=new double[][]{{.5,.5,.5},{.5,.98,.5},{.1,.98,.5},{.9,.98,.5},{.5,.98,.04},{.5,.98,.96},{.5,.3,.5}};
        for(int d=0;d<=4;d++)for(int x=-d;x<=d;x++)for(int z=-d;z<=d;z++){
            if(Math.abs(x)+Math.abs(z)!=d)continue;
            for(int y=-4;y<=2;y++){
                var feet=target.offset(x,y,z);
                if(!seen.contains(feet))continue;
                var eye=feet.getBottomCenter().add(0,1.62,0);
                for(var a:aims){
                    var end=new net.minecraft.world.phys.Vec3(target.getX()+a[0],target.getY()+a[1],target.getZ()+a[2]);
                    if(end.distanceToSqr(eye)>4.5*4.5)continue;
                    for(int i=1;i<=90;i++){
                        var pos=BlockPos.containing(eye.lerp(end,i/90.0));
                        if(pos.equals(target))return true;
                        if(solid.contains(pos))break;
                    }
                }
            }
        }
        return false;
    }
    private static void terminal(CompoundTag sample)throws Exception{
        var plan=FreightTerminal.plan();
        var cells=new TreeMap<BlockPos,CompoundTag>();
        var counts=new TreeMap<String,Integer>();
        for(var e:plan.entrySet()){
            var state=parse(e.getValue());
            cells.put(e.getKey(),state);
            counts.merge(state.getString("Name"),1,Integer::sum);
        }
        var p=BlockPos.ZERO;
        check(plan.get(p).startsWith("simulated:docking_connector[facing=west")&&plan.get(p.above()).contains("powered=false"),"dock");
        check(plan.get(p.below()).startsWith("create:chute[facing=down"),"gravity chute");
        for(int x=0;x<=8;x++)for(int y=-4;y<=-2;y++)for(int z=-1;z<=1;z++)
            check(plan.get(new BlockPos(x,y,z)).equals("create:item_vault[axis=x,large=true]"),"split warehouse");
        for(int side:new int[]{-1,1}){
            var hopper=new BlockPos(8,-5,side);
            check(plan.get(hopper).startsWith("minecraft:hopper[facing=east")&&plan.get(hopper.east()).startsWith("minecraft:barrel"),"pickup");
            check(plan.get(hopper.offset(0,1,side)).startsWith("minecraft:lever"),"pickup lock");
        }
        walk(cells,new BlockPos(19,-3,0));
        FleetSchematic.write(cells,sample,OUT.resolve("freight_terminal.nbt"),8L*1024*1024,Map.of(),new ListTag());
        var rows=new ArrayList<String>();rows.add("block,occupied_cells");
        counts.forEach((id,n)->rows.add(id+","+n));
        Files.write(OUT.resolve("freight_terminal.csv"),rows);
    }
    private static CompoundTag parse(String text)throws Exception{
        if(text.startsWith("minecraft:")){
            var result=BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),text,false);
            return NbtUtils.writeBlockState(result.blockState());
        }
        var tag=new CompoundTag();int i=text.indexOf('[');
        tag.putString("Name",text.substring(0,i));
        var props=new CompoundTag();
        for(String pair:text.substring(i+1,text.length()-1).split(",")){
            var kv=pair.split("=");props.putString(kv[0],kv[1]);
        }
        if(Set.of("create:shaft","create:powered_shaft","create:cogwheel","create:large_cogwheel","create:fluid_pipe","create:mechanical_pump")
            .contains(tag.getString("Name")))props.putString("waterlogged","false");
        tag.put("Properties",props);return tag;
    }
}
