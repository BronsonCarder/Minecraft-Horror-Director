package dev.horrordirector.core;

import java.util.*;
import java.util.function.Predicate;

/** Connects native attempts to the scheduler. All attempts resolve at the next tick end. */
public final class EncounterEngine {
    private static final String PREFIX = "events/sightings/";
    private static final Set<String> SIGHTINGS = Set.of("creeping", "nightmare", "stalking", "lurking");
    public static final String SHRINE = "events/block_detection/technical/placed_fire/found_shrine";
    private static final String MINER = "events/ghost_miner/start_mining";
    // Leave native rolls, daily flags, continuations and cleanup outside this list.
    private static final Map<String,String> EFFECTS = Map.of(
            SHRINE, "shrine",
            MINER, "miner",
            "events/sounds/footsteps", "footsteps",
            "events/door_open/create_door_ghost", "door",
            "events/relighting_shrine/relight", "relight",
            "events/burning_base/burn", "burn",
            "events/chilled_candles/douse", "candles",
            "events/crimson_curse/curse", "curse",
            "events/dreadful_donation/donate", "donation",
            "events/torch_break/break", "torch");
    private static final Set<String> ANCHOR = Set.of("spread", "herobrine", "herobrineEntity");
    private record Attempt(String rule, long ticket, String kind, UUID id) {}
    private final Map<String,Attempt> attempts = new HashMap<>();
    private final Set<UUID> restoring;
    private final Profile profile;
    private final Schedule schedule;
    private final NativeEvents events;
    private int grace = 100;
    public static final String HEAD = "claustrophobia:head_jumpscare";
    public static final String GHOST = "claustrophobia:miner_ghost";
    private boolean caveWindow;
    private UUID converted;
    private boolean shrineExpected;
    private long shrineTick;

    public EncounterEngine(Profile profile, Schedule.State prior) {
        this.profile = profile;
        schedule = new Schedule(profile.mode(), profile.sources().values(), prior);
        events = new NativeEvents(profile, schedule);
        restoring = new HashSet<>(schedule.state().active().values());
    }

    public boolean function(String namespace, String path, long now) {
        return function(namespace, path, now, false);
    }

    public boolean function(String namespace, String path, long now, boolean playerSource) {
        if (!namespace.equals("watching")) return true;
        if (path.startsWith(PREFIX)) {
            String kind = path.substring(PREFIX.length());
            return !SIGHTINGS.contains(kind) || attempt(Profile.FOG, kind, null, now);
        }
        if (!profile.includeFogEffects()) return true;
        String effect = EFFECTS.get(path);
        var fog = profile.sources().get(Profile.FOG);
        if (effect == null || fog == null) return true;
        // A scheduled miner continuation has a server source. New native rolls execute as a player.
        if (path.equals(MINER) && !playerSource) return true;
        var permission = schedule.effect(fog.name(), effect, now);
        if (path.equals(SHRINE) && permission.reason() == Schedule.Reason.PERMITTED) {
            shrineExpected = true;
            shrineTick = now;
        }
        return permission.allow();
    }

    public static boolean isShrineTrace(Set<String> tags, double distanceSquared) {
        return tags.contains("fireTrace") && tags.contains("onShrine") && !tags.contains("logged")
                && distanceSquared <= 36;
    }

    public boolean natural(String type, UUID uuid, long now) {
        return attempt(Profile.NATURAL + type, "", Objects.requireNonNull(uuid), now);
    }

    public boolean whiteConversion(UUID original, long now) {
        return attempt(Profile.WHITE, "", Objects.requireNonNull(original), now);
    }

    /** On a failed conversion the original Enderman can survive with the same UUID. */
    public void whiteLoaded(UUID replacement) {
        var a = attempts.get(Profile.WHITE);
        if (a != null && replacement.equals(a.id())) converted = replacement;
    }

    /** Only attribute an entity load inside the native packet handler to this request. */
    public boolean beginCave(String type, long now) {
        boolean waiting = attempts.containsKey(Profile.CAVE);
        boolean allow = attempt(Profile.CAVE, type, null, now);
        caveWindow = !waiting && attempts.containsKey(Profile.CAVE);
        return allow;
    }

    public boolean awaitingCave() { return caveWindow; }
    public void closeCave() { caveWindow = false; }

    public void caveLoaded(String type, UUID id) {
        if (!caveWindow) return;
        var a = attempts.get(Profile.CAVE);
        if (!a.kind().equals(type)) return;
        attempts.put(Profile.CAVE, new Attempt(a.rule(), a.ticket(), type, id));
        closeCave();
    }

