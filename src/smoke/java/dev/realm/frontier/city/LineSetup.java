package dev.realm.frontier.city;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

/** Only configures real dispatch desks. No item insertion, capacity override, tick or delivery. */
public final class LineSetup {
    private LineSetup(){}
    private record Stop(Plant kind,int dest,Item product){}
    private static final Map<Integer,Stop> LINE=Map.of(
        6,new Stop(Plant.QUARRY,8,Items.COBBLESTONE),
        8,new Stop(Plant.MILL,3,Items.GRAVEL),
        3,new Stop(Plant.WASH,1,Items.IRON_NUGGET),
        1,new Stop(Plant.PACK,PlantLogistics.AUTO,Items.AIR),
        13,new Stop(Plant.POWER,PlantLogistics.HOLD,Items.AIR));

    public static void configure(ServerLevel w,TownBook.Town t){
        if(!w.getServer().isSameThread()||w!=w.getServer().overworld()||Works.depot(w,t)==null
                ||!Boolean.getBoolean("realm.valley")||!w.getServer().isSingleplayer()||w.getServer().isPublished())
            throw new IllegalStateException("No active test town");
        BuildProof.isolated(Objects.requireNonNull(w.getServer().getPlayerList().getPlayer(t.owner)));
        for(var e:LINE.entrySet()){
            var plot=t.plots.get(e.getKey());
            var stop=e.getValue();
            if(plot==null||plot.plant!=stop.kind||plot.pending()||plot.stage!=3||t.claim(e.getKey()+1)!=e.getKey())
                throw new IllegalStateException("Expected finished "+stop.kind+" at "+e.getKey());
            if(stop.dest>=0&&!LINE.get(stop.dest).kind.accepts(stop.product))
                throw new IllegalStateException("Incompatible line at "+e.getKey());
        }
        // Validate every endpoint before committing any settings.
        var edits=new LinkedHashMap<BarrelBlockEntity,PlantLogistics.Policy>();
        for(var entry:t.plots.entrySet()){
            int tile=entry.getKey();
            if(entry.getValue().plant==null||entry.getValue().pending())continue;
            var out=PlantLogistics.barrel(w,t,PlantMachines.output(t,tile));
            if(out==null)throw new IllegalStateException("Missing dispatch barrel at "+tile);
            var r=new PlantLogistics.Policy();
            var stop=LINE.get(tile);
            if(stop==null)throw new IllegalStateException("Unexpected workshop "+tile);
            r.target=stop.dest;
            if(stop.dest>=0){
                r.only(stop.product);
                r.othersToTown=true;
            }
            edits.put(out,r);
        }
        edits.forEach((box,policy)->policy.store(box));
    }
}
