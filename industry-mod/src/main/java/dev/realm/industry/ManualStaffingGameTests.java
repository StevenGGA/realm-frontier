package dev.realm.industry;

import com.minecolonies.api.colony.IColonyManager;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RealmIndustry.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ManualStaffingGameTests {
    private static final int START = 0, NPC = 1, PAUSE = 2, TAKE = 3, DEPOSIT = 4, RETURN = 5;

    @GameTest(template = "empty", batch = "manual_safety", timeoutTicks = 1600)
    public static void survivalManualAttendanceAndInventorySafety(GameTestHelper helper) {
        if (restartPhase()) { helper.succeed(); return; }
        Fixture f = fixture(helper, 512);
        helper.assertTrue(IColonyManager.getInstance().getColonyByPosFromWorld(helper.getLevel(), f.absolute) == null,
            "Survival ownership test must be outside a colony");
        ServerPlayer owner = IndustryTestPlayers.survival(helper, f.absolute.east(2), "manual-owner");
        StampingPressBlockEntity press = placePress(helper, f, owner);
        helper.assertTrue(owner.getUUID().equals(press.ownerId()), "Real survival BlockItem placement did not establish ownership");
        power(helper, f);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 6));
        PressMenu first = open(helper, press, owner);
        helper.assertTrue(first.clickMenuButton(owner, DEPOSIT) && press.inputCount() == 6,
            "Non-OP survival owner could not deposit inventory iron");
        ServerPlayer visitor = IndustryTestPlayers.survival(helper, f.absolute.east(2).south(), "manual-visitor");
        helper.startSequence().thenIdle(130).thenExecute(() -> {
            helper.assertTrue(Math.abs(press.getSpeed()) >= 16 && press.inputCount() == 6 && press.outputCount() == 0,
                "Open menu without explicit attendance produced output");
            helper.assertTrue(first.clickMenuButton(owner, START), "Actual press menu could not begin manual attendance");
            helper.assertTrue(owner.getUUID().equals(press.manualOperatorId()), "Manual lease did not identify its real player");
        }).thenIdle(140).thenExecute(() -> {
            helper.assertTrue(press.inputCount() == 5 && press.outputCount() == 1, "Manual operator did not finish exactly one cycle");
            visitor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            helper.assertTrue(!visitor.gameMode.destroyBlock(f.absolute), "Unauthorized survival visitor broke the owned press");
            var originalState = helper.getLevel().getBlockState(f.absolute);
            visitor.setItemInHand(InteractionHand.MAIN_HAND, com.simibubi.create.AllItems.WRENCH.asStack());
            UseOnContext wrench = new UseOnContext(visitor, InteractionHand.MAIN_HAND,
                new BlockHitResult(f.absolute.getCenter(), Direction.EAST, f.absolute, false));
            helper.assertTrue(RealmIndustry.STAMPING_PRESS.get().onWrenched(originalState, wrench) == InteractionResult.FAIL
                && RealmIndustry.STAMPING_PRESS.get().onSneakWrenched(originalState, wrench) == InteractionResult.FAIL,
                "Unauthorized visitor rotated or dismantled the press with Create wrench");
            helper.assertTrue(helper.getLevel().getBlockEntity(f.absolute) == press
                && helper.getLevel().getBlockState(f.absolute).equals(originalState), "Denied mining/wrench mutated the press");
            visitor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 7));
            press.insertIron(visitor, InteractionHand.MAIN_HAND);
            press.interact(visitor);
            helper.assertTrue(!(visitor.containerMenu instanceof PressMenu), "Unauthorized visitor opened inventory controls");
            PressMenu forged = new PressMenu(100, visitor.getInventory(), press);
            visitor.containerMenu = forged;
            for (int action : new int[]{START, NPC, PAUSE, TAKE, DEPOSIT, RETURN})
                helper.assertTrue(!forged.clickMenuButton(visitor, action), "Unauthorized forged menu action accepted: " + action);
            helper.assertTrue(press.inputCount() == 5 && press.outputCount() == 1 && !press.isPaused()
                && owner.getUUID().equals(press.manualOperatorId()), "Visitor mutated owner inventory or manual mode");
            visitor.closeContainer();
            for (int slot = 0; slot < 36; slot++) owner.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            helper.assertTrue(first.clickMenuButton(owner, TAKE) && press.outputCount() == 1,
                "Full player inventory lost or extracted unavailable output");
            owner.getInventory().setItem(0, ItemStack.EMPTY);
            helper.assertTrue(first.clickMenuButton(owner, TAKE) && press.outputCount() == 0
                && owner.getInventory().getItem(0).is(RealmIndustry.STAMPED_BLANK.get())
                && owner.getInventory().getItem(0).getCount() == 1, "Taking output did not transfer exactly once");
            owner.closeContainer();
        }).thenIdle(130).thenExecute(() -> {
            noProduction(helper, press, 5, 0, "closed menu");
            PressMenu menu = open(helper, press, owner);
            helper.assertTrue(menu.clickMenuButton(owner, START), "Attendance could not restart after close");
            owner.setPos(f.absolute.getX() + 5.5, f.absolute.getY(), f.absolute.getZ() + .5);
        }).thenIdle(130).thenExecute(() -> {
            noProduction(helper, press, 5, 0, "operator away");
            owner.setPos(f.absolute.getX() + 2.5, f.absolute.getY(), f.absolute.getZ() + .5);
            PressMenu menu = open(helper, press, owner);
            helper.assertTrue(menu.clickMenuButton(owner, START), "Attendance could not restart after return");
            helper.setBlock(f.relative.east(), Blocks.STONE);
            helper.setBlock(f.relative.east().above(), Blocks.STONE);
        }).thenIdle(130).thenExecute(() -> {
            noProduction(helper, press, 5, 0, "blocked line of sight");
            helper.setBlock(f.relative.east(), Blocks.AIR);
            helper.setBlock(f.relative.east().above(), Blocks.AIR);
            PressMenu menu = open(helper, press, owner);
            helper.assertTrue(menu.clickMenuButton(owner, START), "Attendance could not restart after clear sight");
            // Log out without first closing the menu: registry/connection liveness must invalidate the lease.
            IndustryTestPlayers.logout(owner);
        }).thenIdle(130).thenExecute(() -> {
            noProduction(helper, press, 5, 0, "logged out operator");
            helper.assertTrue(press.manualOperatorId() == null, "Logout left manual reservation active");
            IndustryTestPlayers.logout(visitor);
            cleanup(helper, f);
            RealmIndustry.LOGGER.info("MANUAL_SAFETY_TEST PASSED survival placement, permissions, explicit attendance, full inventory, close/distance/LOS/logout gates");
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "manual_reload", timeoutTicks = 800)
    public static void reloadedPressRequiresFreshManualMenu(GameTestHelper helper) {
        if (restartPhase()) { helper.succeed(); return; }
        Fixture f = fixture(helper, 768);
        ServerPlayer owner = IndustryTestPlayers.survival(helper, f.absolute.east(2), "reload-operator");
        StampingPressBlockEntity original = placePress(helper, f, owner);
        power(helper, f);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 2));
        PressMenu oldMenu = open(helper, original, owner);
        helper.assertTrue(oldMenu.clickMenuButton(owner, DEPOSIT), "Deposit failed");
        helper.assertTrue(oldMenu.clickMenuButton(owner, START), "Start failed");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(original.progress() >= 20 && original.outputCount() == 0,
            "Waiting for partial manual work under real power"))
            .thenExecute(() -> {
                CompoundTag saved = original.saveWithFullMetadata(helper.getLevel().registryAccess());
                BlockEntity loaded = BlockEntity.loadStatic(f.absolute, original.getBlockState(), saved, helper.getLevel().registryAccess());
                helper.assertTrue(loaded instanceof StampingPressBlockEntity, "Press reload failed");
                helper.getLevel().removeBlockEntity(f.absolute);
                helper.getLevel().setBlockEntity(loaded);
                helper.assertTrue(!oldMenu.stillValid(owner) && !oldMenu.clickMenuButton(owner, START),
                    "Stale menu accepted a replaced block entity");
            }).thenIdle(130).thenExecute(() -> {
                StampingPressBlockEntity loaded = (StampingPressBlockEntity) helper.getLevel().getBlockEntity(f.absolute);
                noProduction(helper, loaded, 2, 0, "reloaded unattended press");
                helper.assertTrue(owner.getUUID().equals(loaded.ownerId()) && loaded.isManualMode()
                    && loaded.manualOperatorId() == null, "Reload did not preserve ownership/mode or retained transient operator");
                PressMenu current = open(helper, loaded, owner);
                helper.assertTrue(current.clickMenuButton(owner, START), "Fresh manual menu could not resume");
            }).thenIdle(250).thenExecute(() -> {
                StampingPressBlockEntity loaded = (StampingPressBlockEntity) helper.getLevel().getBlockEntity(f.absolute);
                helper.assertTrue(loaded.inputCount() == 0 && loaded.outputCount() == 2, "Reload/manual restart duplicated or lost output");
                owner.closeContainer();
                IndustryTestPlayers.logout(owner);
                cleanup(helper, f);
                RealmIndustry.LOGGER.info("MANUAL_RELOAD_TEST PASSED owner/mode persist, lease transient, stale menu rejected, exactly two outputs");
            }).thenSucceed();
    }

    static boolean restartPhase() { return !System.getProperty("realmindustry.restartPhase", "").isEmpty(); }

    static Fixture fixture(GameTestHelper helper, int offset) {
        helper.setDayTime(6000);
        helper.getLevel().setWeatherParameters(10000, 0, false, false);
        BlockPos relative = new BlockPos(offset + 3, 2, offset + 3);
        BlockPos absolute = helper.absolutePos(relative);
        int chunkX = absolute.getX() >> 4, chunkZ = absolute.getZ() >> 4;
        for (int x = chunkX - 1; x <= chunkX + 1; x++) for (int z = chunkZ - 1; z <= chunkZ + 1; z++) {
            helper.getLevel().setChunkForced(x, z, true);
            helper.getLevel().getChunk(x, z);
        }
        for (int x = offset; x < offset + 16; x++) for (int z = offset; z < offset + 16; z++)
            helper.setBlock(new BlockPos(x, 1, z), Blocks.SMOOTH_STONE);
        return new Fixture(relative, absolute);
    }

    static StampingPressBlockEntity placePress(GameTestHelper helper, Fixture f, ServerPlayer owner) {
        placeItem(helper, f.relative, owner, new ItemStack(RealmIndustry.STAMPING_PRESS_ITEM.get()));
        helper.assertTrue(helper.getLevel().getBlockEntity(f.absolute) instanceof StampingPressBlockEntity, "Survival press placement failed");
        return (StampingPressBlockEntity) helper.getLevel().getBlockEntity(f.absolute);
    }

    static void placeItem(GameTestHelper helper, BlockPos relative, ServerPlayer player, ItemStack item) {
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        BlockPos floor = helper.absolutePos(relative.below());
        var result = item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(floor).add(0, .5, 0), Direction.UP, floor, false)));
        helper.assertTrue(result.consumesAction(), "Survival BlockItem.useOn rejected placement at " + relative);
    }

    static void power(GameTestHelper helper, Fixture f) {
        Direction facing = helper.getLevel().getBlockState(f.absolute).getValue(HorizontalKineticBlock.HORIZONTAL_FACING);
        helper.setBlock(f.relative.relative(facing.getOpposite()), AllBlocks.CREATIVE_MOTOR.getDefaultState()
            .setValue(CreativeMotorBlock.FACING, facing));
    }

    static PressMenu open(GameTestHelper helper, StampingPressBlockEntity press, ServerPlayer player) {
        player.closeContainer();
        player.setShiftKeyDown(false);
        press.interact(player);
        helper.assertTrue(player.containerMenu instanceof PressMenu, "Actual interaction did not open PressMenu");
        return (PressMenu) player.containerMenu;
    }

    static void noProduction(GameTestHelper helper, StampingPressBlockEntity press, int iron, int blanks, String reason) {
        helper.assertTrue(press.inputCount() == iron && press.outputCount() == blanks && press.progress() == 0,
            "Unexpected production/progress with " + reason + ": " + press.summary().getString());
    }

    static void cleanup(GameTestHelper helper, Fixture f) {
        helper.getLevel().destroyBlock(f.absolute, false);
        int chunkX = f.absolute.getX() >> 4, chunkZ = f.absolute.getZ() >> 4;
        for (int x = chunkX - 1; x <= chunkX + 1; x++) for (int z = chunkZ - 1; z <= chunkZ + 1; z++)
            helper.getLevel().setChunkForced(x, z, false);
    }

    record Fixture(BlockPos relative, BlockPos absolute) {}
}
