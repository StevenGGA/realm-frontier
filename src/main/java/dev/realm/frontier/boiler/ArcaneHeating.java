package dev.realm.frontier.boiler;

import com.simibubi.create.api.boiler.BoilerHeater;
import dev.realm.frontier.Frontier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ArcaneHeating {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Frontier.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Frontier.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Frontier.ID);

    public static final DeferredBlock<ArcaneHeaterBlock> HEATER = BLOCKS.register("arcane_heater",
        () -> new ArcaneHeaterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
            .strength(3.5f, 6f).requiresCorrectToolForDrops().sound(SoundType.COPPER)
            .pushReaction(PushReaction.BLOCK).lightLevel(s -> s.getValue(ArcaneHeaterBlock.LIT) ? 12 : 0)));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HeaterEntity>> TYPE =
        ENTITIES.register("arcane_heater", () -> BlockEntityType.Builder.of(HeaterEntity::new, HEATER.get()).build(null));

    private ArcaneHeating() {}

    public static void register(IEventBus bus) {
        ITEMS.registerSimpleBlockItem("arcane_heater", HEATER);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(ArcaneHeating::setup);
        NeoForge.EVENT_BUS.addListener(ArcaneHeating::breaking);
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            BoilerHeater.REGISTRY.register(HEATER.get(), (level, pos, state) -> {
                // A copied lit block state alone cannot supply heat. No fuel is spent on a heat query.
                boolean active = level instanceof ServerLevel w ? seconds(w, pos) > 0 : state.getValue(ArcaneHeaterBlock.LIT);
                return active ? Firing.HEAT : BoilerHeater.NO_HEAT;
            });
        });
    }

    /** Remaining time for a single plate in local block coordinates. Never loads a chunk. */
    public static int seconds(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof HeaterEntity heater)) return 0;
        return (heater.remaining(level.getGameTime()) + 19) / 20;
    }

    private static void breaking(BlockEvent.BreakEvent event) {
        if (event.getLevel().getBlockEntity(event.getPos()) instanceof HeaterEntity heater
            && (!(event.getPlayer() instanceof ServerPlayer p) || !heater.mayBreak(p))) {
            event.setCanceled(true);
        }
    }
}
