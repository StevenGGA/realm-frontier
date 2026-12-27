package dev.realm.frontier.city;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.realm.frontier.city.Quarry.Region;
import dev.realm.frontier.city.Quarry.Rock;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipFile;

/** Exhaust the 100 distinct rolls, then check that early metal and tube inputs precede crushing wheels. */
public final class QuarryTest {
    private static int checks;
    private static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
        ++checks;
    }

    public static void main(String[] args) throws Exception {
        check(Quarry.vanilla("river")==Region.RIVER && Quarry.vanilla("frozen_river")==Region.RIVER
            && Quarry.vanilla("frozen_peaks")==Region.MOUNTAIN && Quarry.vanilla("desert")==Region.DESERT
            && Quarry.vanilla("deep_dark")==Region.CAVE && Quarry.vanilla("custom")==null, "biome classification");
        check(Quarry.seam(0,-1,0)==Quarry.seam(0,-256,0) && Quarry.seam(0,-1,0)!=Quarry.seam(0,0,0),
            "negative cell boundary");
        for (long seed : new long[]{0,-12345,Long.MIN_VALUE,Long.MAX_VALUE}) {
            var seams = EnumSet.noneOf(Rock.class);
            for (int band=-2; band<=1; ++band) seams.add(Quarry.seam(seed,band*256,-1839));
            check(seams.equals(EnumSet.of(Rock.CRIMSITE,Rock.VERIDIUM,Rock.ASURINE,Rock.OCHRUM)),"all secondary seams");
            for (Rock seam : seams) {
                Set<String> profiles = new HashSet<>();
                for (Region region : Region.values()) {
                    int[] counts = new int[Rock.values().length];
                    for (int i=0; i<100; ++i) ++counts[Quarry.pick(region,seam,i).ordinal()];
                    check(profiles.add(Arrays.toString(counts)), "distinct biome profiles " + region);
                    for (Rock stone : Rock.values()) {
                        int count=counts[stone.ordinal()];
                        check(count == Quarry.weight(region,seam,stone) && count >= 2, "chart disagrees " + region + stone);
                    }
                    check(counts[Rock.COBBLE.ordinal()]==40 && counts[Rock.ANDESITE.ordinal()]>=8, "common stone floor");
                    check(counts[region.main.ordinal()] >= region.main.base+16, "biome dominates seam");
                }
            }
        }
        for (int bad : new int[]{-1,100}) {
            try { Quarry.pick(Region.PLAIN,Rock.CRIMSITE,bad); throw new AssertionError("out of range roll"); }
            catch (IllegalArgumentException expected) { ++checks; }
        }
        ingredients();
        System.out.println("QuarryTest passed " + checks + " checks.");
    }

    private static JsonObject recipe(String id) throws Exception {
        return JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/realmfrontier/recipe/industry",id+".json")))
            .getAsJsonObject();
    }

    private static void ingredients() throws Exception {
        Set<String> pool = new HashSet<>();
        for (Rock rock : Rock.values()) pool.add(rock.id);
        for (var pair : Map.of("iron",Rock.CRIMSITE,"copper",Rock.VERIDIUM,"zinc",Rock.ASURINE,"quartz",Rock.DIORITE).entrySet()) {
            var r = recipe("rough_"+pair.getKey());
            var key = r.getAsJsonObject("key");
            var out = r.getAsJsonObject("result");
            String expected = pair.getKey().equals("quartz") ? "minecraft:quartz" : "create:crushed_raw_"+pair.getKey();
            check(r.get("type").getAsString().equals("minecraft:crafting_shaped")
                && r.getAsJsonArray("pattern").toString().equals("[\"SSS\",\"SCS\",\"SSS\"]")
                && key.getAsJsonObject("C").get("item").getAsString().equals(Rock.COBBLE.id)
                && key.getAsJsonObject("S").get("item").getAsString().equals(pair.getValue().id)
                && out.get("id").getAsString().equals(expected) && out.get("count").getAsInt()==1,"hand panning "+pair.getKey());
            pool.add(expected);
        }
        // No need to bootstrap the game. Resolve native recipes from the installed Create jar when present.
        Path jar = Path.of("game-lineage/mods/create-1.21.1-6.0.10.jar");
        if (Files.exists(jar)) {
            try (var create = new ZipFile(jar.toFile())) {
                for (String metal : List.of("iron","copper","zinc")) {
                    var r = nativeRecipe(create,"smelting/"+metal+"_ingot_from_crushed");
                    check(pool.contains(r.getAsJsonObject("ingredient").get("item").getAsString()),"smelting "+metal);
                    pool.add(r.getAsJsonObject("result").get("id").getAsString());
                }
                for (String id : List.of("milling/cobblestone","milling/gravel","milling/granite","splashing/red_sand")) {
                    var r = nativeRecipe(create,id);
                    check(pool.contains(r.getAsJsonArray("ingredients").get(0).getAsJsonObject().get("item").getAsString()),"mill "+id);
                    pool.add(r.getAsJsonArray("results").get(0).getAsJsonObject().get("id").getAsString());
                }
            }
        } else {
            System.out.println("QuarryTest: no local Create JAR; testing recipe graph against 6.0.10 outputs only.");
            pool.addAll(List.of("minecraft:iron_ingot","minecraft:copper_ingot","create:zinc_ingot",
                "minecraft:gravel","minecraft:flint","minecraft:red_sand","minecraft:gold_nugget"));
        }
        check(pool.containsAll(List.of("minecraft:iron_ingot","minecraft:copper_ingot","create:zinc_ingot",
            "minecraft:quartz","minecraft:gold_nugget")),"pre-wheel smelting and washing");
        pool.addAll(List.of("minecraft:iron_nugget","minecraft:gold_ingot")); // vanilla conversions
        process(pool,"tuff","compacting","tuff",1,"",100);
        process(pool,"redstone","mixing","redstone",2,"",0);
        process(pool,"lapis","mixing","lapis_lazuli",1,"",0);
        process(pool,"amethyst","mixing","amethyst_shard",1,"",0);
        // Clay comes from natural clay or post-wheel gravel. Lava, wood and burner heat are external inputs.
        pool.add("minecraft:clay_ball");
        process(pool,"netherrack","mixing","netherrack",2,"",250);
        process(pool,"emerald","compacting","emerald",1,"heated",0);
        pool.addAll(List.of("minecraft:charcoal","minecraft:obsidian","minecraft:amethyst_block","minecraft:gold_block","minecraft:emerald_block"));
        process(pool,"diamond","compacting","diamond",1,"superheated",0);
    }

    private static JsonObject nativeRecipe(ZipFile jar,String id) throws Exception {
        try (var reader = new InputStreamReader(jar.getInputStream(jar.getEntry("data/create/recipe/"+id+".json")),StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static void process(Set<String> pool,String name,String machine,String output,int count,String heat,int lava) throws Exception {
        var r=recipe(name);
        var result=r.getAsJsonArray("results").get(0).getAsJsonObject();
        String product="minecraft:"+output;
        check(r.get("type").getAsString().equals("create:"+machine) && r.getAsJsonArray("results").size()==1
            && product.equals(result.get("id").getAsString()) && count==result.get("count").getAsInt(),"result "+name);
        check((r.has("heat_requirement") ? r.get("heat_requirement").getAsString() : "").equals(heat),"heat "+name);
        Map<String,Integer> inputs = new HashMap<>();
        int fluid=0;
        for (var entry : r.getAsJsonArray("ingredients")) {
            JsonObject part=entry.getAsJsonObject();
            if (part.has("item")) {
                String item=part.get("item").getAsString();
                check(pool.contains(item) && !item.equals(product),"inaccessible or circular "+item);
                inputs.merge(item,1,Integer::sum);
            } else {
                check(part.get("type").getAsString().equals("neoforge:single") && part.get("fluid").getAsString().equals("minecraft:lava"),"fluid");
                fluid+=part.get("amount").getAsInt();
            }
        }
        check(fluid==lava && inputs.values().stream().mapToInt(Integer::intValue).sum()>count,"cost "+name);
        if (name.equals("diamond")) check(inputs.equals(Map.of("minecraft:charcoal",4,"minecraft:obsidian",1,
            "minecraft:amethyst_block",1,"minecraft:gold_block",1,"minecraft:emerald_block",1)),"diamond cost");
        pool.add(product);
    }
}
