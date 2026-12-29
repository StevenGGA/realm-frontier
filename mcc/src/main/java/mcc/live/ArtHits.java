package mcc.live;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static mcc.live.Arts.*;

/** One ledger per cast. Direct damage still passes through NeoForge and vanilla hurt protection. */
final class ArtHits {
    private static final boolean TRACE=Boolean.getBoolean("mcc.traceArts");
    private static final ResourceLocation FRACTURE=ResourceLocation.parse("mcc:armor_fracture");
    private static final Map<LivingEntity,Long> fractures=new IdentityHashMap<>();
    private final Map<UUID,Long> nextProc=new HashMap<>(),nextExtra=new HashMap<>();
    private final Map<UUID,Integer> ice=new HashMap<>();
    private final Set<UUID> embers=new HashSet<>();
    private double leeched;
    private boolean echoed,guarded;
    private UUID lastRapidTarget;
    private long nextShock;
    private static final int DELAY=10;

    // A 10-tick echo can collide with the charged arrow's burst, rapid cuts or gun rounds.
    // Resolve it after recovery without mutating the victim's invulnerability timer.
    void finish(ServerPlayer p,Cast c){
        if(lastRapidTarget!=null && p.serverLevel().getEntity(lastRapidTarget) instanceof LivingEntity e
                && hostile(p,e) && p.hasLineOfSight(e))
            schedule(p,c,e,e.getEyePosition().add(0,2,0),false,c.build.level("echo"));
    }

