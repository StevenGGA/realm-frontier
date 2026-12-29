package mcc.live;

/** Shared by the equipment check and the codex. No client or server class dependencies. */
public final class LegacyRules {
    private LegacyRules() {}

    public static boolean soulAllowed(String id) {
        if (id == null) return false;
        return switch (id) {
            case "mcc:legacy_02", "mcc:legacy_06", "mcc:legacy_07", // vortex, garden, anchor
                 "mcc:legacy_08", // workshop, restricted to spell engraving by DLegacy.mode
                 "mcc:legacy_10", "mcc:legacy_11", "mcc:legacy_12" -> true;
            default -> false;
        };
    }

    public static boolean soulAllowed(int n) {
        return soulAllowed("mcc:legacy_" + (n < 10 ? "0" : "") + n);
    }
}
