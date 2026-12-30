package mcc.live;

import com.minecolonies.api.colony.IColonyManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.NoteBlockEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import static mcc.live.Province.stack;

/** Yunjing's presses supply one shared stock. Only Dominion can pay for a new ward. */
@EventBusSubscriber(modid = "mcc")
public final class EastProvince implements Province {
    private static final String ACADEMY = "dyer|mechanic";
    private static final String COURT = "enchanter|deliveryman";
    private static final int DURATION = 60;

    private enum Seal {
        // Keep existing component identifiers and names so pre-V2 stock remains spendable.
        PRINT("云京符纸"), TOOL("百工护印"), LAMP("巡灯符"), RELAY("七曜合印"), MANDATE("天枢令"),
        INK("书院松烟墨");

        private final String title;
        Seal(String title) { this.title = title; }

        ItemStack of(int count) {
            ItemStack item = stack(this == INK ? Items.BLACK_DYE : Items.PAPER, count);
            item.set(DataComponents.ITEM_NAME, Component.literal(title));
            CustomData.update(DataComponents.CUSTOM_DATA, item, n -> n.putString("mcc_east_seal", name()));
            return item;
        }
    }

    private static Order print(int tech, String title, ItemStack sheets, int count) {
        return new Order(0, tech, title, "冲压铜版，回收空瓶", ACADEMY, 15,
            List.of(sheets, stack("irons_spellbooks:common_ink", 1), stack("create:copper_sheet", 1)),
            List.of(Seal.PRINT.of(count), stack(Items.GLASS_BOTTLE, 1)));
    }

    @Override public Charter charter() {
        return new Charter("东陆·云京", "悬印制符 · 九钟护城", "minecraft:bell",
            List.of(
                new Tech("松烟刻印", "调墨压印，开启急迫Ⅰ", stack("create:copper_sheet", 1)),
                new Tech("悬版精印", "刻百工护印，羊皮纸增产", Seal.PRINT.of(4)),
                new Tech("百工护持", "合印兼灌黏液瓶，急迫Ⅱ", Seal.TOOL.of(4)),
                new Tech("巡夜钟", "制巡灯符，夜间加速", Seal.PRINT.of(4)),
                new Tech("应龙护阵", "合印兼制门灯，拦箭上限48支", Seal.LAMP.of(4))),
            List.of(
                new Site("悬印书院", "调松烟墨，压符纸，分刻工印和灯符", "minecraft:paper"),
                new Site("九霄钟庭", "合印封令。下桶正北3格同高，九音符盒从西向东排", "minecraft:note_block"),
                new Site("补天阙", "苍天应龙衔石补天，铭记全城功绩", "minecraft:amethyst_shard")),
            List.of(
                new Order(0, 0, "松烟制墨", "木炭研墨，供书院松烟印符", ACADEMY, 8,
                    List.of(stack(Items.CHARCOAL, 1), stack(Items.BLACK_DYE, 1)), List.of(Seal.INK.of(1))),
                new Order(0, 0, "松烟印符", "不用魔法墨水也能印符", ACADEMY, 12,
                    List.of(stack(Items.PAPER, 4), Seal.INK.of(1), stack("create:copper_sheet", 1)),
                    List.of(Seal.PRINT.of(4))),
                print(0, "铜版制符", stack(Items.PAPER, 8), 8),
                print(1, "羊皮精印", stack("ars_nouveau:blank_parchment", 1), 12),
                new Order(0, 1, "百工雕版", "工印供钟庭护持合印", ACADEMY, 12,
                    List.of(Seal.PRINT.of(4), stack("create:iron_sheet", 1)), List.of(Seal.TOOL.of(4))),
                new Order(0, 3, "红石巡灯", "灯符供钟庭守门合印", ACADEMY, 12,
                    List.of(Seal.PRINT.of(4), stack(Items.REDSTONE, 2)), List.of(Seal.LAMP.of(4))),
                new Order(1, 0, "七曜合印", "八张素符制合印，供钟庭封令", COURT, 20,
                    List.of(Seal.PRINT.of(8), stack(Items.REDSTONE, 2)), List.of(Seal.RELAY.of(1))),
                new Order(1, 2, "护持合印", "随印灌装黏液瓶，补匠魂覆层", COURT, 15,
                    List.of(Seal.TOOL.of(4), stack(Items.SLIME_BALL, 1), stack(Items.GLASS_BOTTLE, 1)),
                    List.of(Seal.RELAY.of(1), stack("tconstruct:earth_slime_bottle", 1))),
                new Order(1, 4, "守门合印", "正向同高4至24格亮红石灯定门", COURT, 15,
                    List.of(Seal.LAMP.of(4), stack(Items.GLOWSTONE, 1), stack(Items.REDSTONE, 4)),
                    List.of(Seal.RELAY.of(1), stack(Items.REDSTONE_LAMP, 1))),
                new Order(1, 0, "钟庭封令", "领主携令至钟庭开阵", COURT, 24,
                    List.of(Seal.RELAY.of(1), stack("create:golden_sheet", 1), stack(Items.AMETHYST_SHARD, 1)),
                    List.of(Seal.MANDATE.of(1)))),
            "附近成员与居民急迫，巡夜钟使夜行加速", "九霄钟阵",
            "拦敌箭24支，无灯守庭。空手右击1→5→9，间隔0.3至4秒，奏成获抗性Ⅰ",
            List.of(Seal.MANDATE.of(1)), DURATION, 300);
    }