    record After(long due,UUID victim,Vec3 from,Vec3 endpoint,double amount,boolean lightning,int art) {}
    static void advance(ServerPlayer p,State s){
        long now=time(p);
        while(!s.after.isEmpty() && s.after.peekFirst().due<=now){
            After a=s.after.removeFirst();
            if(!(p.serverLevel().getEntity(a.victim) instanceof LivingEntity e)||!hostile(p,e)
                    ||e.position().distanceToSqr(a.endpoint)>64||p.distanceToSqr(e)>104*104
                    ||!p.hasLineOfSight(e)||!clear(p,a.from,e.getEyePosition()))continue;
            float hp=e.getHealth();
            // Explicitly bypass this ledger for derived attacks; do not reset i-frames.
            if(!Mcc.hit(p,e,(float)a.amount))continue;
            ray(p,a.lightning?ParticleTypes.ELECTRIC_SPARK:ParticleTypes.ENCHANTED_HIT,a.from,e.getEyePosition(),11);
            dust(p,a.lightning?ParticleTypes.ELECTRIC_SPARK:ParticleTypes.END_ROD,e.getEyePosition(),7,.34);
            if(TRACE)System.out.println("[MCC-BD] extra="+(a.lightning?"shock":"echo")+" art="+a.art+" target="+e.getId()+" loss="+(hp-e.getHealth()));
        }
    }
    private void schedule(ServerPlayer p,Cast c,LivingEntity e,Vec3 from,boolean lightning,int level){
        long now=time(p);
        if(nextExtra.getOrDefault(e.getUUID(),0L)>now)return;
        nextExtra.put(e.getUUID(),now+20);
        state(p).after.addLast(new After(now+DELAY,e.getUUID(),from,e.position(),
            c.u*(lightning?.2+.16*level:.3+.20*level),lightning,c.n));
    }
    private void arc(ServerPlayer p,Cast c,LivingEntity victim,int level){
        long now=time(p);
        if(nextShock>now)return;
        var targets=foes(p,victim.position(),5+level,1,e->e!=victim&&p.hasLineOfSight(e)
                &&nextExtra.getOrDefault(e.getUUID(),0L)<=now);
        if(targets.isEmpty())return;
        nextShock=now+20;
        schedule(p,c,targets.getFirst(),victim.getEyePosition(),true,level);
    }
    private static void breakArmor(LivingEntity e,int level,long now){
        var a=e.getAttribute(Attributes.ARMOR);
        if(a==null||a.getBaseValue()==0&&a.getValue()==0)return;
        var old=a.getModifier(FRACTURE);
        double broken=Math.min(6,level+(old==null?0:-old.amount()));
        a.addOrUpdateTransientModifier(new AttributeModifier(FRACTURE,-broken,AttributeModifier.Operation.ADD_VALUE));
        fractures.put(e,now+60);
    }
    static void leave(Entity entity){
        if(entity instanceof LivingEntity e&&fractures.remove(e)!=null){
            var a=e.getAttribute(Attributes.ARMOR);
            if(a!=null)a.removeModifier(FRACTURE);
        }
    }
    static void expire(){
        if(!fractures.isEmpty())for(var e:List.copyOf(fractures.keySet()))
            if(!e.isAlive()||e.level().getGameTime()>=fractures.get(e))leave(e);
    }
    static void stop(){for(var e:List.copyOf(fractures.keySet()))leave(e);}
    private static double life(ServerPlayer p){
        return origin(p,10)&&data(p).getBoolean("soulBorn")?MagicData.getPlayerMagicData(p).getMana()/10.:p.getHealth();
    }
    private void drain(ServerPlayer p,ArtBuild build,double loss,int level){
        if(data(p).getLong("fireUntil")>0||!p.isAlive())return;
        double room=Math.min(build.maxLeech,.25*Lights.healthBasis(p))-leeched;
        if(room<=0)return;
        // Fates.heal will apply 天厌's recovery bonus or route 天眷's recovery to mana.
        double bonus=origin(p,1)?Math.min(1,attr(p,io.redspace.ironsspellbooks.api.registry.AttributeRegistry.MANA_REGEN)*.5):0;
        double before=life(p);
        double received=p.getAttributeValue(io.redspace.ironslib.registry.IronsLibRegistries.AttributeRegistry.HEALING_RECEIVED);
        p.heal((float)Math.min(room/((1+bonus)*Math.max(1,received)),loss*.04*level));
        double actual=Math.max(0,life(p)-before);
        leeched+=actual;
        if(actual>0)dust(p,ParticleTypes.HEART,p.position().add(0,1.6,0),1,.18);
    }
    boolean strike(ServerPlayer p,Cast c,LivingEntity e,double amount,boolean finisher){
        if(!hostile(p,e)||p.level()!=e.level()||!Double.isFinite(amount)||amount<=0)return false;
        ArtBuild b=c.build;
        UUID id=e.getUUID();
        long now=time(p);
        boolean proc=nextProc.getOrDefault(id,0L)<=now;
        boolean crit=proc&&c.n!=1&&b.level("crit")>0&&p.getRandom().nextFloat()<.10*b.level("crit");
        boolean shatter=finisher&&ice.getOrDefault(id,0)>0;
        boolean flare=finisher&&embers.contains(id)&&e.isOnFire();
        double bonus=(crit?.50:0)+(shatter?.06*ice.get(id):0)+(flare?.06*b.level("fire"):0);
        float before=e.getHealth();
        if(!Mcc.hit(p,e,(float)(amount*(1+bonus))))return false;
        double loss=Math.max(0,before-e.getHealth());
        if(loss<=0)return true;
        boolean deferEcho=c.n==3||c.n==5||c.n==4&&c.damage>=1.5;
        if(deferEcho && b.level("echo")>0 && e.isAlive() && (c.n!=4||lastRapidTarget==null))lastRapidTarget=id;
        if(crit)dust(p,ParticleTypes.CRIT,e.getEyePosition(),12,.42);
        if(shatter){ice.remove(id);dust(p,ParticleTypes.SNOWFLAKE,e.getEyePosition(),18,.52);}
        if(flare){embers.remove(id);dust(p,ParticleTypes.FLAME,e.getEyePosition(),16,.52);}
        if(proc){
            nextProc.put(id,now+20);
            if(b.level("leech")>0)drain(p,b,loss,b.level("leech"));
            if(!guarded&&b.level("guard")>0){
                guarded=true;
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,20+20*b.level("guard"),0,false,true,true));
            }
            if(e.isAlive()){
                if(origin(p,6))Fates.awaken(p,e);
                if(b.level("break")>0)breakArmor(e,b.level("break"),now);
                if(b.level("fire")>0&&!e.fireImmune()&&!e.isInWaterOrRain()){
                    e.igniteForSeconds(1+b.level("fire"));
                    embers.add(id);
                    dust(p,ParticleTypes.FLAME,e.getEyePosition(),5,.27);
                }
                if(b.level("frost")>0){
                    int stacks=ice.merge(id,b.level("frost"),(a,x)->Math.min(3,a+x));
                    if(!e.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES)){
                        e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,48,stacks-1,false,true,true));
                        if(!e.isOnFire()&&e.canFreeze())e.setTicksFrozen(Math.min(e.getTicksRequiredToFreeze()-1,e.getTicksFrozen()+35*stacks));
                    }
                    dust(p,ParticleTypes.SNOWFLAKE,e.getEyePosition(),6,.3);
                }
                if(!deferEcho&&!echoed&&b.level("echo")>0){
                    echoed=true;
                    schedule(p,c,e,e.getEyePosition().add(0,2,0),false,b.level("echo"));
                }
            }
            if(b.level("shock")>0)arc(p,c,e,b.level("shock"));
        }
        if(TRACE)System.out.println("[MCC-BD] hit art="+c.n+" age="+(now-c.start)+" target="+e.getId()+" loss="+loss
            +" proc="+proc+" crit="+crit+" shatter="+shatter+" flare="+flare+" leechTotal="+leeched+" armor="+e.getArmorValue());
        return true;
    }
}
