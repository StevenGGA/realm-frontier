package mcc.live;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** Client-only positional effects. One small mono clip per confirmed combat event. */
final class BladeScore {
    private BladeScore() {}

    private record Cue(ResourceLocation id, float gain, double distance, float pitch) {}
    private record Event(int player, int art, long cast, int phase) {}

    // Channels 01 and 03 already have their own timing via BladeAudio.
    private static final Cue[][] CUES = new Cue[13][4];
    private static void put(int n, int phase, String name, float gain, double distance) {
        put(n, phase, name, gain, distance, 1f);
    }

    private static void put(int n, int phase, String name, float gain, double distance, float pitch) {
        CUES[n][phase] = new Cue(ResourceLocation.fromNamespaceAndPath("mcc", "score_" + name),
                                  gain, distance, pitch);
    }

    static {
        put(2,0,"titan",.64f,0);
        put(2,1,"fist",.78f,.52);
        put(2,2,"stomp",.80f,0);
        put(2,3,"quake",.85f,.76);
        put(4,0,"string",.72f,0);
        put(4,3,"sun",.86f,1);
        put(5,0,"armor",.67f,0);
        put(5,1,"round",.61f,.12);
        put(5,2,"cannon",.79f,.54);
        put(5,3,"vent",.67f,0);
        put(6,0,"array",.86f,0);
        put(6,1,"volley",.88f,.48);
        put(6,2,"rain",.86f,.36);
        put(6,3,"skyfall",1f,.79);
        put(7,0,"corona",.58f,0);
        put(7,1,"flash",.73f,.68);
        put(7,3,"bolt",.79f,0);
        put(8,0,"frost",.65f,0);
        put(8,1,"crystal",.71f,.45);
        put(8,2,"shatter",.86f,0);
        // Phase 3 is per victim. The single phase 2 event already covers the entire shatter.
        put(9,0,"gate",.71f,0);
        put(9,1,"riders",.75f,.26);
        put(9,3,"legion",.83f,.27);
        put(10,0,"vortex",.66f,.7);
        put(10,3,"collapse",.81f,.87);
        put(11,0,"star",.63f,0);
        put(11,1,"star",.60f,1,1.12f);
        put(11,2,"meteor",.69f,.35);
        put(11,3,"nova",.77f,.21);
        put(12,0,"lantern",.56f,0);
        put(12,3,"shelter",.64f,.62);
    }

    private static final LinkedHashMap<Event, Long> recent = new LinkedHashMap<>();
    private static WeakReference<ClientLevel> scene = new WeakReference<>(null);
    private static int remoteCount;
    private static long remoteWindow;

    static void play(BladeShow.Scene s) {
        if (s.n < 1 || s.n >= CUES.length || s.p < 0 || s.p >= 4) return;
        Cue cue = CUES[s.n][s.p];
        if (cue == null) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel world = mc.level;
        if (world == null || mc.player == null || mc.isPaused()) return;
        if (world != scene.get()) {
            scene = new WeakReference<>(world);
            recent.clear();
            remoteCount = 0;
        }

        long now = world.getGameTime();
        Event event = new Event(s.who, s.n, s.cast, s.p);
        Long previous = recent.get(event);
        // A freeze pulse can send multiple targets at once. Use one sound per cast.
        if (previous != null && (s.n == 8 || now - previous < 2)) return;

        boolean local = s.local();
        Vec3 source = s.o.lerp(s.at, cue.distance).add(0, .85, 0);
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        double distance = eye.distanceTo(source);
        if (!Double.isFinite(distance)) return;
        if (local && distance > 16) {
            // Preserve direction even for a detached camera or a 96-block bow hit.
            source = eye.lerp(source, 16 / distance);
        } else if (!local) {
            if (distance > 31) return;
            if (now >= remoteWindow + 4 || now < remoteWindow) {
                remoteWindow = now;
                remoteCount = 0;
            }
            if (remoteCount >= 3) return;
        }
        var sound = mc.getSoundManager();
        if (sound.getSoundEvent(cue.id) == null) return;
        if (!local) remoteCount++;
        if (recent.size() >= 48) recent.pollFirstEntry();
        recent.put(event, now);
        sound.play(new SimpleSoundInstance(cue.id, SoundSource.PLAYERS,
            cue.gain * (local ? 1f : .56f), cue.pitch, SoundInstance.createUnseededRandom(),
            false, 0, SoundInstance.Attenuation.LINEAR, source.x, source.y, source.z, false));
    }
}
