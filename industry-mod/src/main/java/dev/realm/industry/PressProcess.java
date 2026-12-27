package dev.realm.industry;

import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Stable storage IDs; menu indices are explicit and never inferred from enum ordinals. */
public enum PressProcess {
    IRON_BLANK("realmindustry:iron_blank", 0, () -> Items.IRON_INGOT, () -> RealmIndustry.STAMPED_BLANK.get()),
    BLADE_BLANK("realmindustry:blade_blank", 1, () -> RealmIndustry.STAMPED_BLANK.get(), () -> RealmIndustry.BLADE_BLANK.get());

    private final String id;
    private final int menuIndex;
    private final Supplier<Item> input;
    private final Supplier<Item> output;

    PressProcess(String id, int menuIndex, Supplier<Item> input, Supplier<Item> output) {
        this.id = id; this.menuIndex = menuIndex; this.input = input; this.output = output;
    }
    public String id() { return id; }
    public int menuIndex() { return menuIndex; }
    public Item input() { return input.get(); }
    public Item output() { return output.get(); }
    public int cycleTicks() { return 100; }
    public Component label() { return Component.translatable("process.realmindustry." + id.substring(id.indexOf(':') + 1)); }
    public static PressProcess fromId(String id) {
        for (PressProcess process : values()) if (process.id.equals(id)) return process;
        return null;
    }
    public static PressProcess fromMenuIndex(int index) {
        for (PressProcess process : values()) if (process.menuIndex == index) return process;
        return null;
    }
}
