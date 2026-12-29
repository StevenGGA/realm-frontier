package mcc.live;

import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import mcc.e.UltimateRules;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.*;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import java.util.*;
import static mcc.live.Arts.*;

/** A single shield pool per recipient, kept separate from vanilla absorption. */
final class Lights {
    private static final double MANA_PER_HEALTH = 10.0; // Fates.LIFE_COST
    private static final Map<LivingEntity,Ward> wards = new IdentityHashMap<>();
    private static final class Ward {
        final Map<Cast,ServerPlayer> links = new IdentityHashMap<>();
        Cast owner;
        ServerPlayer caster;
        double base, extra;
        long watchEnd;
        double amount() { return base + extra; }
        void refresh(Cast c, double initial, double conversion, long until) {
            if (initial + conversion < amount()) return;
            owner = c; caster = links.get(c); base = initial; extra = conversion; watchEnd = until;
        }
        void spend(double amount) {
            boolean extraFirst = watchEnd <= owner.start+160;
            double used = Math.min(amount, extraFirst ? extra : base);
            if (extraFirst) { extra -= used; base = Math.max(0,base-amount+used); }
            else { base -= used; extra = Math.max(0,extra-amount+used); }
        }
    }

    static boolean teammate(ServerPlayer p, Entity who) {
        if (who == p || p.isAlliedTo(who)) return true;
        return who instanceof ServerPlayer q && FTBTeamsAPI.api().isManagerLoaded()
                && FTBTeamsAPI.api().getManager().arePlayersInSameTeam(p.getUUID(),q.getUUID());
    }
    // Fates.life/heal convert at 10 mana per logical health point. Never fill both pools.
    static double healthBasis(LivingEntity e) {
        if (e instanceof ServerPlayer p && origin(p,10) && data(p).getBoolean("soulBorn"))
            return p.getAttributeValue(io.redspace.ironsspellbooks.api.registry.AttributeRegistry.MAX_MANA)/MANA_PER_HEALTH;
        return e.getMaxHealth();
    }

    private static void support(ServerPlayer caster, LivingEntity ally, double delta) {
        float effective=(float)delta;
        if (effective>0 && Float.isFinite(effective) && caster!=null && caster.level()==ally.level())
            Growth.support(caster,ally,effective);
    }

    private static void heal(ServerPlayer caster, LivingEntity ally, float requested) {
        // A born soul's LivingHealEvent is redirected into mana by Fates.
        // Observe one resource across the same synchronous call, before Growth can change the panel.
        MagicData soul=ally instanceof ServerPlayer p && origin(p,10) && data(p).getBoolean("soulBorn")
                ? MagicData.getPlayerMagicData(p) : null;
        float before=soul==null ? ally.getHealth() : soul.getMana();
        ally.heal(requested);
        double restored=soul==null ? ally.getHealth()-before : (soul.getMana()-before)/MANA_PER_HEALTH;
        support(caster,ally,restored);
    }
    private static boolean friendly(ServerPlayer p, LivingEntity e) {
        if (e instanceof AbstractEntityCitizen citizen)
            return data(p).getString("colonyKey").equals(p.level().dimension().location()+"/"+citizen.getCitizenColonyHandler().getColonyId());
        if (e instanceof OwnableEntity pet && pet.getOwner()!=null) return teammate(p,pet.getOwner());
        if (e instanceof IMagicSummon summon && summon.getSummoner()!=null) return teammate(p,summon.getSummoner());
        return teammate(p,e);
    }

