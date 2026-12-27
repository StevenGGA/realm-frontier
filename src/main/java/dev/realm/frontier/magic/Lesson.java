package dev.realm.frontier.magic;

import dev.realm.frontier.Panel;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.entity.EntityTypeTest;

/** Opt-in teaching: only an explicitly offered, learned design is visible, never the rest of the spellbook. */
record Lesson(Weave pattern, String title, int started) {
    static final int DURATION = 1200;

    boolean current(int tick, Weave selected) {
        int elapsed = tick - started;
        return elapsed >= 0 && elapsed < DURATION && pattern.load() != 0 && pattern.equals(selected);
    }

    private static Lesson offered(ServerPlayer mentor) {
        Magic.Session session = Magic.session(mentor);
        if (session.lesson == null) return null;
        var path = Practice.of(mentor);
        if (path.motorRPM() == 0 || !session.lesson.current(mentor.tickCount, path.active())) session.lesson = null;
        return session.lesson;
    }

    private static boolean nearby(ServerPlayer student, ServerPlayer mentor) {
        return student != mentor && student.level() == mentor.level() && mentor.isAlive()
            && !mentor.isFakePlayer() && !mentor.isSpectator() && mentor.distanceToSqr(student) <= 64
            && !student.isInvisibleTo(mentor) && !mentor.isInvisibleTo(student)
            && Channel.loaded(student.serverLevel(), student.getEyePosition(), mentor.getEyePosition())
            && student.hasLineOfSight(mentor);
    }

    private boolean valid(ServerPlayer student, UUID teacher) {
        return student.serverLevel().getPlayerByUUID(teacher) instanceof ServerPlayer mentor
            && nearby(student, mentor) && offered(mentor) == this;
    }

    static void open(ServerPlayer p) {
        Panel.open(p, "近旁授课 · 八格以内", (player, ui) -> {
            Practice path = Practice.of(player);
            Lesson live = offered(player);
            if (live != null) {
                int seconds = (DURATION - (player.tickCount - live.started) + 19) / 20;
                ui.add(Items.RED_DYE, "结束示范 · " + seconds + " 秒", "关闭当前公开的「" + live.title + "」。已经抄走的手稿仍由学徒保存。",
                    x -> Magic.session(x).lesson = null);
            } else if (path.motorRPM() != 0) {
                ui.add(Items.LECTERN, "示范「" + path.title(path.selected()) + "」",
                    "开放当前术式一分钟。身边可见的其他玩家都可抄录这份布局。期间可关掉手册实际施法。其余作品不公开。",
                    x -> {
                        Practice book = Practice.of(x);
                        if (book.motorRPM() != 0) Magic.session(x).lesson = new Lesson(book.active(), book.title(book.selected()), x.tickCount);
                    });
            } else {
                ui.info(Items.BOOKSHELF, "讲师准备", "在术库选用一份已收录的作品，回到此处点示范。学徒不需要先有术式。");
            }
            ui.add(Items.SPYGLASS, "查找附近讲师", "请讲师主动点示范。学徒可在此刷新，选择下方的作品预览，确认后抄到手稿。",
                Lesson::open);
            var teachers = new ArrayList<ServerPlayer>(6);
            player.serverLevel().getEntities(EntityTypeTest.forClass(ServerPlayer.class), player.getBoundingBox().inflate(8),
                other -> offered(other) != null && nearby(player, other), teachers, 6);
            for (ServerPlayer other : teachers) {
                Lesson offer = offered(other);
                if (offer == null) continue;
                UUID id = other.getUUID();
                ui.add(Items.BOOK, other.getGameProfile().getName() + " · " + offer.title, MagicMenu.detail(offer.pattern),
                    x -> offer.inspect(x, id));
            }
            if (teachers.isEmpty()) ui.info(Items.PAPER, "暂无公开示范", "靠近讲师并保持视线畅通。远行时也可以请对方把作品写成术谱。");
        });
    }

    private void inspect(ServerPlayer student, UUID teacher) {
        if (!valid(student, teacher)) {
            open(student);
            return;
        }
        Panel.open(student, "观摩 · " + title, (player, ui) -> {
            ui.add(Items.FEATHER, "确认替换手稿", MagicMenu.detail(pattern)
                + "\n将替换原手稿。修为与掌握进度无法抄录。请自行试演，掌握后再收录。",
                x -> {
                    if (!valid(x, teacher)) {
                        open(x);
                        return;
                    }
                    Practice.of(x).edit(pattern);
                    MagicMenu.editor(x);
                });
            ui.add(Items.PAPER, "保留手稿", "返回近旁授课。", Lesson::open);
        });
    }
}
