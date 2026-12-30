package mcc.live;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.core.Holder;

/** Shared, stateless national rules. Construction and inventory mutation belong to Dominion. */
public interface Province {
    // Strictly server-authored stacks. Supply fresh values, or treat all returned stacks as immutable.
    record Tech(String title,String detail,ItemStack cost) {}
    record Site(String name,String detail,String icon) {}
    // Tech indices: 0 foundation, 1 lower A, 2 upper A, 3 lower B, 4 upper B.
    // Workshop is zero based. Job paths are MineColonies hut block paths without blockhut.
    record Order(int site,int tech,String title,String detail,String jobs,int seconds,
                 List<ItemStack> inputs,List<ItemStack> outputs) {}
    record Charter(String name,String focus,String emblem,List<Tech> tech,List<Site> sites,
                   List<Order> orders,String passive,String action,String actionHelp,
                   List<ItemStack> fee,int duration,int cooldown) {}
    record Frame(ServerLevel level,BlockPos center,List<ServerPlayer> players,
                 List<LivingEntity> citizens,int bits,boolean active,int elapsed,boolean imperial) {
        public boolean has(int index){return (bits & (1<<index))!=0;}
        public void grant(LivingEntity who,Holder<MobEffect> effect,int ticks,int amplifier) {
            if(who.isAlive()) who.addEffect(new MobEffectInstance(effect,ticks,amplifier,true,false,true));
        }
    }
    Charter charter();
    /** Called every 20 ticks around a working site. No chunk loads, direct stock writes or client references. */
    void pulse(Frame frame);
    /** Optional stricter/variant matching for an order using only copies of current input barrel slots.
     * Return an order with exact matched items. Null means no safe match. */
    default Order match(Order order, List<ItemStack> slots, int activeBits, boolean imperial) {return order;}
    static ItemStack stack(Item item,int n){return new ItemStack(item,n);}
    static ItemStack stack(String id,int n){
        Item item=BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id))
          .orElseThrow(()->new IllegalArgumentException("Unknown civic item "+id));
        return new ItemStack(item,n);
    }
}
