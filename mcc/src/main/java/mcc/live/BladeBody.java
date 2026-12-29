package mcc.live;

import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.core.util.Vec3f;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import static java.lang.Math.*;
import static mcc.live.BladePose.ease;

/** Only the bridge below links against the optional client mod. No first-person hand hooks. */
public final class BladeBody {
    @SubscribeEvent public static void render(RenderPlayerEvent.Pre event) {
        if (BladeShow.show.isEmpty() || !(event.getEntity() instanceof AbstractClientPlayer player)
                || player.level()!=BladeShow.world || !ModList.get().isLoaded("playeranimator")) return;
        for (var s:BladeShow.show) if (s.who==player.getId()) {
            BladePoseLayer.attach(player);
            return;
        }
    }
}

/** One layer lives on each caster, so leaving the world also discards its animation state. */
final class BladePoseLayer implements IAnimation {
    private static final ResourceLocation ID=ResourceLocation.fromNamespaceAndPath("mcc","blade_body");
    private final AbstractClientPlayer player;
    private BladePose pose;
    private double weight,plant,side;
    private int art;

    private BladePoseLayer(AbstractClientPlayer player) { this.player=player; }
    static void attach(AbstractClientPlayer player) {
        var data=PlayerAnimationAccess.getPlayerAssociatedData(player);
        if(data.get(ID)!=null) return;
        var layer=new BladePoseLayer(player);
        PlayerAnimationAccess.getPlayerAnimLayer(player).addAnimLayer(2500,layer);
        data.set(ID,layer);
    }
    @Override public boolean isActive() { return pose!=null && weight>0; }

    @Override public void setupAnim(float partial) {
        pose=null;
        if(BladeShow.show.isEmpty() || player.level()!=BladeShow.world || !player.isAlive()
                || player.isSpectator() || player.isSleeping() || player.isPassenger()
                || player.isVisuallySwimming() || player.isFallFlying()) return;
        BladeShow.Scene cue=null, opening=null;
        double now=BladeShow.clock();
        for(int i=BladeShow.show.size()-1;i>=0;i--) {
            var s=BladeShow.show.get(i);
            if(s.who!=player.getId() || now-s.birth>s.life) continue;
            // The second line/arrow hit and individual frozen targets have no new player action.
            if((s.n==1||s.n==4) && s.p!=0 || s.n==8 && (s.p==1||s.p==3)) continue;
            if(cue==null) cue=s;
            if(s.p==0 && cue.same(s)) { opening=s; break; }
        }
        if(cue==null) return;
        art=cue.n;
        int phase=cue.p;
        double t=max(0,now-cue.birth), life=cue.life;
        side=player.getMainArm()==HumanoidArm.RIGHT?1:-1;
        plant=1-.83*ease(player.walkAnimation.speed(partial)/.6);
        if(art==6) {
            // Phase 3 replaces the opening scene. Re-anchor on the five-second impact.
            if(phase==3) t+=4.50;
            else if(phase!=0) t+=opening==null ? 1 : clamp(round(cue.birth-opening.birth),1,4);
            pose=BladePose.at(6,phase,t);
            weight=ease(t/.14)*ease((6.08-t)/.43);
            return;
        }
        pose=BladePose.at(art,phase,t);
        weight=ease(t/(phase==0?.10:.055))*ease((life-t)/.21);
        if(art==3 && phase!=0) weight=ease((life-t)/.23);
        if(art==11 && phase==1) weight=ease(t/.08)*ease((1.1-t)/.33);
        if(art==11 && phase==0 || art==12 && phase==0) weight*=ease((2.12-t)/.58);
        if(art==12 && phase==3) weight*=ease((1.18-t)/.49);
        if(opening!=null && opening!=cue && (art==2 || art==5 || art==7 || art==9)) {
            double baseAge=max(0,now-opening.birth);
            pose=BladePose.at(art,0,baseAge).mix(pose,weight);
            weight=ease((opening.life-baseAge)/.22);
        }
    }

    private Vec3f rotate(Vec3f v,double x,double y,double z,double w) {
        return new Vec3f((float)(v.getX()*(1-w)+toRadians(x)*w),
                         (float)(v.getY()*(1-w)+toRadians(y)*w*side),
                         (float)(v.getZ()*(1-w)+toRadians(z)*w*side));
    }
    @Override public Vec3f get3DTransform(String part,TransformType type,float partial,Vec3f v) {
        if(!isActive()) return v;
        BladePose k=pose;
        if(type==TransformType.POSITION && part.equals("body")) {
            double sink=.72*(1-cos(toRadians(k.stride()))*cos(toRadians(k.spread())));
            return v.add(new Vec3f((float)(-.004*k.bank()*weight*side),
                    (float)(-sink*weight*plant),(float)(-.002*k.lean()*weight)));
        }
        if(type!=TransformType.ROTATION) return v;
        boolean main=part.startsWith("right")== (side>0);
        return switch(part) {
            case "body" -> rotate(v,-k.lean(),k.turn(),k.bank(),weight);
            case "head" -> rotate(v,k.gaze()-k.lean(),k.turn()*.79,-k.bank()*.7,weight*.87);
            case "rightArm","leftArm" -> main
                ? rotate(v,k.ax(),k.ay(),k.az(),weight)
                : rotate(v,k.bx(),k.by(),k.bz(),weight);
            case "rightLeg","leftLeg" -> {
                // Compensate for the pelvis pitch while retaining the vanilla running cycle.
                double sign=main?1:-1;
                yield rotate(v,-k.lean()-sign*k.stride()*plant+toDegrees(v.getX())*(1-plant),
                        k.turn()*.72+sign*9,sign*k.spread()*plant-k.bank(),weight);
            }
            case "rightItem","leftItem" -> main && k.wrist()!=0 ? rotate(v,-k.wrist(),0,0,weight) : v;
            default -> v;
        };
    }
}
