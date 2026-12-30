package mcc.live;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import static mcc.live.Province.stack;

/** A finite batch of filtered water feeds either crop bed or the apothecary. */
@EventBusSubscriber(modid = "mcc")
public final class SandProvince implements Province {
    private static final int DURATION = 120;
    private static final int COOLDOWN = 600;
    private static final int RANGE = 96;
    private static final String GROWERS = "plantation|farmer";
    private static final String SCRIBES = "graveyard|sifter";

    @Override
    public Charter charter() {
        return new Charter("砂海·赫曜神朝", "净水分灌，炼药守名", "minecraft:golden_carrot",
            List.of(
                new Tech("引泉", "炭滤井水，分给两畦或药台", stack(Items.COPPER_INGOT, 4)),
                new Tech("药畦", "灌瓜炼药，居民每15秒回1点", stack(Items.BONE_MEAL, 12)),
                new Tech("甘露封存", "封装喷药，守护回复上限升至6点", stack(Items.GLISTERING_MELON_SLICE, 4)),
                new Tech("纸草栽培", "灌蔗取纸，供冥门刻契", stack(Items.SUGAR_CANE, 12)),
                new Tech("双盘拓印", "一印六契，守护名额增至3人", stack(Items.GOLD_INGOT, 4))),
            List.of(
                new Site("尼罗之眼", "同一批净水分给瓜畦、纸草或药台", "minecraft:water_bucket"),
                new Site("冥界之门", "制守名契，领主点名保护居民", "minecraft:feather"),
                new Site("永恒日轮", "双猫守日，帝都荣誉地标", "minecraft:sunflower")),
            List.of(
                new Order(0, 0, "炭滤分水", "一桶滤四瓶，空桶回收", "farmer|plantation|fisherman|alchemist", 10,
                    List.of(stack(Items.WATER_BUCKET, 1), stack(Items.CHARCOAL, 1), stack(Items.GLASS_BOTTLE, 4)),
                    List.of(water(), water(), water(), water(), stack(Items.BUCKET, 1))),
                new Order(0, 1, "药瓜畦灌", "一瓶育瓜，瓜片可镶金入药", GROWERS, 24,
                    List.of(water(), stack(Items.MELON_SEEDS, 1), stack(Items.BONE_MEAL, 2)),
                    List.of(stack(Items.MELON_SLICE, 6), stack(Items.GLASS_BOTTLE, 1))),
                new Order(0, 3, "纸草畦灌", "一瓶育蔗，留一株再植", GROWERS, 24,
                    List.of(water(), stack(Items.SUGAR_CANE, 1), stack(Items.BONE_MEAL, 2)),
                    List.of(stack(Items.SUGAR_CANE, 4), stack(Items.GLASS_BOTTLE, 1))),
                new Order(0, 1, "蓝泪炼药", "另备下界疣与烈焰粉，酿三瓶治疗", "alchemist", 40,
                    List.of(water(), water(), water(), stack(Items.NETHER_WART, 1),
                        stack(Items.GLISTERING_MELON_SLICE, 1), stack(Items.BLAZE_POWDER, 1)),
                    List.of(healing(), healing(), healing())),

                new Order(1, 0, "砂盘刻契", "一契开祭，余契逐人登记", SCRIBES, 20,
                    List.of(stack(Items.PAPER, 3), stack(Items.SAND, 1), stack(Items.INK_SAC, 1),
                        stack(Items.GOLD_NUGGET, 1)), List.of(seal(3))),
                new Order(1, 2, "甘露封瓶", "治疗药加萤石、火药制喷溅治疗Ⅱ", SCRIBES, 24,
                    List.of(healing(), stack(Items.GLOWSTONE_DUST, 1), stack(Items.GUNPOWDER, 1)),
                    List.of(PotionContents.createItemStack(Items.SPLASH_POTION, Potions.STRONG_HEALING))),
                new Order(1, 4, "双盘拓契", "两盘共用一份金墨，拓六契", SCRIBES, 28,
                    List.of(stack(Items.PAPER, 6), stack(Items.SAND, 2), stack(Items.INK_SAC, 1),
                        stack(Items.GOLD_NUGGET, 1)), List.of(seal(6)))),
            "附近成员与居民水下呼吸，药畦为居民缓愈",
            "日冕守名", "领主持契潜行右击居民，2人各耗1契，遇敌非致命伤回至多4点一次",
            List.of(seal(1), stack(Items.GOLD_INGOT, 1)), DURATION, COOLDOWN);
    }

