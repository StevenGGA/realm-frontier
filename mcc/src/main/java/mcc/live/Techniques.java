package mcc.live;

import mcc.e.UltimateRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import java.util.*;
import static mcc.live.Arts.*;

/** Per-cast effects. Server positions and aim are sampled at each action. */
final class Techniques {
    static Vec3 aim(ServerPlayer p, double length) {
        Vec3 eye=p.getEyePosition(), end=eye.add(p.getLookAngle().scale(length));
        return p.level().clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getLocation();
    }
    static List<LivingEntity> traced(ServerPlayer p, double length, double width, int max) {
        Vec3 eye=p.getEyePosition(), end=aim(p,length);
        return p.level().getEntitiesOfClass(LivingEntity.class,new AABB(eye,end).inflate(width),
            e->hostile(p,e) && p.hasLineOfSight(e) && (e.getBoundingBox().inflate(width).contains(eye)
                    || e.getBoundingBox().inflate(width).clip(eye,end).isPresent()))
            .stream().sorted(Comparator.comparingDouble(p::distanceToSqr)).limit(max).toList();
    }
    static LivingEntity target(ServerPlayer p,int range) {
        var list=traced(p,range,1.2,1);
        return list.isEmpty()?null:list.getFirst();
    }
    static Vec3 center(ServerPlayer p,int range) {
        var target=target(p,range);
        return target==null?aim(p,range).subtract(p.getLookAngle().scale(0.3)):target.position();
    }

    static boolean prepare(ServerPlayer p, Cast c) {
        switch(c.n) {
            case 3 -> {
                var e=target(p,12);
                if(e==null) { hint(p,"请瞄准 12 格内的敌人"); return false; }
                c.targets.add(e.getUUID());
                c.bonus=(int)Math.round((UltimateRules.flurry(1,p.getAttributeValue(Attributes.ATTACK_SPEED))-3.2)/0.8);
            }
            case 4 -> {
                if (!c.magic) {
                    var arrow=p.getInventory().items.stream().filter(a->a.is(Items.ARROW)).findFirst().orElse(p.getOffhandItem());
                    if (!arrow.is(Items.ARROW)) { hint(p,"实箭需要 1 支普通箭"); return false; }
                    arrow.shrink(1);
                }
            }
            case 6 -> {
                var ids=data(p).getCompound("swordIds");
                c.kinds=(int)SWORDS.stream().filter(ids::getBoolean).count();
                if(c.kinds<3) { hint(p,"剑谱需登记至少 3 种剑"); return false; }
            }
            case 10 -> {
                c.end=center(p,28);
                c.manaLayers=(int)Math.min(3,attr(p,io.redspace.ironsspellbooks.api.registry.AttributeRegistry.MAX_MANA)/100);
            }
        }
        return true;
    }

    static void openScene(ServerPlayer p,Cast c) {
        Vec3 at=c.end;
        if (c.n==3 || c.n==4 || c.n==6) {
            Entity target=c.targets.isEmpty()?target(p,36):p.serverLevel().getEntity(c.targets.getFirst());
            at=target==null?aim(p,32):target.getBoundingBox().getCenter();
        }
        BladeSignals.emit(p,c,0,c.origin,at==null?c.origin:at);
    }
    static void begin(ServerPlayer p, Cast c) {
        hint(p,"§6◆ "+NAME[c.n]+" ◆");
        switch(c.n) {
            case 2,5 -> {
                FormMotion.begin(p,c);
                ring(p,ParticleTypes.CRIT,c.origin,3,30);
                sound(p,c.origin,SoundEvents.ANVIL_LAND,0.65f);
                hint(p,c.n==2?"横扫 / 潜行挥击践踏 · 再按终结":"机炮 / 潜行挥击肩炮 · 再按弹出");
            }
            case 4 -> arrow(p,c);
            case 6 -> {
                sound(p,c.origin,SoundEvents.BEACON_POWER_SELECT,0.8f);
                ring(p,ParticleTypes.ENCHANT,c.origin,1.6,18);
                hint(p,"§b剑门 · "+c.kinds+" 种 §f瞄准集火，潜行分散");
            }
            case 7 -> {
                sound(p,c.origin,SoundEvents.TRIDENT_THUNDER.value(),1.45f);
                ring(p,ParticleTypes.ELECTRIC_SPARK,c.origin,3,32);
            }
            case 8 -> {
                sound(p,c.origin,SoundEvents.GLASS_BREAK,0.55f);
                ring(p,ParticleTypes.SNOWFLAKE,c.origin,10,44);
            }
            case 9 -> { c.bonus=state(p).souls; state(p).souls=0; sound(p,c.origin,SoundEvents.WITHER_AMBIENT,0.75f); }
            case 10 -> { sound(p,c.end,SoundEvents.ENDERMAN_TELEPORT,0.55f); ring(p,ParticleTypes.PORTAL,c.end,10,36); }
            case 11 -> { c.points.add(c.origin); FormMotion.starSpeed(p,c,0); sound(p,c.origin,SoundEvents.BEACON_ACTIVATE,1.2f); ring(p,ParticleTypes.END_ROD,c.origin,12,60); }
            case 12 -> Lights.begin(p,c);
        }
    }

