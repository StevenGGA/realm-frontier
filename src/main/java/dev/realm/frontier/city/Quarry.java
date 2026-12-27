package dev.realm.frontier.city;

import static dev.realm.frontier.city.Quarry.Rock.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.Tags;

/** One integer roll per batch. Reads the site's biome, never scans, loads or edits adjacent deposits. */
public final class Quarry {
    private Quarry() {}

    enum Rock {
        COBBLE("minecraft:cobblestone", "圆石", 40),
        ANDESITE("minecraft:andesite", "安山岩", 8),
        TUFF("minecraft:tuff", "凝灰岩", 5),
        CRIMSITE("create:crimsite", "绯红岩", 3),
        VERIDIUM("create:veridium", "辉绿岩", 3),
        ASURINE("create:asurine", "皓蓝石", 3),
        OCHRUM("create:ochrum", "赭金砂", 3),
        GRANITE("minecraft:granite", "花岗岩", 3),
        DIORITE("minecraft:diorite", "闪长岩", 3),
        CALCITE("minecraft:calcite", "方解石", 2);

        final String id, label;
        final int base;
        Rock(String id, String label, int base) {
            this.id = id;
            this.label = label;
            this.base = base;
        }
    }
    private static final Rock[] ROCKS = Rock.values();

    enum Region {
        PLAIN("平原", ANDESITE, TUFF),
        MOUNTAIN("高山", CRIMSITE, ANDESITE),
        FOREST("林地", VERIDIUM, GRANITE),
        WETLAND("湿地", VERIDIUM, DIORITE),
        TAIGA("针叶林", CRIMSITE, ASURINE),
        COLD("冰原", ASURINE, DIORITE),
        COAST("海岸", ASURINE, CALCITE),
        RIVER("河谷", DIORITE, VERIDIUM),
        DESERT("沙漠", OCHRUM, GRANITE),
        MESA("恶地", GRANITE, OCHRUM),
        SAVANNA("草原", OCHRUM, ANDESITE),
        CAVE("洞穴", TUFF, CRIMSITE),
        NETHER("下界", CRIMSITE, OCHRUM),
        END("末地", CALCITE, ASURINE);

        final String name;
        final Rock main, second;
        Region(String name, Rock main, Rock second) {
            this.name = name;
            this.main = main;
            this.second = second;
        }
    }

    // Keep vanilla names explicit: a frozen river is a river, and a snowy peak is a mountain.
    static Region vanilla(String key) {
        return switch (key) {
            case "plains", "sunflower_plains", "mushroom_fields", "the_void" -> Region.PLAIN;
            case "frozen_peaks", "jagged_peaks", "stony_peaks", "snowy_slopes", "meadow", "grove", "cherry_grove",
                 "windswept_hills", "windswept_gravelly_hills", "windswept_forest" -> Region.MOUNTAIN;
            case "forest", "birch_forest", "flower_forest", "old_growth_birch_forest", "dark_forest" -> Region.FOREST;
            case "swamp", "mangrove_swamp", "jungle", "sparse_jungle", "bamboo_jungle" -> Region.WETLAND;
            case "taiga", "old_growth_spruce_taiga", "old_growth_pine_taiga", "snowy_taiga" -> Region.TAIGA;
            case "snowy_plains", "ice_spikes" -> Region.COLD;
            case "ocean", "deep_ocean", "warm_ocean", "lukewarm_ocean", "cold_ocean", "frozen_ocean",
                 "deep_lukewarm_ocean", "deep_cold_ocean", "deep_frozen_ocean", "beach", "snowy_beach",
                 "stony_shore" -> Region.COAST;
            case "river", "frozen_river" -> Region.RIVER;
            case "desert" -> Region.DESERT;
            case "badlands", "wooded_badlands", "eroded_badlands" -> Region.MESA;
            case "savanna", "savanna_plateau", "windswept_savanna" -> Region.SAVANNA;
            case "dripstone_caves", "lush_caves", "deep_dark" -> Region.CAVE;
            case "nether_wastes", "soul_sand_valley", "crimson_forest", "warped_forest", "basalt_deltas" -> Region.NETHER;
            case "the_end", "small_end_islands", "end_midlands", "end_highlands", "end_barrens" -> Region.END;
            default -> null;
        };
    }

