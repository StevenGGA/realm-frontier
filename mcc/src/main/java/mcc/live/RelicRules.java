package mcc.live;

import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Immutable after loading. No live player, world or registry references. */
final class RelicRules {
    record Item(String label, String name, String slot, String set, Map<String,Double> fx, String text, String how, String route) {}
    record Tier(int n, Map<String,Double> fx, String text) {}
    record Family(String name, List<Tier> tiers, List<String> members) {}
    record Sheet(Map<String,Item> items, Map<String,Family> sets, Map<String,Double> caps, Map<String,String> slots) {}
    record Worn(Map<String,Double> effects, Map<String,Integer> counts, List<String> pieces) {
        double v(String key) {return effects.getOrDefault(key,0d);}
        double attack(boolean ranged, float hpRatio, boolean armoured, boolean burning, boolean wet, boolean danger, boolean far) {
            double pct=v(ranged?"shot":"hit");
            if(hpRatio>=.9f)pct+=v("open");
            if(hpRatio<=.30f)pct+=v("execute");
            if(armoured)pct+=v("heavy");
            if(burning)pct+=v("burn");
            if(wet)pct+=v("wet");
            if(danger)pct+=v("danger");
            if(far)pct+=v("far");
            return Math.min(35,pct)*.01;
        }
    }
    static <T> T load(String file,Class<T> type){
        try(var r=new InputStreamReader(Objects.requireNonNull(RelicRules.class.getResourceAsStream("/mccdata/"+file+".json"),file),StandardCharsets.UTF_8)){
            return new Gson().fromJson(r,type);
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    static final Sheet DATA=load("relics",Sheet.class);
    static final class Kit {
        private final LinkedHashSet<String> ids=new LinkedHashSet<>();
        void add(String id,String where) {
            Item x=DATA.items.get(id);
            if(x==null)return;
            boolean held=where.equals("main")||where.equals("off");
            if(switch(x.slot){
                case "focus" -> held||where.equals("wear");
                case "hand" -> held;
                case "ammo" -> where.equals("off")||where.equals("ammo");
                default -> x.slot.equals(where);
            }) ids.add(id);
        }
        private static void sum(Map<String,Double> out,Map<String,Double> fx){
            fx.forEach((k,v)->out.merge(k,v,Double::sum));
        }
        Worn resolve(){
            var fx=new LinkedHashMap<String,Double>();
            var counts=new LinkedHashMap<String,Integer>();
            for(String id:ids){
                Item i=DATA.items.get(id);
                sum(fx,i.fx);
                if(i.set!=null)counts.merge(i.set,1,Integer::sum);
            }
            counts.forEach((id,n)->{
                for(Tier t:DATA.sets.get(id).tiers)if(n>=t.n)sum(fx,t.fx);
            });
            fx.replaceAll((k,v)->Math.min(v,DATA.caps.get(k)));
            return new Worn(Collections.unmodifiableMap(fx),Collections.unmodifiableMap(counts),List.copyOf(ids));
        }
    }
    record Draw(String id, int weight) {}
    record Pool(List<Draw> entries, int total) {
        String pick(int roll) {
            if(roll<0||roll>=total)throw new IllegalArgumentException("loot roll");
            for(Draw e:entries)if((roll-=e.weight)<0)return e.id;
            throw new IllegalStateException("Inconsistent expedition pool");
        }
    }
    record Route(String pool,double chance){}
    record Loot(Map<String,Route> tables,Map<String,Pool> pools){}
    static final class Chests {
        static final Loot DATA=load("expeditions",Loot.class);
    }
}