    static void again(ServerPlayer p,Cast c) {
        switch(c.n) {
            case 2,5,7,8,10 -> c.finish=true;
            case 11 -> {
                Vec3 v=p.position();
                if (c.points.size()>=3 || time(p)-c.start>=160) return;
                if (c.origin.distanceToSqr(v)>144 || c.points.stream().anyMatch(a->a.distanceToSqr(v)<16)
                        || c.points.size()==2 && Math.abs(side(c.origin,c.points.get(1),v))<0.01) {
                    hint(p,"星点需在领域内、相隔 4 格且不共线"); return;
                }
                ray(p,ParticleTypes.END_ROD,c.points.getLast().add(0,0.25,0),v.add(0,0.25,0),16);
                c.points.add(v);
                BladeSignals.emit(p,c,1,c.origin,v);
                if (c.points.size()==3) ray(p,ParticleTypes.END_ROD,v,c.origin,16);
                sound(p,v,SoundEvents.AMETHYST_BLOCK_CHIME,1.5f);
            }
            case 12 -> { if(!c.watch){Lights.watch(p,c); if(c.watch)BladeSignals.emit(p,c,3,c.origin,p.position());} }
        }
    }

    static boolean tick(ServerPlayer p,Cast c,int t) {
        if(t<=0) return false;
        return switch(c.n) {
            case 2,5 -> formTick(p,c,t);
            case 3 -> flurry(p,c,t);
            case 4 -> delayedArrow(p,c,t);
            case 6 -> swords(p,c,t);
            case 7 -> thunder(p,c,t);
            case 8 -> ice(p,c,t);
            case 9 -> souls(p,c,t);
            case 10 -> abyss(p,c,t);
            case 11 -> stars(p,c,t);
            case 12 -> { Lights.pulse(p,c); yield t>=160; }
            default -> true;
        };
    }

    private static boolean swords(ServerPlayer p,Cast c,int t) {
        if (t<20 && t%4==0) ring(p,ParticleTypes.ENCHANT,p.position().add(0,2+t*0.07,0),3,24);
        if (t==20 || t==40 || t==60 || t==80) {
            boolean spread=p.isShiftKeyDown() || c.spread;
            var focus=target(p,36);
            var list=spread ? foes(p,p.position(),36,5,e->e.position().subtract(p.position()).normalize().dot(p.getLookAngle())>0.35)
                    : focus==null ? List.<LivingEntity>of() : List.of(focus);
            // Capture one immutable set of endpoints per volley. The client only receives coordinates.
            c.targets.clear(); c.points.clear();
            for(var e:list){c.targets.add(e.getUUID()); c.points.add(e.getBoundingBox().getCenter());}
            c.step=spread?2:1;
            BladeSignals.emit(p,c,c.step,p.position(),focus==null?aim(p,18):focus.getBoundingBox().getCenter());
            sound(p,p.position(),SoundEvents.TRIDENT_THROW.value(),1.1f+t/160f);
        }
        // Nine ticks in flight. Losing line of sight, escaping or becoming friendly cancels the hit.
        if(t>=29 && t<=89 && t%20==9) {
            boolean spread=c.step==2;
            for(int i=0;i<c.targets.size();i++) {
                if(!(p.serverLevel().getEntity(c.targets.get(i)) instanceof LivingEntity e)
                    || !hostile(p,e) || p.distanceToSqr(e)>36*36 || !p.hasLineOfSight(e)
                    || e.getBoundingBox().inflate(2.2).distanceToSqr(c.points.get(i))>0) continue;
                if(hit(p,c,e,UltimateRules.swordHits(c.u,c.kinds,spread?0:1,spread?1:0,false))){
                    dust(p,ParticleTypes.SWEEP_ATTACK,e.getEyePosition(),1,0.1);
                    dust(p,ParticleTypes.ELECTRIC_SPARK,e.position().add(0,1,0),6,.34);
                }
            }
            c.targets.clear(); c.points.clear();
        }
        // The impact marker is binding for the last half-second, including server damage.
        if(t>=90 && c.end==null){
            c.end=center(p,36);
            BladeSignals.emit(p,c,3,p.position(),c.end);
        }
        if(t<100) return false;
        Vec3 at=c.end;
        ray(p,ParticleTypes.END_ROD,at.add(0,8,0),at,30);
        ray(p,ParticleTypes.CRIT,at.add(-2,5,0),at.add(2,5,0),18);
        ring(p,ParticleTypes.CRIT,at,5,32);
        sound(p,at,SoundEvents.ANVIL_LAND,0.8f);
        for (var e:foes(p,at,5,32,q->p.hasLineOfSight(q))) ArtImpact.strike(p,c,e,UltimateRules.swordHits(c.u,c.kinds,0,0,true),at,1.24);
        return true;
    }

