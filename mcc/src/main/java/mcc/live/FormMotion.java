package mcc.live;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import static mcc.live.Arts.*;
import static io.redspace.ironsspellbooks.api.registry.AttributeRegistry.CASTING_MOVESPEED;

/** Only transient form modifiers. Never resize the collision box or grant unrestricted flight. */
final class FormMotion {
    static void begin(ServerPlayer p, Cast c) {
        boolean giant=c.n==2;
        var id=ResourceLocation.parse(ID[c.n]);
        p.getAttribute(Attributes.MOVEMENT_SPEED).addOrUpdateTransientModifier(
            new AttributeModifier(id,giant?0.20:0.15, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).addOrUpdateTransientModifier(
            new AttributeModifier(id,giant?0.9:0.7, AttributeModifier.Operation.ADD_VALUE));
        c.sprinting=p.isSprinting();
    }
    static void end(ServerPlayer p, Cast c) {
        if(c.n!=2 && c.n!=5 && c.n!=11) return;
        var id=ResourceLocation.parse(ID[c.n]);
        p.getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(id);
        if (c.n!=11) p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).removeModifier(id);
        else if(p.getAttribute(CASTING_MOVESPEED)!=null)p.getAttribute(CASTING_MOVESPEED).removeModifier(id);
    }

    static void starSpeed(ServerPlayer p,Cast c,int t) {
        var id=ResourceLocation.parse(ID[11]);
        var move=p.getAttribute(Attributes.MOVEMENT_SPEED);
        boolean inside=t<160 && c.origin.distanceToSqr(p.position())<=144;
        if (inside && !move.hasModifier(id))
            move.addTransientModifier(new AttributeModifier(id,0.35,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else if (!inside && move.hasModifier(id)) move.removeModifier(id);
        var cast=p.getAttribute(CASTING_MOVESPEED);
        if(cast==null)return;
        var old=cast.getModifier(id);
        double base=cast.getValue()/(old==null?1:1+old.amount());
        double bonus=inside?ArtChecks.castingBonus(base):0;
        if(bonus<=0){
            if(old!=null)cast.removeModifier(id);
        }else if(old==null || Math.abs(old.amount()-bonus)>1e-8){
            cast.addOrUpdateTransientModifier(new AttributeModifier(id,bonus,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    static void jump(ServerPlayer p,State s) {
        Cast c=s.casts.getOrDefault(2,s.casts.get(5));
        if (c==null || time(p)<c.jumpAt || c.finish || p.isPassenger()) return;
        double height=0;
        for (int i=1;i<=20;i++) {
            if(!p.level().noCollision(p,p.getBoundingBox().move(0,i*0.25,0))) break;
            height=i*0.25;
        }
        if(height<1.5) return;
        // The normal travel loop retains collision and gravity, including under low roofs.
        Vec3 v=p.getDeltaMovement();
        p.setDeltaMovement(v.x,Math.min(0.88,Math.sqrt(0.15*height)),v.z);
        p.hurtMarked=true;
        c.jumpAt=time(p)+(c.n==5?60:12);
        c.airborne=true;
        s.noFallUntil=time(p)+60;
        ring(p,ParticleTypes.CLOUD,p.position(),1,15);
    }

    static void step(ServerPlayer p,Cast c,int t) {
        if(c.airborne && p.onGround() && t>2) {
            c.airborne=false;
            if(c.n==2) {
                ring(p,ParticleTypes.CRIT,p.position(),4,24);
                for(var e:foes(p,p.position(),4,12,Techniques::movable))
                    e.knockback(0.55,p.getX()-e.getX(),p.getZ()-e.getZ());
            }
        }
        if(c.n==5 && p.isSprinting() && !c.sprinting && time(p)>=c.sprintAt && p.onGround() && !p.isPassenger()) {
            Vec3 from=p.position(), to=from, dir=Vec3.directionFromRotation(0,p.getYRot());
            for(int i=1;i<=24;i++) {
                Vec3 off=dir.scale(i*0.25);
                var box=p.getBoundingBox().move(off);
                var pos=BlockPos.containing(from.add(off));
                if (!p.level().isLoaded(pos) || !p.level().getWorldBorder().isWithinBounds(box)
                        || !p.level().noCollision(p,box) || p.level().noCollision(p,box.move(0,-0.4,0))
                        || !p.level().getFluidState(pos).isEmpty() || p.level().getBlockState(pos).is(net.minecraft.tags.BlockTags.FIRE)) break;
                to=from.add(off);
            }
            if (to.distanceToSqr(from)>0.01) {
                p.connection.teleport(to.x,to.y,to.z,p.getYRot(),p.getXRot());
                ray(p,ParticleTypes.ELECTRIC_SPARK,from.add(0,1,0),to.add(0,1,0),14);
                sound(p,to,SoundEvents.IRON_TRAPDOOR_CLOSE,1.6f);
                c.sprintAt=time(p)+60;
            }
        }
        c.sprinting=p.isSprinting();
    }
}
