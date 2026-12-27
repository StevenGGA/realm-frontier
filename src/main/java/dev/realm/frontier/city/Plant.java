package dev.realm.frontier.city;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Fixed input whitelist. Routes and recipes share the same vocabulary. */
public enum Plant {
    POWER("动力总厂","给晶核机供能，向全城输出应力。二级接链，三级兼管中央物流。"),
    QUARRY("刷石场","唯一的虚拟源，按群系产十种石料。二级起需要真实动力。"),
    MILL("山岩磨选厂","主楼石磨，侧翼双轮破碎。圆石磨砂砾，彩岩入对辊。","cobblestone","granite","terracotta","gravel","diorite","tuff","create:crimsite","create:veridium","create:asurine","create:ochrum"),
    CRUSH("碎矿厂","粉碎含矿岩石、闪长岩、凝灰岩及砂砾。","gravel","diorite","tuff","create:crimsite","create:veridium","create:asurine","create:ochrum"),
    WASH("水火精炼厂","主楼水风淘洗。侧翼熔岩鼓风与魂火处理，可切换沙和矿粉路线。","clay","gravel","sand","soul_sand","red_sand","create:crushed_raw_iron","create:crushed_raw_zinc","create:crushed_raw_copper","create:crushed_raw_gold"),
    SOUL("魂火坊","用魂火将沙转化为灵魂沙。","sand"),
    KILN("玻璃窑","沙烧玻璃，黏土块烧陶瓦。","sand","clay"),
    SMELT("熔炼厂","把金属粉冶炼成锭。","create:crushed_raw_iron","create:crushed_raw_zinc","create:crushed_raw_copper","create:crushed_raw_gold"),
    PACK("金工联合厂","压盆聚粒，机械冲压机轧板，二级增设安山合金搅拌。","iron_ingot","gold_ingot","copper_ingot","andesite","iron_nugget","gold_nugget","create:copper_nugget","create:zinc_nugget","clay_ball"),
    ALLOY("合金厂","安山岩配铁粒或锌粒，搅拌成安山合金。","andesite","iron_nugget","create:zinc_nugget"),
    PLATE("轧板厂","铁、金、铜锭冲压成板。","iron_ingot","gold_ingot","copper_ingot"),
    IRONWORKS("双脊铁工场","镇级二级起开放。一次合并两格，分三期施工。竣工后投圆石，厂内磨石、淘洗、聚锭、轧板。","cobblestone");
    public final String title,help;
    final List<ResourceLocation> inputs;
    Plant(String title,String help,String... items){
        this.title=title;this.help=help;
        inputs=Arrays.stream(items).map(ResourceLocation::parse).toList();
    }
    public boolean accepts(Item item){return item!=Items.AIR&&inputs.contains(BuiltInRegistries.ITEM.getKey(item));}
    public int rank(Item item){return this==MILL&&item==Items.GRAVEL?1:0;}
    static Item item(String key){return BuiltInRegistries.ITEM.get(ResourceLocation.parse(key));}
    Item icon(){
        return switch(this){
            case POWER -> Items.LIGHTNING_ROD;
            case QUARRY -> Items.DIAMOND_PICKAXE;
            case MILL -> item("create:millstone");
            case CRUSH -> item("create:crushing_wheel");
            case WASH -> Items.WATER_BUCKET;
            case SOUL -> Items.SOUL_CAMPFIRE;
            case KILN -> Items.GLASS;
            case SMELT -> Items.BLAST_FURNACE;
            case PACK -> Items.IRON_INGOT;
            case ALLOY -> item("create:andesite_alloy");
            case PLATE -> item("create:mechanical_press");
            case IRONWORKS -> item("create:iron_sheet");
        };
    }
}
