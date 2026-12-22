package dev.horrordirector.core;

import java.util.*;
import java.util.function.Predicate;

/** Connects native attempts to the scheduler. All attempts resolve at the next tick end. */
public final class EncounterEngine {
    private static final String PREFIX = "events/sightings/";
    private static final Set<String> SIGHTINGS = Set.of("creeping", "nightmare", "stalking", "lurking");
    private static final Set<String> ANCHOR = Set.of("spread", "herobrine", "herobrineEntity");
    private record Attempt(String rule, long ticket, String kind, UUID id) {}
    private final Map<String,Attempt> attempts = new HashMap<>();
    private final Set<UUID> restoring;
    private final Profile profile;
    private final Schedule schedule;
    private int grace = 100;
    private UUID converted;

    public EncounterEngine(Profile profile, Schedule.State prior) {
        this.profile = profile;
        schedule = new Schedule(profile.mode(), profile.sources().values(), prior);
        restoring = new HashSet<>(schedule.state().active().values());
    }

    public boolean function(String namespace, String path, long now) {
        if (!namespace.equals("watching") || !path.startsWith(PREFIX)) return true;
        String kind = path.substring(PREFIX.length());
        return !SIGHTINGS.contains(kind) || attempt(Profile.FOG, kind, null, now);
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
        Attempt waiting = attempts.get(Profile.FOG);
        if (waiting == null || !tags.containsAll(ANCHOR) || tags.contains("shrine") || tags.contains("fake")) return;
        if (!tags.contains(waiting.kind()) || tags.contains("nightmare") != waiting.kind().equals("nightmare")) return;
        attempts.put(Profile.FOG, new Attempt(waiting.rule(), waiting.ticket(), waiting.kind(), id));
    }

    public void endTick(long now, Predicate<UUID> present) {
        // Allow a saved anchor's chunk to load. Missing anchors cannot block the world forever.
        if (grace > 0 && --grace == 0) restoring.clear();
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
        attempts.clear();
        converted = null;
    }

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

    public String status() {
        var s = state();
        return schedule.mode() + guideStatus() + " | active " + new TreeSet<>(s.active().keySet()) + " | pending "
                + attempts.size() + " | recovery deadlines " + new TreeMap<>(s.recovery())
                + " | open gates " + new TreeSet<>(s.openGates()) + " | " + counts();
    }
}
