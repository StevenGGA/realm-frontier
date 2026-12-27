package dev.realm.frontier.magic;

import dev.realm.frontier.Panel;
import dev.realm.frontier.magic.Weave.Glyph;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

final class MagicMenu {
    static final String BOOK = "realmfrontier_weave_v1";
    private static final String[] POSITION = {"左上", "上", "右上", "左", "中心", "右", "左下", "下", "右下"};

    private MagicMenu() {}

    private static String glyphTip(Glyph glyph) {
        if(glyph==Glyph.EMPTY)return glyph.tip;
        String light=switch(glyph){
            case SEEK -> "幽光";
            case REPEL -> "飞烬";
            case BEAM -> "电弧";
            case SPIN -> "末影";
            case BRAKE -> "霜花";
            case DRIVE -> "魂焰";
            case PULSE -> "流萤";
            case ECHO -> "星屑";
            case EMPTY -> "";
        };
        return glyph.tip+"\n显形 · "+light+"。引气杖每四拍显一符，反向倒序。光色不附加属性伤害。";
    }

    static void page(ServerPlayer p, Panel ui) {
        Practice path = Practice.of(p);
        int active = path.selected();
        String name = active == 0 ? "无术" : active == Practice.TRIAL ? "试演" : path.title(active);
        ui.info(Magic.WAND.get(), name + " · 气 " + path.energy() + "/" + path.maxEnergy(),
            "木棍与任意木板合成引气杖。丢下一块圆石，对准它按住右键，转动视角，滚轮前推拉远、后滚拉近。转动时松手，石头会沿原速度飞出。\n"
            + "能牵引普通敌怪，也能潜行按住右键，消耗一支普通箭并操控它。松手后气会恢复。");
        int side = path.draft().side();
        ui.add(Items.AMETHYST_SHARD, "悟道 · " + (side == 3 ? "九宫格" : side + "×" + side) + " " + path.progress() + "/" + Weave.PRACTICE,
            guidance(path) + "\n" + detail(path.draft()), MagicMenu::editor);
        ui.add(Items.BOOKSHELF, "术库 · 选用与改写", "选择已收录的术式，或把它抄回术盘继续推敲。选用后可在工坊刻录晶体。", MagicMenu::library);
        ui.add(Items.FEATHER, "回到无术", "不使用术式，直接让目标跟随准星。保留修为、手稿和术库。", player -> Practice.of(player).select(0));
        ui.add(Items.LECTERN, "近旁授课", "同伴站在八格内，讲师开放示范，学徒自行观摩与抄录。无需消耗书。", Lesson::open);
        ui.add(Items.MAP, "异乡见闻", "拜访列国的当地市集，向六地工匠学习。用自己的作品解题。", Tradition::open);
        ui.info(Items.ITEM_FRAME, "术谱转运 · 红石",
            "把已收录的术谱放进墙上展示框。主手拿引气杖，潜行右击书框以启用或停用。\n给背后支撑块接按钮。每次从断电到通电，用该术式推动框前的一组普通掉落物。正前方可接漏斗或传送带。\n刻录者须在线且在同维度 64 格内。移走书即停。");
        ui.info(Items.SPYGLASS, "性 " + path.focus() + " · " + progress(path.xp(true)),
            "潜行缓步三秒积一分。八格外用弹射物命中敌怪积两分。\n每阶多掌控一格距离，提升牵引响应与悟道容量，还能触及更远的方块。\n"
            + "当前掌控 " + path.range() + " 格，最大术盘 " + path.maxSide() + "×" + path.maxSide() + "，方块触及 +" + path.focus() * 0.125 + " 格。");
        ui.info(Items.APPLE, "命 " + path.body() + " · " + progress(path.xp(false)),
            "地面疾跑三秒积一分。近身击中敌怪积两分。两类实战合计每两秒最多计一次。\n"
            + "每阶多一点生命、三十二点气，还会提升力量与速度上限。\n当前最大生命 +" + path.body() + "，每秒回气 " + (10 + path.body() / 3 * 5) + "。");
        ui.add(Items.WRITABLE_BOOK, "传授 · 题写术谱", "选中已悟术式，任一手持单独一本空白书。写成的书可交给朋友反复研习。", MagicMenu::publish);
        ui.add(Items.BOOK, "学习 · 读入术谱", "任一手拿着别人写成的术谱。先核对内容，再决定是否替换当前手稿。", MagicMenu::read);
        ui.info(Items.COPPER_INGOT, "工坊 · " + path.motorRPM() + " RPM",
            "收录并选用后，铜锭与紫水晶碎片合成空白晶体，去工坊点刻录。动力座上安装晶体，铜环接转轴。居民冲压机至少需要 16 RPM。");
        ui.info(Items.HOPPER, "搬运 · 细调落点",
            "瞄准散落的矿物，牵到漏斗正上方，稳住后松手。\n已抓住时再按潜行，滚轮每步只挪四分之一格。保留原有拾取规则。");
        ui.info(Items.BOW, "交锋 · 偏转与投射",
            "把追近的敌怪拉离同伴，边转身边松开。可操控普通敌怪，不能抓玩家、宠物或被命名的怪。\n潜行起手耗一支普通箭。在视线内操控，碰撞和伤害由原版处理。");
        ui.add(Items.RABBIT_FOOT, "行功与炼器", "把术谱运至腿、臂或躯干，也可以刻入手里的兵器。试试先把「矢」放在正上方。", Magic::openArts);
        ui.add(Items.LECTERN, "传承 · 星墨术库", "与自由镇居民分享你悟出的术式。", Lineage::open);
    }