    @Override public void pulse(Frame frame) {
        boolean patrol = frame.has(3) && frame.level().isNight();
        boolean performed = frame.active() && frame.elapsed() >= 0 && frame.elapsed() < DURATION
            && ringCourt(frame);
        for (var player : frame.players()) bless(frame, player, patrol, performed);
        for (var citizen : frame.citizens()) bless(frame, citizen, patrol, performed);
    }

    private static boolean ringCourt(Frame frame) {
        ServerLevel level = frame.level();
        BlockPos center = frame.center();
        if (!level.isLoaded(center)) return false;
        var colony = IColonyManager.getInstance().getColonyByPosFromWorld(level, center);
        if (colony == null) return false;
        long now = level.getGameTime();
        Wards wards = level.getDataStorage().computeIfAbsent(Wards.FACTORY, Wards.KEY);
        if (frame.elapsed() == 0) wards.prune(now);
        Ward ward = wards.byTower.get(center);
        // Dominion can resume a paid V1 activity or first see a working court after a missed pulse.
        // Never mint a full second allowance when opening such a partial window.
        if (ward == null || ward.colonyId != colony.getID()) {
            int seconds = DURATION - frame.elapsed();
            int allowance = Math.max(1, (frame.has(4) ? 48 : 24) * seconds / DURATION);
            if (ward != null && ward.colonyId == -1) allowance = Math.min(allowance, ward.left);
            ward = new Ward(center.immutable(), findGate(level, center), now + 20L * seconds, allowance);
            ward.colonyId = colony.getID();
            wards.byTower.put(ward.tower, ward);
            wards.setDirty();
            String target = ward.gate.equals(center) ? "守庭" : "守门 " + ward.gate.toShortString();
            Component notice = Component.literal("九霄钟阵 · " + target + " · 可拦 " + ward.left +
                " 支敌箭。下桶正北3格同高，音符盒从西向东排1至9，5号正对桶。空手右击1、5、9，间隔0.3至4秒，后两击可用红石。");
            for (var player : frame.players()) player.sendSystemMessage(notice);
        }
        if (ward.end <= now) return false;
        // Readiness expires between missed pulses. A load needs a fresh live pulse, never a refill.
        ward.readyUntil = now + 20;
        if (ward.ready(now) && ward.lit(level)) ward.illuminate(level, frame.elapsed());
        if (ward.score.expire(now)) wards.setDirty();
        return ward.score.complete();
    }

    private static void bless(Frame frame, LivingEntity who, boolean patrol, boolean performed) {
        frame.grant(who, MobEffects.DIG_SPEED, 42, frame.has(2) ? 1 : 0);
        if (patrol) frame.grant(who, MobEffects.MOVEMENT_SPEED, 42, 0);
        if (performed) frame.grant(who, MobEffects.DAMAGE_RESISTANCE, 25, 0);
    }

    /** One paid performance. Positions are keys, so the lord can tune the nine blocks freely. */
    static final class Score {
        UUID performer;
        String signature = "";
        int beats;
        long last;