    private static void arrow(ServerPlayer p, Cast c) {
        sound(p,c.origin,SoundEvents.ARROW_SHOOT,0.75f);
        ray(p,c.magic?ParticleTypes.END_ROD:ParticleTypes.FLAME,p.getEyePosition().add(p.getLookAngle().scale(2.2)),aim(p,96),32);
        for(var e:traced(p,96,0.55,8)) {
            c.targets.add(e.getUUID());
            hit(p,c,e,c.u*(2+2*Math.min(1,c.damage/1.5))*distance(c,e));
        }
    }
    private static double distance(Cast c, LivingEntity e) { return 1+Math.min(4,Math.floor(c.origin.distanceTo(e.position())/10))*0.1; }
    private static boolean delayedArrow(ServerPlayer p, Cast c, int t) {
        if(c.damage<1.5) return true;
        if(t<10) return false;
        if (!c.targets.isEmpty() && p.serverLevel().getEntity(c.targets.getFirst()) instanceof LivingEntity first)
            BladeSignals.emit(p,c,3,c.origin,first.getBoundingBox().getCenter());
        for(UUID id:c.targets) if(p.serverLevel().getEntity(id) instanceof LivingEntity e && clear(p,c.origin.add(0,1,0),e.getEyePosition())) {
            dust(p,ParticleTypes.EXPLOSION,e.getEyePosition(),1,0);
            ArtImpact.strike(p,c,e,2*c.u*distance(c,e),c.origin,1.12);
        }
        return true;
    }

    private static boolean flurry(ServerPlayer p, Cast c,int t) {
        if(t%3==0) {
            var q=target(p,8);
            if(q!=null && (c.targets.contains(q.getUUID()) || c.targets.size()<5)) {
                if(!c.targets.contains(q.getUUID())) c.targets.add(q.getUUID());
                c.end=q.position();
                c.step=c.targets.indexOf(q.getUUID());
            }
        }
        if(p.serverLevel().getEntity(c.targets.get(c.step)) instanceof LivingEntity e
                && p.distanceToSqr(e)<=144 && p.hasLineOfSight(e)) {
            // Group rapid slashes into 12-tick packets, without resetting hurt immunity.
            if(t%12==0) {
                int done=c.bonus*t/48, before=c.bonus*(t-12)/48;
                if(e.isAlive()){
                    double amount=c.u*((done-before)*0.8+(t==48?3.2:0));
                    if(t==48) ArtImpact.strike(p,c,e,amount,p.position(),1.05);
                    else hit(p,c,e,amount);
                    BladeSignals.emit(p,c,t==48||!e.isAlive()?3:1,p.position(),e.getBoundingBox().getCenter());
                }
            }
        }
        return t>=48;
    }
    private static boolean formTick(ServerPlayer p,Cast c,int t) {
        if(c.n==5) drain(p,c);
        if(c.finish || t>=160) {
            if(c.n==5) {
                if (!c.battery.empty() && t<170) {
                    // Last rounds may still be due. Do not extend the eight-second form buffs.
                    FormMotion.end(p,c);
                    c.finish=true;
                    return false;
                }
                state(p).noFallUntil=time(p)+60;
                BladeSignals.emit(p,c,3,p.position(),p.position());
                dust(p,ParticleTypes.CLOUD,p.position(),18,0.6);
                sound(p,p.position(),SoundEvents.IRON_TRAPDOOR_OPEN,0.9f);
            }
            if(c.n==2) {
                var at=center(p,9);
                BladeSignals.emit(p,c,3,p.position(),at);
                ring(p,ParticleTypes.CRIT,at,6,36);
                for(var e:foes(p,at,6,32,q->p.hasLineOfSight(q))) ArtImpact.strike(p,c,e,c.u*5.6,at,1.27);
                sound(p,at,SoundEvents.ANVIL_LAND,0.7f);
            }
            return true;
        }
        FormMotion.step(p,c,t);
        if(t%10==0) ring(p,c.n==2?ParticleTypes.ENCHANT:ParticleTypes.ELECTRIC_SPARK,p.position(),1.5,14);
        if (p.swinging && p.swingTime==1) action(p,c,p.isShiftKeyDown());
        return false;
    }

