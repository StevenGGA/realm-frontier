package mcc.live;

import static mcc.live.Province.stack;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.entity.ai.JobStatus;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.eventbus.EventBus;
import com.minecolonies.api.eventbus.events.colony.ColonyCreatedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyDeletedModEvent;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** The roll records confirmed MCC relief work, never an inferred share of colony statistics. */
@EventBusSubscriber(modid = "mcc")
public final class WestProvince implements Province {
    private static final String TABLE = "cook|kitchen";
    private static final String SCRIBE = "library|university";
    private static final int DURATION = 90;
    private static final int PAGE = 6;

    @Override public Charter charter() {
        return new Charter("西陆·白垒圣国", "六翼圣狼 · 赈济与封圣", "minecraft:white_candle",
            List.of(
                new Tech("分饼礼", "制面包，侍餐员救济饥民", stack(Items.WHEAT, 6)),
                new Tech("暖食所", "烤马铃薯供餐，餐后加速", stack(Items.BREAD, 8)),
                new Tech("行善录", "誊写事迹，行旅祝祷增强", stack(Items.BAKED_POTATO, 24)),
                new Tech("仁心医术", "院医用金胡萝卜救护伤员", stack(Items.CARROT, 12)),
                new Tech("守火礼", "浇制白烛，守护祝祷疗伤", stack(Items.GOLDEN_CARROT, 4))
            ),
            List.of(
                new Site("慈悲之手", "靠近在岗人员，手持口粮或金胡萝卜，用 /mccwest 助人", "minecraft:bread"),
                new Site("千圣大教堂", "用 /mccwest 查档、提名及选祷，再主持祝祷", "minecraft:lectern"),
                new Site("神之遗骸", "六翼圣狼守望心火，记取受封者的名字", "minecraft:campfire")
            ),
            List.of(
                new Order(0, 0, "救济面包", "每三捆小麦烤一份面包", TABLE, 10,
                    List.of(stack(Items.WHEAT, 12)), List.of(stack(Items.BREAD, 4))),
                new Order(0, 1, "热食炉", "一炉烤八份马铃薯", TABLE, 18,
                    List.of(stack(Items.POTATO, 8), stack(Items.COAL, 1)), List.of(stack(Items.BAKED_POTATO, 8))),
                new Order(0, 3, "伤员补给", "医院制备救护用金胡萝卜", "hospital", 12,
                    List.of(stack(Items.CARROT, 1), stack(Items.GOLD_NUGGET, 8)), List.of(stack(Items.GOLDEN_CARROT, 1))),
                new Order(1, 0, "装订祷书", "装订两册，供典礼或誊录", SCRIBE, 12,
                    List.of(stack(Items.PAPER, 6), stack(Items.LEATHER, 2)), List.of(stack(Items.BOOK, 2))),
                new Order(1, 2, "功绩手稿", "制书与笔，供领主亲记生平", SCRIBE, 14,
                    List.of(stack(Items.BOOK, 1), stack(Items.INK_SAC, 1), stack(Items.FEATHER, 1)),
                    List.of(stack(Items.WRITABLE_BOOK, 1))),
                new Order(1, 4, "守火白烛", "搓芯浇蜡，染白纪念烛", SCRIBE, 14,
                    List.of(stack(Items.STRING, 4), stack(Items.HONEYCOMB, 4), stack(Items.WHITE_DYE, 4)),
                    List.of(stack(Items.WHITE_CANDLE, 4)))
            ),
            "附近重伤者获抗性，暖食救济加速，实名功绩可提名",
            "千圣祝祷", "每次可册封一人。行旅加速或守护减伤，专精强化对应祝祷",
            List.of(stack(Items.BOOK, 1), stack(Items.BREAD, 4), stack(Items.GOLD_INGOT, 2)), DURATION, 480);
    }

