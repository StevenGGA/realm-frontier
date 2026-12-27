package dev.realm.frontier;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

/** Build-time inventory and docking guide audit. Uses only project schematics and checked-in rig data. */
public final class HarborManualTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void audit(HarborManual.Plan plan, int total, int slabs, int barrels, int glue) throws Exception {
        var source = Path.of("profiles/dev4/schematics", plan.file());
        var root = NbtIo.readCompressed(source, NbtAccounter.create(4L * 1024 * 1024));
        var blocks = root.getList("blocks", Tag.TAG_COMPOUND);
        var palette = root.getList("palette", Tag.TAG_COMPOUND);
        var entities = root.getList("entities", Tag.TAG_COMPOUND);
        Map<String,Integer> actual = new HashMap<>(), expected = new HashMap<>();
        for (int i = 0; i < blocks.size(); i++) {
            var block = blocks.getCompound(i);
            var state = palette.getCompound(block.getInt("state"));
            var id = state.getString("Name");
            actual.merge(id, 1, Integer::sum);
            if (id.endsWith("_slab"))
                check(!"double".equals(state.getCompound("Properties").getString("type")), "double slab " + id);
            if (id.equals("minecraft:barrel")) {
                var tag = block.getCompound("nbt");
                check(tag.getList("Items", Tag.TAG_COMPOUND).isEmpty() && !tag.contains("LootTable"), "loaded barrel");
            }
        }
        check(entities.size() == glue, "extra entity");
        if (glue != 0) check("create:super_glue".equals(entities.getCompound(0).getCompound("nbt").getString("id")), "missing glue");
        for (var part : plan.parts()) {
            check(expected.put(part.id(), part.quantity()) == null, "duplicate " + part.id());
            check(part.missing(0) == part.quantity() && part.missing(part.quantity() - 1) == 1
                && part.missing(part.quantity()) == 0 && part.missing(300) == 0, "stock " + part.id());
        }
        check(expected.equals(actual), "materials diverged from " + plan.file() + " " + actual);
        check(plan.slabs() == slabs && plan.barrels() == barrels && plan.blocks() == total, "summary " + plan.name());
        check(3 + expected.size() <= Panel.MAX, "folio overflows");
    }

    private static void docking() throws Exception {
        for(int bits=0;bits<32;bits++){
            boolean power=(bits&1)!=0,retracted=(bits&2)!=0,paired=(bits&4)!=0;
            boolean local=(bits&8)!=0,remote=(bits&16)!=0;
            var state=HarborManual.coupling(power,retracted,paired,local,remote);
            check((state==HarborManual.Coupling.LOCKED)==(power&&paired&&local&&remote),"false double lock "+bits);
            check((state==HarborManual.Coupling.RETRACTED)==(!power&&retracted&&!paired&&!local),"unsafe departure "+bits);
        }
        check(HarborManual.coupling(true,false,true,true,false)==HarborManual.Coupling.PAIRED,"unconfirmed peer");
        check(HarborManual.coupling(true,false,false,false,false)==HarborManual.Coupling.SEARCHING,"waiting for shore");
        check(HarborManual.coupling(false,false,false,false,false)==HarborManual.Coupling.RELEASING,"partial retraction");
        check(HarborManual.DECKS.size()==2,"missing ship sizes");
        for(var d:HarborManual.DECKS){
            var lines=Files.readAllLines(Path.of("src/main/resources/shipping",d.drawing()+".csv"));
            var bounds=lines.getFirst().split(",");
            check(Integer.parseInt(bounds[0])==d.centreX(),"lateral origin "+d.drawing());
            for(int side:new int[]{-1,1})
                check(lines.contains("dock,"+(side*d.outlet())+","+d.y()+",-17"),"wrong native port "+d.drawing());
            boolean large=d.drawing().equals("han_yue");
            var text=d.positions();
            check(text.contains(large?"甲板箱 (5 / 41, 16, 92)":"甲板箱 (4 / 26, 8, 51)"),"intake");
            check(text.contains(large?"红杆 (4 / 42, 15, 82)":"红杆 (3 / 27, 7, 41)"),"lock lever");
            check(text.contains(large?"青杆 (3 / 43, 15, 82)":"青杆 (2 / 28, 7, 41)"),"docking lever");
            check(text.contains(large?"对接器 (3 / 43, 14, 83)":"对接器 (2 / 28, 6, 42)"),"connector");
            check(text.contains(large?"卸货闸 (4 / 42, 14, 83)":"卸货闸 (3 / 27, 6, 42)"),"gate");
        }
    }

    private static void soundings(){
        var base=new BlockPos(-11,63,4);
        var centre=base.getCenter();
        for(var out:new Direction[]{Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST}){
            var tip=centre.add(Vec3.atLowerCornerOf(out.getNormal()).scale(1.5));
            var target=base.relative(out,3);
            var seen=new HashSet<BlockPos>();
            var reading=HarborManual.measure(centre,tip,true,at->{
                check(seen.add(at),"duplicate probe");
                // Multiple identical quay heads. Always select the closest *tip*.
                return out.getOpposite();
            });
            check(seen.size()==27,"probe budget");
            for(int depth=2;depth<=4;depth++)for(int cross=-1;cross<=1;cross++)for(int dy=-1;dy<=1;dy++)
                check(seen.contains(base.relative(out,depth).relative(out.getClockWise(),cross).above(dy)),"outside corridor");
            check(reading.out()==out&&reading.angle()==0&&reading.tip().equals(tip),"world axis "+out);
            check(target.equals(reading.suggested())&&target.equals(reading.shore())&&reading.delta().length()==0,"aligned "+out);
            check(!reading.details().contains("两端已锁稳"),"inferred lock from geometry");
            var absent=HarborManual.measure(centre,tip,true,at->at.equals(target)?out:null);
            check(absent.shore()==null&&absent.delta()==null&&absent.suggested().equals(target),"wrong-facing or unloaded quay");
            check(absent.details().contains(target.toShortString()),"missing installation hint");
            var land=HarborManual.measure(centre,tip,false,at->{throw new AssertionError("scanned from land");});
            check(land.shore()==null&&!land.afloat(),"shore should report only its own tip");
        }
        var vertical=HarborManual.measure(centre,centre.add(0,1.5,0),true,at->{throw new AssertionError("vertical scan");});
        check(vertical.out()==Direction.UP&&vertical.shore()==null,"vertical head");
        var target=base.east(3).south();
        var drift=centre.add(0,0,.22);
        var miss=HarborManual.measure(drift,drift.add(1.5,0,0),true,at->at.equals(target)?Direction.WEST:null);
        check(Math.abs(miss.delta().z-.78)<1e-8&&miss.details().contains("0.780"),"longitudinal miss");
        check(miss.suggested().equals(base.east(3))&&!miss.suggested().equals(miss.shore()),"actual vs ideal");
        var skew=centre.add(.2,.25,.22);
        var offset=HarborManual.measure(skew,skew.add(1.5,0,0),true,at->at.equals(target)?Direction.WEST:null);
        check(offset.delta().distanceTo(new Vec3(-.2,-.25,.78))<1e-8,"shore minus ship XYZ");
        var rolled=HarborManual.measure(centre,centre.add(Math.sqrt(3)*.75,.75,0),true,at->Direction.WEST);
        check(Math.abs(rolled.angle()-30)<1e-8&&rolled.suggested().equals(base.east(3).above())
            &&rolled.suggested().equals(rolled.shore()),"tilted world tip");
    }

    public static void main(String[] args) throws Exception {
        audit(HarborManual.SHIP, 134, 9, 2, 1);
        audit(HarborManual.STORE, 815, 11, 12, 0);
        docking();
        soundings();
        System.out.println("HarborManualTest OK 2 schematics, 949 blocks, 2 cargo layouts, 32 docking states and berth geometry");
    }
}