    static void action(ServerPlayer p,Cast c,boolean alternate) {
        if(c.next>time(p) || c.finish || time(p)-c.start>=160) return;
        if(c.n==2 && c.step<6) {
            c.next=time(p)+22; c.step++;
            BladeSignals.emit(p,c,alternate?2:1,p.position(),center(p,9));
            for(var e:foes(p,p.position(),alternate?6:9,24,q -> alternate ||
                    q.position().subtract(p.position()).normalize().dot(p.getLookAngle())>=0.5)) {
                hit(p,c,e,c.u*(alternate?1.8:2.4));
                if(alternate && movable(e)) e.push(0,0.45,0);
            }
            ring(p,alternate?ParticleTypes.CRIT:ParticleTypes.SWEEP_ATTACK,p.position(),alternate?6:9,16);
            sound(p,p.position(),SoundEvents.PLAYER_ATTACK_STRONG,0.6f);
            hint(p,"法天象地 · 剩余 "+(6-c.step)+" 击");
        } else if(c.n==5 && c.battery.fire(time(p),alternate)) {
            var at=center(p,48);
            BladeSignals.emit(p,c,alternate?2:1,p.position(),at.add(0,1,0));
            ray(p,c.magic?ParticleTypes.END_ROD:ParticleTypes.FLAME,p.getEyePosition(),at,16);
            if(alternate) {
                dust(p,ParticleTypes.EXPLOSION,at,3,0.5);
                for(var e:foes(p,at,4,24,q->p.hasLineOfSight(q))) {
                    c.battery.target(e.getUUID(),true);
                }
            } else {
                var e=target(p,48);
                if(e!=null) c.battery.target(e.getUUID(),false);
            }
            sound(p,at,SoundEvents.FIREWORK_ROCKET_BLAST,alternate?0.65f:1.55f);
            drain(p,c);
            hint(p,"神机降世 · 动力 "+c.battery.power());
        }
    }
    private static void drain(ServerPlayer p,Cast c) {
        c.battery.drain(time(p),(id,multiplier,finisher)->{
            if(!(p.serverLevel().getEntity(id) instanceof LivingEntity e) || !p.hasLineOfSight(e)
                    || p.distanceToSqr(e)>52*52)return false;
            return finisher ? ArtImpact.strike(p,c,e,c.u*multiplier,p.position(),.82)
                    : hit(p,c,e,c.u*multiplier);
        });
    }
    static boolean movable(LivingEntity e) {
        return e.getMaxHealth()<100 && !e.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES)
                && e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)<1;
    }
    private static boolean thunder(ServerPlayer p, Cast c,int t) {
        if(c.finish || t>=100) {
            BladeSignals.emit(p,c,3,p.position(),p.position());
            state(p).noFallUntil=time(p)+60;
            ring(p,ParticleTypes.ELECTRIC_SPARK,p.position(),5,44);
            ray(p,ParticleTypes.ELECTRIC_SPARK,p.position().add(0,16,0),p.position(),36);
            sound(p,p.position(),SoundEvents.TRIDENT_THUNDER.value(),0.95f);
            for(var e:foes(p,p.position(),5,32,q->true)) bolt(p,c,e,5);
            return true;
        }
        if(t==10 || t==40 || t==70) {
            Vec3 from=p.position();
            Vec3 off=Vec3.ZERO;
            for(int i=1;i<=24;i++) {
                Vec3 d=p.getLookAngle().scale(i*0.5);
                var box=p.getBoundingBox().move(d);
                if (from.add(d).distanceToSqr(c.origin)>1600 || from.y+d.y-c.origin.y>24 ||
                        !p.level().isLoaded(BlockPos.containing(from.add(d))) ||
                        !p.level().getWorldBorder().isWithinBounds(box) || !p.level().noCollision(p,box)) break;
                if (!p.level().noCollision(p,box.move(0,-0.8,0)) &&
                        p.level().getFluidState(BlockPos.containing(from.add(d))).isEmpty()) off=d;
            }
            Vec3 to=from.add(off);
            BladeSignals.emit(p,c,1,from,to);
            for(var e:foes(p,from,13,16,q->q.getBoundingBox().inflate(2).contains(from)
                    || q.getBoundingBox().inflate(2).clip(from,to).isPresent())) {
                if(Math.abs(c.counts.getOrDefault(e.getUUID(),0))<2) bolt(p,c,e,1.5);
            }
            ray(p,ParticleTypes.ELECTRIC_SPARK,from.add(0,1,0),to.add(0,1,0),24);
            if(off.lengthSqr()>0) p.connection.teleport(to.x,to.y,to.z,p.getYRot(),p.getXRot());
        }
        return false;
    }
    private static void bolt(ServerPlayer p,Cast c,LivingEntity e,double multiplier) {
        int count=c.counts.getOrDefault(e.getUUID(),0);
        boolean wet=count>=0 && (e.isInWater() || e.getActiveEffects().stream().anyMatch(effect->
                effect.getEffect().is(net.minecraft.resources.ResourceLocation.parse("cataclysm:wetness"))));
        double amount=c.u*(multiplier+(wet?1.5:0));
        boolean accepted=multiplier>=5 ? ArtImpact.strike(p,c,e,amount,p.position(),1.1) : hit(p,c,e,amount);
        if(accepted)c.counts.put(e.getUUID(),(wet||count<0?-1:1)*(Math.abs(count)+1));
    }
    private static boolean ice(ServerPlayer p,Cast c,int t) {
        if(t<=16 && t%4==0) ring(p,ParticleTypes.SNOWFLAKE,c.origin,t*10/16.0,28);
        if(t==16) {
            for(var e:foes(p,c.origin,10,16,q->true)) {
                c.targets.add(e.getUUID());
                c.counts.put(e.getUUID(),e.isInWater()||e.isFullyFrozen()||IceControl.frozen(e)?1:0);
                hit(p,c,e,c.u*1.5);
                IceControl.apply(p,c,e);
                BladeSignals.emit(p,c,1,c.origin,e.position());
                dust(p,ParticleTypes.SNOWFLAKE,e.getEyePosition(),18,0.5);
            }
        }
        if(t<76 && !(c.finish && t>=26)) return false;
        IceControl.shatter(c);
        BladeSignals.emit(p,c,2,c.origin,c.origin);
        for(var id:c.targets) if(p.serverLevel().getEntity(id) instanceof LivingEntity e && clear(p,c.origin.add(0,1,0),e.getEyePosition())) {
            BladeSignals.emit(p,c,3,c.origin,e.position());
            ArtImpact.strike(p,c,e,c.u*((t<=36?4.5:3)+c.counts.get(id)),c.origin,.84);
            dust(p,ParticleTypes.SNOWFLAKE,e.getEyePosition(),20,0.65);
        }
        sound(p,c.origin,SoundEvents.GLASS_BREAK,1.5f);
        return true;
    }
    private static boolean souls(ServerPlayer p,Cast c,int t) {
        if(t==15 || t==45 || t==75 || t==100) {
            Vec3 start=p.position(), dir=Vec3.directionFromRotation(0,p.getYRot());
            BladeSignals.emit(p,c,t==100?3:1,start,start.add(dir.scale(24)));
            Vec3 side=new Vec3(-dir.z,0,dir.x);
            for(int i=-4;i<=4;i+=2) {
                Vec3 a=start.add(side.scale(i)).add(0,0.7,0);
                ray(p,ParticleTypes.SOUL_FIRE_FLAME,a,a.add(dir.scale(24)),14);
            }
            for(var e:foes(p,start,25,40,q->{
                Vec3 d=q.position().subtract(start);
                return Math.abs(d.y)<5 && d.dot(dir)>=0 && d.dot(dir)<=24 && Math.abs(d.dot(side))<=5;
            })) {
                if(t==100)ArtImpact.strike(p,c,e,c.u*(2.5+0.8*c.bonus),start,1.2);
                else hit(p,c,e,c.u*1.5);
                if(movable(e)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,60,1));
            }
            sound(p,start,SoundEvents.WITHER_SHOOT,1.4f);
        }
        return t>=100;
    }
    private static boolean abyss(ServerPlayer p,Cast c,int t) {
        if(c.finish || t>=60) {
            BladeSignals.emit(p,c,3,c.origin,c.end);
            boolean full=t>=60;
            for(var e:foes(p,c.end,full?10:7,16,q->true)){
                boolean inner=e.distanceToSqr(c.end)<=49;
                double amount=c.u*ArtChecks.abyssEnd(full,inner,c.manaLayers,c.bonus);
                if(inner)ArtImpact.strike(p,c,e,amount,c.end,1.3);
                else hit(p,c,e,amount);
            }
            dust(p,ParticleTypes.EXPLOSION,c.end,5,1);
            sound(p,c.end,SoundEvents.GENERIC_EXPLODE.value(),0.75f);
            return true;
        }
        if(t%4==0) {
            dust(p,ParticleTypes.PORTAL,c.end,16,0.55);
            for (var e:foes(p,c.end,10,16,q->true)) {
                if(movable(e)) e.push(c.end.subtract(e.position()).normalize().scale(0.35));
                if(t%20==0) hit(p,c,e,c.u);
            }
            if (c.bonus<12) for(var proj:p.level().getEntitiesOfClass(Projectile.class,new AABB(c.end,c.end).inflate(10),
                    q->(q instanceof Arrow || q instanceof SpectralArrow || q instanceof SmallFireball)
                    && q.getDeltaMovement().lengthSqr()>0.0001
                    && q.getOwner() instanceof LivingEntity shooter && hostile(p,shooter)
                    && q.distanceToSqr(c.end)<100 && clear(p,c.end,q.position()))) {
                proj.discard();
                if(++c.bonus==12) break;
            }
        }
        return false;
    }
    private static double side(Vec3 a,Vec3 b,Vec3 p) { return (b.x-a.x)*(p.z-a.z)-(b.z-a.z)*(p.x-a.x); }
    private static boolean inside(Cast c,Vec3 point) {
        var a=c.points.get(0);var b=c.points.get(1);var d=c.points.get(2);
        double x=side(a,b,point),y=side(b,d,point),z=side(d,a,point);
        return x>=0&&y>=0&&z>=0 || x<=0&&y<=0&&z<=0;
    }
    private static boolean stars(ServerPlayer p, Cast c,int t) {
        FormMotion.starSpeed(p,c,t);
        if(t<=160 && t%5==0 && c.points.size()>=2) {
            Vec3 a=c.origin, b=c.points.get(1), axis=b.subtract(a).multiply(1,0,1);
            if (axis.lengthSqr()>0.01) for (var e:foes(p,a,12,32,Techniques::movable)) {
                var d=e.position().subtract(a);
                double along=d.dot(axis)/axis.lengthSqr();
                int sign=side(a,b,e.position())>=0?1:-1;
                Integer last=c.counts.put(e.getUUID(),sign);
                if(along>=0 && along<=1 && last!=null && last!=sign)
                        IceControl.slow(e,11,.4,20);
            }
        }
        if(t<=160 && t%10==0) {
            for(var point:c.points) dust(p,ParticleTypes.END_ROD,point.add(0,0.4,0),6,0.22);
        }
        if(t<=160 && t%40==0) {
            for(var e:foes(p,c.origin,12,32,q->true)) {
                ray(p,ParticleTypes.END_ROD,e.position().add(0,5,0),e.position(),6);
                hit(p,c,e,c.u*0.75);
            }
        }
        if(t>=170 && t%10==0) {
            boolean closed=c.points.size()==3;
            BladeSignals.emit(p,c,!closed||t>=190?3:2,c.origin,p.position());
            for(var e:foes(p,c.origin,closed?12:5,32,q->!closed||inside(c,q.position()))) {
                dust(p,ParticleTypes.FIREWORK,e.getEyePosition(),10,0.4);
                if(!closed||t>=190)ArtImpact.strike(p,c,e,c.u*(closed?2:3),c.origin,.83);
                else hit(p,c,e,c.u*2);
            }
            sound(p,c.origin,SoundEvents.AMETHYST_BLOCK_CHIME,1.2f);
            return !closed || t>=190;
        }
        return false;
    }
}
