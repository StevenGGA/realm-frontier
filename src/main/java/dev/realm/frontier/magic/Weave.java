package dev.realm.frontier.magic;

import java.util.Optional;

/**
 * A bounded vector field. The wire format is also our save/book format: sign,
 * gain and a square of stable ASCII glyph identifiers in reading order. No registry
 * IDs, Java enum ordinals, executable text or untrusted numbers are decoded.
 */
record Weave(String cells, int gain, boolean reversed) {
    static final Weave EMPTY = new Weave(".........", 1, false);
    static final Weave START = new Weave(".........", 2, false);
    static final int PRACTICE = 8;

    enum Glyph {
        EMPTY('.', "空", "擦去此处的力。"),
        SEEK('a', "引", "向这一格的空间坐标牵引，越远越用力。"),
        REPEL('b', "斥", "从这一格的空间坐标向外排斥。"),
        BEAM('f', "矢", "沿视线朝这一格的方向持续发力。"),
        SPIN('s', "旋", "绕这一格的视线轴施加切向力，离轴才起旋。"),
        BRAKE('d', "定", "读取当前速度并刹车。也可抑制过冲。"),
        DRIVE('v', "驰", "顺当前速度继续加速，静止时无力。"),
        PULSE('p', "律", "沿格子方向往复推拉，每两秒一周。相邻格依次错相。"),
        ECHO('e', "续", "把上一拍的合力带到这一拍。第一拍没有记忆。");

        final char id;
        final String label;
        final String tip;

        Glyph(char id, String label, String tip) {
            this.id = id;
            this.label = label;
            this.tip = tip;
        }

        private static final Glyph[] ALL = values();

        static Glyph of(char id) {
            for (Glyph glyph : ALL) if (glyph.id == id) return glyph;
            throw new IllegalArgumentException("Invalid glyph");
        }
    }

    Weave {
        if (!validSize(cells.length()) || gain < 1 || gain > 4) throw new IllegalArgumentException("Invalid weave");
        for (int i = 0; i < cells.length(); ++i) Glyph.of(cells.charAt(i));
    }

    private static boolean validSize(int size) {
        return size == 9 || size == 25 || size == 49 || size == 81 || size == 121;
    }

    int side() { return (int) Math.sqrt(cells.length()); }

    /** Always anchor the original centre. Never silently trim an inscribed border. */
    Optional<Weave> resize(int next) {
        if (next < 3 || next > 11 || next % 2 == 0) return Optional.empty();
        int width = side(), offset = (next - width) / 2;
        char[] result = ".".repeat(next * next).toCharArray();
        for (int i = 0; i < cells.length(); i++) {
            if (cells.charAt(i) == '.') continue;
            int row = i / width + offset, col = i % width + offset;
            if (row < 0 || col < 0 || row >= next || col >= next) return Optional.empty();
            result[row * next + col] = cells.charAt(i);
        }
        return Optional.of(new Weave(new String(result), gain, reversed));
    }

    static Optional<Weave> decode(String data) {
        if (data == null || !validSize(data.length() - 2) || (data.charAt(0) != '+' && data.charAt(0) != '-')) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Weave(data.substring(2), data.charAt(1) - '0', data.charAt(0) == '-'));
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    String encode() {
        return (reversed ? "-" : "+") + gain + cells;
    }

    int load() {
        int count = 0;
        for (int i = 0; i < cells.length(); i++) if (cells.charAt(i) != '.') count++;
        return count;
    }

    int rpm() {
        return load() == 0 ? 0 : gain * (reversed ? -8 : 8);
    }

    int cost(boolean heavy) {
        return 1 + (load() == 0 ? 0 : (load() - 1) / 3 + (gain - 1) / 2) + (heavy ? 1 : 0);
    }

    String diagram() {
        StringBuilder text = new StringBuilder();
        int side = side();
        for (int i = 0; i < cells.length(); i++) {
            if (i > 0 && i % side == 0) text.append(side == 3 ? " / " : "\n");
            Glyph glyph = glyph(i);
            text.append(glyph == Glyph.EMPTY ? "·" : glyph.label);
        }
        return text.toString();
    }

    Weave with(int cell, Glyph glyph) {
        char[] next = cells.toCharArray();
        next[cell] = glyph.id;
        return new Weave(new String(next), gain, reversed);
    }

    Glyph glyph(int cell) {
        return Glyph.of(cells.charAt(cell));
    }

    /** A half-second paper experiment. Same field as a cast, no server world or skill credit. */
    V displacement(int focus, int body) {
        V initial = new V(1, 0, 3);
        V aim = new V(0, 0, 4);
        V position = initial;
        V velocity = V.ZERO;
        V previous = V.ZERO;
        for (int tick = 0; tick < 10; tick++) {
            previous = force(aim.sub(position), velocity, previous, tick, focus, body);
            velocity = velocity.add(previous).limit(1.55 + 0.07 * body);
            position = position.add(velocity);
            velocity = velocity.mul(0.98);
        }
        return position.sub(initial);
    }

    /** Local coordinates are right, up, forward, even when looking straight up. */
    record V(double x, double y, double z) {
        static final V ZERO = new V(0, 0, 0);

        V add(V b) { return new V(x + b.x, y + b.y, z + b.z); }
        V sub(V b) { return new V(x - b.x, y - b.y, z - b.z); }
        V mul(double n) { return new V(x * n, y * n, z * n); }
        double length2() { return x*x + y*y + z*z; }
        V limit(double cap) {
            double len2 = length2();
            if (!Double.isFinite(len2)) return ZERO;
            return len2 <= cap * cap ? this : mul(cap / Math.sqrt(len2));
        }
    }

    /**
     * Local error is (aim - target) in blocks. Output is an acceleration, never
     * a position or teleport. Every occupied cell reads the same immutable inputs.
     */
    V force(V error, V velocity, V previous, int ticks, int focus, int body) {
        double resolution = 0.16 + focus * 0.009;
        double ceiling = 0.30 + body * 0.032;
        if (load() == 0) {
            // Unscripted telekinesis: a damped spring, already useful at level zero.
            return error.mul(resolution).sub(velocity.mul(0.56)).limit(ceiling);
        }

        V sum = V.ZERO;
        int width = side();
        for (int i = 0; i < cells.length(); i++) {
            if (cells.charAt(i) == '.') continue;
            Glyph glyph = glyph(i);
            int x = i % width - width / 2;
            int y = width / 2 - i / width;
            V d = error.add(new V(1.5 * x, 1.5 * y, 0));
            V direction = new V(0.55 * x, 0.55 * y, 1).limit(1);
            V term = switch (glyph) {
                case SEEK -> d.mul(resolution).limit(0.55);
                case REPEL -> d.mul(-resolution).limit(0.55);
                case BEAM -> direction.mul(0.19);
                case SPIN -> new V(-d.y, d.x, 0).mul(0.14).limit(0.38);
                case BRAKE -> velocity.mul(-0.45);
                case DRIVE -> velocity.mul(0.24);
                case PULSE -> direction.mul(0.26 * Math.sin((ticks + (4 + x - y * 3) * 5) * (Math.PI / 20)));
                case ECHO -> previous.mul(0.60);
                case EMPTY -> V.ZERO;
            };
            sum = sum.add(term);
        }
        double scale = 0.65 + 0.35 * gain;
        return sum.mul(reversed ? -scale : scale).limit(ceiling * (0.9 + 0.10 * gain));
    }
}
