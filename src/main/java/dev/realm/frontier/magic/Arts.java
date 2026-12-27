package dev.realm.frontier.magic;

import dev.realm.frontier.Panel;
import dev.realm.frontier.magic.Practice.Art;
import dev.realm.frontier.magic.Weave.V;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;

/** Reactive forms use learned, bounded fields. No client-side cast or periodic entity scan. */
final class Arts {
    private Arts() {}

    static final class Cooldowns {
        private final int[] last = {-40, -40, -40, -40};
        boolean spend(Practice path, Art art, Weave pattern, int tick) {
            int gap = switch (art) {
                case STEP -> 10;
                case STRIKE -> 8;
                case WARD -> 18;
                case BREATH -> throw new IllegalArgumentException("Breathing uses training events");
            };
            if (path.resting() || tick - last[art.ordinal()] < gap || !path.viable(pattern)
                    || !path.expend(cost(art, pattern))) return false;
            last[art.ordinal()] = tick;
            return true;
        }
    }

    static int cost(Art art, Weave w) {
        return switch (art) {
            case STEP -> 8 + w.cost(false) * 3;
            case STRIKE -> 6 + w.cost(true) * 3;
            case WARD -> 10 + w.cost(true) * 4;
            case BREATH -> w.cost(false);
        };
    }

    // Resolve four short beats, including pulse and echo. Values stay local to the cast, not a script.
    static V motion(Weave w, V initial, int focus, int body) {
        if (w.load() == 0) return V.ZERO;
        V velocity = initial.limit(1), delta = V.ZERO, prev = V.ZERO;
        V aim = new V(0,0,1.5);
        for (int i = 0; i < 4; i++) {
            prev = w.force(aim, velocity, prev, i, focus, body);
            delta = delta.add(prev);
            velocity = velocity.add(prev).limit(1.2);
            aim = aim.sub(velocity.mul(.25));
        }
        return delta.limit(.95 + .05 * body);
    }

    static V leap(Weave w, V initial, int focus, int body) {
        V f = motion(w, initial, focus, body);
        return new V(f.x() * .52, Math.clamp(.58*f.y()+.17*f.z(), -.20, .37), f.z() * .44).limit(.60);
    }

    // Positive forward impulse opposes an incoming blow. Never grant total immunity.
    static float absorbed(Weave w, float amount, int focus, int body) {
        V f = motion(w, new V(0,0,-.75), focus, body);
        double fraction = Math.clamp(f.z() * .42, 0, .55);
        return (float) Math.min(Math.max(0, amount) * fraction, 2.5 + body * .5);
    }

    private record Axes(Vec3 right, Vec3 front) {
        static Axes facing(double yaw) {
            double a = Math.toRadians(yaw);
            return new Axes(new Vec3(-Math.cos(a), 0, -Math.sin(a)), new Vec3(-Math.sin(a),0,Math.cos(a)));
        }
        V local(Vec3 v) { return new V(v.dot(right), v.y, v.dot(front)); }
        Vec3 world(V v) { return right.scale(v.x()).add(0,v.y(),0).add(front.scale(v.z())); }
    }

    private static boolean ready(ServerPlayer p) {
        return p.isAlive() && !p.isFakePlayer() && !p.isSpectator() && !p.isShiftKeyDown()
            && !p.isSleeping() && !p.isPassenger() && !Magic.holding(p);
    }

