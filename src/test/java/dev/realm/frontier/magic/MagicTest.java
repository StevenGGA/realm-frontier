package dev.realm.frontier.magic;

import dev.realm.frontier.magic.Weave.Glyph;
import dev.realm.frontier.magic.Weave.V;
import java.util.Random;
import net.minecraft.nbt.CompoundTag;

/** Offline invariants for the same solver, book decoder, progression and motor gate used in play. */
public final class MagicTest {
    private static int checks;

    public static void main(String[] args) {
        inputs();
        motion();
        ownership();
        pairedDrafts();
        firstImprint();
        relay();
        traditions();
        stress();
        System.out.println("MagicTest passed " + checks + " checks.");
    }

    private static void inputs() {
        for (String bad : new String[] { null, "", "+0.........", "+5.........", " 2.........",
                "+1.........x", "++.........", "+2........?", "-2........", "+3a..\n.....", "a".repeat(5000) }) {
            check(Weave.decode(bad).isEmpty(), "reject invalid book");
        }
        for (Glyph glyph : Glyph.values()) {
            for (int cell = 0; cell < 9; cell++) {
                Weave shape = Weave.EMPTY.with(cell, glyph);
                check(shape.glyph(cell) == glyph, "cell update");
                check(Weave.decode(shape.encode()).orElseThrow().equals(shape), "stable save");
                check(shape.load() == (glyph == Glyph.EMPTY ? 0 : 1), "occupied count");
            }
        }
        for (int gain = 1; gain <= 4; gain++) {
            for (boolean reversed : new boolean[] {false, true}) {
                Weave shape = new Weave("....f....", gain, reversed);
                check(shape.rpm() == (reversed ? -8 : 8) * gain, "all eight RPM outputs");
            }
        }
        check(Weave.EMPTY.rpm() == 0, "innate form cannot run a motor");
        check(Practice.cleanName("   云§⛳\r\n弦  ").equals("云弦"), "safe plain names");
        check(Practice.cleanName("一二三四五六七八九十甲乙丙").length() == 12, "name length");
    }

    private static void motion() {
        V origin = V.ZERO;
        V target = new V(3, -2, 4);
        V velocity = origin;
        V position = origin;
        V last = origin;
        for (int t = 0; t < 100; ++t) {
            last = Weave.EMPTY.force(target.sub(position), velocity, last, t, 0, 0);
            velocity = velocity.add(last);
            position = position.add(velocity);
            velocity = velocity.mul(0.98);
        }
        check(target.sub(position).length2() < 1e-8 && velocity.length2() < 1e-8, "damped novice grip settles");
        Weave left = Weave.EMPTY.with(3, Glyph.BEAM);
        Weave right = Weave.EMPTY.with(5, Glyph.BEAM);
        V a = left.force(origin, origin, origin, 0, 0, 0);
        V b = right.force(origin, origin, origin, 0, 0, 0);
        check(a.x() < 0 && b.x() > 0 && a.z() > 0 && b.z() > 0, "space matters");
        check(Math.abs(left.with(5, Glyph.BEAM).force(origin, origin, origin, 0, 0, 0).x()) < 1e-12, "mirror cancellation");
        Weave reversed = new Weave(left.cells(), 1, true);
        check(a.add(reversed.force(origin, origin, origin, 0, 0, 0)).length2() < 1e-10, "reverse force");
        Weave pulse = Weave.EMPTY.with(0, Glyph.PULSE);
        check(pulse.force(origin, origin, origin, 10, 0, 0).z() > 0 &&
            pulse.force(origin, origin, origin, 30, 0, 0).z() < 0, "pulse changes sign");
        check(Weave.EMPTY.with(4, Glyph.BRAKE).force(origin, a, origin, 0, 0, 0).z() < 0, "velocity feedback");
        check(Weave.EMPTY.with(4, Glyph.ECHO).force(origin, origin, a, 0, 0, 0).z() > 0, "one-tick memory");
        check(Weave.EMPTY.with(4, Glyph.SPIN).force(new V(1, 0, 0), origin, origin, 0, 0, 0).y() > 0,
            "off-axis spin");
    }

