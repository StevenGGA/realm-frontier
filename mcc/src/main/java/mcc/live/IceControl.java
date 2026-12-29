package mcc.live;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import java.util.*;
import static mcc.live.Arts.*;

/** Interrupt the victim's movement and direct attacks, never its world ticks or damage timers. */
final class IceControl {
    private static final ResourceLocation KEY=ResourceLocation.parse("mcc:ult_08");
    private static final Map<LivingEntity,Lock> locked=new IdentityHashMap<>();
    private static final Map<LivingEntity,Long> immune=new WeakHashMap<>();
    private static final Map<LivingEntity,Map<ResourceLocation,Long>> slows=new IdentityHashMap<>();
    private record Lock(ServerPlayer caster, Cast cast,long end) {}

    /** Native slowness increments by 15%. Use isolated, expiring modifiers for exact percentages. */
    static void slow(LivingEntity e,int art,double fraction,int ticks){
        var move=e.getAttribute(Attributes.MOVEMENT_SPEED);
        if(!e.isAlive() || move==null || !net.neoforged.neoforge.common.CommonHooks.canMobEffectBeApplied(
                e,new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,ticks),null))return;
        var key=ResourceLocation.parse(ID[art]).withSuffix("/slow");
        if(!move.hasModifier(key))
            move.addTransientModifier(new AttributeModifier(key,-fraction,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        slows.computeIfAbsent(e,ignored->new HashMap<>()).put(key,e.level().getGameTime()+ticks);
    }
    private static void clearSlows(LivingEntity e){
        var entries=slows.remove(e);
        if(entries==null)return;
        var move=e.getAttribute(Attributes.MOVEMENT_SPEED);
        if(move!=null)entries.keySet().forEach(move::removeModifier);
    }
    static boolean frozen(LivingEntity e) { return locked.containsKey(e); }
    static void apply(ServerPlayer p, Cast c,LivingEntity e) {
        if (!e.isAlive() || !hostile(p,e) || locked.containsKey(e) || immune.getOrDefault(e,0L)>time(p)) return;
        if (!Techniques.movable(e)) { slow(e,8,.20,60); return; }
        var movement=e.getAttribute(Attributes.MOVEMENT_SPEED);
        if (movement==null) return;
        movement.addOrUpdateTransientModifier(new AttributeModifier(KEY,-1,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        if (e instanceof Mob mob) mob.getNavigation().stop();
        locked.put(e,new Lock(p,c,time(p)+60));
    }

    private static void release(LivingEntity e) {
        var movement=e.getAttribute(Attributes.MOVEMENT_SPEED);
        if (movement!=null) movement.removeModifier(KEY);
        immune.put(e,e.level().getGameTime()+60);
    }
    static void shatter(Cast c) {
        locked.entrySet().removeIf(row->{
            if (row.getValue().cast()!=c) return false;
            release(row.getKey());
            return true;
        });
    }
    static void leave(Entity entity) {
        if(entity instanceof LivingEntity e)clearSlows(e);
        if (locked.isEmpty()) return;
        if (entity instanceof LivingEntity e && locked.remove(e)!=null) release(e);
        if(entity instanceof ServerPlayer p) locked.entrySet().removeIf(row->{
            if (row.getValue().caster()!=p) return false;
            release(row.getKey());
            return true;
        });
    }
    static void advance() {
        slows.entrySet().removeIf(row->{
            LivingEntity e=row.getKey();
            var move=e.getAttribute(Attributes.MOVEMENT_SPEED);
            row.getValue().entrySet().removeIf(m->{
                if(e.isAlive() && e.level().getGameTime()<m.getValue())return false;
                if(move!=null)move.removeModifier(m.getKey());
                return true;
            });
            return row.getValue().isEmpty();
        });
        if (locked.isEmpty()) return;
        locked.entrySet().removeIf(row->{
            var e=row.getKey();
            var lock=row.getValue();
            if(!e.isAlive() || !lock.caster().isAlive() || e.level()!=lock.caster().level()
                    || e.level().getGameTime()>=lock.end()) {
                release(e); return true;
            }
            var v=e.getDeltaMovement();
            e.setDeltaMovement(0,Math.min(0,v.y),0);
            return false;
        });
    }
    static void stop() {
        List.copyOf(slows.keySet()).forEach(IceControl::clearSlows);
        for(var e:locked.keySet()) release(e);
        locked.clear(); immune.clear();
    }
}
