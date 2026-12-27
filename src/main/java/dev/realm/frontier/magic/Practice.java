package dev.realm.frontier.magic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Everything durable lives in the vanilla player's NeoForge death-persistent tag. */
final class Practice {
    static final int SLOTS = 6;
    static final int MAX = 8;
    static final int TRIAL = -1;
    static final String KEY = "realmfrontier_magic";
    private final CompoundTag data;

    static Practice of(ServerPlayer player) {
        CompoundTag root = child(player.getPersistentData(), Player.PERSISTED_NBT_TAG);
        return new Practice(child(root, KEY));
    }

    private static CompoundTag child(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_COMPOUND)) tag.put(key, new CompoundTag());
        return tag.getCompound(key);
    }

    Practice(CompoundTag data) { this.data = data; }

    static int threshold(int stage) { return 6 * stage * (stage + 1); }
    static int stage(int xp) {
        int stage = 0;
        while (stage < MAX && xp >= threshold(stage + 1)) stage++;
        return stage;
    }

    int xp(boolean mind) { return Math.clamp(data.getInt(mind ? "mind" : "body"), 0, threshold(MAX)); }
    int focus() { return stage(xp(true)); }
    int body() { return stage(xp(false)); }
    int capacity() { return Math.min(9, 3 + focus()); }
    int maxSide() { return 3 + 2 * (focus() / 2); }
    int capacity(Weave pattern) {
        return Math.min(pattern.cells().length(), capacity() + (Math.min(pattern.side(), maxSide()) - 3) * 3);
    }
    int range() { return 8 + focus(); }
    int maxEnergy() { return 160 + 32 * body(); }
    int energy() {
        return data.contains("energy") ? Math.clamp(data.getInt("energy"), 0, maxEnergy()) : maxEnergy();
    }
    void recover() {
        if (energy() < maxEnergy()) data.putInt("energy", Math.min(maxEnergy(), energy() + 2 + body() / 3));
    }
    boolean expend(int amount) {
        int reserve = energy();
        if (amount < 0 || reserve < amount) return false;
        data.putInt("energy", reserve - amount);
        return true;
    }
    boolean train(boolean mind, int points) {
        int before = xp(mind);
        int after = Math.clamp((long) before + points, before, threshold(MAX));
        if (after > before) data.putInt(mind ? "mind" : "body", after);
        return stage(after) != stage(before);
    }

    enum Art {
        STEP("step", "双腿 · 起跳"), STRIKE("strike", "双臂 · 近战"),
        WARD("ward", "躯干 · 受击"), BREATH("breath", "气海 · 调息");

        final String key, title;
        Art(String key, String title) {
            this.key = "art_" + key;
            this.title = title;
        }
    }

    // A binding points to a learned slot *and* its exact pattern. Replacing a slot cannot
    // silently change a movement or let a discarded technique count as learned.
    int bound(Art art) {
        CompoundTag entry = data.getCompound(art.key);
        int index = entry.getInt("slot");
        Weave pattern = slot(index);
        return viable(pattern) && pattern.encode().equals(entry.getString("pattern")) ? index : 0;
    }
    Weave form(Art art) { return slot(bound(art)); }
    boolean bind(Art art, Weave expected) {
        if (selected() <= 0 || !viable(expected) || !active().equals(expected)) return false;
        CompoundTag entry = new CompoundTag();
        entry.putInt("slot", selected());
        entry.putString("pattern", expected.encode());
        data.put(art.key, entry);
        return true;
    }
    void unbind(Art art) { data.remove(art.key); }
    boolean resting() { return data.getBoolean("sheathed"); }
    void toggleArts() { data.putBoolean("sheathed", !resting()); }

    static final int RESERVE = 24;
    private static String bank(boolean mind) { return mind ? "insight" : "vitality"; }
    int stored(boolean mind) {
        return Math.clamp(data.getInt(bank(mind)), 0, Math.min(RESERVE, threshold(MAX)-xp(mind)));
    }
    // A player must actually earn experience. Sleep and meditation only release prior work.
    void accumulate(boolean mind, int points) {
        if (resting() || points <= 0) return;
        Weave breathing = form(Art.BREATH);
        int available = stored(mind);
        int spare = Math.min(RESERVE-available, threshold(MAX)-xp(mind)-available);
        if (spare <= 0 || breathing.load() == 0) return;
        int add = Math.min(spare, Math.min(points, RESERVE) + (breathing.gain() >= 3 ? 1 : 0));
        if (expend(breathing.cost(false) * add)) data.putInt(bank(mind), available+add);
    }
    int digest(boolean mind, int limit) {
        int available = stored(mind), add = Math.clamp(limit, 0, available);
        if (add != 0) {
            train(mind, add);
            data.putInt(bank(mind), available-add);
        }
        return add;
    }

    Weave draft() { return Weave.decode(data.getString("draft")).orElse(Weave.START); }
    boolean firstGrip() {
        if (data.getBoolean("grip")) return false;
        data.putBoolean("grip", true);
        return true;
    }
    boolean hasGripped() { return data.getBoolean("grip"); }
    boolean heard(Tradition craft) { return (data.getInt("heard") & craft.bit) != 0; }
    boolean solved(Tradition craft) { return (data.getInt("solved") & craft.bit) != 0; }
    boolean hear(Tradition craft) {
        if (heard(craft)) return false;
        data.putInt("heard", data.getInt("heard") | craft.bit);
        return true;
    }
    boolean demonstrate(Tradition craft) {
        if (!heard(craft) || solved(craft) || motorRPM() == 0
                || !craft.accepts(active().displacement(focus(), body()))) return false;
        data.putInt("solved", data.getInt("solved") | craft.bit);
        train(true, 6);
        return true;
    }
    boolean knows(Weave pattern) {
        if (!viable(pattern)) return false;
        for (int i = 1; i <= SLOTS; i++) if (slot(i).equals(pattern)) return true;
        return false;
    }
    int progress() { return Math.clamp(data.getInt("progress"), 0, Weave.PRACTICE); }
    void edit(Weave next) {
        if (draft().equals(next)) return;
        data.putString("draft", next.encode());
        data.remove("progress");
        if (selected() == TRIAL) select(0);
    }

    /** The original draft stays in place. Only a deliberate copy creates the second sheet. */
    record Sheet(Weave weave, int beats) {}
    record Drafts(Sheet main, Sheet spare) {
        boolean canCopy() {
            return main.weave.load() > 0 && (spare == null || !main.weave.equals(spare.weave)
                || main.beats > spare.beats);
        }
        boolean canSwap() { return spare != null && !main.equals(spare); }
    }
    Drafts drafts() {
        var tag = data.getCompound("spare");
        int beats = tag.getInt("progress");
        Weave spare = Weave.decode(tag.getString("draft")).orElse(Weave.EMPTY);
        Sheet saved = spare.load() == 0 || !tag.contains("progress", Tag.TAG_INT)
            || beats < 0 || beats > Weave.PRACTICE ? null : new Sheet(spare, beats);
        return new Drafts(new Sheet(draft(), progress()), saved);
    }
    private void keep(Sheet sheet) {
        if (sheet.weave.load() == 0) {
            data.remove("spare");
            return;
        }
        var tag = new CompoundTag();
        tag.putString("draft", sheet.weave.encode());
        tag.putInt("progress", sheet.beats);
        data.put("spare", tag);
    }
    boolean copyDraft(Drafts shown) {
        Drafts live = drafts();
        if (!live.equals(shown) || !live.canCopy()) return false;
        keep(live.main);
        return true;
    }
    boolean swapDrafts(Drafts shown) {
        Drafts live = drafts();
        if (!live.equals(shown) || !live.canSwap()) return false;
        keep(live.main);
        edit(live.spare.weave);
        data.putInt("progress", live.spare.beats);
        return true;
    }

    int selected() { return Math.clamp(data.getInt("selected"), TRIAL, SLOTS); }
    Weave slot(int number) {
        if (number < 1 || number > SLOTS) return Weave.EMPTY;
        return Weave.decode(data.getString("slot" + number)).orElse(Weave.EMPTY);
    }
    String title(int number) {
        String name = cleanName(data.getString("name" + number));
        return name.isBlank() ? "术式 " + number : name;
    }
    static String cleanName(String text) {
        StringBuilder safe = new StringBuilder();
        text.codePoints().filter(c -> Character.isLetterOrDigit(c) || c == '·' || c == ' ')
            .limit(12).forEach(safe::appendCodePoint);
        return safe.toString().strip();
    }
    boolean rename(String requested) {
        String name = cleanName(requested);
        if (motorRPM() == 0 || name.isBlank()) return false;
        data.putString("name" + selected(), name);
        return true;
    }
    boolean viable(Weave weave) {
        return weave.side() <= maxSide() && weave.load() > 0 && weave.load() <= capacity(weave);
    }
    boolean select(int index) {
        if (index != 0 && !viable(index == TRIAL ? draft() : slot(index))) return false;
        data.putInt("selected", index);
        return true;
    }
    Weave active() {
        Weave weave = selected() == TRIAL ? draft() : slot(selected());
        return viable(weave) ? weave : Weave.EMPTY;
    }
    int motorRPM() {
        return selected() > 0 ? active().rpm() : 0;
    }
    boolean observe(Weave actual) {
        if (selected() != TRIAL || progress() >= Weave.PRACTICE || !draft().equals(actual) || !viable(actual)) {
            return false;
        }
        data.putInt("progress", progress() + 1);
        return progress() == Weave.PRACTICE;
    }
    boolean save(int index) {
        Weave draft = draft();
        if (index < 1 || index > SLOTS || !viable(draft) || progress() < Weave.PRACTICE) return false;
        if (!slot(index).equals(draft)) data.remove("name" + index);
        data.putString("slot" + index, draft.encode());
        return select(index);
    }
}
