package mcc.live;

import dev.architectury.event.EventResult;
import dev.ftb.mods.ftbquests.events.ClaimRewardEvent;
import dev.ftb.mods.ftbquests.events.CustomTaskEvent;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.reward.CustomReward;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import dev.ftb.mods.ftbquests.quest.reward.RewardAutoClaim;
import dev.ftb.mods.ftbquests.quest.task.CustomTask;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.server.level.ServerPlayer;

/** FTB progress belongs to the team. Only Folios can issue a player's book. */
public final class FolioQuests {
    private FolioQuests() {}

    private static final long QUEST = 0x5200000000010000L;
    private static final long TASK = 0x5800000000010000L;
    private static final long REWARD = 0x5900000000010000L;
    private static final int COUNT = 100;
    private static volatile boolean initialized;

    public static synchronized void init() {
        if (initialized) return;
        CustomTaskEvent.EVENT.register(event -> {
            CustomTask task = event.getTask();
            long index = task.getId() - TASK;
            if (index >= 0 && index < COUNT && task.getQuest().getId() == QUEST + index
                    && task.getQuestFile().isServerSide()) {
                configure(task);
            }
            return EventResult.pass();
        });
        ClaimRewardEvent.Pre.EVENT.register(FolioQuests::claim);
        initialized = true;
    }

    private static void configure(CustomTask task) {
        // The bridge replays earned trials. Avoid polling 100 tasks on every player tick.
        task.setCheckTimer(0);
        task.setEnableButton(false);
        task.setMaxProgress(1L);
        task.setCheck(FolioQuests::check);
    }

    // Resolve again after file reloads and team changes. Never manufacture missing team data.
    private static TeamData teamFor(ServerQuestFile file, ServerPlayer player) {
        if (player == null || file == null || file.server != player.getServer()
                || !file.server.isSameThread() || file.isLoading() || !FTBTeamsAPI.api().isManagerLoaded()) {
            return null;
        }
        var team = FTBTeamsAPI.api().getManager().getTeamForPlayerID(player.getUUID()).orElse(null);
        return team == null ? null : file.getNullableTeamData(team.getId());
    }

    private static CustomTask taskFor(ServerQuestFile file, int n) {
        if (!(file.getTask(TASK + n) instanceof CustomTask task)
                || !(file.getReward(REWARD + n) instanceof CustomReward reward)) return null;
        Quest quest = task.getQuest();
        if (quest != file.getQuest(QUEST + n) || reward.getQuest() != quest || quest.canBeRepeated()
                || reward.isTeamReward() || !reward.getExcludeFromClaimAll()
                || reward.getAutoClaimType() != RewardAutoClaim.DISABLED) return null;
        return task;
    }

    /** Called on the server thread. False leaves the trial queued for a later replay. */
    public static boolean sync(ServerPlayer player, int n) {
        if (!initialized || n < 0 || n >= COUNT) return false;
        var file = ServerQuestFile.getInstance().orElse(null);
        TeamData team = teamFor(file, player);
        if (team == null) return false;
        CustomTask task = taskFor(file, n);
        if (task == null) return false;
        Quest quest = task.getQuest();
        if (team.isCompleted(quest)) return true;
        if (team.isLocked()) return false;
        configure(task); // Also covers a file already loaded before event registration.
        file.withPlayerContext(player, () -> task.submitTask(team, player));
        return team.isCompleted(quest);
    }

    private static void check(CustomTask.Data data, ServerPlayer player) {
        CustomTask task = data.task();
        Quest quest = task.getQuest();
        TeamData team = data.teamData();
        long index = task.getId() - TASK;
        if (index < 0 || index >= COUNT) return;
        int n = (int) index;
        var file = ServerQuestFile.getInstance().orElse(null);
        if (team.isLocked() || team != teamFor(file, player) || task != taskFor(file, n)
                || !Folios.earned(player, n) || !quest.areDependenciesComplete(team)) return;

        // A fresh positive result can supersede an early cached negative. Keep locked
        // dependencies untouched and respect exclusions, even in flexible chapters.
        if (!team.areDependenciesComplete(quest)) team.clearCachedProgress();
        if (!team.canStartTasks(quest, false)) return;
        // FTB ignores unchanged progress. Replay only the child's missing completion event.
        if (data.getProgress() == task.getMaxProgress()) team.markTaskCompleted(task);
        else data.setProgress(task.getMaxProgress());
    }

    private static EventResult claim(Reward reward, ServerPlayer player) {
        long index = reward.getId() - REWARD;
        if (index < 0 || index >= COUNT || !(reward instanceof CustomReward)) return EventResult.pass();
        int n = (int) index;
        var file = ServerQuestFile.getInstance().orElse(null);
        TeamData team = teamFor(file, player);
        if (team == null || file.getReward(REWARD + n) != reward || taskFor(file, n) == null
                || !team.isCompleted(reward.getQuest()) || !team.isRewardReadyToClaim(player.getUUID(), reward)) {
            return EventResult.interruptFalse();
        }
        // In 2101.1.42 CustomReward.claim discards CustomRewardEvent's result and
        // always succeeds. A Pre veto keeps a refused delivery claimable in FTB.
        return Folios.claim(player, n) ? EventResult.interruptTrue() : EventResult.interruptFalse();
    }
}
