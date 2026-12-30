/*
 * MCC 1.0 Alpha 2 Whitekeep 2 ZH 2 LSS dedicated-server setup. Run using "java Setup.java" with JDK 21.
 * This is an external, source-only installer. It is never loaded by Minecraft.
 */
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

class Setup {
    static final String NF = "neoforge-21.1.262-installer.jar";
    static final Path LIB = Path.of("libraries/net/neoforged/neoforge/21.1.262");
    static final String ARG = System.getProperty("os.name").startsWith("Windows") ? "win_args.txt" : "unix_args.txt";
    static final Path MARKER = Path.of(".harbor-neoforge-21.1.262");
    static final Set<String> HOSTS = Set.of("mediafilez.forgecdn.net", "cdn.modrinth.com", "maven.neoforged.net");
    static final AtomicInteger progress = new AtomicInteger();

    record Asset(Path path, String hash, URI source) {}

    static List<Asset> manifest() throws IOException {
        var assets = new ArrayList<Asset>();
        var names = new HashSet<Path>();
        for (String line : Files.readAllLines(Path.of("downloads.tsv"))) {
            String[] f = line.split("\t");
            if (f.length != 3 || !(f[0].equals(NF) || f[0].matches("mods/[A-Za-z0-9_+.' -]+\\.jar"))
                    || !f[1].matches("[a-f0-9]{64}") || !names.add(Path.of(f[0])))
                throw new IOException("Invalid or duplicate entry in downloads.tsv");
            URI uri = URI.create(f[2]);
            if (!"https".equals(uri.getScheme()) || !HOSTS.contains(uri.getHost()) || uri.getUserInfo() != null)
                throw new IOException("Unsupported mod source for " + f[0]);
            assets.add(new Asset(Path.of(f[0]), f[1], uri));
        }
        if (assets.size() != 66 || !assets.getFirst().path.equals(Path.of(NF))
                || !names.contains(Path.of("mods/lod-server-support-neoforge-0.25.0+1.21.1.jar")))
            throw new IOException("Incomplete downloads.tsv");
        return assets;
    }

