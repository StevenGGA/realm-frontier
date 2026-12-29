package mcc.live;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/** Impulse only on confirmed hits on ordinary hostile mobs. No terrain/explosion edits. */
final class ArtImpact {
    static boolean strike(ServerPlayer p,Arts.Cast c,LivingEntity e,double damage,Vec3 center,double strength){
        if(!c.hits.strike(p,c,e,damage,true))return false;
        if(!e.isAlive()||!Techniques.movable(e)||e.isPassenger()||e.isVehicle())return true;
        Vec3 delta=e.position().subtract(center).multiply(1,0,1);
        if(delta.lengthSqr()<.09)delta=e.position().subtract(p.position()).multiply(1,0,1);
        if(delta.lengthSqr()<.09)delta=p.getLookAngle().multiply(1,0,1);
        double power=Math.clamp(1-e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE),0,1)*strength;
        Vec3 d=delta.normalize().scale(power);
        e.push(d.x,Math.min(.41,.13+.27*strength)*power,d.z);
        e.hasImpulse=true;
        return true;
    }
}