        boolean complete() { return beats == 3; }
        boolean expire(long now) {
            if (beats == 0 || complete() || now - last <= 80) return false;
            reset();
            return true;
        }
        private void reset() {
            performer = null;
            signature = "";
            beats = 0;
            last = 0;
        }

        // A redstone edge can continue the member's phrase but never open or sign one.
        boolean strike(UUID player, String name, boolean powered, int key, long now) {
            if (complete()) return false;
            expire(now);
            if (beats == 0 && powered || beats != 0 && !player.equals(performer)) return false;
            if (key != 1 + 4 * beats || beats != 0 && now - last < 6) {
                reset();
                return true;
            }
            performer = player;
            signature = name;
            last = now;
            beats++;
            return true;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void strikeKey(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()
                || event.getUseBlock() == TriState.FALSE || !(event.getEntity() instanceof ServerPlayer player)
                || !player.canInteractWithBlock(event.getPos(), 0)) return;
        ServerLevel level = player.serverLevel();
        BlockPos pos = event.getPos();
        if (!level.isLoaded(pos)) return;
        var state = level.getBlockState(pos);
        if (!state.is(Blocks.NOTE_BLOCK) || state.getValue(NoteBlock.POWERED) || !level.isEmptyBlock(pos.above())) return;
        if (play(level, pos, player)) {
            // Play the actual tuned instrument without advancing its pitch.
            level.blockEvent(pos, Blocks.NOTE_BLOCK, 0, 0);
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void relayKey(NoteBlockEvent.Play event) {
        if (event.getLevel() instanceof ServerLevel level && event.getState().is(Blocks.NOTE_BLOCK)
                && event.getState().getValue(NoteBlock.POWERED)) play(level, event.getPos(), null);
    }

    private static boolean play(ServerLevel level, BlockPos pos, ServerPlayer hand) {
        Wards wards = level.getDataStorage().get(Wards.FACTORY, Wards.KEY);
        if (wards == null || wards.byTower.isEmpty()) return false;
        long now = level.getGameTime();
        for (Ward w : wards.byTower.values()) {
            int key = pos.getX() - w.tower.getX() + 5;
            if (key < 1 || key > 9 || pos.getY() != w.tower.getY() || pos.getZ() != w.tower.getZ() - 3
                    || !w.live(now) || w.score.complete() || !level.isLoaded(w.tower)) continue;
            var manager = IColonyManager.getInstance();
            var colony = manager.getColonyByPosFromWorld(level, w.tower);
            if (colony == null || colony.getID() != w.colonyId
                    || manager.getColonyByPosFromWorld(level, pos) != colony) continue;
            ServerPlayer player = hand;
            if (player == null && w.score.performer != null) {
                player = level.getServer().getPlayerList().getPlayer(w.score.performer);
            }
            if (player == null || !player.isAlive() || player.isSpectator() || player.level() != level
                    || !w.tower.closerToCenterThan(player.position(), 12) || !Town.allowed(colony, player)
                    || manager.getColonyByPosFromWorld(level, player.blockPosition()) != colony) return false;
            if (!w.score.strike(player.getUUID(), player.getGameProfile().getName(), hand == null, key, now)) {
                if (hand != null) hand.displayClientMessage(Component.literal("钟谱由其他成员演奏中"), true);
                return hand != null;
            }
            wards.setDirty();
            if (w.score.complete()) {
                level.playSound(null, pos, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 1.5f, 1);
                level.sendParticles(ParticleTypes.GLOW, pos.getX()+.5, pos.getY()+1, pos.getZ()+.5, 24, 2, .7, .4, .03);
            }
            String hint = switch (w.score.beats) {
                case 1 -> "首钟已鸣 · 接第5钟";
                case 2 -> "五钟相应 · 接第9钟";
                case 3 -> "九霄和鸣 · " + w.score.signature + " · 全庭抗性Ⅰ";
                default -> "错音或抢拍 · 请从第1钟重奏";
            };
            player.displayClientMessage(Component.literal(hint), true);
            return true;
        }
        return false;
    }

    // The lord can select a street with a powered lamp. Lock the choice for this paid activation.
    private static BlockPos findGate(ServerLevel level, BlockPos tower) {
        var manager = IColonyManager.getInstance();
        var colony = manager.getColonyByPosFromWorld(level, tower);
        if (colony == null) return tower.immutable();
        for (int distance = 4; distance <= 24; distance++) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos pos = tower.relative(direction, distance);
                if (!level.isLoaded(pos)) continue;
                var state = level.getBlockState(pos);
                if (state.is(Blocks.REDSTONE_LAMP) && state.getValue(BlockStateProperties.LIT)
                        && manager.getColonyByPosFromWorld(level, pos) == colony) return pos;
            }
        }
        return tower.immutable();
    }

