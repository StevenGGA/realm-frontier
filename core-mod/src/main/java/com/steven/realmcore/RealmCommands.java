package com.steven.realmcore;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.steven.realmcore.domain.RealmRegistry.*;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class RealmCommands {
    private RealmCommands() {}

    static void onRegister(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("realm")
                .executes(context -> help(context.getSource()))
                .then(Commands.literal("help").executes(context -> help(context.getSource())))
                .then(Commands.literal("time").executes(context -> showTime(context.getSource())))
                .then(Commands.literal("sleep")
                        .executes(context -> NightSimulation.status(context.getSource()))
                        .then(Commands.literal("cancel").executes(context -> NightSimulation.cancel(context.getSource()))))
                .then(Commands.literal("charter").requires(RealmCommands::isPlayer)
                        .executes(context -> StarterCharterEvents.grantOrExplain(context.getSource().getPlayerOrException(), true)))
                .then(Commands.literal("bind").requires(RealmCommands::isPlayer)
                        .then(Commands.argument("townHall", BlockPosArgument.blockPos())
                                .executes(context -> ColonyBridge.tryBind(context.getSource().getPlayerOrException(),
                                        BlockPosArgument.getLoadedBlockPos(context, "townHall")) ? 1 : 0)))
                .then(Commands.literal("construction").requires(RealmCommands::isPlayer)
                        .then(Commands.literal("check")
                                .then(Commands.argument("hut", BlockPosArgument.blockPos())
                                        .executes(context -> ManualConstruction.request(context.getSource().getPlayerOrException(),
                                                BlockPosArgument.getLoadedBlockPos(context, "hut"), false) ? 1 : 0)))
                        .then(Commands.literal("finish")
                                .then(Commands.argument("hut", BlockPosArgument.blockPos())
                                        .executes(context -> ManualConstruction.request(context.getSource().getPlayerOrException(),
                                                BlockPosArgument.getLoadedBlockPos(context, "hut"), true) ? 1 : 0))))
                .then(Commands.literal("found").requires(RealmCommands::isPlayer)
                        .then(Commands.argument("kingdomName", StringArgumentType.string())
                                .then(Commands.argument("townName", StringArgumentType.string())
                                        .executes(context -> guarded(context.getSource(), () -> {
                                            CommandSourceStack source = context.getSource();
                                            ServerPlayer player = source.getPlayerOrException();
                                            BlockPos pos = player.blockPosition();
                                            RealmSavedData data = RealmSavedData.get(source.getServer());
                                            Kingdom kingdom = data.found(player.getUUID(),
                                                    StringArgumentType.getString(context, "kingdomName"),
                                                    StringArgumentType.getString(context, "townName"),
                                                    new Anchor(player.serverLevel().dimension().location().toString(),
                                                            pos.getX(), pos.getY(), pos.getZ()));
                                            source.sendSuccess(() -> Component.literal("已登记王国和首城位置。请在市政厅创建殖民地并绑定首城。"), false);
                                            showKingdom(source, data, kingdom);
                                            return 1;
                                        })))))
                .then(Commands.literal("me").requires(RealmCommands::isPlayer)
                        .executes(context -> guarded(context.getSource(), () -> {
                            CommandSourceStack source = context.getSource();
                            UUID player = source.getPlayerOrException().getUUID();
                            RealmSavedData data = RealmSavedData.get(source.getServer());
                            showMember(source, data, player);
                            data.invitation(player).ifPresent(invitation -> source.sendSuccess(() ->
                                    Component.literal("收到王国邀请 ").append(id(invitation.kingdomId()))
                                            .append("。输入 /realm accept " + invitation.kingdomId() + " 加入。"), false));
                            return 1;
                        })))
                .then(Commands.literal("kingdom")
                        .then(Commands.argument("id", UuidArgument.uuid())
                                .executes(context -> guarded(context.getSource(), () -> {
                                    RealmSavedData data = RealmSavedData.get(context.getSource().getServer());
                                    var kingdom = data.kingdom(UuidArgument.getUuid(context, "id"));
                                    if (kingdom.isEmpty()) return missing(context.getSource(), "王国");
                                    showKingdom(context.getSource(), data, kingdom.get());
                                    return 1;
                                }))))
                .then(Commands.literal("town")
                        .then(Commands.argument("id", UuidArgument.uuid())
                                .executes(context -> guarded(context.getSource(), () -> {
                                    var town = RealmSavedData.get(context.getSource().getServer())
                                            .town(UuidArgument.getUuid(context, "id"));
                                    if (town.isEmpty()) return missing(context.getSource(), "首城");
                                    showTown(context.getSource(), town.get());
                                    return 1;
                                }))))
                .then(Commands.literal("member")
                        .then(Commands.argument("playerUuid", UuidArgument.uuid())
                                .executes(context -> guarded(context.getSource(), () -> {
                                    showMember(context.getSource(), RealmSavedData.get(context.getSource().getServer()),
                                            UuidArgument.getUuid(context, "playerUuid"));
                                    return 1;
                                }))))
                .then(Commands.literal("invite").requires(RealmCommands::isPlayer)
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> guarded(context.getSource(), () -> {
                                    CommandSourceStack source = context.getSource();
                                    ServerPlayer actor = source.getPlayerOrException();
                                    ServerPlayer target = EntityArgument.getPlayer(context, "player");
                                    Invitation invitation = RealmSavedData.get(source.getServer()).invite(actor.getUUID(), target.getUUID());
                                    source.sendSuccess(() -> Component.literal("已邀请 " + target.getGameProfile().getName()), false);
                                    target.sendSystemMessage(Component.literal(actor.getGameProfile().getName() + " 邀请你加入王国。接受方式：/realm accept ")
                                            .append(id(invitation.kingdomId())));
                                    return 1;
                                }))))
                .then(Commands.literal("decline").requires(RealmCommands::isPlayer)
                        .executes(context -> guarded(context.getSource(), () -> {
                            CommandSourceStack source = context.getSource();
                            RealmSavedData.get(source.getServer()).decline(source.getPlayerOrException().getUUID());
                            source.sendSuccess(() -> Component.literal("已拒绝邀请，可以接收新邀请。"), false);
                            return 1;
                        })))
                .then(Commands.literal("accept").requires(RealmCommands::isPlayer)
                        .then(Commands.argument("kingdomId", UuidArgument.uuid())
                                .executes(context -> guarded(context.getSource(), () -> {
                                    CommandSourceStack source = context.getSource();
                                    RealmSavedData data = RealmSavedData.get(source.getServer());
                                    Kingdom kingdom = data.accept(source.getPlayerOrException().getUUID(),
                                            UuidArgument.getUuid(context, "kingdomId"));
                                    source.sendSuccess(() -> Component.literal("已成为「" + kingdom.name() + "」的成员。领地施工权限由殖民地所有者在市政厅的「权限」页授予。"), false);
                                    showKingdom(source, data, kingdom);
                                    return 1;
                                })))));
    }

    private static boolean isPlayer(CommandSourceStack source) { return source.getEntity() instanceof ServerPlayer; }

    private static int help(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("/realm time 查看世界历：普通速度下约20分钟一天、48日一年，停服不补算。"), false);
        source.sendSuccess(() -> Component.literal("集体睡眠会真实模拟到清晨。/realm sleep 查看状态；参与者可用 /realm sleep cancel 中止。"), false);
        source.sendSuccess(() -> Component.literal("王国指引：首登领取建城凭证，手持右键领取开局包。背包满可腾出一格后输入 /realm charter。凭证遗失可用纸和箱子合成。"), false);
        source.sendSuccess(() -> Component.literal("/realm me 查看王国与首城。自定名称用 /realm found \"王国名\" \"首城名\"。建城后可在市政厅 8 格内用 /realm bind <x> <y> <z> 绑定。"), false);
        source.sendSuccess(() -> Component.literal("/realm kingdom <王国UUID>、/realm town <首城UUID>、/realm member <玩家UUID> 可查询。用 /realm invite <在线玩家> 邀请盟友，受邀者用 /realm accept <王国UUID> 接受或 /realm decline 拒绝。"), false);
        source.sendSuccess(() -> Component.literal("施工验收手册：纸、木棍、木炭各一件合成。对建筑核心右键检查，潜行右键申请完工；也可在近处用 /realm construction check 或 finish <x> <y> <z>。"), false);
        return 1;
    }

    private static void showKingdom(CommandSourceStack source, RealmSavedData data, Kingdom kingdom) {
        source.sendSuccess(() -> Component.literal("王国 " + kingdom.name() + " | ").append(id(kingdom.id()))
                .append(" | 创建者 ").append(id(kingdom.founder()))
                .append(" | 成员 " + kingdom.members().size() + " 人"), false);
        data.town(kingdom.firstTownId()).ifPresent(town -> showTown(source, town));
    }

    private static void showTown(CommandSourceStack source, Town town) {
        Anchor anchor = town.anchor();
        source.sendSuccess(() -> Component.literal("首城 " + town.name() + " | ").append(id(town.id()))
                .append(" | 王国 ").append(id(town.kingdomId()))
                .append(" | " + anchor.dimension() + " " + anchor.x() + " " + anchor.y() + " " + anchor.z()), false);
        source.sendSuccess(() -> Component.literal(ColonyBridge.describeBinding(RealmSavedData.get(source.getServer()), town, source.getServer())), false);
    }

    private static void showMember(CommandSourceStack source, RealmSavedData data, UUID player) {
        var membership = data.membership(player);
        source.sendSuccess(() -> {
            MutableComponent message = Component.literal("玩家 ").append(id(player));
            if (membership.isEmpty()) return message.append(" | 尚未加入王国。");
            Membership value = membership.get();
            String role = value.role() == Role.FOUNDER ? "创建者" : "成员";
            return message.append(" | " + role + " | 王国 ").append(id(value.kingdomId()));
        }, false);
    }

    private static MutableComponent id(UUID id) {
        return Component.literal(id.toString()).withStyle(style -> style.withClickEvent(
                new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, id.toString())));
    }

    private static int showTime(CommandSourceStack source) {
        try {
            var time = RealmClockSavedData.get(source.getServer()).snapshot();
            String season = switch (time.season()) { case 1 -> "春"; case 2 -> "夏"; case 3 -> "秋"; case 4 -> "冬"; default -> throw new IllegalStateException("Invalid season"); };
            String hour = String.format(java.util.Locale.ROOT, "%02d:%02d", (time.tickOfDay() / 1000 + 6) % 24,
                    time.tickOfDay() % 1000 * 60 / 1000);
            source.sendSuccess(() -> Component.literal("世界历：第 " + time.year() + " 年 · " + season + "季第 "
                    + time.dayOfSeason() + " 日（全年第 " + time.dayOfYear() + "/48 日）· 日历时刻 " + hour), false);
            return 1;
        } catch (IllegalStateException exception) {
            RealmCore.LOGGER.error("World calendar unavailable", exception);
            source.sendFailure(Component.literal("世界日历存档不可用，请联系服主查看服务端日志。"));
            return 0;
        }
    }

    private static int missing(CommandSourceStack source, String type) {
        source.sendFailure(Component.literal("找不到此" + type + " UUID。"));
        return 0;
    }

    private static int guarded(CommandSourceStack source, Action action) throws CommandSyntaxException {
        try {
            RealmSavedData.requireThread(source.getServer());
            return action.run();
        } catch (RealmException ex) {
            source.sendFailure(Component.literal(errorMessage(ex)));
            return 0;
        } catch (IllegalStateException ex) {
            RealmCore.LOGGER.error("Realm registry unavailable", ex);
            source.sendFailure(Component.literal("王国存档暂不可用，请联系服主查看服务端日志。"));
            return 0;
        }
    }

    static String errorMessage(RealmException exception) {
        return switch (exception.code()) {
            case INVALID_NAME -> "请输入 1–32 个字的名称，可用文字、数字、空格、撇号、下划线和连字符。";
            case INVALID_ANCHOR -> "首城所在维度无效。";
            case ALREADY_MEMBER -> "该玩家已加入一个王国。";
            case KINGDOM_NAME_TAKEN -> "此王国名已被使用。";
            case TOWN_NAME_TAKEN -> "此首城名已被使用。";
            case LOCATION_CLAIMED -> "这一区块已有登记的首城。";
            case NOT_MEMBER -> "你尚未加入王国。";
            case NOT_FOUNDER -> "此操作只对王国创建者开放。";
            case INVITATION_EXISTS -> "该玩家已有一条待处理邀请。";
            case NO_INVITATION -> "你没有待处理的邀请。";
            case WRONG_INVITATION -> "这条邀请来自另一个王国。";
            case UNKNOWN_KINGDOM -> "找不到该王国。";
            case INVALID_SNAPSHOT -> "王国存档校验失败，请联系服主。";
            case INVALID_COLONY -> "此殖民地的编号无效。";
            case NOT_COLONY_OWNER -> "只有当前殖民地所有者可以绑定。";
            case COLONY_ALREADY_BOUND -> "这座殖民地已绑定其他首城。";
            case TOWN_ALREADY_BOUND -> "此首城已绑定另一座殖民地。";
            case COLONY_RETIRED -> "原殖民地已删除，旧绑定无法复用。";
        };
    }

    @FunctionalInterface
    private interface Action { int run() throws CommandSyntaxException; }
}
