package dev.realm.frontier.city;

import dev.realm.frontier.fleet.Hulls;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Offline Create structures. Only vanilla registries exist here, so simulated states are encoded explicitly. */
public final class FleetSchematic {
    private static final String ASSEMBLER = "simulated:physics_assembler", NAV = "simulated:navigation_table";
    private static final Path OUTPUT = Path.of("build/reports/realm/ships");
    private FleetSchematic() {}

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void verify() throws Exception {
        var template = NbtIo.readCompressed(Path.of("profiles/dev4/schematics/beixi_01.nbt"), NbtAccounter.create(2097152));
        var entities = template.getList("entities", Tag.TAG_COMPOUND);
        var glue = entities.getCompound(0).getCompound("nbt");
        check(entities.size() == 1 && glue.getString("id").equals("create:super_glue")
            && glue.getList("From", Tag.TAG_DOUBLE).size() == 3 && glue.getList("To", Tag.TAG_DOUBLE).size() == 3,
            "unexpected glue reference");
        Files.createDirectories(OUTPUT);
        Set<String> files = new HashSet<>();
        for (var ship : Hulls.all()) {
            check(ship.id().matches("[a-z_]+") && files.add(ship.id()), "invalid design id");
            export(ship, glue);
        }
        check(files.equals(Set.of("lu_ying","chi_yan","chao_sheng")), "fleet catalogue");
    }

    static ListTag ints(BlockPos p) {
        var result = new ListTag();
        for (int value : new int[]{p.getX(),p.getY(),p.getZ()}) result.add(IntTag.valueOf(value));
        return result;
    }

    static ListTag doubles(double x,double y,double z) {
        var result = new ListTag();
        for (double value : new double[]{x,y,z}) result.add(DoubleTag.valueOf(value));
        return result;
    }

    static CompoundTag glueBox(CompoundTag sample, BlockPos span) {
        // Keep the glue's relative bounding box format. Never include the source world UUID or coordinates.
        double x = span.getX()/2.0, z = span.getZ()/2.0;
        var data = new CompoundTag();
        data.putString("id", sample.getString("id"));
        data.put("Motion", doubles(0,0,0));
        data.put("Rotation", sample.getList("Rotation",Tag.TAG_FLOAT).copy());
        data.put("Pos", doubles(x,0,z));
        data.put("From", doubles(-x,0,-z));
        data.put("To", doubles(x,span.getY(),z));
        var entity = new CompoundTag();
        entity.put("pos", doubles(x,0,z));
        entity.put("blockPos", ints(BlockPos.containing(x,0,z)));
        entity.put("nbt", data);
        return entity;
    }

    private static CompoundTag device(String id) {
        var result = new CompoundTag();
        result.putString("Name", id);
        var props = new CompoundTag();
        props.putString("facing", id.equals(ASSEMBLER) ? "north" : "up");
        if (id.equals(ASSEMBLER)) props.putString("face","floor");
        result.put("Properties", props);
        return result;
    }

    private static CompoundTag emptyData(String id) {
        var tag = new CompoundTag();
        tag.putString("id", id);
        switch (id) {
            case ASSEMBLER -> tag.putBoolean("IsPrimary",false);
            case NAV -> tag.put("CurrentStack",new CompoundTag());
            case "minecraft:barrel", "minecraft:furnace", "minecraft:smoker", "minecraft:blast_furnace" -> tag.put("Items",new ListTag());
            case "minecraft:lectern" -> tag.putInt("Page",0);
            default -> { return null; }
        }
        return tag;
    }

    private static void export(Hulls.Design ship, CompoundTag sample) throws Exception {
        var cells = new LinkedHashMap<BlockPos,CompoundTag>();
        ship.blocks().forEach((pos,state) -> cells.put(pos,NbtUtils.writeBlockState(state)));
        check(cells.put(ship.assembler(),device(ASSEMBLER)) == null, "occupied assembly socket");
        if (!ship.id().equals("lu_ying")) {
            var station = ship.helm().east(2);
            check(ship.blocks().get(station).is(Blocks.CARTOGRAPHY_TABLE), "navigation socket");
            cells.put(station,device(NAV));
        }
        write(cells,sample,OUTPUT.resolve(ship.id()+".nbt"),8388608);
        var counts=new TreeMap<String,Integer>();
        cells.values().forEach(tag->counts.merge(tag.getString("Name"),1,Integer::sum));
        var rows=new ArrayList<String>();rows.add("block,occupied_cells");
        counts.forEach((id,n)->rows.add(id+","+n));
        Files.write(OUTPUT.resolve(ship.id()+".csv"),rows);
    }