    static boolean valid(Path path, String hash) throws Exception {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return false;
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(path)) {
            byte[] buf = new byte[131072];
            for (int n; (n = in.read(buf)) != -1; ) d.update(buf, 0, n);
        }
        return HexFormat.of().formatHex(d.digest()).equals(hash);
    }

    static void fetch(HttpClient client, Asset asset) throws Exception {
        if (valid(asset.path, asset.hash)) {
            System.out.printf("[%d/66] Verified %s%n", progress.incrementAndGet(), asset.path);
            return;
        }
        if (Files.exists(asset.path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Different file already present. Move it outside the server folder and retry: " + asset.path);
        var req = HttpRequest.newBuilder(asset.source).timeout(Duration.ofMinutes(5))
                .header("User-Agent", "MCC-ServerSetup/1.0.0-alpha.2-whitekeep.2-zh.2").GET().build();
        for (int attempt = 1; attempt <= 3; attempt++) {
            Path tmp = Files.createTempFile(asset.path.toAbsolutePath().getParent(), ".harbor-", ".part");
            try {
                var res = client.send(req, HttpResponse.BodyHandlers.ofFile(tmp));
                if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode());
                if (!valid(tmp, asset.hash)) throw new IOException("SHA-256 mismatch");
                Files.move(tmp, asset.path);
                System.out.printf("[%d/66] Downloaded + verified %s%n", progress.incrementAndGet(), asset.path);
                return;
            } catch (IOException e) {
                if (attempt == 3) throw new IOException("Failed " + asset.source + " (" + e.getMessage() + ")", e);
                System.err.printf("Retrying %s after %s%n", asset.path, e.getMessage());
                Thread.sleep(1500L * attempt);
            } finally {
                Files.deleteIfExists(tmp);
            }
        }
    }

    static boolean loaderInstalled() {
        return Files.isRegularFile(MARKER) && Files.isRegularFile(LIB.resolve(ARG)) &&
               Files.isRegularFile(LIB.resolve("neoforge-21.1.262-server.jar")) &&
               Files.isRegularFile(LIB.resolve("neoforge-21.1.262-universal.jar"));
    }

    static void checkMcc() throws Exception {
        // Bundled forks use upstream filenames. Never fetch the incompatible originals.
        if (!valid(Path.of("mods/colonyautopilot-1.4.1.jar"), "a69be5edec5b2db293593eb1004ba2a7ceb92d6e29bd53d7bae17c78bb57a086")
                || !valid(Path.of("mods/mccitybuilder-1.2.1.jar"), "1cc6497b48cb714fed5d29955e0d6c65708c1d371459d76c437851d8100df4a9"))
            throw new IOException("Missing or mismatched Whitekeep forks. Restore both bundled jars from Server.zip.");
        Path bp = Path.of("blueprints/mcc_wonders");
        if (!Files.isRegularFile(bp.resolve("pack.json"))) throw new IOException("Missing Whitekeep blueprints");
        for (int n = 1; n <= 21; n++) {
            Path index = bp.resolve(String.format(Locale.ROOT, "index/W%02d.stages.tsv", n));
            for (String row : Files.readAllLines(index)) {
                String[] fields = row.split("\\t");
                if (fields.length != 10 || !fields[2].matches("w[0-9]{2}/s[0-9]{2}_n[0-9]{3}\\.blueprint")
                        || !Files.isRegularFile(bp.resolve(fields[2]))) throw new IOException("Missing stage in " + index);
            }
        }
        String expected = Files.readString(Path.of("mcc.sha256")).strip();
        if (!valid(Path.of("mods/mcc-1.0.0-dev.jar"), expected))
            throw new IOException("MCC jar missing or changed. Unpack the matching MCC Server zip in a fresh folder.");
    }

    static void install(List<Asset> assets) throws Exception {
        checkMcc();
        Files.createDirectories(Path.of("mods"));
        if (Files.isSymbolicLink(Path.of("mods"))) throw new IOException("Use a fresh server folder with a local mods directory.");
        try (var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(25))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
             var pool = Executors.newFixedThreadPool(4)) {
            List<Future<Void>> jobs = new ArrayList<>();
            for (Asset a : assets)
                jobs.add(pool.submit(() -> { fetch(http, a); return null; }));
            for (var job : jobs) job.get();
        }
        if (!loaderInstalled()) {
            System.out.println("Installing NeoForge 21.1.262. The official installer downloads Minecraft server libraries.");
            var java = Path.of(System.getProperty("java.home"), "bin", ARG.startsWith("win") ? "java.exe" : "java");
            int rc = new ProcessBuilder(java.toString(), "-jar", NF, "--installServer").inheritIO().start().waitFor();
            if (rc != 0) throw new IOException("NeoForge installation failed. Read the installer log and retry.");
            Files.writeString(MARKER, "21.1.262\n");
        }
        if (!loaderInstalled()) throw new IOException("NeoForge files missing. Check installer log and retry.");
        if (Files.notExists(Path.of("server.properties")))
            Files.copy(Path.of("server.properties.example"), Path.of("server.properties"));
        if (Files.notExists(Path.of("eula.txt")))
            Files.writeString(Path.of("eula.txt"), "# https://www.minecraft.net/eula\neula=false\n", StandardOpenOption.CREATE_NEW);
        System.out.println("Installation complete. No game server was started.");
        System.out.println("Read https://www.minecraft.net/eula and set eula=true in eula.txt only if you agree.");
        System.out.println("Run Start.cmd on Windows or bash start.sh on Linux. Whitelist is on by default.");
    }

    static void verify(List<Asset> assets) throws Exception {
        checkMcc();
        if (!loaderInstalled()) throw new IOException("Run Install.cmd or bash install.sh with JDK 21 first.");
        for (Asset a : assets.subList(1, assets.size()))
            if (!valid(a.path, a.hash)) throw new IOException("Missing/invalid mod. Rerun installation: " + a.path);
        for (String p : List.of("server.properties", "user_jvm_args.txt", "config/immersive_portals.json", "config/paxi/datapacks/mcc_melee/pack.mcmeta", "config/paxi/datapacks/mcc_tinker/pack.mcmeta", "config/ftbquests/quests/chapters/21_mcc_builds.snbt",
                "config/ftbquests/quests/chapters/06_network.snbt", "config/paxi/datapacks/harbor_technology/pack.mcmeta",
                "config/lss-server-config.yaml"))
            if (!Files.isRegularFile(Path.of(p))) throw new IOException("Missing " + p);
        System.out.println("Local check passed. NeoForge, 68 verified mods and required configuration found.");
    }

    static void checkAgreement() throws IOException {
        var eula = new Properties();
        try (var file = Files.newInputStream(Path.of("eula.txt"))) { eula.load(file); }
        if (!Boolean.parseBoolean(eula.getProperty("eula", "false").trim()))
            throw new IOException("Server stopped. Read https://www.minecraft.net/eula and set eula=true only if you agree.");
    }

    public static void main(String[] args) {
        try {
            if (Runtime.version().feature() != 21) throw new IOException("JDK 21 is required.");
            var files = manifest();
            switch (args.length == 0 ? "install" : args[0]) {
                case "install" -> { install(files); verify(files); }
                case "verify" -> verify(files);
                case "preflight" -> { verify(files); checkAgreement(); }
                default -> throw new IOException("Usage: java Setup.java [install|verify|preflight]");
            }
        } catch (Exception e) {
            System.err.println("ERROR: " + e.getMessage());
            System.exit(1);
        }
    }
}
