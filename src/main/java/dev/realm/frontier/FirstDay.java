package dev.realm.frontier;

import com.steven.realmcore.RealmSavedData;
import dev.realm.frontier.city.City;
import dev.realm.frontier.magic.Magic;
import dev.realm.frontier.magic.StudyStatus;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Suggestions rebuilt only when the player opens or refreshes a page. No advancement flags. */
final class FirstDay {
    private FirstDay() {}

    record Crystal(int rpm, boolean blank, boolean materials) {
        // A slow master can coexist with a usable drive crystal or a blank for the selected weave.
        static int prefer(int current, int next) {
            return current == 0 || !Workshop.pressSpeed(current) && Workshop.pressSpeed(next) ? next : current;
        }
    }
    record Bag(boolean log, int boards, boolean stick, boolean wand, boolean barrel, Crystal crystal) {
        static Bag read(ServerPlayer p) {
            boolean log = false, stick = false, wand = false, blank = false;
            boolean copper = false, amethyst = false;
            int boards = 0, recorded = 0;
            // Workshop.record looks for crystals in the main inventory, not the off hand.
            for (var stack : p.getInventory().items) {
                if (stack.isEmpty()) continue;
                if (stack.is(ItemTags.PLANKS)) boards += stack.getCount();
                if (stack.is(ItemTags.LOGS)) log = true;
                if (stack.is(Items.STICK)) stick = true;
                if (stack.is(Magic.WAND.get())) wand = true;
                if (stack.is(Items.COPPER_INGOT)) copper = true;
                if (stack.is(Items.AMETHYST_SHARD)) amethyst = true;
                if (stack.is(Frontier.CRYSTAL.get()) && stack.getCount() == 1) {
                    int speed = MotorBlock.rpm(stack);
                    if (speed == 0) blank = true;
                    else recorded = Crystal.prefer(recorded, speed);
                }
            }
            Crystal crystal = new Crystal(recorded, blank, copper && amethyst);
            return new Bag(log, boards, stick, wand || p.getOffhandItem().is(Magic.WAND.get()),
                p.getInventory().contains(new ItemStack(Items.BARREL)), crystal);
        }
    }

    static String home(ServerPlayer p) {
        return next(p) + "\n点日期看历法，行旅记录末尾可对照三条路线。";
    }

    private static String next(ServerPlayer p) {
        if (!p.mayBuild()) return "眼下 · 你没有建造权限。可以先看列国地图和王国成员。";
        var study = StudyStatus.read(p);
        var bag = Bag.read(p);
        if (study.stage() == StudyStatus.Stage.READY || study.stage() == StudyStatus.Stage.TRIAL)
            return practice(bag, study);

        var town = City.guide(p).orElse(null);
        var level = p.serverLevel();
        if (town != null) {
            var pos = town.centre();
            if (level != p.server.overworld() || p.distanceToSqr(pos.getCenter()) > 64 * 64)
                return "返乡 · 主世界镇仓 " + pos.toShortString() + "。站到仓址 64 格内再开城建。";
            if (!level.hasChunkAt(pos)) return "走近镇仓 " + pos.toShortString() + "，等区块加载后点刷新。";
            if (!level.getBlockState(pos).is(Blocks.BARREL))
                return "查仓 · " + pos.toShortString() + " 未见木桶。请领主在城建核对原址，清空仓位后备一只木桶重建。";
            return townHint(town);
        }

        var data = RealmSavedData.get(p.server);
        boolean bound = data.membership(p.getUUID()).flatMap(m -> data.kingdom(m.kingdomId()))
            .flatMap(k -> data.colonyBinding(k.firstTownId())).filter(b -> !b.retired()).isPresent();
        if (bound)
            return "首城 · 王国已有绑定记录。请在市政厅确认权限。选工坊 → 冲压与锻造，可学会亲自值守机器。";
        if (data.starterClaimed(p.getUUID()))
            return "营地 · 已登记补给申领。打开王国核对营地和市政厅步骤。想独居可关闭迁入，用施工验收手册亲建。";
        if (bag.barrel() && level == p.server.overworld()) {
            var site = p.blockPosition().relative(p.getDirection(), 2);
            return "选址 · 前方两格 " + site.toShortString() + "。选殖民地外平地，四周各留 42 格。朝向不变打开城建，确认后消耗 1 木桶。";
        }
        if (study.stage() == StudyStatus.Stage.SELECTED || bag.crystal().rpm() != 0)
            return industry(bag.crystal(), study.rpm());
        return practice(bag, study);
    }