    @Override public void pulse(Frame f) {
        var level = f.level();
        if (!level.isLoaded(f.center())) return;
        IColony c = IColonyManager.getInstance().getColonyByPosFromWorld(level, f.center());
        if (c == null) return;
        var roll = Roll.get(level);
        var key = Town.key(c);
        long now = level.getGameTime();
        roll.open.put(key, new Service(c, now, f.bits(), f.active()));
        var book = roll.book(key);
        // A resumed ceremony may first arrive with elapsed > 0. Never re-elect on a later pulse.
        if (f.active() && now >= book.getLong("end")) {
            String title = consecrate(book, now, f.elapsed());
            roll.setDirty();
            level.playSound(null, f.center(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1.3f, .85f);
            for (var p : f.players()) p.sendSystemMessage(Component.literal("千圣大教堂 · " + title));
        }
        boolean march = book.getBoolean("procession");
        for (var p : f.players()) bless(f, p, march);
        for (var person : f.citizens()) bless(f, person, march);
    }

    private static String consecrate(CompoundTag book, long now, int elapsed) {
        book.putLong("end", now + 20L * (DURATION - elapsed));
        book.putBoolean("procession", book.getBoolean("nextProcession"));
        String title = book.getBoolean("procession") ? "行旅祝祷" : "守护祝祷";
        String candidate = book.getString("candidate");
        book.remove("candidate");
        if (candidate.isEmpty() || !book.contains(candidate)) return title;
        var entry = book.getCompound(candidate);
        if (entry.getBoolean("honored")) return title;
        entry.putBoolean("honored", true);
        entry.putLong("day", now / 24000 + 1);
        entry.putString("prayer", title);
        entry.putString("inscription", merits(entry));
        return title + " · 颂扬 " + entry.getString("name") + " · " + entry.getString("inscription");
    }

    private static void bless(Frame f, LivingEntity target, boolean march) {
        if (!target.isAlive()) return;
        if (target.getHealth() <= target.getMaxHealth() * .35f || (f.active() && !march))
            f.grant(target, MobEffects.DAMAGE_RESISTANCE, 40, 0);
        if (!f.active()) return;
        if (march) f.grant(target, MobEffects.MOVEMENT_SPEED, 40, f.has(2) ? 1 : 0);
        else if (f.has(4) && f.elapsed() % 15 == 0 && target.getHealth() < target.getMaxHealth())
            target.heal(1);
    }

    // Service commands carry no authority themselves. Only a live West pulse opens the parish.
    private record Service(IColony colony, long tick, int bits, boolean active) {
        boolean has(int i) { return (bits & (1 << i)) != 0; }
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        var root = literal("mccwest").executes(ctx -> act(ctx.getSource().getPlayerOrException(), "list", 1));
        for (String op : List.of("serve", "care", "cancel", "march", "shelter")) {
            root.then(literal(op).executes(ctx -> act(ctx.getSource().getPlayerOrException(), op, 0)));
        }
        for (String op : List.of("list", "nominate")) {
            root.then(literal(op).then(argument("number", IntegerArgumentType.integer(1))
                .executes(ctx -> act(ctx.getSource().getPlayerOrException(), op, IntegerArgumentType.getInteger(ctx, "number")))));
        }
        event.getDispatcher().register(root);
    }

    private static int act(ServerPlayer p, String op, int n) {
        if (!p.isAlive() || p.isSpectator() || p instanceof FakePlayer) return 0;
        var l = p.serverLevel();
        var c = IColonyManager.getInstance().getColonyByPosFromWorld(l, p.blockPosition());
        if (c == null || !Town.allowed(c, p)) return say(p, "请返回获授权的白垒领地");
        var roll = Roll.get(l);
        var key = Town.key(c);
        if (op.equals("list") && roll.books.contains(key)) return show(p, roll.book(key), n);
        var open = roll.open.get(key);
        if (open == null || open.colony() != c || l.getGameTime() - open.tick() > 20)
            return say(p, "先让白垒工位交付首批货并保持运转");
        var book = roll.book(key);
        if (op.equals("list")) return show(p, book, n);
        if (op.equals("serve") || op.equals("care")) return aid(p, open, roll, book, op.equals("care"));
        if (!p.getUUID().equals(c.getPermissions().getOwner())) return say(p, "仅领主可以提名或选祷");
        if (open.active() || l.getGameTime() < book.getLong("end")) return say(p, "本轮祝祷已经开始");
        String text = prepare(book, op, n);
        roll.setDirty();
        return say(p, text);
    }

    private static String prepare(CompoundTag book, String op, int n) {
        switch (op) {
            case "nominate" -> {
                String id = book.getString("no" + n);
                if (id.isEmpty() || !book.contains(id)) return "没有这份实名功绩";
                var entry = book.getCompound(id);
                if (entry.getBoolean("honored")) return "该居民已经受封";
                if (book.contains("candidate")) return "已有提名，先用 /mccwest cancel 撤回";
                book.putString("candidate", id);
                return "已提名 " + entry.getString("name") + "，举行下一次祝祷时受封";
            }
            case "cancel" -> {
                book.remove("candidate");
                return "已撤回提名，功绩保留";
            }
            case "march", "shelter" -> {
                book.putBoolean("nextProcession", op.equals("march"));
                return "下一次采用" + (op.equals("march") ? "行旅祝祷" : "守护祝祷");
            }
            default -> throw new IllegalArgumentException(op);
        }
    }

    private static int say(ServerPlayer p, String msg) {
        p.sendSystemMessage(Component.literal(msg));
        return 1;
    }

    private static String merits(CompoundTag e) {
        return "供餐 " + e.getInt("meals") + " 份，救护 " + e.getInt("care") + " 次";
    }

    private static int show(ServerPlayer p, CompoundTag b, int page) {
        int size = b.getInt("size"), pages = Math.max(1, (size + PAGE - 1) / PAGE);
        if (page > pages) return say(p, "末页为 " + pages);
        String nominee = b.contains("candidate") ? b.getCompound(b.getString("candidate")).getString("name") : "空缺";
        say(p, "白垒功绩册 " + page + "/" + pages + " · 提名 " + nominee
            + " · 下轮" + (b.getBoolean("nextProcession") ? "行旅" : "守护"));
        for (int i = (page - 1) * PAGE + 1; i <= Math.min(page * PAGE, size); i++) {
            var entry = b.getCompound(b.getString("no" + i));
            say(p, "#" + i + " " + entry.getString("name") + " · " + merits(entry)
                + (entry.getBoolean("honored") ? " · 第" + entry.getLong("day") + "日受封 · " + entry.getString("prayer")
                    + " · 碑文「" + entry.getString("inscription") + "」" : ""));
        }
        say(p, "/mccwest serve 手持面包或热食找侍餐员、主厨 · care 手持金胡萝卜找医生");
        return say(p, "/mccwest list 页码 · nominate 编号 · cancel 撤回 · march 行旅 · shelter 守护");
    }

    // A separate, explicit relief action. Vanilla dining, player meals and automatic cures never earn credit.
    private static int aid(ServerPlayer p, Service open, Roll roll, CompoundTag b, boolean care) {
        var held = p.getMainHandItem();
        boolean hot = held.is(Items.BAKED_POTATO);
        if (care && !open.has(3)) return say(p, "尚未研习仁心医术");
        if (!care && hot && !open.has(1)) return say(p, "尚未研习暖食所");
        var expected = care ? Items.GOLDEN_CARROT : hot ? Items.BAKED_POTATO : Items.BREAD;
        if (!ItemStack.isSameItemSameComponents(held, expected.getDefaultInstance()))
            return say(p, care ? "主手需要普通金胡萝卜" : "主手需要普通面包或烤马铃薯");
        var l = p.serverLevel();
        var c = open.colony();
        ICitizenData worker = null;
        double nearest = 16 * 16;
        var people = c.getCitizenManager().getCitizens();
        for (var data : people) {
            var hut = data.getWorkBuilding();
            if (hut == null || hut.getColony() != c || !hut.isBuilt() || hut.getBuildingLevel() < 1) continue;
            var type = hut.getBuildingType();
            if (care ? type != ModBuildings.hospital.get() : type != ModBuildings.cook.get() && type != ModBuildings.kitchen.get()) continue;
            var e = data.getEntity().orElse(null);
            if (!present(l, c, e) || e.isBaby() || data.isAsleep() || data.getJob() == null
                    || !data.isWorking() || data.getJobStatus() == JobStatus.STUCK
                    || !l.isLoaded(hut.getPosition()) || !hut.getPosition().closerThan(e.blockPosition(), 24)
                    || c.getServerBuildingManager().getBuilding(hut.getPosition()) != hut) continue;
            double d = e.distanceToSqr(p);
            if (d < nearest) { worker = data; nearest = d; }
        }
        if (worker == null) return say(p, care ? "16格内没有在岗医生" : "16格内没有在岗侍餐员或主厨");
        var helper = worker.getEntity().orElseThrow();
        AbstractEntityCitizen target = null;
        double need = 0;
        long now = l.getGameTime();
        String prefix = care ? "medical/" : "ration/";
        for (var data : people) {
            if (data == worker) continue;
            var e = data.getEntity().orElse(null);
            if (!present(l, c, e) || e.distanceToSqr(helper) > 16 * 16 || data.isAsleep()
                    || b.getLong(prefix + data.getUUID()) > now) continue;
            double score = care ? e.getMaxHealth() - e.getHealth() : ICitizenData.MAX_SATURATION / 2.0 - data.getSaturation();
            if (score > need) { target = e; need = score; }
        }
        if (target == null) return say(p, "在岗者身边16格内暂无需要救济且未处于冷却的居民");
        var recipient = target.getCitizenData();
        if (care) {
            float before = target.getHealth();
            target.heal(4);
            if (target.getHealth() <= before) return say(p, "救护未生效，物资已保留");
        } else {
            double before = recipient.getSaturation();
            recipient.increaseSaturation(hot ? 10 : 8);
            if (recipient.getSaturation() <= before) return say(p, "供餐未生效，物资已保留");
            if (open.has(1)) target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 600, 0));
        }
        held.shrink(1);
        p.getInventory().setChanged();
        c.markDirty();
        b.putLong(prefix + recipient.getUUID(), now + 1200);
        var record = credit(b, worker.getUUID().toString(), worker.getName(), care);
        roll.setDirty();
        l.sendParticles(ParticleTypes.HAPPY_VILLAGER, target.getX(), target.getEyeY(), target.getZ(), 6, .2, .2, .2, .03);
        return say(p, "#" + record.getInt("no") + " " + record.getString("name") + (care ? " 救护了 " : " 供餐给 ")
            + recipient.getName() + " · " + merits(record));
    }

    private static CompoundTag credit(CompoundTag b, String id, String name, boolean care) {
        var record = b.getCompound(id);
        if (!b.contains(id)) {
            int no = b.getInt("size") + 1;
            b.putInt("size", no);
            b.putString("no" + no, id);
            record.putInt("no", no);
            record.putString("name", name);
            b.put(id, record);
        }
        String count = care ? "care" : "meals";
        record.putInt(count, Math.min(99999999, record.getInt(count) + 1));
        return record;
    }

    private static boolean present(ServerLevel l, IColony c, AbstractEntityCitizen e) {
        return e != null && e.isAlive() && e.level() == l && e.getCitizenData() != null
            && e.getCitizenData().getColony() == c && l.isLoaded(e.blockPosition())
            && IColonyManager.getInstance().getColonyByPosFromWorld(l, e.blockPosition()) == c;
    }

    // Same lifecycle as Town.History. No entity references or worker authorizations survive a reload.
    private static EventBus registered;
    @SubscribeEvent public static void start(ServerStartedEvent event) {
        var bus = IMinecoloniesAPI.getInstance().getEventBus();
        if (registered == bus) return;
        registered = bus;
        bus.subscribe(ColonyDeletedModEvent.class, e -> forget(e.getColony()));
        bus.subscribe(ColonyCreatedModEvent.class, e -> forget(e.getColony()));
    }

    private static void forget(IColony c) {
        if (!(c.getWorld() instanceof ServerLevel l) || !l.getServer().isSameThread()) return;
        var roll = l.getDataStorage().get(Roll.FACTORY, Roll.FILE);
        if (roll == null) return;
        roll.open.remove(Town.key(c));
        roll.books.remove(Town.key(c));
        roll.setDirty();
    }

    private static final class Roll extends SavedData {
        static final String FILE = "mcc_west_honors";
        static final Factory<Roll> FACTORY = new Factory<>(() -> new Roll(new CompoundTag()),
            (tag, lookup) -> new Roll(tag.getCompound("books")), null);
        final CompoundTag books;
        final Map<String, Service> open = new HashMap<>();
        Roll(CompoundTag books) { this.books = books; }
        static Roll get(ServerLevel l) { return l.getDataStorage().computeIfAbsent(FACTORY, FILE); }
        CompoundTag book(String key) {
            if (!books.contains(key)) books.put(key, new CompoundTag());
            return books.getCompound(key);
        }
        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
            tag.put("books", books.copy());
            return tag;
        }
    }
}
