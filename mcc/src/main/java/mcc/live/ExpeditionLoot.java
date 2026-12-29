package mcc.live;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Exactly one draw at most, inside normal loot generation (including Lootr per-player fills). */
public final class ExpeditionLoot extends LootModifier {
    private static final MapCodec<ExpeditionLoot> CODEC=RecordCodecBuilder.mapCodec(i->codecStart(i).apply(i,ExpeditionLoot::new));
    public static void register(IEventBus bus){
        var registry=DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS,"mcc");
        registry.register("expedition",()->CODEC);
        registry.register(bus);
    }
    private ExpeditionLoot(LootItemCondition[] conditions){super(conditions);}
    @Override public MapCodec<? extends IGlobalLootModifier> codec(){return CODEC;}
    @Override protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> result,LootContext ctx){
        var id=ctx.getQueriedLootTableId();
        // Every admitted ID was audited against a chest or barrel. Leave room for
        // later modifiers instead of making a full primary loot list overflow.
        if(id==null || result.size()>=25)return result;
        var data=RelicRules.Chests.DATA;
        var route=data.tables().get(id.toString());
        if(route==null||ctx.getRandom().nextFloat()>=route.chance())return result;
        var pool=data.pools().get(route.pool());
        String chosen=pool.pick(ctx.getRandom().nextInt(pool.total()));
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(chosen)).ifPresent(item->{
            var stack=item.getDefaultInstance();
            if(!stack.isEmpty()&&item.isEnabled(ctx.getLevel().enabledFeatures()))result.add(stack.copyWithCount(1));
        });
        return result;
    }
}