    private static String guidance(Practice path) {
        if (path.motorRPM() != 0) return "已选「" + path.title(path.selected()) + "」。可去行功与炼器，或在工坊刻录晶体。";
        if (path.progress() >= Weave.PRACTICE) return "已悟到，点收录并选用，挑一个空位。接着可去工坊刻录晶体。";
        if (path.selected() == Practice.TRIAL) return "试演中。用杖操控圆石，移动准星让合力生效，累计八拍后回来收录。";
        if (!path.hasGripped()) return "先用木板和木棍合成引气杖，按住右键把掉落物提起来。然后在这里自由落符。";
        return "任选一格放符，观察半秒试算。点试演，实际操控物体发力八拍，回来收录。起始二档能驱动居民冲压机。";
    }

    private static String progress(int xp) {
        int stage = Practice.stage(xp);
        return stage == Practice.MAX ? "圆满" : xp + "/" + Practice.threshold(stage + 1);
    }

    static String detail(Weave pattern) {
        return pattern.diagram() + "\n" + (pattern.reversed() ? "反向" : "正向") + " " + pattern.gain() + " 档"
            + " · " + pattern.rpm() + " RPM\n每拍耗气 " + pattern.cost(false) + "，牵引敌怪多耗一点。";
    }

    private static Item icon(Glyph glyph) {
        return switch (glyph) {
            case EMPTY -> Items.GRAY_STAINED_GLASS_PANE;
            case SEEK -> Items.FISHING_ROD;
            case REPEL -> Items.PISTON;
            case BEAM -> Items.ARROW;
            case SPIN -> Items.NAUTILUS_SHELL;
            case BRAKE -> Items.ANVIL;
            case DRIVE -> Items.FIREWORK_ROCKET;
            case PULSE -> Items.CLOCK;
            case ECHO -> Items.ECHO_SHARD;
        };
    }

    static void editor(ServerPlayer p) {
        int origin = Math.max(0, (Practice.of(p).draft().side() - 5) / 2);
        editor(p, origin, origin);
    }

    private static void editor(ServerPlayer p, int left, int top) {
        int side = Practice.of(p).draft().side();
        String title = side <= 5 ? "悟道空间 · 点格落符" :
            side + "×" + side + " · 列 " + (left+1) + "–" + (left+5) + " 行 " + (top+1) + "–" + (top+5);
        Panel.open(p, title, (player, ui) -> grid(player, ui, left, top));
    }

