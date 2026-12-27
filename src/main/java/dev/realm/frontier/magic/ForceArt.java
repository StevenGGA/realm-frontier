package dev.realm.frontier.magic;

import dev.realm.frontier.Frontier;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import org.joml.Vector3f;
import static io.redspace.ironsspellbooks.registries.ParticleRegistry.*;

/** Server effects sent only to nearby viewers. No simulated particles or persistent entities. */
public final class ForceArt {
    private ForceArt() {}
    private static final DeferredRegister<ParticleType<?>> TYPES = DeferredRegister.create(Registries.PARTICLE_TYPE, Frontier.ID);
    public static final DeferredHolder<ParticleType<?>,SimpleParticleType> SEAL =
        TYPES.register("seal_glow", () -> new SimpleParticleType(false) {});
    static void register(IEventBus bus) { TYPES.register(bus); }
    private static final DustParticleOptions JADE = new DustParticleOptions(new Vector3f(.23f, .96f, .80f), .93f);
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(.98f, .64f, .21f), .92f);
    // Borrow the installed Iron's providers. A larger grid changes the visual sequence, not the packet budget.
    static SimpleParticleType color(Weave pattern,int index){
        int size=pattern.load();
        if(size==0)return SEAL.get();
        int chosen=Math.floorMod(index,size);
        if(pattern.reversed())chosen=size-1-chosen;
        for(int i=0;i<pattern.cells().length();i++){
            Weave.Glyph g=pattern.glyph(i);
            if(g==Weave.Glyph.EMPTY||chosen--!=0)continue;
            return switch(g){
                case SEEK -> WISP_PARTICLE.get();
                case REPEL -> EMBER_PARTICLE.get();
                case BEAM -> ELECTRICITY_PARTICLE.get();
                case SPIN -> UNSTABLE_ENDER_PARTICLE.get();
                case BRAKE -> SNOWFLAKE_PARTICLE.get();
                case DRIVE -> SOUL_FIRE_PARTICLE.get();
                case PULSE -> FIREFLY_PARTICLE.get();
                case ECHO -> FALLING_SPARKLE_PARTICLE.get();
                case EMPTY -> SEAL.get();
            };
        }
        return SEAL.get();
    }
    static void flourish(ServerLevel level, Vec3 center, Vec3 direction, boolean internal, Weave pattern){
        burst(level,center,direction,internal);
        for(int i=0;i<Math.min(3,pattern.load());i++){
            Vec3 c=center.add(direction.normalize().scale(.17*i));
            level.sendParticles(color(pattern,i),c.x,c.y,c.z,2+pattern.gain(),.21,.13,.21,.036);
        }
    }
    public static void burst(ServerLevel level, Vec3 center, Vec3 direction, boolean internal) {
        Vec3 axis=direction.lengthSqr()<1e-6 ? new Vec3(0,1,0) : direction.normalize();
        Vec3 x=axis.cross(Math.abs(axis.y)>.95?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();
        Vec3 y=axis.cross(x);
        for(int i=0;i<12;i++){
            double t=i*Math.PI/6;
            Vec3 c=center.add(x.scale(Math.cos(t)*(internal?.48:.68))).add(y.scale(Math.sin(t)*(internal?.48:.68)));
            level.sendParticles(i%3==0 ? GOLD:JADE,c.x,c.y,c.z,1,.025,.025,.025,0);
        }
        level.sendParticles(SEAL.get(),center.x,center.y,center.z,internal?2:4,.19,.12,.19,.035);
    }
    public static void arc(ServerLevel level, Vec3 start, Vec3 end) {
        Vec3 delta=end.subtract(start);
        for (int i=1;i<=9;i++) {
            double u=i/10d;
            Vec3 c=start.add(delta.scale(u)).add(0,Math.sin(u*Math.PI)*.48,0);
            level.sendParticles(i%3==0?GOLD:JADE,c.x,c.y,c.z,2,.04,.04,.04,0);
        }
        burst(level,end,delta,false);
    }
}
