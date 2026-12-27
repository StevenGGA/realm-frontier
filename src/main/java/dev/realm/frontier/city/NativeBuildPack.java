package dev.realm.frontier.city;

import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintUtil;
import com.ldtteam.structurize.storage.StructurePacks;
import dev.realm.frontier.Frontier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;

/** Same on-disk root scanned by Structurize's ServerStructurePackLoader and the integrated client.
 *  No global pack selection changes. An issued file is immutable, including on cancel/reissue. */
final class NativeBuildPack {
    static final String PACK="realmfrontier_native";
    private static final String MANIFEST="""
        {"name":"realmfrontier_native","icon":"","authors":["Realm Frontier"],
         "desc":"领地规划 · 原生建筑工图纸","version":1,"pack-format":1,"mods":["structurize","minecolonies","realmfrontier"]}
        """;
    private NativeBuildPack(){}

    private static Path root(ServerLevel w){
        return w.getServer().getServerDirectory().toAbsolutePath().normalize().resolve("blueprints").resolve(PACK);
    }

    private static void prepare(Path root) throws IOException {
        if(!StructurePacks.waitUntilFinishedLoading())throw new IOException("Structurize loading interrupted");
        var pack=StructurePacks.getStructurePack(PACK);
        if(pack!=null && (!root.equals(pack.getPath().toAbsolutePath().normalize()) || pack.isDisabled()))
            throw new IOException("Conflicting or disabled structure pack: "+PACK);
        if(Files.isSymbolicLink(root)||Files.isSymbolicLink(root.resolve("district")))
            throw new IOException("Refusing redirected district pack");
        Path manifest=root.resolve("pack.json");
        if(Files.notExists(root)){
            Files.createDirectories(root);
            Files.writeString(manifest,MANIFEST,StandardOpenOption.CREATE_NEW);
        }
        if(Files.isSymbolicLink(manifest)||Files.size(manifest)>4096||!MANIFEST.equals(Files.readString(manifest).replace("\"icon.png\"","\"\"")))
            throw new IOException("Unexpected realmfrontier_native/pack.json");
        Files.createDirectories(root.resolve("district"));
        if(pack==null){
            StructurePacks.discoverPackAtPath(root,false,List.of("structurize","minecolonies",Frontier.ID),false,Frontier.ID);
            pack=StructurePacks.getStructurePack(PACK);
            if(pack==null||pack.isDisabled()||!root.equals(pack.getPath().toAbsolutePath().normalize()))
                throw new IOException("Unable to register district pack");
        }
    }

    record Drawing(String path, BlockPos anchor, Blueprint blueprint){}

    static String prefix(int colonyId,BlockPos origin) {
        return "district/c"+colonyId+"-"+Long.toUnsignedString(origin.asLong(),16)+"-";
    }

    static Drawing publish(ServerLevel w,int colonyId,String id,NativeBuildPlot plot) throws IOException {
        Path root=root(w);
        prepare(root);
        var lo=plot.min();
        var hi=plot.max();
        // The 4-argument constructor starts with Structurize blockSubstitution at palette index 0.
        // MineColonies' BuildingStructureHandler uses fancyPlacement, so sparse holes cost nothing
        // and preserve the world. Only explicitly validated upgrade removals are written as AIR.
        var bp=new Blueprint((short)(1+hi.getX()-lo.getX()),(short)(1+hi.getY()-lo.getY()),
            (short)(1+hi.getZ()-lo.getZ()),w.registryAccess());
        bp.setName(id);
        bp.setArchitects(new String[]{"Realm Frontier"});
        for(var cell:plot.blocks().entrySet())
            bp.addBlockState(cell.getKey().subtract(lo),cell.getValue());
        String clear=plot.blocks().values().stream().anyMatch(s->s.isAir())
                ?"clear-"+Long.toUnsignedString(lo.asLong(),16)+"-":"";
        String path=prefix(colonyId,plot.origin())+id.toLowerCase(Locale.ROOT)+"-"+clear+UUID.randomUUID()+".blueprint";
        Path target=root.resolve(path);
        Path temp=Files.createTempFile(target.getParent(),"drawing-",".tmp");
        try{
            // BlueprintUtil.writeToStream swallows IO errors. Use its real NBT codec directly.
            try(var out=Files.newOutputStream(temp)){
                NbtIo.writeCompressed(BlueprintUtil.writeBlueprintToNBT(bp),out);
            }
            Files.move(temp,target);
        }finally{
            Files.deleteIfExists(temp);
        }
        // The native work manager reloads the file by *pack name and relative path* even when the
        // order already holds a blueprint. Verify that exact route before it touches the work queue.
        var saved=StructurePacks.getBlueprint(PACK,path,w.registryAccess());
        if(saved==null||saved.getSizeX()!=bp.getSizeX()||saved.getSizeY()!=bp.getSizeY()
                ||saved.getSizeZ()!=bp.getSizeZ())throw new IOException("Blueprint round trip failed: "+path);
        var palette=saved.getPalette();
        var cells=saved.getStructure();
        for(var cell:plot.blocks().entrySet()){
            var d=cell.getKey().subtract(lo);
            if(!cell.getValue().equals(palette[cells[d.getY()][d.getZ()][d.getX()]]))
                throw new IOException("Block mismatch after blueprint reload: "+cell.getKey());
        }
        return new Drawing(path,lo.offset(saved.getPrimaryBlockOffset()),saved);
    }

    // A canceled upgrade can have all new blocks present yet leave the old roof in place.
    // Only upgrades that requested removals need another disk read at inspection time.
    static boolean cleared(ServerLevel w,String path){
        int marker=path.indexOf("-clear-");
        if(marker<0)return true;
        if(!path.matches("district/c[0-9]+-[a-f0-9]+-[a-z0-9_]+-clear-[a-f0-9]{1,16}-[a-f0-9-]{36}\\.blueprint"))
            return false;
        var pack=StructurePacks.getStructurePack(PACK);
        if(pack==null||!root(w).equals(pack.getPath().toAbsolutePath().normalize()))return false;
        var lo=BlockPos.of(Long.parseUnsignedLong(path.substring(marker+7,path.indexOf('-',marker+7)),16));
        var saved=StructurePacks.getBlueprint(PACK,path,w.registryAccess());
        if(saved==null)return false;
        var palette=saved.getPalette();
        var cells=saved.getStructure();
        for(int y=0;y<saved.getSizeY();y++)for(int z=0;z<saved.getSizeZ();z++)for(int x=0;x<saved.getSizeX();x++){
            if(!palette[cells[y][z][x]].isAir())continue;
            var pos=lo.offset(x,y,z);
            if(!w.hasChunkAt(pos)||!Works.clear(w.getBlockState(pos)))return false;
        }
        return true;
    }
}