    static String practice(Bag bag, StudyStatus study) {
        if (study.stage() == StudyStatus.Stage.READY)
            return "收录 · 八拍已满。悟道 → 九宫格 → 收录并选用，优先选空位。工坊能看到当前转速。";
        if (study.stage() == StudyStatus.Stage.LIBRARY)
            return "术库 · 有已收录的术式。到悟道 → 术库选用，再打开工坊查看转速和刻录条件。";
        if (!bag.wand()) {
            if (bag.boards() >= 1 && bag.stick())
                return "制杖 · 在随身合成格放 1 木板、1 木棍，就能做引气杖。留个小物件练手。";
            if (bag.boards() >= 3)
                return "制杖 · 上下放两块木板做木棍，再拿 1 木棍配 1 木板合成引气杖。留一根练习。";
            return bag.log()
                ? "开料 · 把原木做成木板。两板竖排做木棍，再用一板一棍合成引气杖。"
                : "开荒 · 长按左键砍一块原木，靠近拾取。随身合成木板，留一板配木棍做引气杖。";
        }
        return switch (study.stage()) {
            case TRIAL -> "试演 " + study.beats() + "/8 · 丢根木棍，用杖对准它按住右键并抬头。合力为零不计拍，改稿会清进度。";
            case OVER_LIMIT -> "减负 · 在悟道 → 九宫格擦去多余符号，直到可以试演。改稿会清掉当前手稿的练习进度。";
            case DRAFT -> "手稿 · 在悟道 → 九宫格点试演。持杖操控自己丢出的物品，发力八拍后回来收录。";
            default -> "练术 · 打开悟道 → 九宫格，试在中心放「引」，用二档点试演。丢根木棍，用杖瞄准它按住右键抬头。";
        };
    }

    static String industry(Crystal crystal, int rpm) {
        int held = crystal.rpm();
        if (Workshop.pressSpeed(held))
            return "传动 · 手持 " + held + " RPM 晶体右击谐振动力座，铜环端接传动杆。直驱冲压需至少 16 RPM，留意应力上限。";
        if (!Workshop.pressSpeed(rpm)) {
            if (held != 0) return "调速 · " + held + " RPM 晶体可给引炁炉座供热 5 分钟。直驱冲压需 16 RPM，选二档以上术式另刻一枚。";
            return "调速 · 当前 " + rpm + " RPM。直驱冲压至少需 16 RPM，选二档或更高的已收录术式，或另接水力。";
        }
        if (crystal.blank())
            return "刻录 · 已选 " + rpm + " RPM。打开工坊 → 刻录至空白晶体，再装到谐振动力座。"
                + (held == 0 ? "" : "转印只会复制 " + held + " RPM。");
        if (crystal.materials() || held != 0)
            return (held == 0 ? "固化 · " : "换晶 · " + held + " RPM 不足以直驱冲压。")
                + "1 铜锭和 1 紫水晶碎片合成空白晶体，再到工坊刻录当前 " + rpm + " RPM 的术式。";
        return "安家 · 先在工作台用 6 木板和 2 木台阶做木桶，开城建选址。想独行就备铜锭和紫水晶碎片，去工坊做动力。";
    }

    static String townHint(City.Guide town) {
        if (town.pending())
            return "施工 · 城建 → 工单与生产，按材料缺口往镇仓补货。可让居民施工，或站到地块外沿、中心 12 格内点亲建。";
        if (town.stride() != 17)
            return "旧镇 · 打开城建 → 地图，按本镇清单派工。旧地块不能扩建，河埠货亭需要 17 格地块。";
        if (!town.road()) {
            if (!town.staffed() && !town.home())
                return town.camp()
                    ? "迎新 · 镇仓备 3 面包，南侧留空。领主在居民页迎接开拓者。想独居也可直接在地图下道路工单。"
                    : "立足 · 镇仓放 1 白床和 3 面包。领主站仓旁 5 格内，在居民页搭营床、迎开拓者。独行可直接在地图画路。";
            return "修路 · 城建 → 地图选道路，点空地派工。镇仓备 48 圆石、4 原木、2 火把。灰格悬停查阻碍。";
        }
        if (!town.home() || !town.field() || !town.mill()) {
            String target = !town.field() ? "麦田" : !town.mill() ? "加工棚" : "住宅";
            return "扩镇 · 地图圈出" + target + "候选地，有镇长可在治理开自动规划。想直接派工就切精确下单。镇仓按工单备料。";
        }
        if (!town.wharf())
            return "临水 · 河埠货亭要前接已建道路、后靠水。城建 → 地图看选址和本地用料。内陆镇也能在加工棚把 3 小麦制成面包。";
        return "出航 · 用 Create 蓝图桌和空白蓝图选 beixi_01.nbt 预览北汐号。自动班次用箱船，物理船另行组装。";
    }

    static void routes(Panel ui) {
        ui.info(Items.BARREL, "自由镇 · 画路划区",
            "主世界殖民地外，木桶建镇。右键镇仓放 1 白床和 3 面包，居民页迎开拓者。先画道路，再圈住宅、麦田、加工棚。\n四类都建好后可在路和水之间选址建河埠货亭。大型货栈另用蓝图桌选 harbor_01.nbt。");
        ui.info(Items.BELL, "原生殖民地 · 市政厅",
            "留两个空格，持建城凭证对空右键。营地内取建造工具和市政厅，按王国页建城。想零雇工可关闭迁入，按蓝图亲建。与自由镇分开选址。");
        ui.info(Items.COPPER_INGOT, "独行 · 第一台冲压机",
            "水轮或谐振动力座均可。用 6 铁锭、2 安山岩、1 传动杆合成居民冲压机。接入至少 16 RPM，投铁锭后接手值守，保持面板开启。\n自由镇加工棚加工木料和粮食，冲压另需机器。");
    }
}