    // Impact can precede the end of this tick's flight. Check only the segment up to the hit.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onImpact(ProjectileImpactEvent event) {
        if (event.getProjectile() instanceof Arrow arrow
                && intercept(arrow, arrow.position(), event.getRayTraceResult().getLocation())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onFlight(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof Arrow arrow && arrow.level() instanceof ServerLevel
                && !arrow.isRemoved() && arrow.getDeltaMovement().lengthSqr() > 0) {
            intercept(arrow, arrow.getPosition(0), arrow.position());
        }
    }

    private static boolean intercept(Arrow arrow, Vec3 from, Vec3 to) {
        if (!(arrow.level() instanceof ServerLevel level) || arrow.isRemoved()
                || arrow.getType() != EntityType.ARROW || !arrow.getPickupItemStackOrigin().is(Items.ARROW)
                || arrow.isNoPhysics() || from.equals(to)) return false;
        Wards wards = level.getDataStorage().get(Wards.FACTORY, Wards.KEY);
        if (wards == null || wards.byTower.isEmpty() || !(arrow.getOwner() instanceof Monster mob)
                || mob.getTeam() != null || !mob.isAlive()) return false;
        // Narrow whitelist: never intercept a player, guard, pet, spell, boss or dispenser shot.
        var type = mob.getType();
        if (type != EntityType.SKELETON && type != EntityType.PILLAGER && type != EntityType.PIGLIN
                && type != EntityType.STRAY && type != EntityType.BOGGED && type != EntityType.WITHER_SKELETON)
            return false;

        long now = level.getGameTime();
        Ward first = null;
        Vec3 hit = null;
        for (Ward ward : wards.byTower.values()) {
            if (!ward.ready(now)) continue;
            Vec3 point = ward.crossing(from, to);
            if (point == null || !level.isLoaded(ward.tower) || !ward.lit(level)
                    || !level.isLoaded(BlockPos.containing(point))) continue;
            var manager = IColonyManager.getInstance();
            var colony = manager.getColonyByPosFromWorld(level, ward.tower);
            if (colony == null || colony.getID() != ward.colonyId
                    || manager.getColonyByPosFromWorld(level, ward.gate) != colony
                    || manager.getColonyByPosFromWorld(level, BlockPos.containing(point)) != colony) continue;
            if (hit == null || from.distanceToSqr(point) < from.distanceToSqr(hit)) {
                first = ward;
                hit = point;
            }
        }
        if (first == null || !first.consume(now)) return false;
        wards.setDirty();
        arrow.discard();
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, hit.x, hit.y, hit.z, 12, .25, .25, .25, .08);
        return true;
    }

    static final class Ward {
        final BlockPos tower, gate;
        final long end;
        final List<Face> faces;
        final Score score = new Score();
        int colonyId = -1;
        UUID activation = UUID.randomUUID();
        long readyUntil = -1;
        int left;

        Ward(BlockPos tower, BlockPos gate, long end, int left) {
            this.tower = tower;
            this.gate = gate;
            this.end = end;
            this.left = left;
            Vec3 origin = Vec3.atCenterOf(gate);
            if (gate.equals(tower)) {
                faces = List.of(new Face(origin.add(8, 0, 0), 1, 0), new Face(origin.add(-8, 0, 0), -1, 0),
                    new Face(origin.add(0, 0, 8), 0, 1), new Face(origin.add(0, 0, -8), 0, -1));
            } else {
                faces = List.of(new Face(origin, Integer.compare(gate.getX(), tower.getX()),
                    Integer.compare(gate.getZ(), tower.getZ())));
            }
        }

        // Dominion runs after entity ticks. Its pulse leases the next twenty complete ticks.
        boolean live(long now) { return now <= readyUntil && now <= end; }
        boolean ready(long now) { return left > 0 && live(now); }

