package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.Zone;
import java.nio.file.*;
import java.util.*;
import java.io.IOException;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.properties.Property;
import com.google.gson.Gson;

/** Output actual design cells under build/, never in the mod. A post-build view can inspect the same geometry. */
final class PlanCatalogue {
    private final Map<String,Integer> palette=new LinkedHashMap<>();
    private final Map<String,List<int[]>> models=new LinkedHashMap<>();
    private void add(String key,int x,int y,int z,String id,Map<String,String> props,int phase){
        String ref=id+"|"+props.getOrDefault("facing","")+"|"+props.getOrDefault("half",props.getOrDefault("type",""));
        int idx=palette.computeIfAbsent(ref,r->palette.size());
        models.computeIfAbsent(key,k->new ArrayList<>()).add(new int[]{x,y,z,idx,phase});
    }
    private <T extends Comparable<T>> String prop(BlockState state,Property<T> p){return p.getName(state.getValue(p));}
    private void regional(){
        for(var r:Architecture.Region.values()){
            for(int index=0;index<5;index++){
                var zone=index==0?Zone.WHARF:index==4?Zone.MILL:Zone.HOME;
                Set<BlockPos> seen=new HashSet<>();
                for(int phase=1;phase<=(index==0?1:3);phase++){
                    var d=Architecture.plan(zone,r.ordinal(),Math.max(0,index-1)%3,phase,0,BlockPos.ZERO);
                    for(var e:d.blocks().entrySet()){
                        var b=e.getKey();if(!seen.add(b))continue;
                        var state=e.getValue();Map<String,String> props=new HashMap<>();
                        for(var property:state.getProperties())props.put(property.getName(),prop(state,property));
                        add(r.ordinal()+"-"+index,b.getX(),b.getY(),b.getZ(),
                            BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(),props,phase);
                    }
                }
            }
        }
    }
    private void schematic(String file,int dx,int dy,int dz)throws IOException{
        var tag=NbtIo.readCompressed(Path.of("profiles/dev4/schematics/"+file+".nbt"),NbtAccounter.create(2097152));
        var states=tag.getList("palette",Tag.TAG_COMPOUND);
        for(Tag raw:tag.getList("blocks",Tag.TAG_COMPOUND)){
            var cell=(CompoundTag)raw;
            var state=states.getCompound(cell.getInt("state"));
            var pos=cell.getList("pos",Tag.TAG_INT);
            var props=state.getCompound("Properties");
            Map<String,String> flat=new HashMap<>();
            for(String k:props.getAllKeys())flat.put(k,props.getString(k));
            add("port",dx+pos.getInt(0),dy+pos.getInt(1),dz+pos.getInt(2),state.getString("Name").split(":")[1],flat,1);
        }
    }
    static void write()throws IOException{
        var data=new PlanCatalogue();
        data.regional();
        data.schematic("beixi_01",9,0,-7);
        data.schematic("harbor_01",-8,-3,-7);
        Path out=Path.of("build/reports/realm/plans.json");
        Files.createDirectories(out.getParent());
        Files.writeString(out,new Gson().toJson(Map.of("models",data.models,"palette",data.palette.keySet())));
    }
}