    private static Region classify(ServerLevel level, BlockPos pos) {
        var biome = level.getBiome(pos);
        var key = biome.unwrapKey().orElse(null);
        if (key != null && key.location().getNamespace().equals("minecraft")) {
            Region known = vanilla(key.location().getPath());
            if (known != null) return known;
        }
        if (biome.is(BiomeTags.IS_NETHER)) return Region.NETHER;
        if (biome.is(BiomeTags.IS_END)) return Region.END;
        if (biome.is(Tags.Biomes.IS_CAVE) || biome.is(Tags.Biomes.IS_UNDERGROUND)) return Region.CAVE;
        if (biome.is(BiomeTags.IS_RIVER) || biome.is(Tags.Biomes.IS_RIVER)) return Region.RIVER;
        if (biome.is(BiomeTags.IS_OCEAN) || biome.is(Tags.Biomes.IS_OCEAN) || biome.is(Tags.Biomes.IS_BEACH)) return Region.COAST;
        if (biome.is(BiomeTags.IS_BADLANDS) || biome.is(Tags.Biomes.IS_BADLANDS)) return Region.MESA;
        if (biome.is(Tags.Biomes.IS_DESERT)) return Region.DESERT;
        if (biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(Tags.Biomes.IS_MOUNTAIN)) return Region.MOUNTAIN;
        if (biome.is(BiomeTags.IS_SAVANNA) || biome.is(Tags.Biomes.IS_SAVANNA)) return Region.SAVANNA;
        if (biome.is(BiomeTags.IS_TAIGA) || biome.is(Tags.Biomes.IS_TAIGA)) return Region.TAIGA;
        if (biome.is(Tags.Biomes.IS_SWAMP) || biome.is(BiomeTags.IS_JUNGLE) || biome.is(Tags.Biomes.IS_JUNGLE)) return Region.WETLAND;
        if (biome.is(BiomeTags.IS_FOREST) || biome.is(Tags.Biomes.IS_FOREST)) return Region.FOREST;
        if (biome.is(Tags.Biomes.IS_COLD) || biome.value().getBaseTemperature() < .15f) return Region.COLD;
        if (biome.is(Tags.Biomes.IS_DRY) && biome.value().getBaseTemperature() >= 1f) return Region.DESERT;
        return Region.PLAIN;
    }

    // Only three percentage points follow the secondary seam. Four adjacent cells span all four metals.
    static Rock seam(long seed, int x, int z) {
        int band = Math.floorDiv(x, 256) + 3 * Math.floorDiv(z, 256) + Long.hashCode(seed);
        return switch (Math.floorMod(band, 4)) {
            case 0 -> CRIMSITE;
            case 1 -> VERIDIUM;
            case 2 -> ASURINE;
            default -> OCHRUM;
        };
    }

    static int weight(Region area, Rock seam, Rock rock) {
        return rock.base + (rock == area.main ? 16 : 0) + (rock == area.second ? 8 : 0) + (rock == seam ? 3 : 0);
    }

    static Rock pick(Region area, Rock seam, int roll) {
        if (roll < 0 || roll >= 100) throw new IllegalArgumentException("expected a roll from 0 to 99");
        for (Rock rock : ROCKS) {
            roll -= weight(area,seam,rock);
            if (roll < 0) return rock;
        }
        throw new IllegalStateException("incomplete quarry weights");
    }

    public static Item draw(ServerLevel level, BlockPos pos) {
        Rock selected = pick(classify(level,pos), seam(level.getSeed(),pos.getX(),pos.getZ()), level.random.nextInt(100));
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(selected.id)).orElse(Items.COBBLESTONE);
    }

    public static String region(ServerLevel level, BlockPos pos) {
        return classify(level,pos).name;
    }

    public static String chart(ServerLevel level, BlockPos pos) {
        Region area = classify(level,pos);
        Rock extra = seam(level.getSeed(),pos.getX(),pos.getZ());
        StringBuilder text = new StringBuilder(area.name).append(" · 主产").append(area.main.label)
            .append("，次产").append(area.second.label).append("。\n当地伴生").append(extra.label)
            .append("，额外 3% 已计入下表。每批抽取一种。");
        for (Rock rock : ROCKS) text.append('\n').append(rock.label).append("　").append(weight(area,extra,rock)).append('%');
        return text.toString();
    }
}
