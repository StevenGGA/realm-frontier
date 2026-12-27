package dev.realm.frontier.magic;

import dev.realm.frontier.Panel;
import dev.realm.frontier.magic.Practice.Drafts;
import dev.realm.frontier.magic.Practice.Sheet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

/** Two views of the same ten-tick experiment. No enrollment, casting, or motor output. */
final class DraftDesk {
    private DraftDesk() {}

    static void open(ServerPlayer p) {
        Panel.open(p, "双稿对照 · 改一处，看差别", (player, ui) -> {
            Practice path = Practice.of(player);
            Drafts pair = path.drafts();
            Sheet main = pair.main(), spare = pair.spare();
            boolean empty = main.weave().load() == 0;
            if (spare == null) {
                ui.info(Items.PAPER, "先留一份副稿", empty
                    ? "回术盘落一符。比如在中心左侧放「矢」，再来留一份副稿。"
                    : describe("手稿", main, path) + "\n留好副稿，再回术盘改一个符或换一档。");
            } else {
                ui.info(Items.ENDER_EYE, "半秒对照 · 圆石", describe("手稿", main, path)
                    + "\n\n" + describe("副稿", spare, path)
                    + "\n\n圆石起始静止，前方三格、右偏一格。准星瞄向四格外。负数代表反向。试算不含碰撞，不耗气也不计实操。");
                if (!empty) {
                    ui.info(Items.REPEATER, "晶体转速对照", drive(main.weave(), spare.weave()));
                }
                if (pair.canSwap()) {
                    ui.add(Items.COMPASS, empty ? "取回副稿" : "交换两稿",
                        (empty ? "把副稿移回空手稿。" : "把当前手稿放进副稿位，原副稿移回术盘。")
                        + "\n各稿的实操进度随稿移动。换了术式请重新点试演。不会切换已选用的术库作品。"
                        + "\n将取回\n" + MagicMenu.detail(spare.weave()),
                        x -> finish(x, Practice.of(x).swapDrafts(pair)));
                }
            }
            if (pair.canCopy()) {
                ui.add(Items.WRITABLE_BOOK, spare == null ? "存为副稿" : "更新副稿",
                    "复制手稿和实操进度，术盘保持原样。" + (spare == null ? "" : "覆盖旧副稿前还需确认。"),
                    x -> {
                        if (spare == null) finish(x, Practice.of(x).copyDraft(pair));
                        else confirm(x, pair);
                    });
            }
            ui.add(Items.AMETHYST_SHARD, "回术盘", "只有术盘里的手稿可以试演和收录。", MagicMenu::editor);
            fullPlate(ui, "手稿", main);
            if (spare != null) fullPlate(ui, "副稿", spare);
        });
    }

    private static void fullPlate(Panel ui, String name, Sheet sheet) {
        Weave w = sheet.weave();
        if (w.side() > 5 && w.load() > 0) {
            ui.info(Items.MAP, name + " · 完整术盘", MagicMenu.detail(w));
        }
    }

    private static String describe(String name, Sheet sheet, Practice path) {
        Weave w = sheet.weave();
        if (w.load() == 0) return name + " · 空白";
        var v = w.displacement(path.focus(), path.body());
        String layout = w.side() <= 5 ? w.diagram() : w.side() + "×" + w.side() + " 术盘 · 落符 " + w.load() + " 枚";
        return name + " · " + sheet.beats() + "/" + Weave.PRACTICE + " 拍" + (path.viable(w) ? "" : " · 超出掌控")
            + "\n" + layout + "\n" + (w.reversed() ? "反向" : "正向") + w.gain() + "档 · 每拍耗气 " + w.cost(false)
            + "\n右 " + rounded(v.x()) + "  上 " + rounded(v.y()) + "  前 " + rounded(v.z());
    }

    private static double rounded(double value) { return Math.round(value * 100) / 100.0; }

    static String drive(Weave main, Weave spare) {
        boolean gain = main.gain() != spare.gain(), sign = main.reversed() != spare.reversed();
        String why = gain && sign ? "两稿档位和方向都不同。"
            : gain ? "两稿档位不同，所以转速大小不同。"
            : sign ? "档位相同，转向相反。"
            : "档位和转向相同，晶体转速相同。";
        return "手稿 " + main.rpm() + " RPM\n副稿 " + spare.rpm() + " RPM\n" + why
            + "\n每档 8 RPM，反向取负。换符能改变施力，晶体只记档位与转向。\n上面是预计值。实操八拍后收录并选用，才能在工坊刻录。";
    }

    private static void confirm(ServerPlayer p, Drafts pair) {
        Panel.open(p, "确认覆盖副稿", (player, ui) -> {
            Practice path = Practice.of(player);
            ui.add(Items.RED_DYE, "覆盖旧副稿", describe("将失去", pair.spare(), path)
                + "\n\n" + describe("改存为", pair.main(), path), x -> finish(x, Practice.of(x).copyDraft(pair)));
            ui.add(Items.PAPER, "保留两稿", "不做改动，回到对照页。", DraftDesk::open);
            fullPlate(ui, "将失去的副稿", pair.spare());
            fullPlate(ui, "改存的手稿", pair.main());
        });
    }

    private static void finish(ServerPlayer p, boolean changed) {
        if (changed) MagicMenu.editor(p);
        else {
            open(p);
            Magic.tell(p, "手稿或进度已变化，已保留原稿。请重新核对。");
        }
    }
}
