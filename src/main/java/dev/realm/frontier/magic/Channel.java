package dev.realm.frontier.magic;

import dev.realm.frontier.Frontier;
import dev.realm.frontier.magic.Weave.V;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Exactly one server-selected body per held gesture. No forced chunks, scans after acquisition or scheduled work. */
final class Channel {
    private final UUID target;
    private final Weave pattern;
    private int beat;
    private int lastScroll = -1;
    private double distance;
    private V last = V.ZERO;

    private Channel(Entity entity, Weave pattern, double distance) {
        target = entity.getUUID();
        this.pattern = pattern;
        this.distance = distance;
    }

    boolean matches(Entity e) { return target.equals(e.getUUID()); }

    static Channel begin(ServerPlayer p) {
        Practice path = Practice.of(p);
        Weave pattern = path.active();
        if (!allowed(p, p.blockPosition())) {
            Magic.tell(p, "此处受保护，请移到允许建造的区域");
            return null;
        }
        if (path.energy() < pattern.cost(false)) {
            Magic.tell(p, "气海已空，松手调息");
            return null;
        }
        if (p.isShiftKeyDown()) return launch(p, pattern);
        Entity target = acquire(p, path.range());
        if (target == null) {
            Magic.tell(p, "对准 " + path.range() + " 格内的掉落物或普通敌怪，再按住右键");
            return null;
        }
        if (!allowed(p, target.blockPosition()) || Magic.claimed(p, target)) {
            Magic.tell(p, "目标已被保护或正在被操控");
            return null;
        }
        double distance = p.getEyePosition().distanceTo(target.getBoundingBox().getCenter());
        return new Channel(target, pattern, Mth.clamp(distance, 1.0, path.range()));
    }

