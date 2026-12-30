package mcc.live;

import com.minecolonies.api.colony.IColonyManager;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.box.PackageStyles;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import static mcc.live.Province.stack;

/** Freeport. Real pressed sheets and sequenced mechanisms enter through the workshop, never as simulated yields. */
@EventBusSubscriber(modid = "mcc")
public final class HarborProvince implements Province {
    private static final String MACHINISTS = "mechanic|blacksmith";
    private static final String CLERKS = "deliveryman|university";
    private static final String QUOTE = "mcc_freeport_quote";
    private static final int QUOTE_TICKS = 30 * 20;

    private static ItemStack part(String path, int count) {
        return stack("create:" + path, count);
    }

    private static ItemStack cards(int count) {
        ItemStack cards = stack(Items.PAPER, count);
        cards.set(DataComponents.ITEM_NAME, Component.literal("巴别穿孔卡"));
        CustomData.update(DataComponents.CUSTOM_DATA, cards, tag -> tag.putBoolean("mcc_freeport_card", true));
        return cards;
    }

    // Use a deterministic native box. Exact stack matching covers its address, contents and all item components.
    private static ItemStack parcel(String address, List<ItemStack> cargo) {
        ItemStack box = PackageStyles.getDefaultBox();
        box.set(AllDataComponents.PACKAGE_CONTENTS, ItemContainerContents.fromItems(cargo));
        PackageItem.addAddress(box, address);
        return box;
    }

    @Override
    public Charter charter() {
        List<ItemStack> kit = List.of(part("golden_sheet", 1), part("cogwheel", 5),
                part("large_cogwheel", 5), stack(Items.IRON_NUGGET, 5));
        var kitInputs = new ArrayList<>(kit);
        kitInputs.add(stack(Items.PAPER, 1));
        var orders = new ArrayList<Order>();
        orders.add(new Order(0, 0, "压线交货", "压力机出铁板，配铁锭装溜槽", MACHINISTS, 8,
                List.of(part("iron_sheet", 2), stack(Items.IRON_INGOT, 1)), List.of(part("chute", 4))));
        orders.add(new Order(0, 1, "承重机架", "铁板与安山合金装成金属梁", MACHINISTS, 10,
                List.of(part("iron_sheet", 3), part("andesite_alloy", 3)), List.of(part("metal_girder", 8))));
        orders.add(new Order(0, 3, "五程备料", "拆包送五轮装配，失败品另收", MACHINISTS, 8,
                List.copyOf(kitInputs), List.of(parcel("万机母巢·五程装配", kit))));
        orders.add(new Order(0, 3, "动力臂总装", "须交精密构件成品，拒收在制品", MACHINISTS, 18,
                List.of(part("precision_mechanism", 1), part("brass_sheet", 3),
                        part("andesite_alloy", 1), part("brass_casing", 1)), List.of(part("mechanical_arm", 1))));
        orders.add(new Order(1, 0, "冲制穿孔卡", "卡放下桶，蹲持纸试算、书看大单", CLERKS, 6,
                List.of(stack(Items.PAPER, 4), stack(Items.INK_SAC, 1), stack(Items.REDSTONE, 1)),
                List.of(cards(4))));
        for (Plan plan : Plan.values()) orders.add(plan.production());

        return new Charter("海盟·自由港", "实物机加工，双轨签单", "minecraft:spyglass",
                List.of(new Tech("机务货签", "接收铁板，装配溜槽", stack(Items.PAPER, 4)),
                        new Tech("机架标准", "装金属梁，成员急迫Ⅰ", part("iron_sheet", 4)),
                        new Tech("甲轨连发", "批签四十只黄铜漏斗", part("brass_ingot", 6)),
                        new Tech("五程装配", "配料封包与动力臂总装", part("cogwheel", 8)),
                        new Tech("乙轨联供", "批签二十段黄铜隧道", part("precision_mechanism", 1))),
                List.of(new Site("万机母巢", "压板与循环装配须另接实机", "create:mechanical_press"),
                        new Site("巴别演算机", "蹲持纸或书点下桶试算，羽毛签甲、墨囊签乙", "minecraft:comparator"),
                        new Site("机械利维坦号", "海盟旗舰 · 帝国荣誉", "minecraft:heart_of_the_sea")),
                List.copyOf(orders), "附近居民速度Ⅰ。机架标准使成员急迫Ⅰ。",
                "全港赶工", "居民速度Ⅱ，成员速度Ⅰ与急迫Ⅱ。签单只用一张卡，持纸查看供需。",
                List.of(part("brass_ingot", 2), stack(Items.REDSTONE, 8)), 90, 480);
    }

    // One real box is one reservation. Opening it returns the stock, so there is no virtual refund path.
    private enum Plan {
        A("甲轨漏斗", 0, 1, 1, "brass_funnel", 2, 6),
        B("乙轨挂梯", 0, 1, 0, "brass_ladder", 2, 6),
        A20("甲轨批量漏斗", 2, 20, 20, "brass_funnel", 40, 30),
        B20("乙轨批量隧道", 4, 20, 10, "brass_tunnel", 20, 30);

