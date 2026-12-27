package dev.realm.frontier.magic;

import dev.realm.frontier.Frontier;
import dev.realm.frontier.magic.Weave.V;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** An armed book frame samples a rising edge. A pulse can move one loose stack, never an inventory. */
final class Relay {
    private static final String KEY = "realmfrontier_relay";
    private static final String MOVED = "realmfrontier_relay_tick";
    private static final Map<ItemFrame, Edge> EDGES = new WeakHashMap<>();
    private static final Map<ServerLevel, Budget> BUDGETS = new WeakHashMap<>();

    private Relay() {}

    static final class Edge {
        private boolean seen;
        private boolean high;
        private long ready;
        boolean sample(boolean signal, long tick) {
            boolean rise = seen && !high && signal && tick >= ready;
            seen = true;
            high = signal;
            if (rise) ready = tick + 10;
            return rise;
        }
    }

    static final class Budget {
        private long tick = -1;
        private int used;
        boolean take(long now) {
            if (now != tick) { tick = now; used = 0; }
            if (used >= 16) return false;
            used++;
            return true;
        }
    }

    static void interact(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof ItemFrame frame) || !frame.getItem().is(Items.BOOK)
                || event.getHand() != InteractionHand.MAIN_HAND || !event.getEntity().isShiftKeyDown()
                || !event.getItemStack().is(Magic.WAND.get())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer p) || p.distanceToSqr(frame) > 25) return;
        BlockPos cell = frame.getPos();
        if (!frame.getDirection().getAxis().isHorizontal() || !Frontier.allowed(p, cell)
                || !Frontier.allowed(p, cell.relative(frame.getDirection().getOpposite()))) {
            Magic.tell(p, "请在能建造的墙面水平安装展示框");
            return;
        }
        CompoundTag data = frame.getPersistentData();
        if (data.contains(KEY)) {
            if (!data.getCompound(KEY).hasUUID("owner") || !data.getCompound(KEY).getUUID("owner").equals(p.getUUID())) {
                Magic.tell(p, "此书框已由其他工匠启用");
                return;
            }
            disarm(frame);
            Magic.tell(p, "已停用书框转运");
            return;
        }
        String code = code(frame.getItem());
        Weave weave = Weave.decode(code).orElse(Weave.EMPTY);
        if (!Practice.of(p).knows(weave)) {
            Magic.tell(p, "先读入这本术谱，亲自试演并收录");
            return;
        }
        CompoundTag lock = new CompoundTag();
        lock.putUUID("owner", p.getUUID());
        lock.putString("pattern", code);
        data.put(KEY, lock);
        EDGES.put(frame, new Edge());
        Magic.tell(p, "已启用 · 把物品放在框下，给背后支撑块一次红石脉冲");
    }

    private static String code(ItemStack item) {
        if (!item.is(Items.BOOK)) return "";
        CustomData tag = item.get(DataComponents.CUSTOM_DATA);
        return tag == null ? "" : tag.copyTag().getString(MagicMenu.BOOK);
    }

    private static void disarm(ItemFrame frame) {
        EDGES.remove(frame);
        frame.getPersistentData().remove(KEY);
    }

    static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ItemFrame frame) || !(frame.level() instanceof ServerLevel level)) return;
        if ((!frame.getItem().is(Items.BOOK) || !frame.getItem().has(DataComponents.CUSTOM_DATA))
                && !EDGES.containsKey(frame)) return;
        CompoundTag data = frame.getPersistentData();
        if (!data.contains(KEY)) return;
        CompoundTag lock = data.getCompound(KEY);
        if (!frame.isAlive() || !lock.hasUUID("owner") || !frame.getItem().is(Items.BOOK)
                || !frame.getItem().has(DataComponents.CUSTOM_DATA)
                || !frame.getDirection().getAxis().isHorizontal()) {
            disarm(frame);
            return;
        }
        BlockPos cell = frame.getPos();
        BlockPos support = cell.relative(frame.getDirection().getOpposite());
        // Reading signals may query the support's neighbours and their direct power sources.
        if (!level.hasChunksAt(support.offset(-3, -1, -3), support.offset(3, 1, 3))) {
            if (EDGES.containsKey(frame)) EDGES.get(frame).seen = false;
            return;
        }
        long now = level.getGameTime();
        Edge edge = EDGES.computeIfAbsent(frame, ignored -> new Edge());
        if (!edge.sample(level.hasNeighborSignal(support), now)) return;
        if (!BUDGETS.computeIfAbsent(level, ignored -> new Budget()).take(now)) return;
        String code = code(frame.getItem());
        if (!code.equals(lock.getString("pattern"))) {
            disarm(frame);
            return;
        }
        if (!(level.getPlayerByUUID(lock.getUUID("owner")) instanceof ServerPlayer p)
                || p.level() != level || p.distanceToSqr(frame) > 64 * 64
                || !Frontier.allowed(p, cell) || !Frontier.allowed(p, support)) return;
        Practice path = Practice.of(p);
        Weave pattern = Weave.decode(code).orElse(Weave.EMPTY);
        if (!path.knows(pattern)) return;
        var candidates = new ArrayList<ItemEntity>(8);
        level.getEntities(EntityTypeTest.forClass(ItemEntity.class), new AABB(cell), item -> true, candidates, 8);
        for (ItemEntity item : candidates) {
            if (!item.blockPosition().equals(cell) || !Channel.eligible(p, item) || Magic.claimed(p, item)
                    || item.getPersistentData().getLong(MOVED) == now) continue;
            if (transfer(level, p, frame.getDirection(), item, path, pattern, now)) return;
        }
    }

    private static boolean transfer(ServerLevel level, ServerPlayer p, Direction face, ItemEntity item,
            Practice path, Weave weave, long now) {
        Vec3 forward = Vec3.atLowerCornerOf(face.getNormal());
        Vec3 right = forward.cross(new Vec3(0, 1, 0));
        Vec3 incoming = item.getDeltaMovement();
        V start = new V(incoming.dot(right), incoming.y, incoming.dot(forward));
        V impulse = impulse(weave, start, path.focus(), path.body());
        if (impulse.length2() < 1e-8) return false;
        Vec3 next = right.scale(impulse.x()).add(0, impulse.y(), 0).add(forward.scale(impulse.z()));
        // Check the immediate route before applying the kick. The vanilla item remains responsible for collisions.
        BlockPos old = item.blockPosition();
        for (int i = 1; i <= 6; i++) {
            BlockPos pos = BlockPos.containing(item.position().add(next.scale(0.5 * i)));
            if (!pos.equals(old) && (!level.hasChunkAt(pos) || !Frontier.allowed(p, pos))) return false;
            old = pos;
        }
        item.setDeltaMovement(next);
        item.hasImpulse = true;
        item.getPersistentData().putLong(MOVED, now);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, item.getX(), item.getY() + 0.25, item.getZ(), 3, 0.08, 0.08, 0.08, 0.01);
        return true;
    }

    /** Integrate the written field for six virtual beats; project its exit velocity into a short conveyor kick. */
    static V impulse(Weave weave, V incoming, int focus, int body) {
        if (weave.load() == 0) return V.ZERO;
        V error = new V(0, 0, 1.5);
        V velocity = incoming.limit(0.5);
        V previous = V.ZERO;
        for (int t = 0; t < 6; t++) {
            previous = weave.force(error, velocity, previous, t, focus, body);
            velocity = velocity.add(previous).limit(0.64);
            error = error.sub(velocity);
        }
        return new V(velocity.x(), Math.clamp(velocity.y(), -0.22, 0.22), velocity.z()).limit(0.54);
    }
}
