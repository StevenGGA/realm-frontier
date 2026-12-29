package mcc.live;

/** Third-person keys in seconds and degrees. Right-hand authoring, mirrored at render time.
 * Lean/turn/bank move the pelvis and shoulders together, gaze is relative to the horizon.
 * Each arm is pitch/yaw/roll. A positive stride puts the main-hand foot forward.
 * Wrist is the extra rotation of a blade around the hand, not around the shoulder.
 */
record BladePose(double time, double lean, double turn, double bank, double gaze,
                 double ax, double ay, double az, double bx, double by, double bz,
                 double stride, double spread, double wrist) {
    static double ease(double t) {
        t = Math.clamp(t, 0, 1);
        return t*t*(3-2*t);
    }
    BladePose mix(BladePose b, double t) {
        double a = 1-t;
        return new BladePose(a*time+t*b.time, a*lean+t*b.lean, a*turn+t*b.turn, a*bank+t*b.bank, a*gaze+t*b.gaze,
                a*ax+t*b.ax, a*ay+t*b.ay, a*az+t*b.az, a*bx+t*b.bx, a*by+t*b.by, a*bz+t*b.bz,
                a*stride+t*b.stride, a*spread+t*b.spread, a*wrist+t*b.wrist);
    }
    private static BladePose key(double t, int lean, int turn, int bank, int gaze,
                                 int ax, int ay, int az, int bx, int by, int bz,
                                 int stride, int spread, int wrist) {
        return new BladePose(t,lean,turn,bank,gaze,ax,ay,az,bx,by,bz,stride,spread,wrist);
    }
    private static BladePose sample(BladePose[] keys,double t) {
        if (t<=keys[0].time) return keys[0];
        for (int i=1;i<keys.length;i++) {
            BladePose a=keys[i-1], b=keys[i];
            if (t<=b.time) return a.mix(b,ease((t-a.time)/(b.time-a.time)));
        }
        return keys[keys.length-1];
    }

    // 万剑归宗. Low draw, present, raise, diagonal cut, returning sweep, cross-cut,
    // rising backhand and suspended overhead chop. Release points are server cues.
    private static final BladePose[] SWORDS = {
        //    t    lean turn bank gaze    main arm       free arm     stride spread wrist
        key(0,       6, 18,-3, 10,    -34,-32,-14,    -26,  8, -6,    -9,  6,  25),
        key(.20,    16, 33,-6, 14,    -55,-42,-18,    -48, 26, -8,   -17, 12,  44),
        key(.43,     7,-14, 3, -2,   -102, 18,  9,    -83, 16,-22,   -12, 12,  38),
        key(.72,    -8,-24, 6,-25,   -166,  6,-10,   -105, -9,-32,    -8,  9,  79),
        key(.86,    -6,-31, 7,-14,   -158, 24,-21,    -91,-19,-35,    -9, 11,  72),
        key(1.02,   14, 19,-5,  0,    -88,-14,  7,    -47,-22,-39,    18, 15,  75),
        key(1.17,   21, 36,-8,  5,    -58,-43,-12,     16,-13,-42,    24, 17,  75),
        key(1.50,   12, 31,-6, -2,    -49,-32,-18,     -8,-19,-33,    20, 14,  49),
        key(1.82,    8, 39,-5, -4,    -56,-43,-22,    -58,-23,-33,    15, 14,  67),
        key(2.00,    5, -7, 3,  0,    -94,  8, 10,    -94, 17, -6,    -6, 14,  83),
        key(2.16,   -4,-42, 9, -7,   -114, 49, 16,    -93, 29, -7,   -18, 15,  65),
        key(2.54,    2,-32, 7, -8,   -127, 37, 10,    -70, 22,-14,   -15, 11,  57),
        key(2.81,   -5,-39, 9,-12,   -149, 31, -9,   -101, 19,-10,   -18, 14,  63),
        key(3.00,   13, 14,-4,  1,    -97,-12,-18,    -62,-29,-26,    14, 15,  91),
        key(3.15,   22, 29,-9,  6,    -62,-26,-27,     13,-14,-55,    24, 18,  96),
        key(3.54,   11, 17,-4, -5,    -77,-33, -9,    -46,-27,-37,    16, 13,  61),
        key(3.80,   15, 23,-5, -1,    -43,-24,-12,    -94,-25,-18,    18, 15,  57),
        key(4.00,    6, -5, 4, -6,   -104,  4, 13,   -104, 20, -8,     2, 15,  71),
        key(4.14,   -8,-29, 7,-18,   -143, 32,  0,   -110, 33,-16,   -16, 12,  55),
        key(4.50,    5,-18, 4,-12,   -126, 14,  0,   -105, 24, -7,   -14, 14,  47),
        key(4.76,  -13,-31, 8,-29,   -179,  4, -8,   -138, 27, 15,   -15, 11,  89),
        key(4.84,  -11,-27, 6,-23,   -185, -2, -9,   -139, 24, 13,   -12, 12,  84),
        key(5.00,   25, 18,-6,  5,    -84,-12, -6,    -48, -5,-28,    24, 17,  89),
        key(5.09,   32, 26,-9, 10,    -58,-18, -4,     14,-16,-41,    29, 20,  76),
        key(5.24,   28, 24,-7,  3,    -65,-19, -2,      3,-19,-34,    26, 18,  72),
        key(5.46,   19, 19,-6, -3,    -68,-13,  2,    -22,-13,-28,    21, 14,  59),
        key(5.66,    4,-19, 4, -6,    -94, 31, 11,    -49, 14,-11,    -6, 11,  38),
        key(5.84,    6, 20,-4,  6,    -41,-28,-14,    -31, 13,-10,    -9,  8,  20)
    };
    private static final BladePose[] DRAW = {
        key(0,    8, 14,-3, 7, -39,-24,-14, -41, 11, -8, -9, 8,31),
        key(.23, 18, 45,-7, 5, -53,-45,-22, -35, 21,-19,-18,14,58),
        key(.35, 10, -8, 3, 0, -90,  8,  6, -62, 16,-17,  9,14,88),
        key(.44,  6,-48, 6,-5,-106, 52,  8,  17,  6,-44, 21,14,86),
        key(.68,  3,-39, 5,-3, -95, 48,  4,   7,  0,-38, 19,12,71),
        key(1.0,  5, 20,-3, 7, -39,-32,-14, -21, 10,-11, -6, 7,34)
    };
    private static final BladePose[] FLURRY = {
        key(0,   12, 24,-5, 2, -55,-29,-18, -38,  3,-18, 11,10,56),
        key(.15,  3,-29, 6,-4,-122, 31, 11, -87, 24, -4,-15,12,82),
        key(.30, 17, 33,-6, 3, -72,-36,-19,  12,-12,-37, 18,14,88),
        key(.45, -2,-25, 6,-6,-148, 15,-11, -87, 26, -8,-13,10,66),
        key(.60, 12, 24,-5, 2, -55,-29,-18, -38,  3,-18, 11,10,56)
    };
    private static final BladePose[] BOW = {
        key(0,    4, 27,-2, 1, -90,-18, 3,-103, 43,-12,14,11,0),
        key(.10, -4, 35,-4,-4, -99,-23, 2,-104, 48,-15,17,12,0),
        key(.21,-10, 42,-6,-7,-106,-30, 2, -84,-35,-61,21,11,0),
        key(.47, -2, 39,-3,-2, -90,-26, 4, -51,-38,-52,19,12,0),
        key(.94,  4, 12,-2, 2, -45, -7,11, -20,-11,-18, 8, 7,0)
    };
    private static final BladePose[] TITAN = {
        key(0,   13,  7,-2, 8, -53,-21, -8, -53, 21,  8,  8,12,0),
        key(.23, 23,  0, 0,13, -81,-32,-12, -81, 32, 12, 14,18,0),
        key(.55,-11, -4, 2,-26,-126, 29, 59,-126,-29,-59,  8,14,0),
        key(.97,  6,-17, 4, -5, -38, 17, 29, -75, 12,-22,-13,16,0)
    };
    private static final BladePose[] SWEEP = {
        key(0,    6,-17, 4,-5, -38, 17,29, -75,12,-22,-13,16,0),
        key(.11,  3,-46, 6,-6,-102, 43,37, -83,22,  2,-22,18,0),
        key(.29, 18, 41,-8, 5, -77,-40,-9,  22,-6,-52, 22,20,0),
        key(.74,  6,-17, 4,-5, -38, 17,29, -75,12,-22,-13,16,0)
    };
    private static final BladePose[] MACHINE = {
        key(0,   10,  0, 0,12, -61,-32,-8,-61,32, 8, 3,10,0),
        key(.19, 15,  0, 0,18, -92,-35,-8,-92,35, 8, 8,15,0),
        key(.41, -6,  8,-3,-7, -72, 21,34,-72,-21,-34,11,16,0),
        key(.66,  8, 19,-2,-3, -86,-12, 4,-62,21,-7,14,12,0)
    };
    private static final BladePose[] DASH = {
        key(0,   -9,-11, 4,-19,-157,  8,-9,-69,-32,-40,-10, 9,0),
        key(.14, 32, 25,-8, -6,-119,-14, 5, 51,-12,-33, 34,11,0),
        key(.31, 24, 18,-6, -4,-107,-11, 4, 33,-14,-35, 26,13,0),
        key(.74, -9,-11, 4,-19,-157,  8,-9,-69,-32,-40,-10, 9,0)
    };
    private static final BladePose[] ICE = {
        key(0,   10,  0, 0,13, -78,-26,-7, -78,26, 7, 5, 8,0),
        key(.43,-10,  0, 0,-23,-141,12,16,-141,-12,-16, 8,10,0),
        key(.69, -6,  0, 0,-13,-145,18,37,-145,-18,-37, 9,13,0),
        key(.81, 25,  0, 0, 17, -56,17,27, -56,-17,-27,17,22,0),
        key(1.3,  9,  0, 0,  0, -48,17,42, -48,-17,-42,10,16,0)
    };
    private static final BladePose[] SOULS = {
        key(0,   12, 14,-4, 8, -54,-17,-12, -48,19,-11,10, 8,0),
        key(.44, -6,-28, 8,-9,-106, 14, 40,-121, 9,-14,-9,11,0),
        key(.72, 10, 23,-5, 1, -89,-16,  6, -21,-22,-44,17,15,0),
        key(1.1,  4,  0, 0,-3, -81, 11, 40, -81,-11,-40,9,13,0)
    };
    private static final BladePose[] ABYSS = {
        key(0,    8,-15, 4, 0, -55, 22,30, -56,-23,-22,-10,10,0),
        key(.36, 16, 15,-4, 3,-103, -6,15, -99, 15,-16, 17,14,0),
        key(1.1,  8,  4,-1,-4, -84,-13, 9, -84, 13, -9, 12,13,0),
        key(2.8, -8,-12, 2,-9, -68,-22,-8, -68, 22,  8, -9,10,0)
    };
    private static final BladePose[] STAR = {
        key(0,    3, -8, 2, -7, -87,11,19, -41,-23,-22,-9, 9,0),
        key(.20, -6,-23, 6,-25,-158,12,-5,-103, 23, -9,-13,11,0),
        key(.43, 11, 24,-4,  4, -66,-9, 9,   6,-12,-33, 16,14,0),
        key(.78,  3, -8, 2, -7, -87,11,19, -41,-23,-22,-9, 9,0)
    };
    private static final BladePose[] LIGHTS = {
        key(0,    9,  0, 0, 12,-41,-16,-6,-41, 16, 6, 2, 6,0),
        key(.38, 12,  0, 0, 16,-70,-26,-7,-70, 26, 7, 5, 9,0),
        key(.84, -6,  0, 0,-19,-125,-15,7,-125,15,-7, 6, 9,0),
        key(1.3, -3,  0, 0, -9,-105, 31,31,-105,-31,-31,5,11,0),
        key(1.8,  2,  0, 0, -3,-35, 14,23,-35,-14,-23,3, 8,0)
    };
    private static final BladePose[] SLAM = {
        key(0,    1, 0, 0, -4, -74, 16,27, -74,-16,-27, 9,14,0),
        key(.14,-10, 0, 0,-19,-166,  5,-8,-166, -5,  8, 6,13,0),
        key(.31, 28, 0, 0, 15, -64, -8, 6, -64,  8, -6,21,21,0),
        key(.66, 12, 0, 0,  4, -43, 13,32, -43,-13,-32,13,15,0)
    };
    private static final BladePose[] BURST = {
        key(0,   15, 0, 0, 8,-66,-22,-9,-66, 22, 9, 9,13,0),
        key(.19,-12, 0, 0,-13,-97,38,42,-97,-38,-42,13,18,0),
        key(.55,  2, 0, 0,-3,-52, 23,33,-52,-23,-33, 8,12,0)
    };

    static BladePose at(int n, int p, double t) {
        return switch(n) {
            case 1 -> sample(DRAW,t);
            case 2 -> sample(p==0?TITAN:p==1?SWEEP:SLAM,t);
            case 3 -> p==3 ? sample(SWORDS,4.5+t*1.33) : sample(FLURRY,t);
            case 4 -> sample(BOW,t);
            case 5 -> {
                if(p==3) yield sample(BURST,t);
                BladePose ready=sample(MACHINE,p==0?t:1);
                double kick=Math.pow(Math.sin(Math.PI*Math.min(1,t/(p==2?.41:.22))),2);
                yield p==0 ? ready : ready.mix(p==1
                    ? key(0,-4,28,-5,-4,-103,-16,3,-68,27,-9,15,14,0)
                    : key(0,-16,5,4,-8,-109,-14,8,-85,13,-17,20,16,0),kick);
            }
            case 6 -> sample(SWORDS,t);
            case 7 -> p==3 ? sample(SLAM,t) : sample(DASH,p==0?0:t);
            case 8 -> p>=2 ? sample(BURST,t) : sample(ICE,t);
            case 9 -> p==3 ? sample(BURST,t) : sample(SOULS,p==0?t:t+.45);
            case 10 -> sample(p==3?BURST:ABYSS,t);
            case 11 -> sample(p>=2?SLAM:STAR,t);
            case 12 -> sample(p==3?BURST:LIGHTS,t);
            default -> throw new IllegalArgumentException("unknown art "+n);
        };
    }
}