        final String title, product;
        final int tech, brass, tubes, quantity, seconds;

        Plan(String title, int tech, int brass, int tubes, String product, int quantity, int seconds) {
            this.title = title;
            this.tech = tech;
            this.brass = brass;
            this.tubes = tubes;
            this.product = product;
            this.quantity = quantity;
            this.seconds = seconds;
        }

        List<ItemStack> materials() {
            if (tubes == 0) return List.of(part("brass_ingot", brass));
            return List.of(part("brass_ingot", brass), part("electron_tube", tubes), stack(Items.DRIED_KELP, brass));
        }

        ItemStack sealed() {
            ItemStack box = parcel("巴别·" + title, materials());
            // An ordinary packager can reproduce the address and ingredients, but not the paid punch.
            box.set(DataComponents.ITEM_NAME, Component.literal(title + "签包"));
            CustomData.update(DataComponents.CUSTOM_DATA, box, tag -> tag.putString("mcc_freeport_plan", name()));
            return box;
        }

        Order production() {
            return new Order(1, tech, title, "签包从上桶送回下桶，拆包可撤单", CLERKS, seconds,
                    List.of(sealed()), List.of(part(product, quantity)));
        }

        Order reservation(boolean rush) {
            var price = new ArrayList<>(materials());
            price.add(cards(cardCost(rush)));
            return new Order(1, tech, title, "签发锁料", CLERKS, 1, List.copyOf(price), List.of(sealed()));
        }

        int cardCost(boolean rush) {
            return tech == 0 || rush ? 1 : 2;
        }
    }

    // A quote is expendable, short lived and per player. No item or colony state is held in memory.
    private record Stock(int brass, int tubes, int kelp, int cards) {
        static Stock read(BarrelBlockEntity barrel) {
            var slots = CivicWork.copy(barrel);
            return new Stock(count(slots, part("brass_ingot", 1)), count(slots, part("electron_tube", 1)),
                    count(slots, stack(Items.DRIED_KELP, 1)), count(slots, HarborProvince.cards(1)));
        }

        private static int count(List<ItemStack> slots, ItemStack wanted) {
            int amount = 0;
            for (ItemStack slot : slots)
                if (ItemStack.isSameItemSameComponents(slot, wanted)) amount += slot.getCount();
            return amount;
        }

        Stock after(Plan plan, boolean rush) {
            return new Stock(brass - plan.brass, tubes - plan.tubes,
                    kelp - (plan.tubes == 0 ? 0 : plan.brass), cards - plan.cardCost(rush));
        }

        String availability() {
            return "黄铜" + brass + "  电子管" + tubes + "  干海带" + kelp + "  卡" + cards;
        }

        String balance() {
            var missing = new ArrayList<String>();
            if (brass < 0) missing.add("黄铜" + -brass);
            if (tubes < 0) missing.add("电子管" + -tubes);
            if (kelp < 0) missing.add("干海带" + -kelp);
            if (cards < 0) missing.add("卡" + -cards);
            return missing.isEmpty() ? "可签，余黄铜" + brass : "缺" + String.join("、", missing);
        }
    }

    private static String line(Plan plan, Stock stock, boolean rush, int bits) {
        String result = (bits & (1 << plan.tech)) == 0 ? "专精未启用" : stock.after(plan, rush).balance();
        return plan.title + "×" + plan.quantity + " · " + plan.seconds + "秒 · "
                + CivicWork.labels(plan.reservation(rush).inputs()) + " · " + result;
    }

    private static CompoundTag snapshot(String key, BlockPos pos, Stock stock, int bits, boolean rush) {
        var tag = new CompoundTag();
        tag.putString("land", key);
        tag.putLong("pos", pos.asLong());
        tag.putInt("bits", bits);
        tag.putBoolean("rush", rush);
        tag.putIntArray("stock", new int[]{stock.brass, stock.tubes, stock.kelp, stock.cards});
        return tag;
    }

    private static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    // Only show reservations physically present at the console. Do not infer remote stock or delivery.
    private static int reserved(BarrelBlockEntity input, BarrelBlockEntity output) {
        int locked = 0;
        for (Plan plan : Plan.values()) {
            var box = plan.sealed();
            for (var barrel : List.of(input, output)) {
                for (int i = 0; i < barrel.getContainerSize(); i++) {
                    var slot = barrel.getItem(i);
                    if (ItemStack.isSameItemSameComponents(slot, box)) locked += plan.brass * slot.getCount();
                }
            }
        }
        return locked;
    }

