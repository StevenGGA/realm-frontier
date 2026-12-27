package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** The ledger records identity, orders and history. No second copy of warehouse contents. */
final class TownBook extends SavedData {
    private static final String FILE = "realm_frontier_cities";
    final Map<UUID,Town> towns = new LinkedHashMap<>();
    long lastTick = Long.MIN_VALUE;

    static TownBook get(MinecraftServer server) {
        if (!server.isSameThread()) throw new IllegalStateException("City data is server-thread only");
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(() -> {
            if (!Files.notExists(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE + ".dat")))
                throw new IllegalStateException("Cannot read existing city ledger");
            return new TownBook();
        }, TownBook::load), FILE);
    }

    static final class Town {
        final UUID seal, owner;
        final BlockPos centre;
        final String name;
        final Charter charter=new Charter();
        final Map<Integer,Plot> plots = new LinkedHashMap<>();
        final Map<Integer,Zone> districts = new LinkedHashMap<>();
        final Map<UUID,Person> people = new LinkedHashMap<>();
        final Map<UUID,String> deputies = new LinkedHashMap<>();
        final Deque<String> events = new ArrayDeque<>();
        boolean autonomy, migration, families, camp;
        UUID governor;
        long nextArrival, nextBirth;
        int serial;
        int stride=17, region;
        String notice = "打开镇仓，放入材料后在地图上选址。";

        Town(UUID seal, UUID owner, BlockPos centre, String name) {
            this.seal = seal; this.owner = owner; this.centre = centre.immutable(); this.name = name;
        }
        BlockPos origin(int tile) { return centre.offset(x(tile)/5*stride, 0, z(tile)/5*stride); }
        BlockPos spot(int tile) { Plot plot=plots.get(tile); return origin(tile).above(plot==null?0:plot.rise); }
        /** Only anchors are stored in plots. A wing delegates to that same order, stock and worksite. */
        int claim(int tile) {
            if(!valid(tile))return -1;
            if(plots.containsKey(tile))return tile;
            if(stride==17)for(var entry:plots.entrySet()){
                Plot lot=entry.getValue();
                if(lot.merged()&&PlantBuilding.wing(entry.getKey(),lot.quarterTurns)==tile)return entry.getKey();
            }
            return -1;
        }
        boolean occupied(int tile){return !valid(tile)||claim(tile)>=0;}
        boolean manages(UUID id) { return owner.equals(id) || deputies.containsKey(id); }
        int living() { return (int)people.values().stream().filter(Person::alive).count(); }
        int count(Zone zone) { return (int)plots.values().stream().filter(p -> p.zone == zone).count(); }
        String personName(UUID id) {
            if (id == null) return "无";
            Person person = people.get(id);
            return person == null ? (id.equals(owner) ? "领主" : "外乡人") : person.name;
        }
        void log(long now, String text) {
            events.addFirst("第" + (now / DAY + 1) + "日 " + text);
            while (events.size() > 16) events.removeLast();
            notice = text;
        }
        Set<UUID> ancestry(UUID id) {
            Set<UUID> known = new HashSet<>();
            Deque<UUID> todo = new ArrayDeque<>();
            todo.add(id);
            while (!todo.isEmpty()) {
                UUID next = todo.removeFirst();
                Person a = people.get(next);
                if (!known.add(next) || a == null) continue;
                if (a.parentA != null) todo.add(a.parentA);
                if (a.parentB != null) todo.add(a.parentB);
            }
            return known;
        }
    }

    static final class Plot {
        final Zone zone;
        int quarterTurns, type, stage, rise;
        boolean upgrading;
        Works.Design cached;
        Shipyard.Order ship;
        Dock.Job dock;
        TownShops.House house;
        TownShops.Order order;
        Plant plant;
        boolean legacyPlant;
        // The ironworks lays both foundations on its first ticket and only runs when commissioned.
        boolean merged(){return plant!=null&&!legacyPlant&&(plant==Plant.IRONWORKS||stage>=2||upgrading);}
        boolean assembling(){return plant==Plant.IRONWORKS&&stage<3;}
        boolean autoGrow=true;
        // A short-lived cache of structural checks, never persisted or used as a construction permit.
        long lastInspection=Long.MIN_VALUE;
        boolean inspected;
        boolean detached;
        boolean pending(){return !legacyPlant&&(!built || upgrading);}
        // Signed height is stored relative to the town. Foundation positions are restricted to this lot.
        final Set<BlockPos> pad = new LinkedHashSet<>();
        boolean built;
        long nextUse;
        Plot(Zone zone) { this.zone = zone; }
    }

    static final class Person {
        final UUID id;
        final String name;
        final long born;
        final int health, craft, insight;
        final Map<Job,Integer> experience = new EnumMap<>(Job.class);
        final Map<TownShops.House,Integer> trades = new EnumMap<>(TownShops.House.class);
        UUID spouse, parentA, parentB;
        Job job = Job.BUILD;
        boolean night, sick, pinned;
        long death = -1, nextMeal, nextWork;
        int missed;
        String task = "安顿中";
        Person(UUID id, String name, long born, int health, int craft, int insight) {
            this.id = id; this.name = name; this.born = born;
            this.health = health; this.craft = craft; this.insight = insight;
        }
        int age(long now) { return CivicRules.age(alive() ? now : death, born); }
        boolean alive() { return death < 0; }
        int level() { return Math.min(10, experience.getOrDefault(job, 0) / 5); }
    }

    private static UUID uuid(CompoundTag tag, String key) { return tag.hasUUID(key) ? tag.getUUID(key) : null; }
    private static void put(CompoundTag tag, String key, UUID id) { if (id != null) tag.putUUID(key, id); }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        root.putInt("Version", 4);
        ListTag entries = new ListTag();
        for (Town town : towns.values()) {
            CompoundTag t = new CompoundTag();
            town.charter.save(t);
            t.putInt("ParcelSize",town.stride); t.putInt("Region",town.region);
            t.putUUID("Seal", town.seal); t.putUUID("Owner", town.owner);
            t.putLong("Centre", town.centre.asLong()); t.putString("Name", town.name);
            t.putBoolean("Autonomy", town.autonomy); t.putBoolean("Migration", town.migration);
            t.putBoolean("Camp",town.camp);
            t.putBoolean("Families", town.families); put(t, "Governor", town.governor);
            t.putLong("Arrival", town.nextArrival); t.putLong("Birth", town.nextBirth);
            t.putInt("Serial", town.serial); t.putString("Notice", town.notice);
            ListTag plots = new ListTag(), people = new ListTag(), deputies = new ListTag(), events = new ListTag();
            CompoundTag districts=new CompoundTag();
            town.districts.forEach((tile,z) -> districts.putString(Integer.toString(tile),z.name()));
            t.put("Districts",districts);
            town.plots.forEach((tile, plot) -> {
                CompoundTag e = new CompoundTag();
                e.putInt("Tile", tile); e.putString("Zone", plot.zone.name()); e.putBoolean("Built", plot.built);
                e.putInt("Front",plot.quarterTurns); e.putInt("Model",plot.type);
                e.putInt("Stage",plot.stage); e.putInt("Rise",plot.rise);
                e.putBoolean("Expansion",plot.upgrading);
                e.putLongArray("Pad",plot.pad.stream().mapToLong(BlockPos::asLong).toArray());
                e.putLong("NextUse",plot.nextUse);
                // Older readers support a level-one wharf only. Keep v4 until this
                // ledger actually uses the new upgrade, then mark it explicitly.
                if(plot.zone==Zone.WHARF&&(plot.stage>1||plot.upgrading)&&root.getInt("Version")<5)root.putInt("Version",5);
                if((plot.dock!=null||plot.detached)&&root.getInt("Version")<6)root.putInt("Version",6);
                if(plot.house!=null){TownShops.save(plot,e);root.putInt("Version",Math.max(7,root.getInt("Version")));}
                if(plot.plant!=null){
                    root.putInt("Version",Math.max(root.getInt("Version"),plot.plant==Plant.IRONWORKS?10:9));
                    e.putString("Plant",plot.plant.name());
                    e.putBoolean("AutoGrow",plot.autoGrow);
                    e.putBoolean("LegacyPlant",plot.legacyPlant);
                    if(plot.merged())e.putInt("Wing",PlantBuilding.wing(tile,plot.quarterTurns));
                }
                Dock.save(plot,e);
                Shipyard.save(plot,e);
                plots.add(e);
            });
            town.deputies.forEach((id, name) -> {
                CompoundTag e = new CompoundTag(); e.putUUID("Id", id); e.putString("Name", name); deputies.add(e);
            });
            for (Person p : town.people.values()) {
                CompoundTag e = new CompoundTag();
                e.putUUID("Id", p.id); e.putString("Name", p.name); e.putLong("Born", p.born);
                e.putInt("Health", p.health); e.putInt("Craft", p.craft); e.putInt("Insight", p.insight);
                put(e,"Spouse",p.spouse); put(e,"ParentA",p.parentA); put(e,"ParentB",p.parentB);
                e.putString("Job",p.job.name()); e.putBoolean("Night",p.night); e.putBoolean("Sick",p.sick);
                e.putBoolean("Pinned",p.pinned);
                e.putLong("Death",p.death); e.putLong("Meal",p.nextMeal); e.putLong("Work",p.nextWork);
                e.putInt("Missed",p.missed); e.putString("Task",p.task);
                p.experience.forEach((job,xp) -> e.putInt("Xp" + job.name(),xp));
                if(!p.trades.isEmpty()){
                    root.putInt("Version",Math.max(7,root.getInt("Version")));
                    p.trades.forEach((house,xp)->e.putInt("Trade"+house.name(),xp));
                }
                people.add(e);
            }
            town.events.forEach(line -> events.add(StringTag.valueOf(line)));
            t.put("Plots",plots); t.put("People",people); t.put("Deputies",deputies); t.put("Events",events);
            entries.add(t);
        }
        root.put("Towns", entries);
        return root;
    }

    static TownBook load(CompoundTag root, HolderLookup.Provider provider) {
        if ((root.getInt("Version") < 1 || root.getInt("Version") > 10) || !root.contains("Towns",Tag.TAG_LIST))
            throw new IllegalStateException("Unsupported city ledger");
        TownBook book = new TownBook();
        Set<UUID> residents = new HashSet<>();
        for (Tag entry : root.getList("Towns",Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag)entry;
            Town town = new Town(t.getUUID("Seal"),t.getUUID("Owner"),BlockPos.of(t.getLong("Centre")),t.getString("Name"));
            town.stride=t.contains("ParcelSize")?t.getInt("ParcelSize"):5;
            town.region=t.getInt("Region");
            town.charter.load(t);
            if ((town.stride!=5 && town.stride!=9 && town.stride!=17) || town.region<0 || town.region>=6)
                throw new IllegalStateException("Bad city layout");
            town.autonomy = t.getBoolean("Autonomy"); town.migration = t.getBoolean("Migration");
            town.camp = t.getBoolean("Camp");
            CompoundTag districts=t.getCompound("Districts");
            for (String key:districts.getAllKeys()) {
                int tile=Integer.parseInt(key);
                if (!valid(tile)) throw new IllegalStateException("Invalid district");
                Zone zone=Zone.valueOf(districts.getString(key));
                if(zone==Zone.WHARF&&town.stride!=17)throw new IllegalStateException("Invalid wharf district");
                town.districts.put(tile,zone);
            }
            town.families = t.getBoolean("Families"); town.governor = uuid(t,"Governor");
            town.nextArrival = t.getLong("Arrival"); town.nextBirth = t.getLong("Birth");
            town.serial = t.getInt("Serial"); town.notice = t.getString("Notice");
            for (Tag value : t.getList("Plots",Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag)value; int tile = e.getInt("Tile");
                Plot plot = new Plot(Zone.valueOf(e.getString("Zone"))); plot.built = e.getBoolean("Built");
                plot.quarterTurns=e.getInt("Front")&3;
                plot.stage=e.contains("Stage")?e.getInt("Stage"):(plot.built?1:0);
                plot.type=e.getInt("Model"); plot.rise=e.getInt("Rise"); plot.upgrading=e.getBoolean("Expansion");
                boolean grows=Works.grows(town,plot);
                if (!valid(tile) || (plot.zone==Zone.WHARF && town.stride!=17) || plot.type<0 || plot.type>2 || plot.rise < -6 || plot.rise>6 ||
                        plot.built!=(plot.stage>0) || plot.stage<0 || plot.stage>(grows?3:1) ||
                        plot.upgrading && (!grows || !plot.built || plot.stage==3))
                    throw new IllegalStateException("Invalid building stage");
                plot.nextUse=e.getLong("NextUse");
                TownShops.load(town,plot,e);
                Shipyard.load(plot,e);
                Dock.load(plot,e);
                if(e.contains("Plant")){
                    if(root.getInt("Version")<8||town.stride!=17||plot.zone!=Zone.MILL
                        || plot.house!=null||plot.order!=null||plot.ship!=null||plot.dock!=null)
                        throw new IllegalStateException("Invalid industrial lot");
                    plot.plant=Plant.valueOf(e.getString("Plant"));
                    plot.legacyPlant=root.getInt("Version")==8||e.getBoolean("LegacyPlant");
                    if(plot.plant==Plant.IRONWORKS&&(root.getInt("Version")<10||plot.legacyPlant))
                        throw new IllegalStateException("Invalid ironworks ledger");
                    plot.autoGrow=!plot.legacyPlant&&(!e.contains("AutoGrow")||e.getBoolean("AutoGrow"));
                    if(!plot.legacyPlant&&!PlantBuilding.offered(plot.plant))
                        throw new IllegalStateException("Unsupported industrial blueprint");
                }
                if(plot.merged()!=e.contains("Wing",Tag.TAG_INT)||plot.merged()&&
                        (!valid(e.getInt("Wing"))||e.getInt("Wing")!=PlantBuilding.wing(tile,plot.quarterTurns)))
                    throw new IllegalStateException("Invalid factory wing");
                for(long packed:e.getLongArray("Pad")){
                    BlockPos pos=BlockPos.of(packed), delta=pos.subtract(town.origin(tile).above(plot.rise));
                    int owner=parcel(pos.getX()-town.centre.getX(),pos.getZ()-town.centre.getZ(),town.stride);
                    if(town.stride!=17 || (owner!=tile&&(!plot.merged()||owner!=e.getInt("Wing"))) ||
                            delta.getY() < -2 || delta.getY() >= 0) throw new IllegalStateException("Invalid footing");
                    plot.pad.add(pos);
                }
                if(Dock.pending(plot)&&plot.upgrading){plot.upgrading=false;plot.pad.clear();}
                if(Dock.pending(plot)&&plot.ship!=null)plot.dock.paused=true;
                // If a stale ledger contains both jobs, preserve the paid ship work. A building
                // expansion has no debit until placement and can be requested again afterwards.
                if(plot.ship!=null&&plot.upgrading){plot.upgrading=false;plot.pad.clear();}
                if (!valid(tile) || town.plots.put(tile,plot) != null) throw new IllegalStateException("Bad city plot");
            }
            Set<Integer> claimed=new HashSet<>(town.plots.keySet());
            for(var site:town.plots.entrySet())if(site.getValue().merged()){
                int wing=PlantBuilding.wing(site.getKey(),site.getValue().quarterTurns);
                if(!claimed.add(wing)||town.districts.containsKey(wing))
                    throw new IllegalStateException("Overlapping industrial site");
            }
            for (Tag value : t.getList("Deputies",Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag)value; town.deputies.put(e.getUUID("Id"), e.getString("Name"));
            }
            for (Tag value : t.getList("People",Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag)value;
                Person p = new Person(e.getUUID("Id"),e.getString("Name"),e.getLong("Born"),
                    e.getInt("Health"),e.getInt("Craft"),e.getInt("Insight"));
                p.spouse = uuid(e,"Spouse"); p.parentA = uuid(e,"ParentA"); p.parentB = uuid(e,"ParentB");
                p.job = Job.valueOf(e.getString("Job")); p.night = e.getBoolean("Night"); p.sick = e.getBoolean("Sick");
                p.pinned=e.getBoolean("Pinned");
                p.death = e.getLong("Death"); p.nextMeal = e.getLong("Meal"); p.nextWork = e.getLong("Work");
                p.missed = e.getInt("Missed"); p.task = e.getString("Task");
                for (Job job : Job.values()) p.experience.put(job, e.getInt("Xp" + job.name()));
                for(var house:TownShops.House.values()){
                    int xp=e.getInt("Trade"+house.name());
                    if(xp>0)p.trades.put(house,Math.min(xp,50));
                }
                if (!residents.add(p.id)) throw new IllegalStateException("Duplicate resident");
                town.people.put(p.id, p);
            }
            for (Tag value : t.getList("Events",Tag.TAG_STRING)) town.events.addLast(value.getAsString());
            TownShops.validate(town);
            if (book.towns.put(town.seal,town) != null) throw new IllegalStateException("Duplicate city");
        }
        return book;
    }
}