    static boolean allowed(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        return p.mayBuild() && level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos)
            && level.hasChunkAt(pos) && Frontier.allowed(p, pos);
    }

    static boolean eligible(ServerPlayer p, Entity e) {
        if (!e.isAlive() || e.isInvulnerable() || e.isInvisibleTo(p) || e.isPassenger() || e.isVehicle()) return false;
        if (e instanceof ItemEntity item) {
            var tag = item.getPersistentData();
            return (item.getTarget() == null || p.getUUID().equals(item.getTarget()))
                && (!tag.hasUUID(Magic.TOSS) || p.getUUID().equals(tag.getUUID(Magic.TOSS)))
                && (item.getOwner() == null || item.getOwner() == p);
        }
        return e instanceof Mob mob && mob instanceof Enemy && !mob.hasCustomName() && !mob.isNoAi()
            && !mob.isLeashed() && !p.isAlliedTo(mob) && mob.getMaxHealth() <= 60
            && BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("minecraft");
    }

    private static Entity acquire(ServerPlayer p, int reach) {
        Vec3 eye = p.getEyePosition();
        Vec3 aim = p.getLookAngle();
        ServerLevel level = p.serverLevel();
        double length = reach;
        for (int i = 1; i <= reach; i++) {
            if (!loaded(level, eye, eye.add(aim.scale(i)))) {
                length = i - 1;
                break;
            }
        }
        Vec3 end = level.clip(new ClipContext(eye, eye.add(aim.scale(length)), ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, p)).getLocation();
        var candidates = new ArrayList<Entity>(16);
        level.getEntities(EntityTypeTest.forClass(Entity.class), new AABB(eye, end).inflate(0.45),
            e -> e != p && (e instanceof ItemEntity || e instanceof Enemy), candidates, 48);
        Entity best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Entity entity : candidates) {
            if (!eligible(p, entity)) continue;
            AABB box = entity.getBoundingBox().inflate(entity instanceof ItemEntity ? 0.38 : 0.12);
            Vec3 hit = box.contains(eye) ? eye : box.clip(eye, end).orElse(null);
            if (hit == null || hit.distanceToSqr(eye) >= nearest) continue;
            best = entity;
            nearest = hit.distanceToSqr(eye);
        }
        return best;
    }

    private static Channel launch(ServerPlayer p, Weave pattern) {
        var inventory = p.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack ammo = inventory.getItem(i);
            if (!ammo.is(Items.ARROW)) continue;
            if (!allowed(p, BlockPos.containing(p.getEyePosition()))) break;
            // Take the round before a spawn hook can run. Return it if the server vetoes the spawn.
            ItemStack round = inventory.removeItem(i, 1);
            if (round.isEmpty()) break;
            Arrow arrow = new Arrow(p.serverLevel(), p, round.copy(), null);
            Vec3 aim = p.getLookAngle();
            arrow.getPersistentData().putUUID("FrontierChannelShot",p.getUUID());
            arrow.shoot(aim.x, aim.y, aim.z, 0.65F, 0);
            if (!p.serverLevel().addFreshEntity(arrow)) {
                if (!inventory.add(round)) p.drop(round, false);
                Magic.tell(p, "箭被拦下，已退回");
                return null;
            }
            return new Channel(arrow, pattern, 4);
        }
        Magic.tell(p, "潜行起手需要一支普通箭。松开潜行可抓取目标");
        return null;
    }

    void scroll(ServerPlayer p, boolean away) {
        if (lastScroll == p.tickCount) return;
        lastScroll = p.tickCount;
        double delta = p.isShiftKeyDown() ? 0.25 : 1;
        distance = Mth.clamp(distance + (away ? delta : -delta), 1.0, Practice.of(p).range());
    }

    boolean step(ServerPlayer p) {
        if (!Magic.holding(p)) return false;
        ServerLevel level = p.serverLevel();
        Entity e = level.getEntity(target);
        boolean arrow = e instanceof Arrow;
        if (e == null || !e.isAlive() || (arrow ? ((Arrow)e).getOwner() != p : !eligible(p, e))) return false;
        Practice path = Practice.of(p);
        Vec3 eye = p.getEyePosition();
        Vec3 center = e.getBoundingBox().getCenter();
        int limit = path.range() + 2;
        if (center.distanceToSqr(eye) > limit * limit || !allowed(p, p.blockPosition())
                || !allowed(p, e.blockPosition()) || !visible(p, eye, center)) {
            Magic.tell(p, "已断开。请留在有效距离内，避开遮挡和受保护区域");
            return false;
        }

        int cost = pattern.cost(e instanceof Mob);
        if (path.energy() < cost) {
            Magic.tell(p, "气海已空，松手调息");
            return false;
        }
        Vec3 forward = p.getLookAngle();
        double yaw = Math.toRadians(p.getYRot());
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 up = right.cross(forward).normalize();
        Vec3 aim = eye.add(forward.scale(distance));
        Vec3 velocity = e.getDeltaMovement();
        V force = pattern.force(local(aim.subtract(center), right, up, forward),
            local(velocity, right, up, forward), last, beat, path.focus(), path.body());
        double resistance = e instanceof Mob mob ? Mth.clamp(mob.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0, 1) : 0;
        Vec3 push = right.scale(force.x()).add(up.scale(force.y())).add(forward.scale(force.z()));
        double speedLimit = (arrow ? 2.35 : e instanceof Mob ? 0.95 : 1.55) + 0.07 * path.body();
        Vec3 next = velocity.add(push.add(0, Math.min(0.08, e.getGravity()), 0).scale(1 - resistance));
        if (!Double.isFinite(next.lengthSqr())) return false;
        if (next.lengthSqr() > speedLimit * speedLimit) next = next.normalize().scale(speedLimit);
        BlockPos destination = BlockPos.containing(e.position().add(next));
        if (!destination.equals(e.blockPosition()) && !allowed(p, destination)) {
            Magic.tell(p, "前方受保护，已断开");
            return false;
        }
        if (!path.expend(cost)) return false;
        last = force;
        e.setDeltaMovement(next);
        e.hasImpulse = true;
        if (beat == 0 && path.firstGrip()) {
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                "已引气。打开领主手册 → 悟道 → 九宫格。点格选符，点试演，再用杖让目标受力八拍。"));
        }
        if ((beat & 3) == 0) {
            level.sendParticles(ForceArt.color(pattern,beat/4),center.x,center.y,center.z,2+pattern.gain(),.13,.14,.13,.022);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, aim.x, aim.y, aim.z, 1, 0.05, 0.05, 0.05, 0);
            String mode = path.selected() == Practice.TRIAL ? "试演 " + path.progress() + "/" + Weave.PRACTICE
                : pattern.load() == 0 ? "无术" : path.title(path.selected());
            Magic.tell(p, mode + "   距 " + Math.round(distance * 100) / 100.0 + " 格   气 " + path.energy() + " / " + path.maxEnergy());
        }
        if (force.length2() > 1.0E-8 && path.observe(pattern)) {
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("已悟得这道力。打开手册，在悟道页收录并选用。"));
        }
        beat++;
        return true;
    }

    private static boolean visible(ServerPlayer p, Vec3 eye, Vec3 center) {
        ServerLevel level = p.serverLevel();
        if (!loaded(level, eye, center)) return false;
        return level.clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p))
            .getType() == HitResult.Type.MISS;
    }

    static boolean loaded(ServerLevel level, Vec3 a, Vec3 b) {
        // BlockPos arguments to hasChunksAt are ordered corners, not two arbitrary points.
        AABB region = new AABB(a, b);
        return level.hasChunksAt(BlockPos.containing(region.minX, region.minY, region.minZ),
            BlockPos.containing(region.maxX, region.maxY, region.maxZ));
    }

    private static V local(Vec3 value, Vec3 right, Vec3 up, Vec3 forward) {
        return new V(value.dot(right), value.dot(up), value.dot(forward));
    }
}
