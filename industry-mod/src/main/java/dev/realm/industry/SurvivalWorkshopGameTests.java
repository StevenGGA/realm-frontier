package dev.realm.industry;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import dev.realm.industry.colony.ColonyRegistry;
import dev.realm.industry.colony.OperatorHutMenu;
import dev.realm.industry.colony.OperatorWorkshop;
import dev.realm.industry.colony.PressOperatorJob;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(RealmIndustry.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SurvivalWorkshopGameTests {
    @GameTest(template = "empty", batch = "survival_workshop", timeoutTicks = 2400)
    public static void survivalHutMenuAndExclusiveManualNpcHandoff(GameTestHelper helper) {
        if (ManualStaffingGameTests.restartPhase()) { helper.succeed(); return; }
        var f = ManualStaffingGameTests.fixture(helper, 1024);
        ServerPlayer owner = IndustryTestPlayers.survival(helper, f.absolute().east(2), "workshop-owner");
        StampingPressBlockEntity press = ManualStaffingGameTests.placePress(helper, f, owner);
        ManualStaffingGameTests.power(helper, f);
        BlockPos hutRelative = f.relative().east(5);
        BlockPos hutAbsolute = helper.absolutePos(hutRelative);
        IColony colony = IColonyManager.getInstance().createColony(helper.getLevel(), hutAbsolute, owner,
            "Survival staffing integration", "Medieval Oak");
        helper.assertTrue(colony != null, "Actual colony initialization failed");
        ServerPlayer officer = IndustryTestPlayers.survival(helper, f.absolute().east(2).south(), "workshop-officer");
        colony.getPermissions().addPlayer(officer.getGameProfile(), colony.getPermissions().getRankOfficer());
        helper.assertTrue(colony.getPermissions().hasPermission(officer, Action.MANAGE_HUTS)
            && !officer.hasPermissions(2), "Second operator must be an authorized non-OP colony officer");
        ItemStack wood = new ItemStack(Items.OAK_PLANKS), cobble = new ItemStack(Items.COBBLESTONE);
        CraftingInput crafting = CraftingInput.of(3, 3, List.of(wood.copy(), wood.copy(), wood.copy(),
            cobble.copy(), new ItemStack(Items.IRON_INGOT), cobble.copy(), cobble.copy(), cobble.copy(), cobble.copy()));
        var recipe = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, crafting, helper.getLevel());
        helper.assertTrue(recipe.isPresent(), "Survival hut recipe is not loaded or does not match ordinary materials");
        ItemStack hutItem = recipe.orElseThrow().value().assemble(crafting, helper.getLevel().registryAccess());
        helper.assertTrue(hutItem.is(ColonyRegistry.WORKSHOP_ITEM.get()) && hutItem.getCount() == 1,
            "Survival recipe did not yield exactly one workshop hut");
        ManualStaffingGameTests.placeItem(helper, hutRelative, owner, hutItem);
        ICitizenData citizen = colony.getCitizenManager().createAndRegisterCivilianData();
        colony.getCitizenManager().spawnOrCreateCitizen(citizen, helper.getLevel(), helper.absolutePos(f.relative().offset(8, 0, 8)));
        helper.assertTrue(citizen.getEntity().isPresent() && citizen.getJob() == null,
            "Expected a genuine loaded unemployed MineColonies adult");
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.useBlock(hutRelative, owner);
        helper.assertTrue(owner.containerMenu instanceof OperatorHutMenu, "Ordinary survival interaction did not open hut controls");
        OperatorHutMenu hut = (OperatorHutMenu) owner.containerMenu;
        helper.assertTrue(hut.clickMenuButton(owner, OperatorHutMenu.REGISTER) && hut.isBuilt(),
            "Non-OP colony owner could not register crafted hut");
        helper.assertTrue(hut.selectedCitizenId() == citizen.getId() && hut.selectedPressPos().equals(f.absolute()),
            "Hut UI selection is not the actual nearby worker and press");
        helper.assertTrue(hut.clickMenuButton(owner, OperatorHutMenu.ASSIGN), "Non-OP hut UI could not assign real citizen");
        helper.assertTrue(citizen.getJob() instanceof PressOperatorJob && press.citizenId() == citizen.getId(),
            "Hut UI did not create the real registered job and bidirectional binding");
        var originalJob = citizen.getJob();
        owner.closeContainer();
        ServerPlayer visitor = IndustryTestPlayers.survival(helper, f.absolute().east(2).north(), "workshop-visitor");
        helper.useBlock(hutRelative, visitor);
        helper.assertTrue(!(visitor.containerMenu instanceof OperatorHutMenu), "Visitor opened restricted hut menu");
        OperatorHutMenu forgedHut = new OperatorHutMenu(110, visitor.getInventory(), hutAbsolute);
        visitor.containerMenu = forgedHut;
        helper.assertTrue(!forgedHut.clickMenuButton(visitor, OperatorHutMenu.RELEASE)
            && !forgedHut.clickMenuButton(visitor, OperatorHutMenu.REGISTER), "Forged visitor hut mutation accepted");
        visitor.closeContainer();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue("working".equals(WorkerBinding.status(
            helper.getLevel(), f.absolute(), colony.getID(), citizen.getId())), "Waiting for genuine assigned worker arrival"))
            .thenExecute(() -> {
                owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 4));
                PressMenu manual = ManualStaffingGameTests.open(helper, press, owner);
                helper.assertTrue(manual.clickMenuButton(owner, 4) && manual.clickMenuButton(owner, 0),
                    "Owner could not switch real NPC press to manual attendance");
                helper.assertTrue(press.isManualMode() && citizen.getJob() == originalJob,
                    "Manual takeover replaced or detached the existing NPC job");
                PressMenu competing = ManualStaffingGameTests.open(helper, press, officer);
                helper.assertTrue(!competing.clickMenuButton(officer, 0) && !competing.clickMenuButton(officer, 1)
                    && !competing.clickMenuButton(officer, 2), "Second authorized manager stole or mutated an active operator lease");
                helper.assertTrue(owner.getUUID().equals(press.manualOperatorId()), "Competing manager changed manual operator");
                officer.closeContainer();
            }).thenIdle(140).thenExecute(() -> {
                helper.assertTrue(press.inputCount() == 3 && press.outputCount() == 1 && citizen.getJob() == originalJob,
                    "Manual and NPC double-produced, or the assigned NPC job was lost");
                helper.assertTrue(((PressMenu) owner.containerMenu).clickMenuButton(owner, 1), "Could not return to NPC mode");
                owner.closeContainer();
            }).thenWaitUntil(() -> helper.assertTrue(press.outputCount() == 2 && press.progress() >= 20,
                "Waiting for same NPC to resume and complete a batch"))
            .thenExecute(() -> {
                helper.assertTrue(!press.isManualMode() && citizen.getJob() == originalJob
                    && "working".equals(WorkerBinding.status(helper.getLevel(), f.absolute(), colony.getID(), citizen.getId())),
                    "NPC return used a different job or lacked an actual active worker");
                PressMenu manual = ManualStaffingGameTests.open(helper, press, owner);
                helper.assertTrue(manual.clickMenuButton(owner, 0) && press.progress() == 0,
                    "Second manual takeover did not reset only partial progress");
            }).thenIdle(130).thenExecute(() -> {
                helper.assertTrue(press.inputCount() == 1 && press.outputCount() == 3 && citizen.getJob() == originalJob,
                    "Second manual interval double-produced or changed binding");
                helper.assertTrue(((PressMenu) owner.containerMenu).clickMenuButton(owner, 1), "Final NPC handoff rejected");
                owner.closeContainer();
            }).thenWaitUntil(() -> helper.assertTrue(press.inputCount() == 0 && press.outputCount() == 4,
                "Waiting for exactly four blanks from four iron through both modes"))
            .thenIdle(130).thenExecute(() -> {
                helper.assertTrue(press.inputCount() == 0 && press.outputCount() == 4 && citizen.getJob() == originalJob,
                    "Handoff replayed output or replaced the original real job");
                helper.useBlock(hutRelative, owner);
                helper.assertTrue(owner.containerMenu instanceof OperatorHutMenu
                    && ((OperatorHutMenu) owner.containerMenu).clickMenuButton(owner, OperatorHutMenu.RELEASE),
                    "Non-OP owner could not release worker through normal hut UI");
                helper.assertTrue(citizen.getJob() == null && press.citizenId() == 0
                    && press.inputCount() == 0 && press.outputCount() == 4, "UI release lost inventory or retained worker binding");
                // A hut advertises its full sixteen-block workstation radius, even when the player stands at the hut.
                BlockPos farRelative = hutRelative.east(15);
                BlockPos farAbsolute = helper.absolutePos(farRelative);
                helper.getLevel().setChunkForced(farAbsolute.getX() >> 4, farAbsolute.getZ() >> 4, true);
                helper.setBlock(farRelative.below(), Blocks.SMOOTH_STONE);
                owner.closeContainer();
                owner.setPos(farAbsolute.getX() + 1.5, farAbsolute.getY(), farAbsolute.getZ() + .5);
                ManualStaffingGameTests.placeItem(helper, farRelative, owner, new ItemStack(RealmIndustry.STAMPING_PRESS_ITEM.get()));
                StampingPressBlockEntity farPress = (StampingPressBlockEntity) helper.getLevel().getBlockEntity(farAbsolute);
                owner.setPos(hutAbsolute.getX() - .5, hutAbsolute.getY(), hutAbsolute.getZ() + .5);
                owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                helper.useBlock(hutRelative, owner);
                helper.assertTrue(owner.containerMenu instanceof OperatorHutMenu, "Could not reopen hut for distant press assignment");
                OperatorHutMenu distant = (OperatorHutMenu) owner.containerMenu;
                for (int attempt = 0; attempt < distant.pressCount() && !distant.selectedPressPos().equals(farAbsolute); attempt++)
                    helper.assertTrue(distant.clickMenuButton(owner, OperatorHutMenu.NEXT_PRESS), "Cannot select distant press");
                helper.assertTrue(owner.distanceToSqr(farAbsolute.getCenter()) > 64 && hutAbsolute.distSqr(farAbsolute) <= 256,
                    "Distant fixture must exceed direct press reach while inside hut radius");
                helper.assertTrue(distant.selectedPressPos().equals(farAbsolute) && distant.canAssign()
                    && distant.clickMenuButton(owner, OperatorHutMenu.ASSIGN), "Hut could not assign advertised sixteen-block radius");
                helper.assertTrue(farPress.citizenId() == citizen.getId() && citizen.getJob() instanceof PressOperatorJob,
                    "Distant UI assignment did not bind the genuine citizen");
                helper.assertTrue(distant.clickMenuButton(owner, OperatorHutMenu.RELEASE)
                    && citizen.getJob() == null && farPress.citizenId() == 0, "Distant UI release did not clear exact job");
                helper.getLevel().destroyBlock(farAbsolute, false);
                helper.getLevel().setChunkForced(farAbsolute.getX() >> 4, farAbsolute.getZ() >> 4, false);
                colony.getPackageManager().removeCloseSubscriber(owner);
                colony.getPackageManager().removeImportantColonyPlayer(owner);
                owner.closeContainer();
                IndustryTestPlayers.logout(owner);
                IndustryTestPlayers.logout(officer);
                IndustryTestPlayers.logout(visitor);
                ManualStaffingGameTests.cleanup(helper, f);
                RealmIndustry.LOGGER.info("SURVIVAL_WORKSHOP_TEST PASSED crafted hut, non-OP register/assign/release including full radius, exclusive operator, same real NPC handoff; four iron exactly four blanks");
            }).thenSucceed();
    }
}
