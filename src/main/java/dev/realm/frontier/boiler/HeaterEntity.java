package dev.realm.frontier.boiler;

import dev.realm.frontier.Frontier;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** No inventory. Sable moves the expiry time; ordinary block loot is an uncharged heater. */
final class HeaterEntity extends BlockEntity {
    private UUID owner;
    private long until;

    HeaterEntity(BlockPos pos, BlockState state) {
        super(ArcaneHeating.TYPE.get(), pos, state);
    }

    void placedBy(ServerPlayer player) {
        if (owner == null && !player.isFakePlayer()) {
            owner = player.getUUID();
            setChanged();
        }
    }

    boolean mayBreak(ServerPlayer p) {
        return (owner == null || owner.equals(p.getUUID())) && Frontier.allowedOnShip(p, worldPosition);
    }

    int remaining(long now) {
        return Firing.remaining(until, now);
    }

    void extend(long now, int duration) {
        until = now + remaining(now) + duration;
        setChanged();
    }

    static void tick(Level level, BlockPos pos, BlockState state, HeaterEntity heater) {
        boolean active = heater.remaining(level.getGameTime()) > 0;
        if (state.getValue(ArcaneHeaterBlock.LIT) != active) {
            // Notify the tank above so its cached BoilerData gets reevaluated.
            level.setBlockAndUpdate(pos, state.setValue(ArcaneHeaterBlock.LIT, active));
        }
    }

    @Override public boolean onlyOpCanSetNbt() { return true; }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putLong("BurnUntil", until);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        until = tag.getLong("BurnUntil");
    }
}
