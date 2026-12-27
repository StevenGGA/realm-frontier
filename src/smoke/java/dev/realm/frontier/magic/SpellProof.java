package dev.realm.frontier.magic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/** Fresh-world smoke fixture. The client trail owns slot one; this probe uses the last slot. */
public final class SpellProof {
    private static final int SLOT = Practice.SLOTS;

    private SpellProof() {}

    public static void check(ServerPlayer p, BlockPos centre, boolean reload) {
        Weave shape = Weave.START.with(4, Weave.Glyph.BEAM).with(5, Weave.Glyph.BRAKE);
        if (reload) {
            // Fail before Practice.of can create a missing player compound.
            require(p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .contains("realmfrontier_magic", Tag.TAG_COMPOUND), "missing magic tag after reload");
        } else {
            Practice path = Practice.of(p);
            require(path.slot(SLOT).load() == 0 || path.slot(SLOT).equals(shape), "fixture slot occupied");
            path.edit(Weave.START);
            path.edit(shape);
            require(path.select(Practice.TRIAL) && Magic.motorRPM(p) == 0, "unlearned motor output");
            Weave.V velocity = Weave.V.ZERO;
            Weave.V previous = Weave.V.ZERO;
            for (int tick = 0; tick < Weave.PRACTICE; tick++) {
                previous = shape.force(Weave.V.ZERO, velocity, previous, tick, path.focus(), path.body());
                require(previous.length2() > 1e-8, "zero simulated impulse");
                velocity = velocity.add(previous).mul(0.98);
                require(path.observe(shape) == (tick + 1 == Weave.PRACTICE), "unexpected practice threshold");
            }
            require(path.save(SLOT) && path.select(SLOT), "cannot store or select fixture");
            bookRoundTrip(p, path.active());
        }
        Practice current = Practice.of(p);
        require(current.selected() == SLOT && current.active().equals(shape), "selection or layout lost");
        require(Magic.motorRPM(p) == 16, "expected +16 RPM");
        System.out.println("REALM_PROOF SPELL " + (reload ? "reloaded" : "service fixture and component book")
            + " slot=" + SLOT + " rpm=16");
    }

    private static void bookRoundTrip(ServerPlayer p, Weave shape) {
        // A real component stack, kept in memory only. No inventory changes or world entities.
        CompoundTag tag = new CompoundTag();
        tag.putString(MagicMenu.BOOK, shape.encode());
        ItemStack book = new ItemStack(Items.BOOK);
        book.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        ItemStack restored = ItemStack.parse(p.registryAccess(), book.save(p.registryAccess())).orElseThrow();
        CustomData data = restored.get(DataComponents.CUSTOM_DATA);
        require(restored.is(Items.BOOK) && data != null, "book component lost");
        Practice pupil = new Practice(new CompoundTag());
        pupil.edit(Weave.decode(data.copyTag().getString(MagicMenu.BOOK)).orElseThrow());
        require(pupil.draft().equals(shape) && pupil.select(Practice.TRIAL), "cannot copy book layout");
        require(!pupil.save(1) && pupil.motorRPM() == 0, "book bypassed practice");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("SPELL " + message);
    }
}