    private static void ownership() {
        CompoundTag data = new CompoundTag();
        Practice path = new Practice(data);
        check(path.capacity() == 3 && path.range() == 8 && path.energy() == 160, "new player");
        check(!path.expend(161) && !path.expend(-1) && path.energy() == 160, "no negative balance");
        check(path.expend(160) && !path.expend(1) && path.energy() == 0, "reserve drains");
        path.recover();
        check(path.energy() == 2, "regeneration");
        check(!path.select(1) && !path.select(Practice.TRIAL), "empty selection refused");
        Weave borrowed = Weave.decode("-4....f....").orElseThrow();
        path.edit(borrowed);
        check(path.motorRPM() == 0 && !path.save(1), "copy does not confer mastery");
        check(path.select(Practice.TRIAL), "try a viable draft");
        check(!path.observe(Weave.EMPTY) && path.progress() == 0, "wrong experiment");
        for (int i = 1; i <= Weave.PRACTICE; ++i) {
            check(path.observe(borrowed) == (i == Weave.PRACTICE), "notify once");
        }
        check(!path.observe(borrowed) && path.motorRPM() == 0, "trial cannot power a motor");
        check(!path.save(0) && !path.save(7) && path.save(2), "bound slots");
        check(path.selected() == 2 && path.motorRPM() == -32, "signed output only after saving");
        check(path.rename("风落") && path.title(2).equals("风落"), "user title");
        Practice loaded = new Practice(data.copy());
        check(loaded.active().equals(borrowed) && loaded.motorRPM() == -32, "save round-trip");
        loaded.edit(new Weave("fvpsaebds", 4, false));
        check(loaded.progress() == 0 && !loaded.select(Practice.TRIAL), "editing resets progress, respect capacity");
        check(loaded.motorRPM() == -32, "editing retains learned slot");
        check(loaded.train(true, 12) && loaded.focus() == 1 && loaded.body() == 0, "independent mind");
        check(loaded.train(false, 12) && loaded.body() == 1 && loaded.maxEnergy() == 192, "independent body");
        loaded.train(true, Integer.MAX_VALUE);
        check(loaded.focus() == Practice.MAX && loaded.capacity() == 9, "bounded training");
        check(loaded.select(Practice.TRIAL) && loaded.motorRPM() == 0, "larger draft unlocked");
        loaded.edit(Weave.EMPTY);
        check(loaded.selected() == 0 && loaded.motorRPM() == 0, "changing trial falls back to innate");
        check(loaded.select(2) && loaded.motorRPM() == -32, "saved slot survives experiments");
        data.putString("slot2", "not a weave");
        check(path.motorRPM() == 0, "bad saved data fails closed");
    }