    @SubscribeEvent
    public static void onConsole(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)
                || !player.isShiftKeyDown() || player.isSpectator()) return;
        var tool = event.getItemStack();
        boolean preview = tool.is(Items.PAPER) || tool.is(Items.BOOK);
        if (!preview && !tool.is(Items.FEATHER) && !tool.is(Items.INK_SAC)) return;
        var level = player.serverLevel();
        BlockPos pos = event.getPos();
        if (!pos.closerToCenterThan(player.position(), 6) || !loaded(level, pos)
                || !(level.getBlockEntity(pos) instanceof BarrelBlockEntity input)
                || !(level.getBlockEntity(pos.above()) instanceof BarrelBlockEntity output)) return;
        var colony = IColonyManager.getInstance().getColonyByPosFromWorld(level, pos);
        if (!Town.allowed(colony, player) || IColonyManager.getInstance()
                .getColonyByPosFromWorld(level, player.blockPosition()) != colony) return;
        // Only on an explicit terminal interaction. Read the server ledger, never trust a client station index.
        String key = Town.key(colony);
        var land = Dominion.snapshot(level.getServer(), colony);
        int id = Dominion.country(land);
        var station = land.getCompound("s1");
        if (land.getInt("edition") < 2 || id < 0 || id >= CivicWork.nationCount()
                || !(CivicWork.rules(id) instanceof HarborProvince harbor)
                || !station.contains("pos") || !Dominion.anchor(station).equals(pos)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (input.getLootTable() != null || output.getLootTable() != null
                || !input.canOpen(player) || !output.canOpen(player)) return;
        if (!station.getBoolean("delivered") || station.getBoolean("pause") || land.getInt("source") != 2) {
            tell(player, "先完成穿孔卡首单，保持巴别工位在岗并接通动力。");
            return;
        }

        int bits = CivicWork.active(land);
        boolean rush = land.getInt("remaining") > 0;
        var stock = Stock.read(input);
        var current = snapshot(key, pos, stock, bits, rush);
        long now = level.getGameTime();
        var data = player.getPersistentData();
        if (preview) {
            boolean bulk = tool.is(Items.BOOK);
            var a = bulk ? Plan.A20 : Plan.A;
            var b = bulk ? Plan.B20 : Plan.B;
            var quote = new CompoundTag();
            quote.put("snapshot", current);
            quote.putBoolean("bulk", bulk);
            quote.putLong("time", now);
            data.put(QUOTE, quote);
            tell(player, "巴别试算 · 下桶现货  " + stock.availability()
                    + "  两桶签包另锁黄铜" + reserved(input, output));
            tell(player, line(a, stock, rush, bits));
            tell(player, line(b, stock, rush, bits));
            tell(player, "两单用料合计 · " + stock.after(a, rush).after(b, rush).balance()
                    + "。30秒内领主蹲持羽毛签甲、墨囊签乙。");
            return;
        }

        if (!player.getUUID().equals(colony.getPermissions().getOwner())) {
            tell(player, "只有领主能签发。");
            return;
        }
        var quote = data.getCompound(QUOTE);
        data.remove(QUOTE);
        long age = now - quote.getLong("time");
        if (age < 0 || age > QUOTE_TICKS || !current.equals(quote.getCompound("snapshot"))) {
            tell(player, "试算缺失、过期或库存已变。蹲持纸看散单，书看大单。");
            return;
        }
        boolean bulk = quote.getBoolean("bulk");
        Plan plan = tool.is(Items.FEATHER) ? (bulk ? Plan.A20 : Plan.A) : (bulk ? Plan.B20 : Plan.B);
        if ((bits & (1 << plan.tech)) == 0) {
            tell(player, "该轨专精尚未启用。");
            return;
        }
        String error = CivicWork.transact(harbor, plan.reservation(rush), bits, land.getBoolean("imperial"),
                input, output, true);
        tell(player, error.isEmpty() ? "已锁料 · 将上桶签包送回下桶，选「" + plan.title
                + "」投产。拆包退原料，穿孔卡已用。" : error);
    }

    private static void tell(ServerPlayer player, String message) {
        player.sendSystemMessage(Component.literal(message));
    }

    @Override
    public void pulse(Frame frame) {
        for (var citizen : frame.citizens())
            frame.grant(citizen, MobEffects.MOVEMENT_SPEED, 40, frame.active() ? 1 : 0);
        for (var member : frame.players()) {
            if (frame.has(1) || frame.active())
                frame.grant(member, MobEffects.DIG_SPEED, 40, frame.active() ? 1 : 0);
            if (frame.active()) frame.grant(member, MobEffects.MOVEMENT_SPEED, 40, 0);
        }
        if (!frame.active()) return;
        if (frame.elapsed() == 0)
            frame.level().playSound(null, frame.center(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1.5f, 0.8f);
        if (frame.elapsed() % 5 != 0 || !loaded(frame.level(), frame.center())
                || !(frame.level().getBlockEntity(frame.center()) instanceof BarrelBlockEntity input)
                || input.getLootTable() != null) return;
        var stock = Stock.read(input);
        for (var member : frame.players()) {
            if (member.getMainHandItem().is(Items.PAPER) && input.canOpen(member))
                member.displayClientMessage(Component.literal("赶工 · " + stock.availability()
                        + "  双轨大单" + stock.after(Plan.A20, true).after(Plan.B20, true).balance()), true);
        }
    }
}
