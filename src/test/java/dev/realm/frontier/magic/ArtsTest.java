package dev.realm.frontier.magic;

import dev.realm.frontier.magic.Practice.Art;
import dev.realm.frontier.magic.Weave.Glyph;
import dev.realm.frontier.magic.Weave.V;
import net.minecraft.nbt.CompoundTag;

/** Offline checks for the same plate, bindings, reserve and trigger gate used by player events. */
public final class ArtsTest {
    private static final Weave PUSH = Weave.START.with(4,Glyph.BEAM);
    private static final Weave PULL = new Weave(PUSH.cells(),3,true);
    private static int checks;

    public static void main(String[] args) {
        expansion();
        body();
        training();
        triggers();
        engraving();
        System.out.println("ArtsTest passed " + checks + " checks.");
    }

    private static void check(boolean result, String reason) {
        if (!result) throw new AssertionError(reason);
        ++checks;
    }

    private static void learn(Practice path, Weave w, int slot) {
        path.edit(w);
        check(path.select(Practice.TRIAL), "viable draft");
        for (int i=0; i<Weave.PRACTICE; ++i) path.observe(w);
        check(path.save(slot), "save earned form");
    }

    private static void expansion() {
        check(PUSH.encode().equals("+2....f...."), "legacy code");
        Weave pulse = PUSH.with(2,Glyph.PULSE).with(7,Glyph.SPIN);
        for (int width = 3; width <= 11; width += 2) {
            Weave w = pulse.resize(width).orElseThrow();
            check(w.side() == width && w.glyph(width*width/2) == Glyph.BEAM, "centre retained");
            check(w.resize(3).orElseThrow().equals(pulse), "contraction is lossless");
            check(Weave.decode(w.encode()).orElseThrow().equals(w), "book/slot round-trip");
            check(w.displacement(4,5).equals(pulse.displacement(4,5)), "preserve motion, including pulse phase");
            check(w.with(0,Glyph.DRIVE).resize(width-2).isEmpty(), "never trim inscribed border");
            var path = new Practice(new CompoundTag());
            path.edit(w);
            if (width > 3) {
                path.train(true, Practice.threshold(width-3)-1);
                check(!path.select(Practice.TRIAL) && StudyStatus.inspect(path).stage() == StudyStatus.Stage.OVER_LIMIT,
                    "larger borrowed or gifted plate cannot bypass focus");
                path.train(true,1);
            }
            check(path.maxSide() == width && path.viable(w), "gain a ring every two ranks");
            int capacity = path.capacity(w), size = width * width;
            check(path.viable(new Weave("f".repeat(capacity) + ".".repeat(size-capacity), 2, false)), "occupancy at capacity");
            check(!path.viable(new Weave("f".repeat(capacity+1) + ".".repeat(size-capacity-1), 2, false)), "capacity enforced");
            learn(path,w,1);
            check(path.bind(Art.STEP,w) && path.form(Art.STEP).equals(w), "large plate binds");
        }
        for (int invalid : new int[]{-1,0,2,4,6,8,10,12,13,32}) {
            check(PUSH.resize(invalid).isEmpty(),"invalid side");
            check(Weave.decode("+2"+".".repeat(invalid*invalid)).isEmpty(), "invalid size");
        }
        check(Weave.decode("-3" + ".".repeat(120) + "!").isEmpty(),"invalid outer glyph");
    }

    private static void body() {
        var player = new CompoundTag();
        var path = new Practice(player);
        path.edit(PUSH);
        check(path.select(Practice.TRIAL) && !path.bind(Art.STRIKE,PUSH), "trial cannot bind");
        learn(path,PUSH,1);
        for (Art art : Art.values()) check(path.bind(art,PUSH), "bind learned spell");
        learn(path,PULL,2);
        check(!path.bind(Art.STRIKE,PUSH), "stale selection rejected");
        check(path.bind(Art.STRIKE,PULL) && path.select(0), "switch strike then free aim");
        Practice loaded = new Practice(player.copy());
        check(loaded.form(Art.STRIKE).equals(PULL) && loaded.form(Art.WARD).equals(PUSH), "separate bindings persist");
        loaded.unbind(Art.WARD);
        check(loaded.bound(Art.WARD) == 0 && loaded.bound(Art.STEP) == 1, "unbind individually");
        learn(loaded,PUSH.with(1,Glyph.SEEK),1);
        check(loaded.bound(Art.BREATH) == 0 && loaded.bound(Art.STEP) == 0
            && loaded.bound(Art.STRIKE) == 2, "overwriting a slot never changes an equipped action silently");
    }