    static void begin(ServerPlayer p, Cast c) {
        int pop = Math.max(0,Mcc.population(p));
        c.support = c.build.supportScale;
        double shield = UltimateRules.shield(pop)*c.support;
        List<LivingEntity> allies = new ArrayList<>();
        allies.add(p);
        p.level().getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(14),
            e -> e!=p && e.isAlive() && !e.isSpectator() && e.distanceToSqr(p)<=196 && friendly(p,e) && p.hasLineOfSight(e))
            .stream().sorted(Comparator.comparingDouble(p::distanceToSqr)).limit(15).forEach(allies::add);
        for (var e : allies) {
            c.targets.add(e.getUUID());
            Ward w = wards.computeIfAbsent(e, k -> new Ward());
            w.links.put(c,p);
            w.refresh(c,shield*healthBasis(e),0,0);
            ray(p,ParticleTypes.END_ROD,c.origin.add(0,2,0),e.getEyePosition(),8);
            ring(p,ParticleTypes.WAX_ON,e.position(),1,12);
        }
        for (var foe : foes(p,c.origin,14,64,t->true)) hit(p,c,foe,UltimateRules.lanternDamage(c.u));
        sound(p,c.origin,SoundEvents.BELL_BLOCK,1.0f);
        ring(p,ParticleTypes.END_ROD,c.origin,14,60);
        int towers = pop >= 40 ? 12 : pop >= 24 ? 9 : pop >= 12 ? 7 : pop >= 5 ? 5 : 3;
        for (int i=0; i<towers; i++) {
            double t = 2*Math.PI*i/towers;
            var v = c.origin.add(Math.cos(t)*6,0,Math.sin(t)*6);
            ray(p,ParticleTypes.WAX_ON,v,v.add(0,2+i%3,0),7);
            dust(p,ParticleTypes.FLAME,v.add(0,2+i%3,0),4,0.18);
            if (pop>=75 && data(p).getBoolean("crowned")) dust(p,ParticleTypes.FIREWORK,v.add(0,6,0),9,0.55);
        }
        hint(p,"§6万家灯火 · 护盾 "+Math.round(shield*100)+"%  §f再按转守望");
        System.out.println("[MCC] lantern "+p.getScoreboardName()+" population="+pop+" shield="+shield+" protected="+allies.size());
    }

    static void pulse(ServerPlayer p, Cast c) {
        if (c.watch) return;
        int due = (int)Math.min(4,(time(p)-c.start)/40)-c.pulses;
        if (due<=0) return;
        c.pulses+=due;
        wards.forEach((e,w)->{
            if (w.links.get(c)==p && e.isAlive() && e.level()==p.level()) {
                heal(p,e,(float)(0.05*due*c.support*healthBasis(e)));
                dust(p,ParticleTypes.HAPPY_VILLAGER,e.getEyePosition(),6,0.4);
            }
        });
        ring(p,ParticleTypes.WAX_ON,c.origin,14,42);
        sound(p,c.origin,SoundEvents.AMETHYST_BLOCK_CHIME,1.1f+c.pulses*0.12f);
    }
    static void watch(ServerPlayer p, Cast c) {
        if (c.watch) return;
        pulse(p,c);
        if (c.pulses>=4) return;
        c.watch = true;
        wards.forEach((e,w)->{
            if (!w.links.containsKey(c)) return;
            double extra = (4-c.pulses)*0.04*c.support*healthBasis(e);
            w.refresh(c,w.owner==c ? w.base : 0,extra,time(p)+120);
            ring(p,ParticleTypes.END_ROD,e.position(),1.2,16);
            if (e instanceof ServerPlayer q) hint(q,"§6守望 · 护盾 "+Math.round(w.amount()*100/healthBasis(e))+"%");
        });
        sound(p,p.position(),SoundEvents.BELL_RESONATE,1.3f);
    }

    static void protect(LivingDamageEvent.Pre e) {
        Ward w=wards.get(e.getEntity());
        if (w==null || !Float.isFinite(e.getNewDamage()) || e.getNewDamage()<=0
                || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        double after=e.getNewDamage()*(w.links.isEmpty()?1:0.85);
        double before=w.amount();
        ServerPlayer owner=w.caster;
        if (before>0) w.spend(Math.min(after,before));
        double absorbed=before-w.amount();
        e.setNewDamage((float)Math.max(0,after-absorbed));
        // The 15% field reduction, refreshed shields and unused capacity grant no credit.
        if (absorbed>0) support(owner,e.getEntity(),absorbed);
    }
    static void advance() {
        wards.entrySet().removeIf(row->{
            var e=row.getKey(); var w=row.getValue();
            long now=e.level().getGameTime();
            w.links.keySet().removeIf(c->now-c.start>=160);
            if (now>=w.owner.start+160) w.base=0;
            if (now>=w.watchEnd) w.extra=0;
            return !e.isAlive() || (w.links.isEmpty() && w.amount()<=0);
        });
    }
    static void leave(Entity entity) {
        wards.remove(entity);
        if (entity instanceof ServerPlayer p) for (var w:wards.values()) {
            if (w.caster==p) w.base=w.extra=0;
            w.links.values().removeIf(caster->caster==p);
        }
    }
    static void clear() { wards.clear(); }
}
