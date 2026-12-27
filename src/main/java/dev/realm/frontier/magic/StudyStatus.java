package dev.realm.frontier.magic;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** A read-only view for the folio. Opening the home page must not install or change a draft. */
public record StudyStatus(Stage stage, int beats, int rpm) {
    public enum Stage { EMPTY, DRAFT, OVER_LIMIT, TRIAL, READY, LIBRARY, SELECTED }

    public static StudyStatus read(ServerPlayer player) {
        var tag = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return inspect(new Practice(tag.getCompound(Practice.KEY)));
    }

    static StudyStatus inspect(Practice path) {
        Weave draft = path.draft();
        int rpm = path.motorRPM();
        Stage stage;
        if (rpm != 0) stage = Stage.SELECTED;
        else if (path.knows(draft)) stage = Stage.LIBRARY;
        else if (path.viable(draft) && path.progress() == Weave.PRACTICE) stage = Stage.READY;
        else if (path.viable(draft) && path.selected() == Practice.TRIAL) stage = Stage.TRIAL;
        else if (draft.load() > 0 && !path.viable(draft)) stage = Stage.OVER_LIMIT;
        else if (draft.load() != 0) stage = Stage.DRAFT;
        else {
            stage = Stage.EMPTY;
            for (int i = 1; i <= Practice.SLOTS; i++) {
                if (path.viable(path.slot(i))) {
                    stage = Stage.LIBRARY;
                    break;
                }
            }
        }
        return new StudyStatus(stage, path.progress(), rpm);
    }
}