    private static void grid(ServerPlayer p, Panel ui, int left, int top) {
        Practice path = Practice.of(p);
        Weave draft = path.draft();
        int side = draft.side(), width = Math.min(side, 5), limit = side - width;
        int x = Math.clamp(left, 0, limit), y = Math.clamp(top, 0, limit);
        ui.grid(width, width * width);
        for (int i = 0; i < width * width; i++) {
            int col = x + i % width, row = y + i / width;
            int cell = row * side + col;
            Glyph glyph = draft.glyph(cell);
            String name = side == 3 ? POSITION[i] : "符位 " + (col+1) + "," + (row+1)
                + (row == side/2 && col == side/2 ? " 中心" : "");
            ui.add(icon(glyph), name + " · " + glyph.label,
                (glyph == Glyph.EMPTY ? "点击选符。" : glyphTip(glyph)) + "\n术盘悬在准星前方，相邻格距一点五格，转动视角时随之转动。"
                + "\n所有符在同一拍读取位置与速度，各自发力再相加。\n" + draft.diagram(),
                player -> palette(player, cell, x, y));
        }
        ui.info(Items.SPYGLASS, "落符 " + draft.load() + "/" + path.capacity(draft), detail(draft)
            + "\n性修每升两阶，术盘可向外扩一圈。当前上限 " + path.maxSide() + "×" + path.maxSide()
            + "。修改前可留副稿。手稿变动会重置这份稿的试演进度。");
        if (limit > 0) {
            if (x > 0) pan(ui,"← 左移", Math.max(0,x-3), y);
            if (x < limit) pan(ui,"→ 右移", Math.min(limit,x+3), y);
            if (y > 0) pan(ui,"↑ 上移", x, Math.max(0,y-3));
            if (y < limit) pan(ui,"↓ 下移", x, Math.min(limit,y+3));
            pan(ui,"回盘心",limit/2,limit/2);
        }
        ui.add(Items.REPEATER, "力道 " + draft.gain() + " 档", "一至四档依次切换。档位越高，合力越强。每档对应 8 RPM，居民冲压机需要二档起。",
            player -> Practice.of(player).edit(new Weave(draft.cells(), draft.gain() % 4 + 1, draft.reversed())));
        ui.add(Items.COMPASS, draft.reversed() ? "反向" : "正向", "翻转合力与转速。反向的刹车会变成加速。",
            player -> Practice.of(player).edit(new Weave(draft.cells(), draft.gain(), !draft.reversed())));
        if (path.viable(draft)) {
            ui.add(Magic.WAND.get(), "试演 · " + path.progress() + "/" + Weave.PRACTICE,
                "关闭手册并选用手稿。用杖实际发力八拍，可分多次完成。若力互相抵消，试着移动准星或改变落符。",
                player -> {
                    if (Practice.of(player).select(Practice.TRIAL)) {
                        player.closeContainer();
                        Magic.tell(player, "试演中 · 用引气杖实际发力八拍，再回悟道收录");
                    }
                });
        } else {
            ui.info(Items.GRAY_DYE, draft.load() == 0 ? "先落一符" : "超出掌控", "点左边术盘落符或擦除。若盘面太大，可以提升性修，或擦净最外圈后缩盘。");
        }
        if (path.progress() >= Weave.PRACTICE && path.viable(draft)) {
            ui.add(Items.WRITABLE_BOOK, "收录并选用", "选择一个术库位置保存，供以后选用、传授与刻录。", MagicMenu::store);
        }
        if (draft.load() > 0) {
            var shift = draft.displacement(path.focus(), path.body());
            ui.info(Items.ENDER_EYE, "半秒试算", "假设准星瞄着四格外的点，圆石静止在面前三格、偏右一格。\n半秒内预计移动\n"
                + "向右 " + rounded(shift.x()) + " 格\n向上 " + rounded(shift.y()) + " 格\n向前 " + rounded(shift.z())
                + " 格\n负数表示反向。试算不含碰撞，也不增加试演进度。");
        }
        ui.add(Items.BOOKSHELF, "打开术库", "不用重练已收录的术式。", MagicMenu::library);
        ui.add(Items.FLINT, "清空手稿", "确认后回到空白九宫格。副稿与已收录的术式不受影响。",
            player -> confirm(player, "清空手稿", "清除 " + side + "×" + side
                + " 术盘上的全部符和本次试演进度，回到空白九宫格。", Weave.START));
        ui.add(Items.WRITABLE_BOOK, "双稿对照", "先把手稿存为副稿，再改一个符。回来比较两稿的移动、耗气和转速。两份实操进度各自保留。", DraftDesk::open);
        if (side < path.maxSide()) resize(ui, draft, side + 2);
        else if (side < 11) ui.info(Items.AMETHYST_CLUSTER, "扩盘 · 待性修 " + (side-1),
            "性达到 " + (side-1) + " 时可扩至 " + (side+2) + "×" + (side+2) + "。缓步潜行、远射与异乡见闻都能练性。");
        if (side > 3) resize(ui, draft, side - 2);
    }