    private static void training() {
        var data = new CompoundTag();
        var path = new Practice(data);
        path.accumulate(true,4);
        check(path.digest(true,24) == 0 && path.xp(true)==0, "no passive xp");
        learn(path,PULL,1);
        check(path.bind(Art.BREATH,PULL), "equip breathing");
        int before = path.energy();
        path.accumulate(true,2);
        path.accumulate(false,1);
        check(path.stored(true) == 3 && path.stored(false) == 2 && path.energy() == before-5*PULL.cost(false),
            "extra point at high gain, both pools pay");
        path = new Practice(data.copy());
        check(path.digest(true,2) == 2 && path.xp(true)==2 && path.stored(true)==1, "short rest");
        path.toggleArts();
        path.accumulate(true,2);
        check(path.digest(true,24)==1 && path.digest(false,24)==2 && path.digest(false,24)==0, "rest after disabling, no double spend");
        path.toggleArts();
        path.accumulate(false,Integer.MAX_VALUE);
        check(path.stored(false)==Practice.RESERVE, "reserve cap");
        path.expend(path.energy());
        path.accumulate(true,2);
        check(path.stored(true)==0,"no bonus without energy");
        path.train(false,Integer.MAX_VALUE);
        check(path.digest(false,24)==0 && path.xp(false)==Practice.threshold(Practice.MAX), "no overflow at mastery");
    }

    private static void triggers() {
        var path = new Practice(new CompoundTag());
        var gate = new Arts.Cooldowns();
        check(gate.spend(path,Art.STRIKE,PUSH,0), "first strike");
        check(!gate.spend(path,Art.STRIKE,PULL,0) && !gate.spend(path,Art.STRIKE,PUSH,7)
            && path.energy()==path.maxEnergy()-Arts.cost(Art.STRIKE,PUSH), "one sweep/weapon/body charge");
        check(gate.spend(path,Art.STRIKE,PUSH,8) && gate.spend(path,Art.STEP,PUSH,8), "distinct actions");
        path.toggleArts();
        check(!gate.spend(path,Art.STEP,PUSH,20), "sheathed");
        path.toggleArts();
        check(!gate.spend(path,Art.WARD,PUSH.resize(11).orElseThrow(),21), "check wielder's focus");
        path.expend(path.energy());
        check(!gate.spend(path,Art.STEP,PUSH,50), "out of energy");
        check(Arts.motion(PUSH,V.ZERO,0,0).z()>0 && Arts.motion(PULL,V.ZERO,0,0).z()<0, "push and pull");
        check(Arts.absorbed(Weave.START.with(4,Glyph.BRAKE),5,0,0) > 0
            && Arts.absorbed(PULL,5,0,0)==0 && Arts.absorbed(PUSH,100,0,0)<=2.5, "directional and capped ward");
        check(Arts.leap(Weave.START.with(1,Glyph.BEAM),V.ZERO,0,0).y() > Arts.leap(PUSH,V.ZERO,0,0).y(), "upper row lifts");
        for (Glyph g : Glyph.values()) {
            for (boolean reverse : new boolean[]{false,true}) {
                Weave w = new Weave(Character.toString(g.id).repeat(33)+".".repeat(88),4,reverse);
                V v = Arts.leap(w,new V(.2,.42,.3),8,8);
                check(v.length2() <= .3600001 && v.y() <= .37 && v.y() >= -.2, "bounded jump");
                check(Arts.motion(w,V.ZERO,8,8).length2() < 1.83, "bounded melee");
            }
        }
    }

    private static void engraving() {
        check(Temper.weaponId("tconstruct","cleaver") && Temper.weaponId("tconstruct","sword")
            && !Temper.weaponId("other","sword") && !Temper.weaponId("tconstruct","ingot"), "scoped optional tool ids");
        var data = new CompoundTag();
        data.putString("materials","unchanged");
        Weave w = PUSH.resize(11).orElseThrow().with(120,Glyph.ECHO);
        Temper.write(data,w,"云§\n弦",true);
        check(Temper.read(data.copy()).equals(w) && data.getString("materials").equals("unchanged"), "copy field without replacing tool data");
        check(data.getCompound(Temper.KEY).getString("name").equals("云弦"), "clean item lore");
        data.getCompound(Temper.KEY).putString("pattern","corrupt");
        check(Temper.read(data).equals(Weave.EMPTY), "bad engraving cannot trigger");
        data.remove(Temper.KEY);
        check(Temper.read(data).equals(Weave.EMPTY) && data.getString("materials").equals("unchanged"), "independent removal");
    }
}
