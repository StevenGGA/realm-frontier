package mcc.live;

import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import java.util.*;
import mcc.b.Cultivation.Activity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction;
import net.neoforged.neoforge.event.entity.living.*;

/** Combat evidence expires with the encounter. Only the per-player award flags persist. */
final class GrowthFights {
    private static final Set<String> BOSSES = Set.of(
        "minecraft:wither","minecraft:ender_dragon","cataclysm:ignis","cataclysm:netherite_monstrosity",
        "cataclysm:ender_guardian","cataclysm:the_leviathan","cataclysm:ancient_remnant",
        "cataclysm:the_harbinger","cataclysm:maledictus","cataclysm:scylla",
        "twilightforest:naga","twilightforest:lich","twilightforest:minoshroom","twilightforest:hydra",
        "twilightforest:ur_ghast","twilightforest:alpha_yeti","twilightforest:snow_queen",
        "twilightforest:knight_phantom");
    private static final Map<LivingEntity,Map<UUID,Long>> participants = new WeakHashMap<>();
    private record Credit(UUID source, long until) {}
    private record Heal(UUID player, long tick, float before) {}
    private static final Map<LivingEntity,Credit> injured = new WeakHashMap<>(), wards = new WeakHashMap<>();
    private static final Map<LivingEntity,Heal> attempts = new WeakHashMap<>(), confirmed = new WeakHashMap<>();

