package dev.realm.frontier.world;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import static dev.realm.frontier.world.WorldLedger.Goods.IRON;

/** Two visits in one isolated smoke client. Only the actual ledger's outgoing mail is changed. */
public final class NationProof {
    private NationProof() {}
    private record Identity(int id, String name, int type, int x, int z) {}
    private record Proof(WeakReference<WorldLedger> previous, UUID player, long seed,
                         List<Identity> towns, String body, long due, long step, int iron) {}
    private static Proof proof;

    private static void require(boolean pass, String why) {
        if (!pass) throw new AssertionError("NationProof " + why);
    }

    public static void check(ServerPlayer p, BlockPos centre, boolean reload) {
        require(p.server.isSameThread(), "requires server thread");
        WorldLedger a = WorldLife.sim(p);
        UUID id = p.getUUID();
        require(a.seed == p.server.overworld().getSeed(), "wrong world seed");
        require(a.towns.size() == 6, "expected six seeded towns");
        List<Identity> towns = a.towns.stream()
                .map(t -> new Identity(t.id, t.name, t.type, t.x, t.z)).toList();
        for (int i = 0; i < 6; i++) {
            var t = a.towns.get(i);
            require(t.id == i && t.type == i && t.owner == null && t.tier >= 1 &&
                    a.nearest(t.x, t.z) == t, "invalid town " + i);
            require(t.treasury >= 0 && t.stock.length == WorldLedger.GOODS.length, "town accounts " + i);
            for (var g : WorldLedger.GOODS) require(t.units(g) >= 0, "negative " + g);
        }
        var src = a.towns.get(0);
        var dst = a.towns.get(1);
        int before = dst.units(IRON);
        if (!reload) {
            require(a.towns.stream().map(t -> t.ruler).distinct().count() == 6, "initial rulers");
            require(a.towns.stream().map(t -> t.tier).distinct().count() == 3, "initial tiers");
            dst.add(IRON, 3);
            require(dst.units(IRON) == before + 3, "credit stock");
            a.report(src, dst, id);
            dst.add(IRON, -3);
            require(dst.units(IRON) == before, "debit stock");
            var message = a.mail.getLast();
            require(id.equals(message.to) && message.src == 0 && message.dst == 1 && message.due > a.step
                    && message.body.contains(dst.name) && message.body.contains("铁锭 " + (before + 3) + "，"),
                    "dispatch did not snapshot inventory");
            proof = new Proof(new WeakReference<>(a), id, a.seed, towns, message.body, message.due, a.step, before);
            WorldLife.dirty(p);
        } else {
            require(proof != null && proof.previous.get() != a, "expected reloaded ledger");
            require(id.equals(proof.player) && a.seed == proof.seed && towns.equals(proof.towns),
                    "player or town identity changed");
            require(a.step >= proof.step && (a.step != proof.step || before == proof.iron), "inventory rollback");
        }
        long pending = a.mail.stream().filter(m -> id.equals(m.to) && m.src == 0 && m.dst == 1
                && m.due == proof.due && proof.body.equals(m.body)).count();
        long delivered = a.inbox.getOrDefault(id, List.of()).stream().filter(proof.body::equals).count();
        require(pending + delivered == 1 && pending == (a.step < proof.due ? 1 : 0), "missing or duplicate report");
        System.out.println("REALM_PROOF NATIONS reload=" + reload + " towns=6 step=" + a.step
                + " stockRoundTrip=3 pending=" + pending + " delivered=" + delivered);
    }
}
