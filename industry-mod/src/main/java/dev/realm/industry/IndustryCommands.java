package dev.realm.industry;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.realm.industry.colony.ColonyWorkshop;
import dev.realm.industry.colony.OperatorWorkshop;
import dev.realm.industry.colony.PressOperatorJob;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** All mutating commands execute on the server and require a nearby authorized player. */
public final class IndustryCommands {
    private IndustryCommands() {}

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("realmindustry")
                .then(Commands.literal("claim").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("press", BlockPosArgument.blockPos()).executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "press");
                            near(player, pos, 8);
                            if (!(context.getSource().getLevel().getBlockEntity(pos) instanceof StampingPressBlockEntity press)
                                    || press.ownerId() != null || press.colonyId() != 0)
                                throw failure("只能认领没有所有者、没有工人岗位的旧冲压机。");
                            IColony at = IColonyManager.getInstance().getColonyByPosFromWorld(player.serverLevel(), pos);
                            if (at != null && !at.getPermissions().hasPermission(player, Action.MANAGE_HUTS))
                                throw failure("认领冲压机需要本殖民地的建筑管理权限。");
                            press.setOwner(player.getUUID());
                            context.getSource().sendSuccess(() -> Component.literal("已认领旧冲压机，原料和成品已保留。"), true);
                            return 1;
                        })))
                .then(Commands.literal("setup").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("colony", IntegerArgumentType.integer(1))
                                .then(Commands.argument("hut", BlockPosArgument.blockPos()).executes(IndustryCommands::setup))))
                .then(Commands.literal("assign")
                        .then(Commands.argument("press", BlockPosArgument.blockPos())
                                .then(Commands.argument("colony", IntegerArgumentType.integer(1))
                                        .then(Commands.argument("citizen", IntegerArgumentType.integer(1))
                                                .then(Commands.argument("hut", BlockPosArgument.blockPos()).executes(IndustryCommands::assign))))))
                .then(Commands.literal("unassign")
                        .then(Commands.argument("press", BlockPosArgument.blockPos()).executes(IndustryCommands::unassign)))
                .then(Commands.literal("status")
                        .then(Commands.argument("press", BlockPosArgument.blockPos()).executes(context -> {
                            context.getSource().sendSuccess(press(context)::summary, false);
                            return 1;
                        }))));
    }

    private static int setup(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        BlockPos hut = BlockPosArgument.getLoadedBlockPos(context, "hut");
        near(player, hut, 16);
        IColony colony = colony(context);
        authorized(player, colony);
        IColony at = IColonyManager.getInstance().getColonyByPosFromWorld(player.serverLevel(), hut);
        if (at == null || at.getID() != colony.getID()) throw failure("工棚必须在所选殖民地的领地内。");
        try {
            ColonyWorkshop.initialize(player.serverLevel(), hut, colony);
        } catch (IllegalArgumentException ex) { throw failure(ex.getMessage()); }
        context.getSource().sendSuccess(() -> Component.literal("已在 " + hut.toShortString()
                + " 登记一级工棚。请手动分配居民。"), true);
        return 1;
    }

    private static int assign(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        StampingPressBlockEntity press = press(context);
        ServerPlayer player = context.getSource().getPlayerOrException();
        IColony colony = colony(context);
        authorized(player, colony);
        BlockPos hutPos = BlockPosArgument.getLoadedBlockPos(context, "hut");
        if (!(colony.getServerBuildingManager().getBuilding(hutPos) instanceof OperatorWorkshop workshop)
                || workshop.getBuildingLevel() < 1 || !workshop.isBuilt()) throw failure("请先登记冲压工棚。");
        int citizenId = IntegerArgumentType.getInteger(context, "citizen");
        var citizen = colony.getCitizenManager().getCivilian(citizenId);
        if (citizen == null) throw failure("本殖民地没有这名居民。");
        if (!press.canAcceptNpcAssignment(player)) throw failure("当前无法改派工位，请检查权限和玩家值守状态。");
        try { ColonyWorkshop.assign(workshop, citizen, press); }
        catch (IllegalArgumentException ex) { throw failure(ex.getMessage()); }
        context.getSource().sendSuccess(() -> Component.literal("已安排 " + citizen.getName() + "（#" + citizenId
                + "）前往冲压机。居民会在工作时间到岗。"), true);
        return 1;
    }

    private static int unassign(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        StampingPressBlockEntity press = press(context);
        if (!press.canAcceptNpcAssignment(context.getSource().getPlayerOrException())) throw failure("当前无法解除工位，请检查权限和玩家值守状态。");
        var level = context.getSource().getLevel();
        IColony colony = IColonyManager.getInstance().getColonyByWorld(press.colonyId(), level);
        if (colony != null) {
            authorized(context.getSource().getPlayerOrException(), colony);
            var citizen = colony.getCitizenManager().getCivilian(press.citizenId());
            if (citizen != null && citizen.getJob() instanceof PressOperatorJob job && job.matches(level, press.getBlockPos())) {
                if (job.getWorkModule() != null) job.getWorkModule().removeCitizen(citizen);
                else citizen.setJob(null);
            }
        }
        press.assign(0, 0);
        context.getSource().sendSuccess(() -> Component.literal("已解除冲压机的工人岗位。"), true);
        return 1;
    }

    private static StampingPressBlockEntity press(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "press");
        ServerPlayer player = context.getSource().getPlayerOrException();
        near(player, pos, 8);
        if (!(context.getSource().getLevel().getBlockEntity(pos) instanceof StampingPressBlockEntity press)) throw failure("此位置没有冲压机。");
        if (!WorkerBinding.canManage(player.serverLevel(), pos, player)) throw failure("你没有管理这台冲压机的权限。");
        return press;
    }

    private static IColony colony(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        IColony colony = IColonyManager.getInstance().getColonyByWorld(IntegerArgumentType.getInteger(context, "colony"), context.getSource().getLevel());
        if (colony == null) throw failure("此维度没有对应的殖民地。");
        return colony;
    }
    private static void authorized(ServerPlayer player, IColony colony) throws CommandSyntaxException {
        if (!player.hasPermissions(2) && !colony.getPermissions().hasPermission(player, Action.MANAGE_HUTS))
            throw failure("此操作需要本殖民地的建筑管理权限。");
    }
    private static void near(ServerPlayer player, BlockPos pos, int radius) throws CommandSyntaxException {
        if (player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) > radius * radius)
            throw failure("请站在工位 " + radius + " 格以内。");
    }
    private static CommandSyntaxException failure(String message) {
        return new SimpleCommandExceptionType(Component.literal(message)).create();
    }
}