    private static boolean boss(LivingEntity foe) {
        return BOSSES.contains(BuiltInRegistries.ENTITY_TYPE.getKey(foe.getType()).toString())
                && !(foe instanceof twilightforest.entity.boss.Lich lich && lich.isShadowClone());
    }
    private static boolean hostile(Entity attacker, LivingEntity target) {
        return attacker instanceof LivingEntity foe && foe != target && !foe.isAlliedTo(target)
                && !target.isAlliedTo(foe) && !(foe instanceof IMagicSummon)
                && !(foe instanceof OwnableEntity pet && pet.getOwnerUUID()!=null)
                && (foe instanceof Enemy || boss(foe));
    }
    private static boolean companion(ServerPlayer p, LivingEntity ally) {
        if (ally==null || !ally.isAlive() || ally.isSpectator() || p.level()!=ally.level()) return false;
        if (ally instanceof AbstractEntityCitizen citizen)
            return Mcc.data(p).getString("colonyKey").equals(p.level().dimension().location()+"/"
                    +citizen.getCitizenColonyHandler().getColonyId());
        Entity subject=ally instanceof OwnableEntity pet ? pet.getOwner() : ally;
        if (!(subject instanceof ServerPlayer q) || !Growth.eligible(q)) return false;
        return q==p || p.isAlliedTo(q) || FTBTeamsAPI.api().isManagerLoaded()
                && FTBTeamsAPI.api().getManager().arePlayersInSameTeam(p.getUUID(),q.getUUID());
    }
    private static ServerPlayer player(Entity source) {
        if (source instanceof IMagicSummon summon) source=summon.getSummoner();
        if (source instanceof Projectile projectile) source=projectile.getOwner();
        return source instanceof ServerPlayer p ? p : null;
    }
    private static void credit(ServerPlayer p, LivingEntity foe) {
        if (Growth.eligible(p) && p.level()==foe.level() && boss(foe))
            participants.computeIfAbsent(foe,k->new HashMap<>()).put(p.getUUID(),foe.level().getGameTime()+1200);
    }
    private static boolean spell(DamageSource source) {
        return source instanceof io.redspace.ironsspellbooks.damage.SpellDamageSource
                || source instanceof com.hollingsworth.arsnouveau.api.util.DamageUtil.SpellDamageSource;
    }
    static void damage(LivingDamageEvent.Post event) {
        LivingEntity victim=event.getEntity();
        if (!(victim.level() instanceof ServerLevel world)) return;
        var source=event.getSource();
        var actor=source.getEntity();
        float hit=event.getNewDamage();
        if (!Float.isFinite(hit)) return;
        if (hit>0 && actor==victim) injured.remove(victim);
        if (hostile(actor,victim) && (victim instanceof ServerPlayer || victim instanceof OwnableEntity
                || victim instanceof AbstractEntityCitizen)) {
            long tick=world.getGameTime();
            if (hit>0) {
                injured.put(victim,new Credit(actor.getUUID(),tick+400));
                if (victim instanceof ServerPlayer p && event.getBlockedDamage()<=0) Growth.activity(p,Activity.MELEE);
            }
            var ward=wards.get(victim);
            if (ward!=null && tick<=ward.until() && victim.hasEffect(MobEffects.DAMAGE_RESISTANCE)
                    && event.getReduction(Reduction.MOB_EFFECTS)>0) {
                var helper=world.getServer().getPlayerList().getPlayer(ward.source());
                support(helper,victim,event.getReduction(Reduction.MOB_EFFECTS));
                if (Growth.eligible(helper) && companion(helper,victim)) credit(helper,(LivingEntity)actor);
            }
        }
        if (!(hit>0)) return;
        ServerPlayer p=player(actor);
        if (!Growth.eligible(p) || !hostile(victim,p)) return;
        credit(p,victim);
        // Summon and ultimate hits can count as boss participation, never as passive XP accrual.
        if (Mcc.casting() || actor!=p) return;
        if (spell(source)) {
            if (!Mcc.origin(p).equals("mcc:origin_01")) Growth.activity(p,Activity.SPELL);
        } else if (source.getDirectEntity() instanceof AbstractArrow) Growth.activity(p,Activity.RANGED);
        else if (source.getDirectEntity()==p && source.is(DamageTypes.PLAYER_ATTACK)) Growth.activity(p,Activity.MELEE);
    }
    static void block(LivingShieldBlockEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !Growth.eligible(p) || !e.getBlocked()
                || !(e.getBlockedDamage()>0) || !hostile(e.getDamageSource().getEntity(),p)) return;
        Growth.activity(p,Activity.MELEE);
        credit(p,(LivingEntity)e.getDamageSource().getEntity());
    }
    static void death(LivingDeathEvent e) {
        LivingEntity foe=e.getEntity();
        if (!(foe.level() instanceof ServerLevel world) || !boss(foe)) return;
        var killer=player(e.getSource().getEntity());
        if (Growth.eligible(killer) && hostile(foe,killer)) credit(killer,foe);
        var contributors=participants.remove(foe);
        if (contributors==null) return;
        // A phantom patrol has one victory. Carry forward real assists until the last knight falls.
        if (foe instanceof twilightforest.entity.boss.KnightPhantom knight) {
            for (var survivor:knight.getNearbyKnights()) {
                if (survivor==knight || !survivor.isAlive()) continue;
                var pending=participants.computeIfAbsent(survivor,k->new HashMap<>());
                contributors.forEach((who,until)->pending.merge(who,until,Math::max));
                return;
            }
        }
        String key="boss_"+foe.getType().getDescriptionId(); // Preserve earlier saves' receipts.
        for (var entry:contributors.entrySet()) {
            if (entry.getValue()<world.getGameTime()) continue;
            var p=world.getServer().getPlayerList().getPlayer(entry.getKey());
            if (Growth.eligible(p) && p.level()==world) Growth.first(p,key,true);
        }
    }
    static void protect(MobEffectEvent.Added event) {
        var effect=event.getEffectInstance();
        if (!effect.is(MobEffects.DAMAGE_RESISTANCE)) return;
        var ally=event.getEntity();
        if (!(ally.level() instanceof ServerLevel world)) return;
        var old=event.getOldEffectInstance();
        if (old!=null && (old.getAmplifier()>effect.getAmplifier()
                || old.getAmplifier()==effect.getAmplifier() && old.getDuration()>=effect.getDuration())) return;
        var p=player(event.getEffectSource());
        wards.remove(ally);
        if (Growth.eligible(p) && p!=ally && companion(p,ally))
            wards.put(ally,new Credit(p.getUUID(),world.getGameTime()+Math.min(1200,effect.getDuration())));
    }
    static void ars(EffectResolveEvent.Pre e) {
        if (e.shooter instanceof ServerPlayer p && e.resolveEffect instanceof EffectHeal
                && e.rayTraceResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity ally)
            prepareHeal(p,ally);
    }
    static void prepareHeal(ServerPlayer p, LivingEntity ally) {
        if (!Growth.eligible(p) || Mcc.origin(p).equals("mcc:origin_01") || !companion(p,ally)
                || ally.getHealth()>=ally.getMaxHealth()) return;
        // Both spell APIs announce the attempt before vanilla applies the heal.
        attempts.put(ally,new Heal(p.getUUID(),ally.level().getGameTime(),ally.getHealth()));
    }
    static void healed(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel world)) return;
        Heal h=attempts.remove(target);
        if (h!=null && h.tick()==world.getGameTime()) confirmed.put(target,h);
    }
    static void finish(MinecraftServer server) {
        attempts.clear();
        confirmed.forEach((ally,h)-> {
            float restored=ally.getHealth()-h.before();
            if (restored>0) support(server.getPlayerList().getPlayer(h.player()),ally,restored);
        });
        confirmed.clear();
    }
    static void support(ServerPlayer p, LivingEntity ally, float effective) {
        if (!(effective>0) || !Float.isFinite(effective) || !Growth.eligible(p) || !companion(p,ally)) return;
        var world=p.serverLevel();
        var injury=injured.get(ally);
        boolean recent=injury!=null && injury.until()>=world.getGameTime();
        if (p==ally && !recent) return; // No self-heal loops in the absence of hostile damage.
        Growth.activity(p,Activity.CARE);
        if (recent && world.getEntity(injury.source()) instanceof LivingEntity foe) credit(p,foe);
    }
}
