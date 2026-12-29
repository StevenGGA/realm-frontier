package mcc.b;

import java.util.*;

import mcc.b.CharacterRules.Origin;
import mcc.b.Cultivation.Activity;
import mcc.b.Cultivation.Match;

/** One authoritative in-memory book. Snapshot storage and inventory belong to the server adapter. */
public final class PlayerBook {
    public static final int VERSION = 1;
    private final Map<Key, Player> players = new HashMap<>();

    public record Key(String worldId, UUID playerUuid) {
        public Key {
            if (worldId.isBlank()) throw new IllegalArgumentException("missing save identity");
            Objects.requireNonNull(playerUuid);
        }
    }

    public synchronized Player open(Key key) {
        return players.computeIfAbsent(Objects.requireNonNull(key), Player::new);
    }

    /** Import before opening the player. Never overwrite a live entry with an old snapshot. */
    public synchronized Player restore(Snapshot saved) {
        if (players.containsKey(saved.key)) throw new IllegalStateException("player already loaded");
        Player player = new Player(saved);
        players.put(saved.key, player);
        return player;
    }

    public enum State { UNCONFIRMED, PENDING, IN_FLIGHT, DELIVERED }
    public enum Evidence { UNKNOWN, PROVEN_NOT_WRITTEN, RECEIPT }

    /** key is stable across retries. attempt only correlates responses, never identifies a new bag. */
    public record Delivery(Key key, String startId, String originId, long attempt) {}

    public record Grant(State state, String startId, String originId, long attempt) {
        public Grant {
            Objects.requireNonNull(state);
            if (state == State.UNCONFIRMED) {
                if (startId != null || originId != null || attempt != 0) {
                    throw new IllegalArgumentException("unexpected selection");
                }
            } else {
                if (!CharacterRules.STARTS.contains(startId) || attempt < 0
                        || state != State.PENDING && attempt == 0) {
                    throw new IllegalArgumentException("invalid grant");
                }
                Origin.fromId(originId);
            }
        }
    }

    public record Snapshot(int version, Key key, Grant grant, Cultivation growth, long lastEvent,
                           Map<Activity, Long> history, Set<String> challenges, Set<String> bosses,
                           Life life) {
        public Snapshot {
            if (version != VERSION || lastEvent < 0) throw new IllegalArgumentException("snapshot");
            Objects.requireNonNull(key);
            Objects.requireNonNull(grant);
            Objects.requireNonNull(growth);
            Objects.requireNonNull(life);
            history = Map.copyOf(history);
            challenges = Set.copyOf(challenges);
            bosses = Set.copyOf(bosses);
            if (life.phase() == Life.Phase.BORROWED && !Origin.HUANGQUAN.id.equals(grant.originId)) {
                throw new IllegalArgumentException("wrong origin for borrowed life");
            }
        }
    }

    public static final class Player {
        private final Key key;
        private Grant grant = new Grant(State.UNCONFIRMED, null, null, 0);
        private Cultivation growth = Cultivation.atLevels(0, 0);
        private long lastEvent;
        private final Map<Activity, Long> history = new EnumMap<>(Activity.class);
        private final Set<String> challenges = new HashSet<>();
        private final Set<String> bosses = new HashSet<>();
        private Life life = Life.initial();

        private Player(Key key) { this.key = key; }

        private Player(Snapshot s) {
            key = s.key;
            grant = s.grant;
            growth = s.growth;
            lastEvent = s.lastEvent;
            history.putAll(s.history);
            challenges.addAll(s.challenges);
            bosses.addAll(s.bosses);
            life = s.life;
        }

        public synchronized Snapshot snapshot() {
            return new Snapshot(VERSION, key, grant, growth, lastEvent, history, challenges, bosses, life);
        }

        public synchronized Grant confirm(String startId, String originId) {
            Grant choice = new Grant(State.PENDING, startId, originId, 0);
            if (grant.state == State.UNCONFIRMED) grant = choice;
            else if (!grant.startId.equals(startId) || !grant.originId.equals(originId)) {
                throw new IllegalStateException("selection already locked");
            }
            return grant;
        }

        /** Persist the in-flight snapshot before issuing the inventory write. */
        public synchronized Optional<Delivery> beginDelivery() {
            if (grant.state != State.PENDING || life.phase() != Life.Phase.NORMAL) return Optional.empty();
            grant = new Grant(State.IN_FLIGHT, grant.startId, grant.originId, Math.incrementExact(grant.attempt));
            return inFlight();
        }

        /** Use only for reconciling a pending receipt. This is not permission to write again. */
        public synchronized Optional<Delivery> inFlight() {
            return grant.state == State.IN_FLIGHT
                    ? Optional.of(new Delivery(key, grant.startId, grant.originId, grant.attempt))
                    : Optional.empty();
        }

        public synchronized State resolve(Delivery d, Evidence evidence) {
            if (inFlight().filter(d::equals).isPresent()) {
                State next = switch (evidence) {
                    case UNKNOWN -> State.IN_FLIGHT;
                    case PROVEN_NOT_WRITTEN -> State.PENDING;
                    case RECEIPT -> State.DELIVERED;
                };
                grant = new Grant(next, grant.startId, grant.originId, grant.attempt);
            }
            return grant.state;
        }

        /** One ordered stream per player. Retries must keep their original sequence (1, 2, ...). */
        private boolean accept(long sequence, long second) {
            if (sequence <= lastEvent || grant.state == State.UNCONFIRMED) return false;
            advance(second);
            lastEvent = sequence;
            return true;
        }

        public synchronized void advance(long second) {
            growth = growth.advance(second);
            life = life.advance(second);
        }

        /** effective=false covers idle machines, empty swings, self-damage loops and similar events. */
        public synchronized boolean action(long sequence, long second, Activity activity,
                                           boolean effective, Match match) {
            Objects.requireNonNull(activity);
            Objects.requireNonNull(match);
            if (!accept(sequence, second) || !effective || life.phase() == Life.Phase.DEAD
                    || activity == Activity.SPELL && Origin.TIANYAN.id.equals(grant.originId)) return false;
            growth = growth.activity(second, activity, match);
            history.merge(activity, 1L, Long::sum);
            return true;
        }

        /** One complete event. A boss species takes precedence over a coincident challenge. */
        public synchronized boolean first(long sequence, long second, boolean contributed,
                                          String challengeId, String bossSpeciesId) {
            boolean boss = bossSpeciesId != null;
            String id = boss ? bossSpeciesId : challengeId;
            if (id == null || id.isBlank()) throw new IllegalArgumentException("missing first ID");
            if (!accept(sequence, second) || !contributed) return false;
            if (!(boss ? bosses : challenges).add(id)) return false;
            growth = growth.first(second, boss);
            return true;
        }

        /** The server adjudicates fatal-hit priority and ownership before submitting the event. */
        public synchronized Life combat(long sequence, long second, Life.Event event, double points) {
            Life.validate(event, points);
            if (accept(sequence, second)) {
                life = life.apply(event, points, second, Origin.HUANGQUAN.id.equals(grant.originId));
            }
            return life;
        }
    }
}