    private static void pan(Panel ui, String label, int x, int y) {
        ui.add(Items.MAP, label, "显示第 " + (x+1) + " 至 " + (x+5) + " 列、第 " + (y+1) + " 至 " + (y+5)
            + " 行。视窗外的符仍会发力。", p -> editor(p, x, y));
    }

    private static void resize(Panel ui, Weave draft, int width) {
        var next = draft.resize(width);
        if (next.isEmpty()) {
            ui.info(Items.GRAY_DYE, "外圈有符，暂不可缩盘", "缩盘前请擦净最外圈。想保留原稿，可先到「双稿对照」存一份副稿。");
            return;
        }
        String title = (width > draft.side() ? "扩盘 " : "缩盘 ") + width + "×" + width;
        ui.add(Items.AMETHYST_CLUSTER, title, "以盘心为准保留原有落符位置。确认后需重新试演八拍。", p ->
            confirm(p, title, "保留原有落符位置，重置试演进度。", next.get()));
    }

    private static double rounded(double value) { return Math.round(value * 100) / 100.0; }

    private static void palette(ServerPlayer p, int cell, int x, int y) {
        int side = Practice.of(p).draft().side();
        String where = side == 3 ? POSITION[cell] : "列 " + (cell % side + 1) + " 行 " + (cell / side + 1);
        Panel.open(p, "落符 · " + where, (player, ui) -> {
            for (Glyph glyph : Glyph.values()) {
                ui.add(icon(glyph), glyph == Glyph.EMPTY ? "擦去" : glyph.label, glyphTip(glyph), author -> {
                    Practice path = Practice.of(author);
                    if (path.draft().side() == side) path.edit(path.draft().with(cell, glyph));
                    editor(author, x, y);
                });
            }
            ui.add(Items.PAPER, "返回术盘", "保留当前格。", author -> editor(author, x, y));
        });
    }

    private static void store(ServerPlayer p) {
        Panel.open(p, "收录 · 选择存放位置", (player, ui) -> {
            Practice path = Practice.of(player);
            for (int i = 1; i <= Practice.SLOTS; i++) {
                int index = i;
                Weave prior = path.slot(index);
                if (prior.load() == 0) {
                    ui.add(Items.PAPER, "空位 " + index, detail(path.draft()), x -> save(x, index));
                } else {
                    ui.add(Items.BOOK, "替换 " + path.title(index), "原术式\n" + detail(prior), x ->
                        Panel.open(x, "确认替换术式 " + index, (author, choices) -> {
                            choices.add(Items.RED_DYE, "覆盖旧术式", "将丢失原术式。新手稿\n" + detail(Practice.of(author).draft()),
                                owner -> save(owner, index));
                            choices.add(Items.PAPER, "保留原术式", "返回位置选择。", MagicMenu::store);
                        }));
                }
            }
            ui.add(Items.FEATHER, "回到手稿", "保留试演进度。", MagicMenu::editor);
        });
    }

    private static void save(ServerPlayer p, int index) {
        if (Practice.of(p).save(index)) {
            library(p);
        } else {
            editor(p);
        }
    }