    static void write(Map<BlockPos,CompoundTag> cells, CompoundTag sample, Path out, long budget) throws Exception {
        write(cells,sample,out,budget,Map.of(),null);
    }
    static void write(Map<BlockPos,CompoundTag> cells,CompoundTag sample,Path out,long budget,
                      Map<BlockPos,CompoundTag> devices,ListTag customGlue)throws Exception{
        var bounds = BoundingBox.encapsulatingPositions(cells.keySet()).orElseThrow();
        var origin = new BlockPos(bounds.minX(),bounds.minY(),bounds.minZ());
        var span = new BlockPos(bounds.getXSpan(),bounds.getYSpan(),bounds.getZSpan());
        var indices = new LinkedHashMap<CompoundTag,Integer>();
        var blocks = new ListTag();
        var palette = new ListTag();
        var entities = new ListTag();
        if(customGlue!=null)entities=customGlue;
        else if(span.getZ()>128){
            // Section queries can miss a single glue entity whose centre is far from the assembler.
            // Overlap adjacent boxes by one block so every neighbour pair shares at least one entity.
            for(int z=0;z<span.getZ()-1;z+=24)for(int y=0;y<span.getY()-1;y+=24){
                var size=new BlockPos(span.getX(),Math.min(25,span.getY()-y),Math.min(25,span.getZ()-z));
                var entity=glueBox(sample,size);
                double cx=size.getX()/2.0,cz=size.getZ()/2.0+z;
                entity.put("pos",doubles(cx,y,cz));
                entity.put("blockPos",ints(BlockPos.containing(cx,y,cz)));
                entity.getCompound("nbt").put("Pos",doubles(cx,y,cz));
                entities.add(entity);
            }
        }else entities.add(glueBox(sample,span));
        for (var entry : cells.entrySet()) {
            var cell = new CompoundTag();
            var state = entry.getValue();
            cell.put("pos",ints(entry.getKey().subtract(origin)));
            cell.putInt("state",indices.computeIfAbsent(state, k -> indices.size()));
            var data = devices.getOrDefault(entry.getKey(),emptyData(state.getString("Name")));
            if (data != null) cell.put("nbt",data);
            blocks.add(cell);
        }
        indices.keySet().forEach(palette::add);
        var root = new CompoundTag();
        root.put("size",ints(span));
        root.put("blocks",blocks);
        root.put("palette",palette);
        root.put("entities",entities);
        NbtUtils.addCurrentDataVersion(root);
        NbtIo.writeCompressed(root,out);
        var loaded = NbtIo.readCompressed(out,NbtAccounter.create(budget));
        check(loaded.equals(root), "nbt round trip " + out.getFileName());
        audit(loaded,cells,origin,span,devices,customGlue);
        System.out.println("FleetSchematic OK " + out.getFileName() + " " + span.toShortString() + " blocks=" + cells.size()
            + " states=" + indices.size() + " bytes=" + Files.size(out));
    }

    private static void audit(CompoundTag root,Map<BlockPos,CompoundTag> expected,BlockPos origin,BlockPos size,Map<BlockPos,CompoundTag> devices,ListTag customGlue) {
        var palette = root.getList("palette",Tag.TAG_COMPOUND);
        Set<BlockPos> seen = new HashSet<>();
        for (Tag row : root.getList("blocks",Tag.TAG_COMPOUND)) {
            var cell = (CompoundTag)row;
            var xyz = cell.getList("pos",Tag.TAG_INT);
            var pos = new BlockPos(xyz.getInt(0),xyz.getInt(1),xyz.getInt(2)).offset(origin);
            var state = palette.getCompound(cell.getInt("state"));
            check(seen.add(pos) && state.equals(expected.get(pos)), "geometry at " + pos);
            check(Objects.equals(cell.get("nbt"),devices.getOrDefault(pos,emptyData(state.getString("Name")))), "unexpected contents at " + pos);
        }
        check(seen.equals(expected.keySet()), "missing hull blocks");
        var boxes=root.getList("entities",Tag.TAG_COMPOUND);
        if(customGlue!=null){check(boxes.equals(customGlue),"custom glue mismatch");return;}
        var span=ints(size);
        Set<BlockPos> covered=new HashSet<>();
        for(int j=0;j<boxes.size();j++){
            var entity=boxes.getCompound(j);
            var nbt=entity.getCompound("nbt");
            var axis=entity.getList("pos",Tag.TAG_DOUBLE);
            var lo=new int[3];var hi=new int[3];
            for(int i=0;i<3;i++){
                lo[i]=(int)(axis.getDouble(i)+nbt.getList("From",Tag.TAG_DOUBLE).getDouble(i));
                hi[i]=(int)(axis.getDouble(i)+nbt.getList("To",Tag.TAG_DOUBLE).getDouble(i));
                check(lo[i]>=0&&hi[i]<=span.getInt(i)&&lo[i]<hi[i],"invalid glue bounds");
            }
            check(lo[0]==0&&hi[0]==size.getX(),"glue beam");
            for(int y=lo[1];y<Math.max(hi[1]-1,1);y++)
                for(int z=lo[2];z<Math.max(hi[2]-1,1);z++)covered.add(new BlockPos(0,y,z));
        }
        check(covered.size()==Math.max(1,size.getY()-1)*Math.max(1,size.getZ()-1),"glue adjacency coverage");
    }
}
