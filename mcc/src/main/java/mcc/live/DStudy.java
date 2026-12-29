package mcc.live;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.*;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import io.redspace.ironsspellbooks.damage.SpellDamageSource;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import static mcc.live.Practice.*;


import com.google.gson.JsonObject;
import com.google.gson.JsonElement;

/** Each proof belongs to one real player. A retained trial can become readable after its book prerequisites. */
final class DStudy {
    static final List<String> REALMS=List.of("未学","入门","小成","登堂","大成","圆满");
    static CompoundTag journal(ServerPlayer p) {
        CompoundTag d=Mcc.data(p);
        if (!d.contains("dStudies",10)) d.put("dStudies",new CompoundTag());
        return d.getCompound("dStudies");
    }
    static String item(ItemStack s) {return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
    static String type(Entity t) {return BuiltInRegistries.ENTITY_TYPE.getKey(t.getType()).toString();}
    static boolean has(ServerPlayer p, Item item) {return p.getInventory().contains(s->s.is(item));}
    static boolean holds(ServerPlayer p,String id) {return p.getInventory().contains(s->item(s).equals(id));}
    static boolean enemy(ServerPlayer p,LivingEntity v) {
        return v instanceof Enemy && !(v instanceof IMagicSummon) && target(p,v) && v.level()==p.level();
    }
    static boolean boss(LivingEntity v) {
        return switch(type(v)) {
            case "minecraft:ender_dragon","minecraft:wither","minecraft:warden","minecraft:elder_guardian",
                "cataclysm:ignis","cataclysm:the_harbinger","cataclysm:the_leviathan","cataclysm:netherite_monstrosity",
                "cataclysm:ender_guardian","cataclysm:ancient_remnant","twilightforest:naga","twilightforest:lich",
                "twilightforest:hydra","twilightforest:snow_queen","twilightforest:ur_ghast" -> true;
            default -> false;
        };
    }
    static boolean strong(LivingEntity v) {return boss(v) || v.getMaxHealth()>=40 || v.getArmorValue()>=12;}
    static boolean meleeHit(ServerPlayer p,DamageSource src) {
        return src.getDirectEntity()==p && src.is(DamageTypes.PLAYER_ATTACK);
    }
    static boolean bladeHit(ServerPlayer p,DamageSource src) {
        return meleeHit(p,src) || (TJ.equals(Mcc.origin(p)) && src.is(DamageTypes.INDIRECT_MAGIC)
                && src.getEntity()==p && src.getDirectEntity()==p && sword(p.getMainHandItem()));
    }
    static int distinct(ServerPlayer p,String group,String value,int limit) {
        CompoundTag d=journal(p);
        if (!d.contains(group,10)) d.put(group,new CompoundTag());
        CompoundTag keys=d.getCompound(group);
        if (keys.size()<limit && !value.isBlank()) keys.putBoolean(value,true);
        return keys.size();
    }
    static boolean hasPair(ServerPlayer p,int n) {
        var ids=BOOKS.get(gf(n)).getAsJsonObject("prerequisite").getAsJsonArray("crossInsightAll");
        if (ids.isEmpty()) return false;
        for (JsonElement x:ids) if (Mcc.data(p).getInt(key(x.getAsString()))<=0) return false;
        return true;
    }
    static boolean readyToRead(ServerPlayer p,int n) {
        if (n==93 && journal(p).getBoolean("royalShelter")) return true;
        if (hasPair(p,n)) return true;
        JsonObject r=BOOKS.get(gf(n)).getAsJsonObject("prerequisite");
        int required=r.get("required").getAsInt();
        for (JsonElement elem:r.getAsJsonArray("options")) {
            var parent=elem.getAsJsonObject();
            var stage=parent.get("minRealm");
            int min=stage.isJsonNull()?1:REALMS.indexOf(stage.getAsString());
            if (min>0 && Mcc.data(p).getInt(key(parent.get("id").getAsString()))>=min) required--;
        }
        return required<=0;
    }
    static void prove(ServerPlayer p,int n) {
        if (level(p,n)>0 || !permitted(p,gf(n))) return;
        CompoundTag d=journal(p);
        if (!readyToRead(p,n)) {
            if (!d.contains("waiting",10)) d.put("waiting",new CompoundTag());
            d.getCompound("waiting").putBoolean(key(gf(n)),true);
            return;
        }
        learn(p,n);
        d.getCompound("waiting").remove(key(gf(n)));
    }
    static void revisit(ServerPlayer p) {
        CompoundTag pending=journal(p).getCompound("waiting");
        if (pending.isEmpty()) return;
        for (String k:List.copyOf(pending.getAllKeys())) {
            if (k.length()!=5 || !BOOKS.containsKey("mcc:"+k)) continue;
            int n=Integer.parseInt(k.substring(3));
            if (level(p,n)>0) pending.remove(k);
            else if (readyToRead(p,n)) prove(p,n);
        }
    }
    static void trial(ServerPlayer p,int n,int stage) {
        if (stage<=level(p,n) || stage<2 || stage>5 || !eligible(p) || Mcc.casting() || !permitted(p,gf(n))) return;
        CompoundTag d=journal(p);
        String k="stage"+n;
        if (stage>d.getInt(k)) d.putInt(k,stage);
        Training.promote(p,n,stage);
    }
    static void buff(LivingEntity e,Holder<MobEffect> effect,int ticks,int amp) {
        e.addEffect(new MobEffectInstance(effect,ticks,amp,false,false,true));
    }
    static boolean spend(ServerPlayer p,Item ingredient,int amount) {
        var inv=p.getInventory();
        if (inv.countItem(ingredient)<amount) return false;
        for (int i=0;i<inv.getContainerSize() && amount>0;i++) {
            ItemStack s=inv.getItem(i);
            if (!s.is(ingredient)) continue;
            int take=Math.min(amount,s.getCount());
            s.shrink(take); amount-=take;
        }
        inv.setChanged();
        return amount==0;
    }
    static void consumed(PlayerInteractEvent.RightClickBlock e) {
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
    }
    static boolean trigger(ServerPlayer p,String key,int duration) {
        String k="next_"+key;
        if (journal(p).getLong(k)>now(p)) return false;
        journal(p).putLong(k,now(p)+duration);
        return true;
    }
    static void clear(ServerPlayer p) {
        Training.clear(p);
        DMartial.clear(p); DCrafts.clear(p); DMagic.clear(p); DSpirits.clear(p); DLegacy.clear(p);
    }
    static void tick(ServerPlayer p) {
        DMartial.tick(p); DCrafts.tick(p); DMagic.tick(p); DSpirits.tick(p); DLegacy.tick(p);
        if (p.tickCount%20==0) revisit(p);
    }
    static void hit(LivingDamageEvent.Post e) {
        if (Mcc.casting() || !(e.getNewDamage()>0)) return;
        var src=e.getSource();
        LivingEntity v=e.getEntity();
        if (v instanceof ServerPlayer hurt && eligible(hurt)) {
            DMartial.hurt(hurt,src,e.getNewDamage()); DLegacy.hurt(hurt,src,e.getNewDamage());
        }
        DSpirits.assist(v,src,e.getNewDamage());
        if (!(src.getEntity() instanceof ServerPlayer p) || !eligible(p) || !target(p,v) || v instanceof IMagicSummon) return;
        if (meleeHit(p,src)) DMartial.strike(p,v,e.getNewDamage());
        DCrafts.hit(p,v,src); DMagic.hit(p,v,src); DSpirits.hit(p,v,src); DLegacy.hit(p,v,src);
        if (Float.isFinite(e.getNewDamage())) Training.hit(p,v,src);
    }
    static void pre(LivingDamageEvent.Pre e) {
        if (Mcc.casting() || !(e.getNewDamage()>0)) return;
        var src=e.getSource(); var v=e.getEntity();
        if (v instanceof ServerPlayer p && eligible(p)) {
            DMartial.defend(p,e); DMagic.defend(p,e); DLegacy.defend(p,e);
        }
        DSpirits.protect(v,e);
        if (!(src.getEntity() instanceof ServerPlayer p) || !eligible(p) || !target(p,v) || v instanceof IMagicSummon) return;
        if (meleeHit(p,src)) DMartial.attack(p,v,e);
        DCrafts.attack(p,v,e); DMagic.attack(p,v,e); DSpirits.attack(p,v,e); DLegacy.attack(p,v,e);
    }
    static void kill(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer dead) {
            CompoundTag d=journal(dead);
            if (d.contains("bossFight")) distinct(dead,"fallenTo",d.getString("bossFight"),128);
            d.remove("bossFight");
            clear(dead); return;
        }
        if (Mcc.casting()) return;
        var src=e.getSource(); var v=e.getEntity();
        DSpirits.petKill(src,v);
        if (!(src.getEntity() instanceof ServerPlayer p) || !eligible(p)) return;
        if (v instanceof com.minecolonies.api.entity.mobs.AbstractEntityMinecoloniesRaider) {
            DLegacy.kill(p,v,src);return;
        }
        if (!target(p,v) || v instanceof IMagicSummon) return;
        DMartial.kill(p,v,src); DCrafts.kill(p,v,src); DMagic.kill(p,v,src);
        DSpirits.kill(p,v,src); DLegacy.kill(p,v,src);
    }
    static void use(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !eligible(p) || e.isCanceled()
                || e.getHand()!=InteractionHand.MAIN_HAND
                || e.getUseBlock()==net.neoforged.neoforge.common.util.TriState.FALSE
                || e.getUseItem()==net.neoforged.neoforge.common.util.TriState.FALSE) return;
        DMartial.use(p,e);
        if (!e.isCanceled()) DCrafts.use(p,e);
        if (!e.isCanceled()) DMagic.use(p,e);
        if (!e.isCanceled()) DSpirits.use(p,e);
        if (!e.isCanceled()) DLegacy.use(p,e);
    }
}