    static void jump(LivingEvent.LivingJumpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !ready(p) || p.getAbilities().flying
                || p.isFallFlying() || p.isInWater() || p.isInLava()) return;
        Practice path = Practice.of(p);
        Weave step = path.form(Art.STEP);
        if (step.load() == 0 || path.resting()) return;
        Axes axes = Axes.facing(p.getYRot());
        Vec3 old = p.getDeltaMovement();
        Vec3 impulse = axes.world(leap(step, axes.local(old), path.focus(), path.body()));
        Vec3 next = old.add(impulse);
        if (impulse.lengthSqr() < 1E-6 || !Double.isFinite(next.lengthSqr()) || next.lengthSqr() > 1.8
                || !Magic.session(p).arts.spend(path, Art.STEP, step, p.tickCount)) return;
        p.setDeltaMovement(next);
        p.hurtMarked = true;
        ForceArt.flourish(p.serverLevel(), p.position().add(0,.15,0), impulse, true, step);
    }

    static void guard(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !ready(p) || !(event.getSource().getEntity() instanceof Enemy)
                || event.getNewDamage() <= 0) return;
        Practice path = Practice.of(p);
        Weave ward = path.form(Art.WARD);
        if (ward.load() == 0 || path.resting()) return;
        float reduction = absorbed(ward, event.getNewDamage(), path.focus(), path.body());
        if (reduction <= .01f || !Magic.session(p).arts.spend(path, Art.WARD, ward, p.tickCount)) return;
        event.setNewDamage(event.getNewDamage() - reduction);
        Vec3 from = event.getSource().getSourcePosition();
        ForceArt.flourish(p.serverLevel(), p.getBoundingBox().getCenter(),
            from == null ? p.getLookAngle() : from.subtract(p.position()), true, ward);
    }

    static void strike(LivingDamageEvent.Post event, ServerPlayer p, Cooldowns cooldown) {
        LivingEntity target = event.getEntity();
        if (!ready(p) || event.getSource().getDirectEntity() != p || !event.getSource().is(DamageTypes.PLAYER_ATTACK)
                || p.distanceToSqr(target) > 36 || !Channel.eligible(p,target)) return;
        Practice path = Practice.of(p);
        if (path.resting()) return;
        // One shared gate for engraved and bare-hand strikes, including every sweep target.
        Weave weapon = Temper.imprint(p.getMainHandItem());
        Weave form = path.viable(weapon) ? weapon : path.form(Art.STRIKE);
        if (form.load() == 0 || !Channel.allowed(p, p.blockPosition()) || !Channel.allowed(p,target.blockPosition())
                || !Channel.loaded(p.serverLevel(), p.getEyePosition(), target.getEyePosition())
                || !p.hasLineOfSight(target)) return;
        Axes axes = Axes.facing(p.getYRot());
        Vec3 old = target.getDeltaMovement();
        V motion = motion(form, axes.local(old), path.focus(), path.body());
        double resistance = Mth.clamp(target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0, 1);
        Vec3 impulse = axes.world(motion).scale(.68 * (1 - resistance));
        Vec3 next = old.add(impulse);
        if (impulse.lengthSqr() < 1E-6 || !Double.isFinite(next.lengthSqr()) || next.lengthSqr() > 3.24
                || !Channel.allowed(p, BlockPos.containing(target.position().add(next)))
                || !cooldown.spend(path, Art.STRIKE, form, p.tickCount)) return;
        target.setDeltaMovement(next);
        target.hasImpulse = true;
        ForceArt.flourish(p.serverLevel(), target.getBoundingBox().getCenter(), impulse, false, form);
    }

    static void wake(PlayerWakeUpEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && p.isAlive() && !p.isFakePlayer() && !p.isSpectator()
                && p.isSleepingLongEnough()) digest(p, Practice.of(p), Practice.RESERVE);
    }

    static void digest(ServerPlayer p, Practice path, int limit) {
        int mind = path.digest(true, limit), body = path.digest(false, limit);
        if (mind + body == 0) return;
        Magic.applyBenefits(p, path);
        Magic.tell(p, "调息 · 性 +" + mind + "  命 +" + body + "  现为性 " + path.focus() + " · 命 " + path.body());
        ForceArt.burst(p.serverLevel(),p.getBoundingBox().getCenter(),new Vec3(0,1,0),true);
    }

    private static Item icon(Art art) {
        return switch (art) {
            case STEP -> Items.RABBIT_FOOT;
            case WARD -> Items.SHIELD;
            case STRIKE -> Items.IRON_SWORD;
            case BREATH -> Items.HEART_OF_THE_SEA;
        };
    }

    private static String tip(Art art) {
        return switch (art) {
            case STEP -> "起跳多出一股力，每半秒最多一次。上排的「矢」适合越障，反向可后跃。小心落差。";
            case STRIKE -> "近战命中普通敌怪时施力。中央「矢」向前推，反向可拉回。刻术武器优先于双臂。";
            case WARD -> "敌怪打中你时，用朝前的力抵消部分伤害。试试中央的「定」，反向或合力不足时不耗气。";
            case BREATH -> "缓行、疾跑或战斗练性命时再攒同等感悟，三四档每次多攒一点，每项最多 " + Practice.RESERVE
                + " 点。蹲稳三秒各消化两点，熟睡醒来结清。空等不会积累。";
        };
    }

    private static String preview(Art art, Weave w, Practice path) {
        int mind = path.focus(), body = path.body();
        if (art == Art.WARD) return String.format(Locale.ROOT,"试挡五点来袭，可化 %.1f 点。", absorbed(w, 5, mind, body));
        if (art == Art.BREATH) return "每多攒一点消耗 " + cost(art,w) + " 气。";
        V f = art == Art.STEP ? leap(w, new V(0,.42,0),mind,body) : motion(w,V.ZERO,mind,body).mul(.68);
        return String.format(Locale.ROOT,"试算增速　右 %+.2f　上 %+.2f　前 %+.2f。",f.x(),f.y(),f.z());
    }

    static void open(ServerPlayer p) {
        Panel.open(p, "行功与炼器", (player, ui) -> {
            Practice path = Practice.of(player);
            Weave chosen = path.selected() > 0 ? path.active() : Weave.EMPTY;
            String name = chosen.load() > 0 ? path.title(path.selected()) : "未选已悟术";
            ui.add(Items.BOOKSHELF, "换术 · " + name, "先选中已收录的术，再点想运气的部位。每处可各运一招。暂按潜行即可收住跳跃、近战、护体和器印。"
                + "\n气海 " + path.energy() + "/" + path.maxEnergy() + "。待调息　性 " + path.stored(true) + "　命 " + path.stored(false), MagicMenu::library);
            for (Art art : Art.values()) {
                int held = path.bound(art);
                String note = tip(art) + (held > 0 ? "\n现用「" + path.title(held) + "」。覆盖原谱时此处失效。" : "");
                if (chosen.load() > 0) note += "\n点此运转「" + name + "」。" + preview(art, chosen, path)
                    + (art == Art.BREATH ? "" : "\n触发耗气 " + cost(art, chosen) + "。");
                String title = art.title + " · " + (held == 0 ? "空" : path.title(held));
                if (chosen.load() > 0) ui.add(icon(art), title, note, who -> {
                    if (!Practice.of(who).bind(art,chosen)) Magic.tell(who,"术谱已变，请重新选择。");
                    else Magic.tell(who, art.title + " · 已运「" + name + "」");
                });
                else ui.info(icon(art), title, note);
                if (held > 0) ui.add(Items.FEATHER,"卸下 · " + art.title,"保留原谱与修为。", who -> Practice.of(who).unbind(art));
            }
            ui.add(Items.AMETHYST_SHARD,"炼器 · 武器刻术","主手或副手拿兵器，用一片紫水晶写入已悟的术式。可以交给修为足够的同伴。",Temper::open);
            ui.add(Items.LEVER,path.resting()?"恢复行功":"全部收功","切换身体、兵器和调息心法的运行，不会清空术谱。已积累的感悟可继续消化。",
                who -> Practice.of(who).toggleArts());
            ui.add(Magic.WAND.get(), "继续悟道", "两阶一圈，最多十一乘十一。", MagicMenu::editor);
        });
    }
}
