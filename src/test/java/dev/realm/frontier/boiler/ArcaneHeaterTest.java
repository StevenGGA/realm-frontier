package dev.realm.frontier.boiler;

/** Pure timing rules only. Tank connectivity and relocation need an in-game integration check. */
public final class ArcaneHeaterTest {
    public static void main(String[] args) {
        for (int tier = 1; tier <= 4; tier++) {
            assert Firing.duration(tier * 8) == tier * 6000;
            assert Firing.duration(-tier * 8) == tier * 6000;
        }
        for (int invalid : new int[]{0, 1, 7, -17, 33, -40, Integer.MIN_VALUE, Integer.MAX_VALUE})
            assert Firing.duration(invalid) == 0;
        assert !Firing.fits(0, 0);
        int full = Firing.duration(32);
        assert Firing.fits(2 * full, full);
        assert !Firing.fits(2 * full + 1, full);
        assert !Firing.fits(Firing.CAP, Firing.duration(8));
        long start = 4_000_000_000L;
        long expiry = start + full;
        assert Firing.remaining(expiry, start) == full;
        assert Firing.remaining(expiry, start + 20) == full - 20;
        assert Firing.remaining(expiry, expiry - 1) == 1;
        assert Firing.remaining(expiry, expiry) == 0;
        assert Firing.remaining(expiry, expiry + 500) == 0;
        assert Firing.remaining(Long.MAX_VALUE, start) == 0;
        assert Firing.remaining(Long.MIN_VALUE, start) == 0;
        assert 9 * Firing.HEAT == 18;
        System.out.println("ArcaneHeaterTest OK crystal tiers, shared duration limits, absolute expiry");
    }
}
