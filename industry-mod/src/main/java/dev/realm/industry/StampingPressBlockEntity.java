package dev.realm.industry;

import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.realm.industry.colony.OperatorWorkshop;
import dev.realm.industry.colony.PressOperatorJob;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;
import java.util.UUID;

/** All recipe state lives in one block entity and is changed only on the server thread. */
public class StampingPressBlockEntity extends KineticBlockEntity {
    public static final int CYCLE_TICKS = 100;
    public static final float MIN_RPM = 16;
    private ItemStack input = ItemStack.EMPTY;
    private ItemStack output = ItemStack.EMPTY;
    private String processId = PressProcess.IRON_BLANK.id();
    private int progress;
    private int colonyId;
    private int citizenId;
    private boolean paused;
    private UUID owner;
    private boolean manualMode;
    private UUID manualOperator;
    private PressMenu manualMenu;
    private String status = "unassigned";

    public StampingPressBlockEntity(BlockPos pos, BlockState state) {
        super(RealmIndustry.PRESS_ENTITY.get(), pos, state);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel server)) return;
        if (manualOperator != null && !validManualOperator(server)) {
            manualOperator = null;
            manualMenu = null;
            progress = 0;
            setChanged();
            sendData();
        }
        String next;
        PressProcess process = process();
        if (process == null) next = "unknown_process";
        else if (!materialsMatchProcess()) next = "wrong_material";
        else if (paused || level.hasNeighborSignal(worldPosition)) next = "paused";
        else if (Math.abs(getSpeed()) < MIN_RPM || isOverStressed()) next = "no_power";
        else if (input.isEmpty()) next = "no_iron";
        else if (output.getCount() >= Math.min(64, new ItemStack(process.output()).getMaxStackSize())) next = "output_full";
        else next = manualMode ? (validManualOperator(server) ? "working" : "player_required")
            : WorkerBinding.status(server, worldPosition, colonyId, citizenId);
        if ("working".equals(next)) {
            ++progress;
            if (progress >= process.cycleTicks()) {
                // Consumption, output and progress commit together; there is no delayed delivery queue.
                input.shrink(1);
                if (output.isEmpty()) output = new ItemStack(process.output());
                else output.grow(1);
                progress = 0;
                sendData();
            }
            setChanged();
        } else if (!"paused".equals(next) && progress != 0) {
            // Work must be continuous, except an explicit pause preserves the partial batch.
            progress = 0;
            setChanged();
        }
        if (!next.equals(status)) {
            status = next;
            sendData();
        }
    }

    @Override
    public float calculateStressApplied() {
        lastStressApplied = 4f;
        return lastStressApplied;
    }

    public void assign(int colony, int citizen) {
        if (colony <= 0 || citizen <= 0) {
            // Removing a dormant NPC must not evict an unrelated live human operator.
            colonyId = 0;
            citizenId = 0;
            if (!manualMode) progress = 0;
            setChanged();
            sendData();
            return;
        }
        colonyId = colony;
        citizenId = citizen;
        manualMode = false;
        manualOperator = null;
        manualMenu = null;
        progress = 0;
        setChanged();
        sendData();
    }

    public int colonyId() { return colonyId; }
    public int citizenId() { return citizenId; }
    public int inputCount() { return input.getCount(); }
    public int outputCount() { return output.getCount(); }
    public ItemStack inputStack() { return input.copy(); }
    public ItemStack outputStack() { return output.copy(); }
    public PressProcess process() { return PressProcess.fromId(processId); }
    public String processId() { return processId; }
    public int processIndex() { return process() == null ? -1 : process().menuIndex(); }
    public boolean acceptsInput(ItemStack stack) {
        PressProcess selected = process();
        return selected != null && !stack.isEmpty()
                && ItemStack.isSameItemSameComponents(stack, new ItemStack(selected.input()));
    }
    public boolean materialsMatchProcess() {
        PressProcess selected = process();
        return selected != null && (input.isEmpty() || acceptsInput(input))
                && (output.isEmpty() || ItemStack.isSameItemSameComponents(output, new ItemStack(selected.output())));
    }

    /** Changing recipes never relabels existing stock, including a resident's in-transit cargo. */
    public boolean cycleProcess(Player player) {
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer serverPlayer)
                || player.isFakePlayer() || serverPlayer.hasDisconnected()
                || server.getServer().getPlayerList().getPlayer(player.getUUID()) != player
                || !(player.containerMenu instanceof PressMenu menu) || !menu.matches(this) || !menu.stillValid(player)
                || !WorkerBinding.canManage(server, worldPosition, player) || manualOperator != null
                || !input.isEmpty() || !output.isEmpty() || progress != 0) return false;
        PressOperatorJob boundJob = null;
        if (colonyId != 0 || citizenId != 0) {
            var colony = com.minecolonies.api.colony.IColonyManager.getInstance().getColonyByWorld(colonyId, server);
            if (colony == null || citizenId <= 0) return false;
            var data = colony.getCitizenManager().getCivilian(citizenId);
            if (data == null || !(data.getJob() instanceof PressOperatorJob job) || !job.matches(server, worldPosition)
                    || !(job.getWorkBuilding() instanceof OperatorWorkshop hut) || hut.getColony() != colony
                    || !hut.isBuilt() || hut.getBuildingLevel() < 1
                    || colony.getServerBuildingManager().getBuilding(hut.getID()) != hut
                    || !server.hasChunkAt(hut.getID())
                    || !server.getBlockState(hut.getID()).is(dev.realm.industry.colony.ColonyRegistry.WORKSHOP_HUT.get())
                    || job.getWorkModule() == null
                    || job.getWorkModule() != hut.getModule(dev.realm.industry.colony.ColonyRegistry.OPERATOR_WORK)
                    || !job.getWorkModule().hasAssignedCitizen(data)) return false;
            AbstractEntityCitizen worker = data.getEntity().orElse(null);
            if (worker == null || worker.getCitizenData() != data || !worker.isAlive() || worker.isRemoved()
                    || worker.level() != server || server.getEntity(worker.getUUID()) != worker) return false;
            var inventory = worker.getInventoryCitizen();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                ItemStack cargo = inventory.getStackInSlot(slot);
                if (cargo.is(Items.IRON_INGOT) || cargo.is(RealmIndustry.STAMPED_BLANK.get()) || cargo.is(RealmIndustry.BLADE_BLANK.get())) return false;
            }
            boundJob = job;
        }
        processId = process() == PressProcess.IRON_BLANK ? PressProcess.BLADE_BLANK.id() : PressProcess.IRON_BLANK.id();
        if (boundJob != null) boundJob.stopWorking();
        setChanged(); sendData();
        return true;
    }
    public int progress() { return progress; }
    public boolean isPaused() { return paused; }
    public String status() { return status; }
    public UUID ownerId() { return owner; }
    public boolean isManualMode() { return manualMode; }
    public UUID manualOperatorId() { return manualOperator; }

    /** Ownership is established only by actual placement (or the explicit legacy admin command). */
    public void setOwner(UUID playerId) {
        if (owner != null || playerId == null || level != null && level.isClientSide) return;
        owner = playerId;
        if (colonyId == 0 && citizenId == 0) manualMode = true;
        setChanged();
        if (level != null) sendData();
    }

    public boolean canAcceptNpcAssignment(Player player) {
        return level instanceof ServerLevel server && WorkerBinding.canManage(server, worldPosition, player)
            && (manualOperator == null || manualOperator.equals(player.getUUID()));
    }

    public boolean canAcceptNpcAssignmentFromHut(Player player, BlockPos hutPos) {
        if (!(level instanceof ServerLevel server) || player.level() != server || !player.isAlive()
            || player.isSpectator() || !player.mayBuild() || player.distanceToSqr(hutPos.getCenter()) > 64
            || worldPosition.distSqr(hutPos) > 256 || server.getBlockEntity(worldPosition) != this
            || (manualOperator != null && !manualOperator.equals(player.getUUID()))) return false;
        var manager = com.minecolonies.api.colony.IColonyManager.getInstance();
        var colony = manager.getColonyByPosFromWorld(server, hutPos);
        var territory = manager.getColonyByPosFromWorld(server, worldPosition);
        return colony != null && territory != null && colony.getID() == territory.getID()
            && (colonyId == 0 || colonyId == colony.getID())
            && colony.getServerBuildingManager().getBuilding(hutPos) instanceof dev.realm.industry.colony.OperatorWorkshop
            && colony.getPermissions().hasPermission(player, com.minecolonies.api.colony.permissions.Action.MANAGE_HUTS);
    }

    private boolean validManualOperator(ServerLevel server) {
        if (!manualMode || manualOperator == null || manualMenu == null || isRemoved() || server.getBlockEntity(worldPosition) != this) return false;
        ServerPlayer player = server.getServer().getPlayerList().getPlayer(manualOperator);
        return player != null && !player.isFakePlayer() && !player.hasDisconnected() && player.isAlive()
            && !player.isSpectator() && player.containerMenu == manualMenu && manualMenu.matches(this)
            && WorkerBinding.canManage(server, worldPosition, player) && WorkerBinding.canReachPress(server, worldPosition, player);
    }

    public boolean startManual(ServerPlayer player) {
        if (!canAcceptNpcAssignment(player) || player.isFakePlayer() || player.hasDisconnected()
            || player.getServer().getPlayerList().getPlayer(player.getUUID()) != player
            || !WorkerBinding.canReachPress((ServerLevel) level, worldPosition, player)
            || !(player.containerMenu instanceof PressMenu menu) || !menu.matches(this)) {
            player.displayClientMessage(Component.literal("无法值守：请靠近自己的工位，打开面板；其他操作者须先离岗。"), true);
            return false;
        }
        if (!manualMode || manualOperator == null) progress = 0;
        manualMode = true;
        manualOperator = player.getUUID();
        manualMenu = menu;
        setChanged();
        sendData();
        return true;
    }

    public boolean setNpcMode(Player player) {
        if (!canAcceptNpcAssignment(player)) return false;
        manualMode = false;
        manualOperator = null;
        manualMenu = null;
        progress = 0;
        setChanged();
        sendData();
        return true;
    }

    public void releaseManual(Player player, PressMenu menu) {
        if (level == null || level.isClientSide || manualOperator == null || !manualOperator.equals(player.getUUID())
            || manualMenu != menu) return;
        manualOperator = null;
        manualMenu = null;
        progress = 0;
        setChanged();
        sendData();
    }

    public void setPaused(boolean value) {
        paused = value;
        setChanged();
        sendData();
    }

    public void insertIron(Player player, InteractionHand hand) {
        if (!(level instanceof ServerLevel server)) return;
        if (!WorkerBinding.canManage(server, worldPosition, player)) { deny(player); return; }
        ItemStack held = player.getItemInHand(hand);
        if (!materialsMatchProcess() || !acceptsInput(held)) return;
        depositStack(held);
        setChanged();
        sendData();
        player.displayClientMessage(summary(), true);
    }

    public void interact(Player player) {
        if (!(level instanceof ServerLevel server)) return;
        if (!WorkerBinding.canManage(server, worldPosition, player)) { deny(player); return; }
        if (player.isShiftKeyDown()) {
            if (canAcceptNpcAssignment(player)) setPaused(!paused);
            player.displayClientMessage(summary(), true);
        } else if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.openMenu(new SimpleMenuProvider((id, inventory, who) -> new PressMenu(id, inventory, this),
                Component.literal("居民冲压机")), worldPosition);
        }
    }

    private void deny(Player player) {
        player.displayClientMessage(Component.literal("不能操作：领地内需要工坊管理权，领地外由放置者使用；请站在工位旁。"), true);
    }

    public void takeOutput(Player player) {
        if (!(level instanceof ServerLevel server) || !WorkerBinding.canManage(server, worldPosition, player)) return;
        if (!output.isEmpty()) {
            // Transfer copies and retain the actual remainder, including all components.
            output = ItemHandlerHelper.insertItemStacked(new PlayerMainInvWrapper(player.getInventory()), output.copy(), false);
            setChanged(); sendData();
        }
        player.displayClientMessage(summary(), true);
    }

    public void depositInventory(Player player) {
        if (!(level instanceof ServerLevel server) || !WorkerBinding.canManage(server, worldPosition, player)) return;
        if (!materialsMatchProcess()) return;
        for (int slot = 0; slot < 36 && input.getCount() < 64; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (acceptsInput(stack)) depositStack(stack);
        }
        player.getInventory().setChanged();
        setChanged();
        sendData();
    }

    private void depositStack(ItemStack source) {
        int amount = Math.min(Math.min(64, source.getMaxStackSize()) - input.getCount(), source.getCount());
        if (amount <= 0) return;
        if (input.isEmpty()) input = source.copyWithCount(amount);
        else input.grow(amount);
        source.shrink(amount);
    }

    public void returnIron(Player player) {
        if (!(level instanceof ServerLevel server) || !canAcceptNpcAssignment(player) || input.isEmpty()) return;
        ItemStack remaining = ItemHandlerHelper.insertItemStacked(new PlayerMainInvWrapper(player.getInventory()),
            input.copy(), false);
        if (remaining.getCount() != input.getCount()) progress = 0;
        input = remaining;
        setChanged();
        sendData();
    }

    /** Transfer one exact process input from the physically present, authorized resident. */
    public boolean loadFromWorker(AbstractEntityCitizen worker, int slot) {
        if (!input.isEmpty() || !materialsMatchProcess() || !canTransferWithWorker(worker)) return false;
        var inventory = worker.getInventoryCitizen();
        if (slot < 0 || slot >= inventory.getSlots()
                || !acceptsInput(inventory.getStackInSlot(slot))) return false;
        ItemStack extracted = inventory.extractItem(slot, 1, false);
        if (extracted.isEmpty()) return false;
        input = extracted;
        setChanged();
        sendData();
        return true;
    }

    /** Move one existing blank into native citizen inventory. A full inventory leaves the blank in the machine. */
    public boolean unloadToWorker(AbstractEntityCitizen worker) {
        if (output.isEmpty() || !materialsMatchProcess() || !canTransferWithWorker(worker)) return false;
        ItemStack blank = output.copyWithCount(1);
        if (!ItemHandlerHelper.insertItemStacked(worker.getInventoryCitizen(), blank, false).isEmpty()) return false;
        output.shrink(1);
        setChanged();
        sendData();
        return true;
    }

    private boolean canTransferWithWorker(AbstractEntityCitizen worker) {
        return !manualMode && !isRemoved() && level instanceof ServerLevel server
            && server.getBlockEntity(worldPosition) == this && worker.level() == server
            && worker.getCitizenData() != null && worker.getCitizenData().getId() == citizenId
            && worker.getCitizenData().getColony().getID() == colonyId
            && worker.getCitizenData().getEntity().orElse(null) == worker
            && worker.getCitizenData().getJob() instanceof PressOperatorJob job
            && job.getWorkBuilding() instanceof OperatorWorkshop hut && hut.isWarehouseEnabled()
            && "working".equals(WorkerBinding.status(server, worldPosition, colonyId, citizenId));
    }

    public Component summary() {
        String prefix = "menu.realmindustry.press.";
        return Component.translatable(prefix + "summary", PressMenu.stateLabel(status),
            Float.toString(Math.abs(getSpeed())), inputCount(), outputCount(), progress, CYCLE_TICKS,
            Component.translatable(prefix + (manualMode ? "mode.manual" : "mode.citizen")), colonyId, citizenId,
            Component.translatable(prefix + (paused ? "pause.on" : "pause.off")));
    }

    public void dropContents() {
        if (level == null || level.isClientSide) return;
        WorkerBinding.release((ServerLevel) level, worldPosition, colonyId, citizenId);
        ItemStack savedInput = input, savedOutput = output;
        input = ItemStack.EMPTY; output = ItemStack.EMPTY; progress = 0;
        setChanged();
        if (!savedInput.isEmpty()) Containers.dropItemStack(level, worldPosition.getX() + .5, worldPosition.getY() + .5,
            worldPosition.getZ() + .5, savedInput);
        if (!savedOutput.isEmpty()) Containers.dropItemStack(level, worldPosition.getX() + .5, worldPosition.getY() + .5,
            worldPosition.getZ() + .5, savedOutput);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.remove("Iron"); tag.remove("Blanks");
        tag.putString("Process", processId);
        tag.put("Input", input.saveOptional(registries));
        tag.put("Output", output.saveOptional(registries));
        tag.putInt("Progress", progress);
        tag.putInt("Colony", colonyId);
        tag.putInt("Citizen", citizenId);
        tag.putBoolean("Paused", paused);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putBoolean("ManualMode", manualMode);
        if (clientPacket) tag.putString("Status", status);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (!tag.contains("Process") && !tag.contains("Input") && !tag.contains("Output")) {
            processId = PressProcess.IRON_BLANK.id();
            input = new ItemStack(Items.IRON_INGOT, Math.clamp(tag.getInt("Iron"), 0, 64));
            output = new ItemStack(RealmIndustry.STAMPED_BLANK.get(), Math.clamp(tag.getInt("Blanks"), 0, 64));
        } else {
            processId = tag.getString("Process"); // Unknown IDs remain unknown; never reinterpret their stacks.
            input = readStack(tag, "Input", registries);
            output = readStack(tag, "Output", registries);
        }
        progress = Math.clamp(tag.getInt("Progress"), 0, CYCLE_TICKS - 1);
        colonyId = tag.getInt("Colony");
        citizenId = tag.getInt("Citizen");
        paused = tag.getBoolean("Paused");
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        manualMode = tag.contains("ManualMode") ? tag.getBoolean("ManualMode") : colonyId == 0 && citizenId == 0;
        // An open menu/online player is never restored from disk as an active operator.
        if (!clientPacket) { manualOperator = null; manualMenu = null; }
        if (clientPacket) status = tag.getString("Status");
    }
    private static ItemStack readStack(CompoundTag tag, String key, HolderLookup.Provider registries) {
        if (!tag.contains(key)) return ItemStack.EMPTY;
        if (!tag.contains(key, net.minecraft.nbt.Tag.TAG_COMPOUND)) throw new IllegalArgumentException("Invalid press stack: " + key);
        CompoundTag stack = tag.getCompound(key);
        if (stack.isEmpty()) return ItemStack.EMPTY;
        return ItemStack.parse(registries, stack).orElseThrow(() -> new IllegalArgumentException("Unreadable press stack: " + key));
    }

}
