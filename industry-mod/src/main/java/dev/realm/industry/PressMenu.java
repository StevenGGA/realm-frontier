package dev.realm.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Vanilla menu buttons are requests only; all permission, identity and stock checks happen here on the server. */
public final class PressMenu extends AbstractContainerMenu {
    public static final int START_MANUAL = 0, NPC_MODE = 1, TOGGLE_PAUSE = 2, TAKE_OUTPUT = 3,
        DEPOSIT_IRON = 4, RETURN_IRON = 5, STOP_MANUAL = 6, CYCLE_PROCESS = 7;
    public static final String[] STATES = {"unassigned", "working", "paused", "no_power", "no_iron", "output_full",
        "player_required", "colony_missing", "colony_inactive", "worker_missing", "wrong_assignment",
        "workplace_missing", "worker_unavailable", "worker_not_loaded", "worker_travelling", "worker_not_working",
        "unknown_process", "wrong_material"};
    private final Level level;
    private final BlockPos pos;
    private final Player viewer;
    private final StampingPressBlockEntity press;
    private final ContainerData data;

    public PressMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, buffer.readBlockPos(), null, new SimpleContainerData(14));
    }

    public PressMenu(int id, Inventory inventory, StampingPressBlockEntity press) {
        this(id, inventory, press.getBlockPos(), press, new ContainerData() {
            @Override public int get(int index) {
                return switch (index) {
                    case 0 -> press.inputCount(); case 1 -> press.outputCount(); case 2 -> press.progress();
                    case 3 -> Math.min(32767, (int) Math.abs(press.getSpeed())); case 4 -> press.isPaused() ? 1 : 0;
                    case 5 -> press.isManualMode() ? 1 : 0; case 6 -> press.manualOperatorId() == null ? 0 : 1;
                    case 7 -> inventory.player.getUUID().equals(press.manualOperatorId()) ? 1 : 0;
                    case 8 -> press.citizenId() & 65535; case 9 -> press.citizenId() >>> 16;
                    case 10 -> stateIndex(press.status()); case 11 -> press.colonyId() & 65535;
                    case 12 -> press.colonyId() >>> 16; case 13 -> press.processIndex(); default -> 0;
                };
            }
            @Override public void set(int index, int value) {}
            @Override public int getCount() { return 14; }
        });
    }

    private PressMenu(int id, Inventory inventory, BlockPos pos, StampingPressBlockEntity press, ContainerData data) {
        super(RealmIndustry.PRESS_MENU.get(), id);
        this.level = inventory.player.level();
        this.viewer = inventory.player;
        this.pos = pos.immutable();
        this.press = press;
        this.data = data;
        addDataSlots(data);
    }

    private static int stateIndex(String status) {
        for (int i = 0; i < STATES.length; i++) if (STATES[i].equals(status)) return i;
        return 0;
    }

    public static Component stateLabel(String status) { return stateLabel(stateIndex(status)); }

    public static Component stateLabel(int index) {
        return Component.translatable("menu.realmindustry.press.state." + STATES[Math.clamp(index, 0, STATES.length - 1)]);
    }

    public int value(int index) { return data.get(index); }
    public PressProcess process() { return PressProcess.fromMenuIndex(data.get(13)); }
    public int citizenId() { return (data.get(8) & 65535) | ((data.get(9) & 65535) << 16); }
    public BlockPos pos() { return pos; }
    public boolean matches(StampingPressBlockEntity entity) {
        return press == entity && level.getBlockEntity(pos) == entity && !entity.isRemoved();
    }

    @Override public boolean stillValid(Player player) {
        if (level.isClientSide) return true;
        return player == viewer && player.level() == level && press != null && matches(press)
            && WorkerBinding.canManage((ServerLevel) level, pos, player);
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer serverPlayer) || player.containerMenu != this || !stillValid(player)) return false;
        boolean accepted = switch (button) {
            case START_MANUAL -> press.startManual(serverPlayer);
            case NPC_MODE -> press.setNpcMode(player);
            case TOGGLE_PAUSE -> {
                if (!press.canAcceptNpcAssignment(player)) yield false;
                press.setPaused(!press.isPaused()); yield true;
            }
            case TAKE_OUTPUT -> { press.takeOutput(player); yield true; }
            case DEPOSIT_IRON -> { press.depositInventory(player); yield true; }
            case RETURN_IRON -> { press.returnIron(player); yield true; }
            case STOP_MANUAL -> { press.releaseManual(player, this); yield true; }
            case CYCLE_PROCESS -> press.cycleProcess(player);
            default -> false;
        };
        if (!accepted && button != START_MANUAL) player.displayClientMessage(net.minecraft.network.chat.Component.literal("操作未完成：其他玩家仍在值守，或当前权限/工位状态已变化。"), true);
        broadcastChanges();
        return accepted;
    }

    @Override public void removed(Player player) {
        super.removed(player);
        if (press != null && !level.isClientSide) press.releaseManual(player, this);
    }

    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
}
