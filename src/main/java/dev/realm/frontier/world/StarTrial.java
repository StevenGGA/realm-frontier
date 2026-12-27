package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import static dev.realm.frontier.world.WorldLife.*;

import dev.realm.frontier.magic.ForceArt;
import dev.realm.frontier.magic.Magic;
import java.util.*;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

/** No summoned targets or chunk tickets. The server checks the same aim point it shows. */
final class StarTrial {
    static final String[] BOONS={"疾行","急迫","夜视","抗性提升","力量","水下呼吸"};
    private static final DustParticleOptions GOLD=new DustParticleOptions(new Vector3f(1f,.72f,.05f),1.7f);
    private static final DustParticleOptions JADE=new DustParticleOptions(new Vector3f(.05f,.94f,1f),1.7f);
    private static final Map<ServerPlayer,StarPath> trials=new WeakHashMap<>();

    static void register() {
        NeoForge.EVENT_BUS.addListener(StarTrial::tick);
        NeoForge.EVENT_BUS.addListener(StarTrial::logout);
        NeoForge.EVENT_BUS.addListener(StarTrial::travel);
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) trials.remove(p);
    }
    private static void travel(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) trials.remove(p);
    }

    static void brief(ServerPlayer p, WorldLedger a, long before) {
        WarFront f=a.fronts.get(p.getUUID());
        if (f==null || f.lastReport<=before) return;
        say(p,"山河军报 · "+f.report+(f.battle!=null?" 下阵可重新传令。":
              f.ink>0?" 「六国烽火」有 "+f.ink+" 份星墨待领。":""));
    }

    static void start(ServerPlayer p, Town town) {
        if (!near(p,town) || town.id<0 || town.id>=6 || sim(p).towns.get(town.id)!=town) return;
        if (trials.containsKey(p)) {say(p,"试炼尚未结束，继续追星。");p.closeContainer();return;}
        WorldLedger a=sim(p);
        if (a.destinations.remove(p.getUUID())!=null) dirty(p);
        WarFront.Battle b=WarFront.view(a,p.getUUID()).battle;
        trials.put(p,new StarPath(town.id,p.getYRot(),b));
        p.closeContainer();
        say(p,town.name+" · 目光跟随星心，青色松开潜行，金色按住潜行。破三颗即胜，出城则中止。");
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        StarPath s=trials.get(p);
        if (s==null) return;
        WorldLedger a=sim(p);
        Town t=a.towns.get(s.town);
        if (!near(p,t)) {
            trials.remove(p);
            say(p,"已离开"+t.name+"的星阵。返回城内可以重试。");
            return;
        }
        if (s.elapsed<StarPath.PREP) {
            if (s.elapsed%5==0) bar(p,"§b青星松开潜行   §6金星按住潜行   §f瞄准星心");
        } else if (!s.taken) {
            Vec3 dir=Vec3.directionFromRotation(s.pitch(),s.yaw());
            Vec3 point=p.getEyePosition().add(dir.scale(2.8));
            if (s.elapsed%2==0)
                p.serverLevel().sendParticles(p,s.crouch()?GOLD:JADE,true,
                    point.x,point.y,point.z,4,.05,.05,.05,.01);
            float turn=Mth.wrapDegrees(s.yaw()-p.getYRot()), tilt=s.pitch()-p.getXRot();
            if (s.sample(turn,tilt,p.isShiftKeyDown())) {
                ForceArt.burst(p.serverLevel(),point,dir,false);
                p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,.7f,1f+s.wins*.1f);
                bar(p,"§a破星 "+s.wins+"/5   §f"+(s.wins>=3?"已过关，继续追星":"还差 "+(3-s.wins)+" 颗"));
            } else if (s.elapsed%3==0) {
                String direction=(turn>6?"→":turn< -6?"←":"")+(tilt>6?"↓":tilt< -6?"↑":"");
                bar(p,"第 "+(s.wave()+1)+"/5 星  "+(s.crouch()?"§6按住潜行":"§b松开潜行")
                    +"  §f"+(direction.isEmpty()?"保持准心":direction)+"  已破 "+s.wins+" 颗");
            }
        }
        if (!s.advance()) return;
        trials.remove(p);
        if (!s.cleared()) {
            bar(p,"§c阵势未破 · 再试一次");
            say(p,t.name+" · 已破 "+s.wins+"/5 颗，需三颗。可在六国烽火页立即重试。");
            return;
        }
        boolean first=WarFront.seal(a,p.getUUID(),t.id);
        boolean guided=WarFront.guide(a,p.getUUID(),t.id,s.battle,s.round);
        if (first || guided) dirty(p);
        if (first) Banners.claim(p);
        p.addEffect(new MobEffectInstance(switch(t.id) {
            case 0 -> MobEffects.MOVEMENT_SPEED;
            case 1 -> MobEffects.DIG_SPEED;
            case 2 -> MobEffects.NIGHT_VISION;
            case 3 -> MobEffects.DAMAGE_RESISTANCE;
            case 4 -> MobEffects.DAMAGE_BOOST;
            default -> MobEffects.WATER_BREATHING;
        },2400,0));
        Magic.inspire(p,t.id,t.name);
        bar(p,"§6"+t.name+"  "+s.wins+"/5 星   "+BOONS[t.id]+" 2 分钟");
        say(p,t.name+" · "+(first?"新获传承印和星墨。":"祝福已续。")
            +(guided?"阵眼已破，边军本阵退敌更快，折损更少。":s.battle!=0?"军阵已变或本阵已获助战。":"")
            +" "+Banners.seals(p)+"/6 印 · "+a.fronts.get(p.getUUID()).rank());
    }
    private static void bar(ServerPlayer p,String message) {p.displayClientMessage(Component.literal(message),true);}
}