    private static void pairedDrafts() {
        var data = new CompoundTag();
        var path = new Practice(data);
        check(!path.copyDraft(path.drafts()) && !path.swapDrafts(path.drafts()), "empty desk");
        Weave left = Weave.START.with(3, Glyph.BEAM);
        Weave right = Weave.START.with(5, Glyph.BEAM);
        Weave reverse = new Weave(right.cells(), 3, true);
        path.edit(left);
        check(path.select(Practice.TRIAL), "existing trial");
        for (int beat = 0; beat < 3; beat++) path.observe(left);
        var legacy = data.copy();
        var first = path.drafts();
        check(first.spare() == null && data.equals(legacy), "opening does not rewrite older saves");
        check(path.copyDraft(first) && !path.copyDraft(first) && !path.drafts().canSwap(), "copy once");
        check(path.progress() == 3 && path.selected() == Practice.TRIAL, "copy leaves trial live");
        check(!path.save(1) && path.motorRPM() == 0 && !path.knows(left), "backup is not mastery");
        path.edit(reverse);
        check(path.progress() == 0 && path.select(Practice.TRIAL), "new layout starts from zero");
        var stale = path.drafts();
        path.observe(reverse);
        check(!path.copyDraft(stale) && !path.swapDrafts(stale), "changed progress invalidates confirmation");
        check(path.progress() == 1 && path.drafts().spare().beats() == 3, "stale clicks preserve both");
        var loaded = new Practice(data.copy());
        check(loaded.swapDrafts(loaded.drafts()) && loaded.draft().equals(left)
            && loaded.progress() == 3 && loaded.selected() == 0, "resume three beats after reload");
        check(loaded.drafts().spare().weave().equals(reverse) && loaded.drafts().spare().beats() == 1,
            "preserve polarity, gain and separate beats");
        check(loaded.select(Practice.TRIAL) && !loaded.observe(reverse) && loaded.progress() == 3,
            "the other draft cannot earn credit");
        for (int beat = 3; beat < Weave.PRACTICE; beat++) loaded.observe(left);
        check(loaded.save(1) && loaded.rename("左矢") && loaded.motorRPM() == 16, "complete first draft");
        check(loaded.swapDrafts(loaded.drafts()) && loaded.progress() == 1 && !loaded.save(2),
            "eight beats do not transfer");
        check(loaded.motorRPM() == 16 && loaded.title(1).equals("左矢") && !loaded.knows(reverse),
            "swapping does not retune the workshop or teach the spare");
        loaded.edit(Weave.START);
        check(loaded.swapDrafts(loaded.drafts()) && loaded.progress() == Weave.PRACTICE
            && loaded.drafts().spare() == null, "recover a completed layout into the blank editor");

        path.edit(new Weave("ffff.....", 1, false));
        check(path.copyDraft(path.drafts()), "retain over-capacity ideas");
        path.edit(right);
        check(path.swapDrafts(path.drafts()) && !path.select(Practice.TRIAL) && !path.save(1),
            "stored layout still requires capacity");
        data.getCompound("spare").putInt("progress", Weave.PRACTICE + 1);
        check(!path.swapDrafts(path.drafts()) && path.draft().load() == 4, "invalid progress rejected");
        data.getCompound("spare").putInt("progress", Weave.PRACTICE);
        data.getCompound("spare").putString("draft", "invalid");
        check(path.drafts().spare() == null && path.progress() == 0, "invalid spare cannot confer progress");
        check(left.displacement(0, 0).x() < 0 && right.displacement(0, 0).x() > 0
            && DraftDesk.drive(left, right).contains("转速相同"), "different motion at the same RPM");
        String explanation = DraftDesk.drive(left, reverse);
        check(explanation.contains("16 RPM") && explanation.contains("-24 RPM")
            && explanation.contains("档位和方向都不同"), "signed speed explanation");
        check(path.xp(true) == 0 && path.xp(false) == 0 && path.energy() == path.maxEnergy(),
            "draft operations do not train or charge");
    }

    private static void firstImprint() {
        Practice starter = new Practice(new CompoundTag());
        check(!starter.hasGripped() && starter.firstGrip() && !starter.firstGrip(), "one-time instruction");
        Weave shape = starter.draft().with(5, Glyph.BEAM);
        starter.edit(shape);
        check(starter.select(Practice.TRIAL), "novice can try a single glyph");
        check(shape.displacement(0, 0).x() > 0 && starter.progress() == 0, "preview earns no credit");
        V velocity = V.ZERO;
        V previous = V.ZERO;
        for (int tick = 0; tick < Weave.PRACTICE; tick++) {
            previous = shape.force(V.ZERO, velocity, previous, tick, starter.focus(), starter.body());
            velocity = velocity.add(previous).limit(1.55).mul(0.98);
            check(previous.length2() > 1e-8 && starter.expend(shape.cost(false)), "novice can afford eight impulses");
            starter.observe(shape);
        }
        check(starter.save(1) && starter.motorRPM() == 16, "default can power the press");
        Practice apprentice = new Practice(new CompoundTag());
        apprentice.edit(Weave.decode(starter.active().encode()).orElseThrow());
        check(!apprentice.save(1) && apprentice.motorRPM() == 0, "book passes knowledge without mastery");
        check(starter.knows(shape) && !apprentice.knows(shape), "only learned books can arm a frame");
        Lesson offer = new Lesson(shape, "自创", 800);
        check(offer.current(800, shape) && offer.current(1999, shape), "teaching open for sixty seconds");
        check(!offer.current(2000, shape) && !offer.current(799, shape), "expired or stale lesson");
        check(!offer.current(801, Weave.EMPTY), "switching away ends the offer");
    }