    public boolean usesCaveSounds() {
        return profile.mode() == Schedule.Mode.ENFORCE && profile.includeCaveEffects()
                && profile.sources().containsKey(Profile.CAVE);
    }

    public boolean holdCaveSounds(long now) {
        return usesCaveSounds() && schedule.holdAudio(profile.sources().get(Profile.CAVE).name(), now);
    }

    public static boolean caveSound(String namespace, String path) {
        return namespace.equals("claustrophobia") && switch (path) {
            case "ambient", "whispers", "behind_you", "shhhh" -> true;
            default -> false;
        };
    }

    private boolean attempt(String source, String kind, UUID id, long now) {
        Schedule.Rule rule = profile.sources().get(source);
        if (rule == null) return true;
        var result = schedule.request(rule.name(), now);
        if (result.ticket() != 0)
            attempts.put(source, new Attempt(rule.name(), result.ticket(), kind, id));
        return result.allow();
    }

    /** Only the anchor represents an encounter. Nightmare anchors also have the creeping tag. */
    public void armorStandLoaded(UUID id, Set<String> tags) {
        if (!tags.containsAll(ANCHOR) || tags.contains("fake")) return;
        Attempt waiting = attempts.get(Profile.FOG);
        if (tags.contains("shrine")) {
            if (!shrineExpected) return;
            shrineExpected = false;
            // The shrine function can replace its own nested creeping sighting in the same tick.
            if (waiting == null) attempt(Profile.FOG, "shrine", id, shrineTick);
            else if (waiting.kind().equals("creeping"))
                attempts.put(Profile.FOG, new Attempt(waiting.rule(), waiting.ticket(), "shrine", id));
            return;
        }
        if (waiting == null) return;
        if (!tags.contains(waiting.kind()) || tags.contains("nightmare") != waiting.kind().equals("nightmare")) return;
        attempts.put(Profile.FOG, new Attempt(waiting.rule(), waiting.ticket(), waiting.kind(), id));
    }

    public void endTick(long now, Predicate<UUID> present) {
        // Allow a saved anchor's chunk to load. Missing anchors cannot block the world forever.
        if (grace > 0 && --grace == 0) restoring.clear();
        events.endTick(now, present);
        schedule.reconcile(now, id -> {
            if (!present.test(id)) return restoring.contains(id);
            restoring.remove(id);
            return true;
        });
        for (var entry : attempts.entrySet()) {
            Attempt a = entry.getValue();
            boolean live = a.id() != null && present.test(a.id())
                    && (!entry.getKey().equals(Profile.WHITE) || a.id().equals(converted));
            schedule.resolve(a.rule(), a.ticket(), live ? a.id() : null);
        }
        closeCave();
        attempts.clear();
        converted = null;
        shrineExpected = false;
    }

    public NativeEvents events() { return events; }
    public Schedule.State state() { return schedule.state(); }
    public boolean gate(String name, boolean open) { return schedule.gate(name, open); }
    public Map<String, Long> counts() { return schedule.counts(); }
    public boolean usesGuide() { return schedule.usesGuide(); }
    public boolean guideSent(UUID player) { return schedule.guideSent(player); }
    public boolean setGuideCount(UUID player, int count) { return schedule.setGuideCount(player, count); }

    private String guideStatus() {
        if (!usesGuide()) return "";
        var goals = new TreeMap<String,Integer>();
        for (var r : profile.sources().values()) if (r.guideMessages() > 0) goals.put(r.name(), r.guideMessages());
        return " | Guide best " + schedule.guideHigh() + " targets " + goals;
    }

    public String status(long now) {
        var s = state();
        var names = new TreeSet<>(s.active().keySet());
        names.addAll(s.observed());
        var pools = new TreeMap<String,String>();
        profile.namePools().forEach((source,pool) -> pools.put(profile.sources().get(source).name(),
                pool.id() + " (" + pool.names().size() + ")"));
        return schedule.mode() + guideStatus() + events.status(now)
                + (pools.isEmpty() ? "" : " | name pools " + pools)
                + (usesCaveSounds() ? " | cave audio sync enabled" : "") + " | active " + names + " | pending "
                + attempts.size() + " | recovery deadlines " + new TreeMap<>(s.recovery())
                + " | open gates " + new TreeSet<>(s.openGates()) + " | " + counts();
    }
}
