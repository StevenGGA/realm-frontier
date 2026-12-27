package com.steven.realmcore;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Dynamic;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

/**
 * Test-only compatibility loader: vanilla GameTestServer creates fresh level metadata on
 * every boot. Restore actual level.dat through native codecs before its loadLevel call.
 * This does not verify the ordinary DedicatedServer startup path.
 */
@EventBusSubscriber(modid = "realmcore")
public final class GameTestWorldReload {
    private GameTestWorldReload() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeLoadLevel(ServerAboutToStartEvent event) {
        MinecraftServer server = event.getServer();
        if (!(server instanceof GameTestServer)) return;
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("level.dat");
        if (Files.notExists(file)) return;
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("Test world level.dat is not a readable regular file: " + file);
        }
        try {
            Field storageField = MinecraftServer.class.getDeclaredField("storageSource");
            storageField.setAccessible(true);
            var storage = (LevelStorageSource.LevelStorageAccess) storageField.get(server);
            // getDataTag uses native data fixing and the actual level.dat, never marker data
            // or level.dat_old fallback. Corruption must fail this test boot.
            Dynamic<?> data = storage.getDataTag();
            long time = data.get("Time").asNumber().result()
                    .orElseThrow(() -> new IllegalStateException("Saved level.dat lacks numeric Time")).longValue();
            if (time < 0) throw new IllegalStateException("Saved game time is negative");
            var registries = server.registryAccess();
            var currentDimensions = registries.registryOrThrow(Registries.LEVEL_STEM);
            var contextual = RegistryOps.injectRegistryContext(data, registries);
            var savedSettings = WorldGenSettings.CODEC.parse(contextual.get("WorldGenSettings").orElseEmptyMap()).getOrThrow();
            var savedDimensions = savedSettings.dimensions().dimensions();
            // Check BEFORE native bake(): bake prefers current registry entries and could
            // otherwise silently mask a different saved dimension/generator configuration.
            if (!savedDimensions.keySet().equals(currentDimensions.registryKeySet())) {
                throw new IllegalStateException("Saved test-world dimension keys differ from current registry");
            }
            if (!(savedDimensions.get(LevelStem.OVERWORLD).generator() instanceof FlatLevelSource)
                    || !(currentDimensions.getOrThrow(LevelStem.OVERWORLD).generator() instanceof FlatLevelSource)) {
                throw new IllegalStateException("Reload compatibility layer only accepts the fixed flat GameTest world");
            }
            var ops = registries.createSerializationContext(NbtOps.INSTANCE);
            for (var entry : savedDimensions.entrySet()) {
                var saved = LevelStem.CODEC.encodeStart(ops, entry.getValue()).getOrThrow();
                var current = LevelStem.CODEC.encodeStart(ops, currentDimensions.getOrThrow(entry.getKey())).getOrThrow();
                if (!saved.equals(current)) {
                    throw new IllegalStateException("Saved test-world dimension configuration differs: " + entry.getKey().location());
                }
            }
            var configuration = WorldDataConfiguration.CODEC.parse(data).getOrThrow();
            var decoded = LevelStorageSource.getLevelDataAndDimensions(data, configuration, currentDimensions, registries);
            if (!(decoded.worldData() instanceof PrimaryLevelData restored)
                    || restored.getGameTime() != time) {
                throw new IllegalStateException("Native level.dat decoder did not preserve the saved checkpoint");
            }
            Field worldDataField = MinecraftServer.class.getDeclaredField("worldData");
            worldDataField.setAccessible(true);
            worldDataField.set(server, restored);
            if (server.getWorldData() != restored) throw new IllegalStateException("Test world metadata replacement failed");
            LogUtils.getLogger().info("TEST_NATIVE_LEVEL_RELOAD time={} source={} loader=GameTestCompatibility nativeDedicatedStartup=unverified",
                    time, file.toAbsolutePath());
        } catch (Exception error) {
            throw new IllegalStateException("Refusing to replace invalid or incompatible saved GameTest world: " + file, error);
        }
    }
}

