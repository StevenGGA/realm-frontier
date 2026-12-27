package dev.realm.industry.colony;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import dev.realm.industry.StampingPressBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Normal survival UI. Buttons send only an action; every identity and permission is resolved on the server. */
public final class OperatorHutMenu extends AbstractContainerMenu {
    public static final int REGISTER = 0, PREVIOUS_CITIZEN = 1, NEXT_CITIZEN = 2,
            PREVIOUS_PRESS = 3, NEXT_PRESS = 4, ASSIGN = 5, RELEASE = 6, TOGGLE_WAREHOUSE = 7, TOGGLE_SHIFT = 8;
    private final BlockPos hutPos;
    private final Level level;
    private final Player viewer;
    private final OperatorHutBlockEntity originalHut;
    private final SimpleContainerData state = new SimpleContainerData(19);
    private int selectedCitizen;
    private BlockPos selectedPress;
    private List<ICitizenData> citizens = List.of();
    private List<StampingPressBlockEntity> presses = List.of();
    private long lastRefresh = Long.MIN_VALUE;

    public OperatorHutMenu(int id, Inventory inventory, BlockPos hutPos) {
        super(ColonyRegistry.OPERATOR_MENU.get(), id);
        this.hutPos = hutPos.immutable();
        this.level = inventory.player.level();
        this.viewer = inventory.player;
        this.originalHut = level.getBlockEntity(hutPos) instanceof OperatorHutBlockEntity entity ? entity : null;
        addDataSlots(state);
        if (!level.isClientSide) refresh(true);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
    @Override public boolean stillValid(Player player) {
        if (player != viewer || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                || player.level() != level || originalHut == null || level.getBlockEntity(hutPos) != originalHut
                || !level.getBlockState(hutPos).is(ColonyRegistry.WORKSHOP_HUT.get())
                || player.distanceToSqr(hutPos.getCenter()) > 64) return false;
        if (level.isClientSide) return true;
        IColony colony = colony();
        return colony != null && colony.getPermissions().hasPermission(player, Action.MANAGE_HUTS);
    }

    @Override public void broadcastChanges() {
        if (!level.isClientSide && (lastRefresh == Long.MIN_VALUE || level.getGameTime() - lastRefresh >= 20)) refresh(false);
        super.broadcastChanges();
    }

    @Override public boolean clickMenuButton(Player player, int action) {
        if (!(level instanceof ServerLevel server) || player.containerMenu != this || !stillValid(player)) return false;
        IColony colony = colony();
        if (colony == null) return false;
        if (action < REGISTER || action > TOGGLE_SHIFT) return false;
        int previousCitizen = selectedCitizen;
        BlockPos previousPress = selectedPress;
        refresh(false);
        try {
            switch (action) {
                case REGISTER -> {
                    // The survival crafting recipe paid the material cost of this hand-built one-block workshop.
                    ColonyWorkshop.initialize(server, hutPos, colony);
                    state.set(12, 1);
                }
                case PREVIOUS_CITIZEN, NEXT_CITIZEN -> {
                    int index = indexOfCitizen(selectedCitizen);
                    if (index < 0 && action == PREVIOUS_CITIZEN) index = 0;
                    selectedCitizen = citizens.isEmpty() ? 0
                            : citizens.get(Math.floorMod(index + (action == NEXT_CITIZEN ? 1 : -1), citizens.size())).getId();
                    state.set(12, 0);
                }
                case PREVIOUS_PRESS, NEXT_PRESS -> {
                    int index = indexOfPress(selectedPress);
                    if (index < 0 && action == PREVIOUS_PRESS) index = 0;
                    selectedPress = presses.isEmpty() ? null
                            : presses.get(Math.floorMod(index + (action == NEXT_PRESS ? 1 : -1), presses.size())).getBlockPos();
                    state.set(12, 0);
                }
                case ASSIGN -> {
                    // Never silently replace a selection that vanished since the last synchronized view.
                    if (previousCitizen != selectedCitizen || !java.util.Objects.equals(previousPress, selectedPress))
                        return reject(player, "居民或工位状态已变化，请重新选择。");
                    OperatorWorkshop workshop = workshop(colony);
                    ICitizenData citizen = citizens.stream().filter(c -> c.getId() == selectedCitizen).findFirst().orElse(null);
                    StampingPressBlockEntity press = selectedPressEntity();
                    if (workshop == null || !workshop.isBuilt() || workshop.getBuildingLevel() < 1)
                        return reject(player, "请先点击「登记工棚」。");
                    if (citizen == null || press == null) return reject(player, "请选择一名待业成年人和一台附近的冲压机。");
                    if (!press.canAcceptNpcAssignmentFromHut(player, hutPos))
                        return reject(player, "请确认工位仍在本殖民地内，且没有其他玩家正在手动操作。");
                    ColonyWorkshop.assign(workshop, citizen, press);
                    state.set(12, 2);
                    player.displayClientMessage(Component.literal("已安排 " + citizen.getName() + " 前往冲压机。工作时间、材料和动力齐备时才会加工。"), false);
                }
                case RELEASE -> {
                    OperatorWorkshop workshop = workshop(colony);
                    if (workshop == null) return reject(player, "工棚尚未登记。");
                    var module = workshop.getModule(ColonyRegistry.OPERATOR_WORK);
                    var assigned = module.getAssignedCitizen();
                    if (assigned.isEmpty()) return reject(player, "这座工棚目前没有工人。");
                    ICitizenData citizen = assigned.getFirst();
                    if (!(citizen.getJob() instanceof PressOperatorJob job) || job.getWorkModule() != module)
                        return reject(player, "岗位状态已变化，请重新打开工棚。");
                    if (job.pressPos() != null && server.hasChunkAt(job.pressPos())
                            && server.getBlockEntity(job.pressPos()) instanceof StampingPressBlockEntity press
                            && job.matches(server, press.getBlockPos()) && !press.canAcceptNpcAssignmentFromHut(player, hutPos))
                        return reject(player, "绑定工位当前不可管理；请让其他玩家先结束手动操作。");
                    module.removeCitizen(citizen);
                    state.set(12, 3);
                    player.displayClientMessage(Component.literal("已解除工人岗位；工位中的材料和成品保留。"), false);
                }
                case TOGGLE_SHIFT -> {
                    OperatorWorkshop workshop = workshop(colony);
                    if (workshop == null || !workshop.isBuilt() || workshop.getBuildingLevel() < 1) return false;
                    workshop.setNightShift(!workshop.isNightShift());
                }
                case TOGGLE_WAREHOUSE -> {
                    OperatorWorkshop workshop = workshop(colony);
                    if (workshop == null || !workshop.isBuilt() || workshop.getBuildingLevel() < 1) return false;
                    workshop.setWarehouseEnabled(!workshop.isWarehouseEnabled());
                }
                default -> { return false; }
            }
        } catch (IllegalArgumentException ex) {
            return reject(player, "操作未完成：居民或工位不可分配，请检查是否已有岗位或绑定。");
        }
        refresh(false);
        broadcastChanges();
        return true;
    }

    private boolean reject(Player player, String message) {
        state.set(12, 4);
        player.displayClientMessage(Component.literal(message), false);
        broadcastChanges();
        return false;
    }
    private IColony colony() { return IColonyManager.getInstance().getColonyByPosFromWorld(level, hutPos); }
    private OperatorWorkshop workshop(IColony colony) {
        return colony.getServerBuildingManager().getBuilding(hutPos) instanceof OperatorWorkshop workshop ? workshop : null;
    }
    private int indexOfCitizen(int id) {
        for (int i = 0; i < citizens.size(); i++) if (citizens.get(i).getId() == id) return i;
        return -1;
    }
    private int indexOfPress(BlockPos pos) {
        for (int i = 0; i < presses.size(); i++) if (presses.get(i).getBlockPos().equals(pos)) return i;
        return -1;
    }
    private StampingPressBlockEntity selectedPressEntity() {
        int index = indexOfPress(selectedPress);
        return index < 0 ? null : presses.get(index);
    }
    private void refresh(boolean initial) {
        if (!(level instanceof ServerLevel server)) return;
        lastRefresh = level.getGameTime();
        IColony colony = colony();
        if (colony == null) { state.set(13, 0); state.set(17, 0); state.set(18, 0); return; }
        citizens = colony.getCitizenManager().getCitizens().stream()
                .filter(c -> !c.isChild() && c.getJob() == null && c.getEntity().isPresent()
                        && c.getEntity().get().isAlive() && c.getEntity().get().level() == level
                        && c.getEntity().get().distanceToSqr(hutPos.getCenter()) <= 1024)
                .sorted(Comparator.comparingInt(ICitizenData::getId)).toList();
        var nearby = new ArrayList<StampingPressBlockEntity>();
        for (int x = (hutPos.getX() - 16) >> 4; x <= (hutPos.getX() + 16) >> 4; x++) {
            for (int z = (hutPos.getZ() - 16) >> 4; z <= (hutPos.getZ() + 16) >> 4; z++) {
                var chunk = server.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (var entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof StampingPressBlockEntity press) || hutPos.distSqr(press.getBlockPos()) > 256) continue;
                    IColony atPress = IColonyManager.getInstance().getColonyByPosFromWorld(level, press.getBlockPos());
                    if (atPress != null && atPress.getID() == colony.getID()) nearby.add(press);
                }
            }
        }
        nearby.sort(Comparator.comparingLong(p -> p.getBlockPos().asLong()));
        presses = List.copyOf(nearby);
        if (indexOfCitizen(selectedCitizen) < 0) selectedCitizen = initial && !citizens.isEmpty() ? citizens.getFirst().getId() : 0;
        if (indexOfPress(selectedPress) < 0) selectedPress = initial && !presses.isEmpty() ? presses.getFirst().getBlockPos() : null;
        putInt(0, colony.getID());
        putInt(2, selectedCitizen);
        state.set(4, citizens.size());
        state.set(5, selectedPress == null ? 0 : selectedPress.getX() - hutPos.getX());
        state.set(6, selectedPress == null ? 0 : selectedPress.getY() - hutPos.getY());
        state.set(7, selectedPress == null ? 0 : selectedPress.getZ() - hutPos.getZ());
        state.set(8, presses.size());
        state.set(9, selectedPress == null ? 0 : 1);
        OperatorWorkshop workshop = workshop(colony);
        var workers = workshop == null ? List.<ICitizenData>of() : workshop.getModule(ColonyRegistry.OPERATOR_WORK).getAssignedCitizen();
        putInt(10, workers.isEmpty() ? 0 : workers.getFirst().getId());
        state.set(13, workshop != null && workshop.isBuilt() && workshop.getBuildingLevel() >= 1 ? 1 : 0);
        StampingPressBlockEntity press = selectedPressEntity();
        state.set(14, state.get(13) == 1 && workers.isEmpty() && selectedCitizen > 0 && press != null
                && press.colonyId() == 0 && press.citizenId() == 0 && press.canAcceptNpcAssignmentFromHut(viewer, hutPos) ? 1 : 0);
        state.set(15, indexOfCitizen(selectedCitizen) + 1);
        state.set(16, indexOfPress(selectedPress) + 1);
        state.set(17, workshop != null && workshop.isWarehouseEnabled() ? 1 : 0);
        state.set(18, workshop != null && workshop.isNightShift() ? 1 : 0);
    }

    // Vanilla menu data uses signed shorts. Split IDs; coordinates are bounded offsets, so distant worlds remain correct.
    private void putInt(int offset, int value) { state.set(offset, value & 65535); state.set(offset + 1, value >>> 16); }
    private int getInt(int offset) { return (state.get(offset) & 65535) | (state.get(offset + 1) & 65535) << 16; }
    public int colonyId() { return getInt(0); }
    public int selectedCitizenId() { return getInt(2); }
    public int citizenCount() { return state.get(4); }
    public int pressCount() { return state.get(8); }
    public boolean hasSelectedPress() { return state.get(9) != 0; }
    public BlockPos selectedPressPos() { return hutPos.offset(state.get(5), state.get(6), state.get(7)); }
    public int assignedCitizenId() { return getInt(10); }
    public int statusCode() { return state.get(12); }
    public boolean isBuilt() { return state.get(13) != 0; }
    public boolean canAssign() { return state.get(14) != 0; }
    public int selectedCitizenNumber() { return state.get(15); }
    public int selectedPressNumber() { return state.get(16); }
    public boolean nightShift() { return state.get(18) != 0; }
    public boolean warehouseEnabled() { return state.get(17) != 0; }
}