    private static ItemStack water() {
        return marked(PotionContents.createItemStack(Items.POTION, Potions.WATER), "water", "尼罗净水");
    }

    private static ItemStack healing() {
        return PotionContents.createItemStack(Items.POTION, Potions.HEALING);
    }

    private static ItemStack seal(int amount) {
        return marked(stack(Items.PAPER, amount), "seal", "守名契");
    }

    private static ItemStack marked(ItemStack stack, String key, String name) {
        stack.set(DataComponents.ITEM_NAME, Component.literal(name));
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString("mcc_sand", key));
        return stack;
    }

    @Override
    public void pulse(Frame frame) {
        boolean irrigate = frame.has(1) && (frame.level().getGameTime() / 20) % 15 == 0;
        for (var player : frame.players()) tend(frame, player, false);
        for (var citizen : frame.citizens()) tend(frame, citizen, irrigate);
        if (!frame.active() || frame.elapsed() < 0 || frame.elapsed() >= DURATION) return;

        ServerLevel level = frame.level();
        IColony colony = localColony(level, frame.center());
        if (colony == null) return;
        var owner = colony.getPermissions().getOwner();
        if (owner == null) return;
        var book = Register.get(level);
        String key = Town.key(colony);
        CompoundTag rite = book.lands.getCompound(key);
        long now = level.getGameTime();
        // One paid window. Missed pulses, a different policy or a restart cannot refill it.
        if (!rite.hasUUID("rite") || now >= rite.getLong("start") + COOLDOWN * 20L) {
            rite = new CompoundTag();
            rite.putUUID("rite", UUID.randomUUID());
            rite.putUUID("owner", owner);
            rite.putLong("center", frame.center().asLong());
            rite.putLong("start", now - frame.elapsed() * 20L);
            rite.putInt("limit", frame.has(4) ? 3 : 2);
            rite.putInt("restore", frame.has(2) ? 6 : 4);
            rite.put("names", new CompoundTag());
            book.lands.put(key, rite);
        }
        if (!rite.hasUUID("owner") || !owner.equals(rite.getUUID("owner"))
            || frame.center().asLong() != rite.getLong("center")) return;
        rite.putLong("pulse", now);
        book.setDirty();
        if (frame.elapsed() % 5 == 0) {
            var pos = frame.center().getCenter();
            level.sendParticles(ParticleTypes.ENCHANT, pos.x, pos.y + 1, pos.z, 16, 1.5, 0.6, 1.5, 0.1);
        }
    }

    private static void tend(Frame frame, LivingEntity who, boolean irrigate) {
        if (who.level() != frame.level() || !who.isAlive() || who.isSpectator() || who instanceof Enemy) return;
        var current = who.getEffect(MobEffects.WATER_BREATHING);
        if (current == null || current.endsWithin(22)) frame.grant(who, MobEffects.WATER_BREATHING, 60, 0);
        if (irrigate && who.getHealth() < who.getMaxHealth()) who.heal(1);
    }

    private static IColony localColony(ServerLevel level, BlockPos pos) {
        if (!level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return null;
        return IColonyManager.getInstance().getColonyByPosFromWorld(level, pos);
    }

    /** Per-dimension ledger. A spent name keeps its slot until the next paid rite. */
    private static final class Register extends SavedData {
        private final CompoundTag lands;
        private Register(CompoundTag data) { lands = data.getCompound("lands"); }
        private static final Factory<Register> FACTORY = new Factory<>(() -> new Register(new CompoundTag()),
            (tag, provider) -> new Register(tag), null);

        static Register get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(FACTORY, "mcc_sand_guard");
        }

        @Override
        public CompoundTag save(CompoundTag data, HolderLookup.Provider provider) {
            data.put("lands", lands.copy());
            return data;
        }
    }

    private static CompoundTag current(Register book, ServerLevel level, AbstractEntityCitizen citizen) {
        var data = citizen.getCitizenData();
        if (data == null || !citizen.isAlive() || data.getEntity().orElse(null) != citizen) return null;
        IColony colony = data.getColony();
        if (colony == null || colony.getWorld() != level) return null;
        var rite = book.lands.getCompound(Town.key(colony));
        long now = level.getGameTime();
        if (!rite.hasUUID("rite") || !rite.hasUUID("owner") || !rite.getUUID("owner").equals(colony.getPermissions().getOwner())
            || now < rite.getLong("pulse") || now - rite.getLong("pulse") > 20
            || now - rite.getLong("start") >= DURATION * 20L) return null;
        BlockPos center = BlockPos.of(rite.getLong("center"));
        return center.closerToCenterThan(citizen.position(), RANGE) && localColony(level, center) == colony
            && localColony(level, citizen.blockPosition()) == colony ? rite : null;
    }

    @SubscribeEvent
    public static void inscribe(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer lord) || lord instanceof FakePlayer || lord.isSpectator()
            || !lord.isShiftKeyDown() || event.getHand() != InteractionHand.MAIN_HAND
            || !(event.getTarget() instanceof AbstractEntityCitizen citizen)
            || !event.getItemStack().is(Items.PAPER) || !ItemStack.isSameItemSameComponents(event.getItemStack(), seal(1))) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        ServerLevel level = lord.serverLevel();
        if (citizen.level() != level || !lord.canInteractWithEntity(citizen, 0) || !lord.hasLineOfSight(citizen)) return;
        var book = Register.get(level);
        var rite = current(book, level, citizen);
        String message;
        if (rite == null) message = "需在守名祭期间，于冥界之门96格内登记本城居民";
        else if (!lord.getUUID().equals(rite.getUUID("owner")) ||
            localColony(level, lord.blockPosition()) != citizen.getCitizenData().getColony()) message = "只限本城领主登记";
        else {
            var names = rite.getCompound("names");
            String id = citizen.getCitizenData().getUUID().toString();
            if (names.contains(id)) message = "本次已登记，不重复耗契";
            else if (names.size() >= rite.getInt("limit")) message = "本次守护名额已满";
            else {
                event.getItemStack().shrink(1);
                names.putUUID(id, citizen.getUUID());
                book.setDirty();
                message = "已守护 " + citizen.getName().getString() + " · " + names.size() + "/" + rite.getInt("limit");
            }
        }
        lord.displayClientMessage(Component.literal(message), true);
    }

    /** Heal only confirmed, non-lethal hostile damage. Never cancel death or manipulate graves. */
    @SubscribeEvent
    public static void guard(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractEntityCitizen citizen) || !(citizen.level() instanceof ServerLevel level)
            || !citizen.isAlive() || citizen.isDeadOrDying() || !(event.getNewDamage() > 0)
            || !Float.isFinite(event.getNewDamage())) return;
        var attacker = event.getSource().getEntity();
        if (!(attacker instanceof Enemy) || citizen.isAlliedTo(attacker) || attacker.isAlliedTo(citizen)
            || (attacker instanceof OwnableEntity pet && pet.getOwnerUUID() != null)) return;
        var book = Register.get(level);
        var rite = current(book, level, citizen);
        if (rite == null) return;
        var names = rite.getCompound("names");
        String id = citizen.getCitizenData().getUUID().toString();
        if (!names.hasUUID(id) || !names.getUUID(id).equals(citizen.getUUID())) return;
        float before = citizen.getHealth();
        if (before >= citizen.getMaxHealth()) return;
        names.putBoolean(id, false);
        book.setDirty();
        citizen.heal(Math.min(event.getNewDamage(), rite.getInt("restore")));
        if (citizen.getHealth() <= before) {
            names.putUUID(id, citizen.getUUID());
            return;
        }
        level.sendParticles(ParticleTypes.HEART, citizen.getX(), citizen.getY() + 1.5, citizen.getZ(), 4, .3, .2, .3, 0);
    }
}