    static void library(ServerPlayer p) {
        Panel.open(p, "术库 · 选用后可刻录或传授", (player, ui) -> {
            Practice path = Practice.of(player);
            for (int i = 1; i <= Practice.SLOTS; i++) {
                int number = i;
                Weave weave = path.slot(number);
                if (weave.load() == 0) {
                    ui.info(Items.PAPER, "空位 " + number, "先在悟道空间落符并试演，再收录到这里。");
                } else {
                    boolean chosen = path.selected() == number;
                    ui.add(chosen ? Items.AMETHYST_SHARD : Items.BOOK, (chosen ? "已选 " : "选用 ") + path.title(number),
                        "第 " + number + " 位 · " + weave.rpm() + " RPM\n" + detail(weave)
                        + (chosen ? "\n已选用。打开工坊即可刻录晶体。" : ""), x -> Practice.of(x).select(number));
                }
            }
            if (path.selected() > 0) {
                ui.add(Items.FEATHER, "改写选中术式", "复制到手稿再编辑，保留术库原件。",
                    x -> confirm(x, "改写术式", "将替换现有手稿和试演进度。", Practice.of(x).active()));
                ui.add(Items.NAME_TAG, "命名选中术式", "在铁砧上为纸改名，持纸点击这里。保留纸张，最多十二字。", MagicMenu::rename);
            }
            ui.add(Items.AMETHYST_SHARD, "打开手稿", "返回术盘继续落符。", MagicMenu::editor);
            ui.add(Items.WRITABLE_BOOK, "题写术谱", "任一手持单独一本空白书，写入已选术式。", MagicMenu::publish);
            ui.add(Items.RABBIT_FOOT, "行功与炼器", "把选中的术式运到体内，或刻入武器。", Magic::openArts);
        });
    }

    private static void rename(ServerPlayer p) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = p.getItemInHand(hand);
            Component label = held.get(DataComponents.CUSTOM_NAME);
            if (held.is(Items.PAPER) && label != null && Practice.of(p).rename(label.getString())) return;
        }
        notice(p, "请将铁砧上改过名的纸拿在手中。名字可使用汉字、字母或数字。");
    }

    private static void confirm(ServerPlayer p, String title, String note, Weave next) {
        Panel.open(p, title, (player, ui) -> {
            ui.add(Items.LIME_DYE, "确认替换手稿", note + "\n" + detail(next), x -> {
                Practice.of(x).edit(next);
                editor(x);
            });
            ui.add(Items.PAPER, "保留当前手稿", "不改动术盘和试演进度。", MagicMenu::editor);
        });
    }

    private static void publish(ServerPlayer p) {
        Practice path = Practice.of(p);
        if (path.motorRPM() == 0) {
            notice(p, "请在术库选中已收录的术式。");
            return;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = p.getItemInHand(hand);
            if (held.getCount() != 1 || !ItemStack.isSameItemSameComponents(held, new ItemStack(Items.BOOK))) continue;
            Weave weave = path.active();
            CompoundTag tag = new CompoundTag();
            tag.putString(BOOK, weave.encode());
            ItemStack book = new ItemStack(Items.BOOK);
            book.set(DataComponents.CUSTOM_NAME, Component.literal("术谱 · " + path.title(path.selected())));
            book.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            book.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("手书 · " + p.getGameProfile().getName()),
                Component.literal(weave.diagram()),
                Component.literal("转速 " + weave.rpm() + " RPM · 持书打开悟道，选择学习"))));
            p.setItemInHand(hand, book);
            notice(p, "已写入手中的书。交给同伴后，对方可持书在悟道页学习。");
            return;
        }
        notice(p, "任一手持单独一本未改名的普通书。可把书放副手，主手打开手册。");
    }

    private static void read(ServerPlayer p) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = p.getItemInHand(hand);
            if (!held.is(Items.BOOK)) continue;
            CustomData tag = held.get(DataComponents.CUSTOM_DATA);
            if (tag == null) continue;
            var plan = Weave.decode(tag.copyTag().getString(BOOK));
            if (plan.isPresent() && plan.get().load() != 0) {
                confirm(p, "研习术谱", "将用书中的术盘、方向和档位替换当前手稿。书会保留，仍需亲自试演。", plan.get());
                return;
            }
        }
        notice(p, "请手持一本有效的术谱。可将术谱放副手，主手打开手册。");
    }

    private static void notice(ServerPlayer p, String message) {
        Panel.open(p, "术谱", (player, ui) -> {
            ui.info(Items.BOOK, "题写与研习", message);
            ui.add(Items.BOOKSHELF, "查看术库", "选择已掌握的术式。", MagicMenu::library);
        });
    }
}