    private static void relay() {
        var gate = new Relay.Edge();
        check(!gate.sample(true, 100) && !gate.sample(true, 101), "loading high does not fabricate edges");
        check(!gate.sample(false, 102) && gate.sample(true, 103), "real rising edge");
        check(!gate.sample(false, 104) && !gate.sample(true, 105), "debounce");
        check(!gate.sample(true, 130), "holding power never repeats");
        check(!gate.sample(false, 131) && gate.sample(true, 132), "second intentional pulse");
        var budget = new Relay.Budget();
        for (int i = 0; i < 16; i++) check(budget.take(20), "pulse allowed");
        check(!budget.take(20) && budget.take(21), "per-tick ceiling");
        Weave forward = Weave.START.with(4, Glyph.BEAM);
        V kick = Relay.impulse(forward, V.ZERO, 0, 0);
        check(kick.z() > 0.5 && Math.abs(kick.x()) < 1e-8, "short forward kick");
        check(Relay.impulse(new Weave(forward.cells(), 2, true), V.ZERO, 0, 0).z() < 0, "polarity");
        check(Relay.impulse(Weave.START.with(3, Glyph.BEAM), V.ZERO, 0, 0).x() < 0, "steering");
        check(Relay.impulse(Weave.EMPTY, kick, 8, 8).equals(V.ZERO), "no field without a glyph");
    }

    private static void traditions() {
        Practice empty=new Practice(new CompoundTag());
        empty.edit(Weave.EMPTY);
        check(!empty.select(Practice.TRIAL)&&!empty.save(1),"unscripted control cannot be submitted as an invention");
        // Search for player solutions by motion alone. No layout is part of the challenge definition.
        var solved = java.util.EnumSet.noneOf(Tradition.class);
        for (int index = 0; index < 9; index++) {
            for (Glyph glyph : Glyph.values()) {
                for (boolean reverse : new boolean[] {false, true}) {
                    Weave design = new Weave(".........", 1, reverse).with(index, glyph);
                    for (Glyph other : Glyph.values()) {
                        Weave shape = design.with((index + 1) % 9, other);
                        // Empty layouts invoke free-hand telekinesis, not a recordable spell.
                        if(shape.load()==0)continue;
                        V shift = shape.displacement(0, 0);
                        for (Tradition craft : Tradition.values()) {
                            if (!solved.contains(craft) && craft.accepts(shift)) {
                                Practice path = new Practice(new CompoundTag());
                                path.edit(shape);
                                check(path.select(Practice.TRIAL), "challenge draft");
                                for (int t = 0; t < Weave.PRACTICE; ++t) path.observe(shape);
                                check(path.save(1) && !path.demonstrate(craft), "town visit required");
                                check(path.hear(craft) && !path.hear(craft), "no duplicate inspiration");
                                check(path.demonstrate(craft) && path.xp(true) == 6, "one demonstration");
                                check(!path.demonstrate(craft) && path.xp(true) == 6, "no repeated rewards");
                                solved.add(craft);
                            }
                        }
                    }
                }
            }
        }
        check(solved.size() == Tradition.values().length, "every destination has an attainable objective");
    }

    private static void stress() {
        var random = new Random(17);
        Glyph[] glyphs = Glyph.values();
        for (int i = 0; i < 2500; ++i) {
            Weave draft = new Weave(".........", random.nextInt(1, 5), random.nextBoolean());
            for (int j = 0; j < 9; ++j) draft = draft.with(j, glyphs[random.nextInt(glyphs.length)]);
            V sample = new V(random.nextGaussian() * 8, random.nextGaussian() * 8, random.nextGaussian() * 8);
            V result = draft.force(sample, sample, sample.mul(0.2), i, i % 9, i % 9);
            check(Double.isFinite(result.length2()) && result.length2() < 0.53, "bounded feedback");
            check(draft.cost(true) >= 2 && draft.cost(true) <= 5, "bounded cost");
            V kick = Relay.impulse(draft, sample, i % 9, i % 9);
            check(kick.length2() <= 0.292 && Math.abs(kick.y()) <= 0.22, "bounded logistics");
        }
    }

    private static void check(boolean value, String failure) {
        checks++;
        if (!value) throw new AssertionError(failure);
    }
}
