package mcc.live;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Match the pack's common tool tags. A Create potato cannon is a projectile weapon too. */
final class Launchers {
    private Launchers() {}
    private static final TagKey<Item> BOW=tag("bow"), CROSSBOW=tag("crossbow");
    private static TagKey<Item> tag(String type){
        return TagKey.create(Registries.ITEM,ResourceLocation.fromNamespaceAndPath("c","tools/"+type));
    }
    static boolean crossbow(ItemStack s) {
        return s!=null&&!s.isEmpty()&&(s.getItem() instanceof CrossbowItem||s.is(CROSSBOW));
    }
    static boolean bow(ItemStack s) {
        return s!=null&&!s.isEmpty()&&(s.getItem() instanceof BowItem||s.is(BOW))&&!crossbow(s);
    }
    static boolean ranged(ItemStack s) {return bow(s)||crossbow(s);}
}
