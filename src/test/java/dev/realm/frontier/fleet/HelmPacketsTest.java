package dev.realm.frontier.fleet;

import static dev.realm.frontier.fleet.HelmPackets.*;
import io.netty.buffer.Unpooled;

/** No physical client or active world needed to check the wire and focus/heartbeat contract. */
public final class HelmPacketsTest {
    private static int checks;

    private static void check(boolean yes, String what) {
        if (!yes) throw new AssertionError(what);
        ++checks;
    }

    public static void main(String[] args) {
        check(normalize(128 | EXIT) == BRAKE && normalize(-1) == BRAKE, "unknown flags");
        check(normalize(FORWARD | BACK) == BRAKE && normalize(BACK | LEFT) == (BACK | LEFT), "reverse");
        check(normalize(FORWARD | LEFT | RIGHT) == FORWARD, "opposite turn commands");
        var buffer = Unpooled.buffer(128);
        try {
            for (int bits = 0; bits <= 63; bits++) {
                var control = new Control(-321, bits);
                Control.CODEC.encode(buffer, control);
                check(buffer.readableBytes() <= 6 && Control.CODEC.decode(buffer).equals(control) && !buffer.isReadable(), "control");
                buffer.clear();
                int value = normalize(bits);
                check(value == normalize(value) && ((bits & EXIT) == 0 || value == EXIT), "priority/idempotent");
                check((bits & BRAKE) == 0 || value == EXIT || value == BRAKE, "brake");
            }
            for (var state : new Status[]{
                    new Status(0,"",0,0,0), new Status(56,"北汐号",-25,-90,190),
                    new Status(Integer.MAX_VALUE, "🚢".repeat(96), 60, 720, Integer.MAX_VALUE)}) {
                Status.CODEC.encode(buffer, state);
                check(state.title().length() <= 64 && Status.CODEC.decode(buffer).equals(state) && !buffer.isReadable(), "status");
                buffer.clear();
            }
        } finally { buffer.release(); }

        var status = new Status(4,"\n北汐号\t",-11,-90,-5);
        check(status.title().equals("北汐号") && status.bearing() == 270 && status.fuel() == 0, "bounded instruments");
        var controls = new Controls();
        check(controls.tick(true, FORWARD, false) == BRAKE, "takeover with movement held");
        check(controls.tick(true, 0, false) == 0, "neutral");
        check(controls.tick(true, FORWARD | RIGHT, false) == (FORWARD | RIGHT), "turn");
        for (int i = 1; i < 5; i++)
            check(controls.tick(true, FORWARD | RIGHT, false) == Controls.SILENT, "no repeat until heartbeat");
        check(controls.tick(true, FORWARD | RIGHT, false) == (FORWARD | RIGHT), "heartbeat");
        check(controls.tick(false, FORWARD, true) == BRAKE, "menu brakes and ignores exit key");
        for (int i = 1; i < 5; i++)
            check(controls.tick(false, 0, false) == Controls.SILENT, "inactive");
        check(controls.tick(false, 0, false) == BRAKE, "menu heartbeat");
        check(controls.tick(true, BACK, false) == Controls.SILENT && controls.waiting(), "release keys on resume");
        check(controls.tick(true, 0, false) == 0 && !controls.waiting(), "rearmed");
        check(controls.tick(true, BACK, false) == BACK, "resumed movement");
        check(controls.tick(true, LEFT, true) == EXIT && controls.tick(true, FORWARD, false) == Controls.SILENT
            && controls.sent() == EXIT, "exit latched until acknowledged");
        System.out.println("HelmPacketsTest OK " + checks + " payload, control, focus and heartbeat checks");
    }
}