        boolean consume(long now) {
            if (!ready(now)) return false;
            left--;
            return true;
        }

        boolean lit(ServerLevel level) {
            if (!level.isLoaded(gate)) return false;
            if (gate.equals(tower)) return true;
            var state = level.getBlockState(gate);
            return state.is(Blocks.REDSTONE_LAMP) && state.getValue(BlockStateProperties.LIT);
        }

        // The fallback protects the four sides of a 16-wide tower courtyard. Never stop outgoing fire.
        Vec3 crossing(Vec3 from, Vec3 to) {
            for (Face face : faces) {
                Vec3 origin = face.center;
                int dx = face.dx, dz = face.dz;
                double before = dx * (from.x - origin.x) + dz * (from.z - origin.z);
                double after = dx * (to.x - origin.x) + dz * (to.z - origin.z);
                if (before <= 0 || after > 0) continue;
                Vec3 point = from.lerp(to, before / (before - after));
                if (Math.abs(dz * (point.x - origin.x) - dx * (point.z - origin.z)) <= 8
                        && point.y >= origin.y - 2 && point.y <= origin.y + 6) return point;
            }
            return null;
        }

        void illuminate(ServerLevel level, int elapsed) {
            if (!gate.equals(tower) && elapsed < 4) {
                Vec3 start = Vec3.atCenterOf(tower), end = Vec3.atCenterOf(gate);
                for (int i = 1; i <= 4; i++) {
                    Vec3 p = start.lerp(end, (elapsed * 4 + i) / 16.0);
                    level.sendParticles(ParticleTypes.GLOW, p.x, p.y + 1, p.z, 5, .15, .3, .15, .02);
                }
            }
            for (Face face : faces) {
                for (int i = -8; i <= 8; i += 4) {
                    double x = face.center.x + face.dz * i;
                    double z = face.center.z - face.dx * i;
                    level.sendParticles(ParticleTypes.END_ROD, x, face.center.y + (elapsed % 5), z, 2, .08, .6, .08, .01);
                }
            }
        }
    }

    private record Face(Vec3 center, int dx, int dz) {}

    static final class Wards extends SavedData {
        static final String KEY = "mcc_east_wards";
        static final Factory<Wards> FACTORY = new Factory<>(Wards::new, (tag, provider) -> load(tag), null);
        final Map<BlockPos, Ward> byTower = new HashMap<>();

        void prune(long now) {
            if (byTower.values().removeIf(w -> w.end <= now)) setDirty();
        }

        static Wards load(CompoundTag tag) {
            Wards wards = new Wards();
            for (Tag entry : tag.getList("wards", Tag.TAG_COMPOUND)) {
                CompoundTag n = (CompoundTag) entry;
                BlockPos center = BlockPos.of(n.getLong("tower"));
                Ward w = new Ward(center, BlockPos.of(n.getLong("gate")), n.getLong("end"), n.getInt("left"));
                if (n.contains("city")) w.colonyId = n.getInt("city");
                if (n.hasUUID("activation")) w.activation = n.getUUID("activation");
                if (n.hasUUID("performer")) {
                    w.score.performer = n.getUUID("performer");
                    w.score.signature = n.getString("signature");
                    w.score.beats = n.getInt("beats");
                    w.score.last = n.getLong("last");
                }
                wards.byTower.put(center, w);
            }
            return wards;
        }

        @Override public CompoundTag save(CompoundTag out, HolderLookup.Provider provider) {
            ListTag list = new ListTag();
            for (Ward ward : byTower.values()) {
                CompoundTag n = new CompoundTag();
                n.putLong("tower", ward.tower.asLong());
                n.putLong("gate", ward.gate.asLong());
                n.putLong("end", ward.end);
                n.putInt("left", ward.left);
                n.putInt("city", ward.colonyId);
                n.putUUID("activation", ward.activation);
                if (ward.score.performer != null) {
                    n.putUUID("performer", ward.score.performer);
                    n.putString("signature", ward.score.signature);
                    n.putInt("beats", ward.score.beats);
                    n.putLong("last", ward.score.last);
                }
                list.add(n);
            }
            out.put("wards", list);
            return out;
        }
    }
}
