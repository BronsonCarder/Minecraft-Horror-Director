package dev.horrordirector.core;

import java.util.*;

/** Server-thread scheduler. A request occupies its groups until the adapter reports the outcome. */
public final class Schedule {
    public enum Mode { OFF, AUDIT, ENFORCE }
    public enum Reason { UNMANAGED, PERMITTED, DISABLED, GATE_CLOSED, GUIDE_PENDING, RESERVED, ACTIVE, COOLDOWN }
    public enum Outcome { STARTED, FAILED, FINISHED }

    public record Rule(String name, Set<String> groups, int cooldownTicks, boolean enabled, String gate,
                       int guideMessages) {
        public Rule(String name, Set<String> groups, int cooldownTicks, boolean enabled, String gate) {
            this(name, groups, cooldownTicks, enabled, gate, 0);
        }
        public Rule {
            groups = Set.copyOf(groups);
            if (name.isBlank() || cooldownTicks < 0 || guideMessages < 0 || gate == null) throw new IllegalArgumentException("Invalid rule");
        }
        boolean conflicts(Rule other) {
            return name.equals(other.name) || !Collections.disjoint(groups, other.groups);
        }
    }

    public record Decision(Reason reason, String blocker, boolean allow, long ticket) {}
    public record State(Map<String, UUID> active, Map<String, Long> recovery, Set<String> openGates,
                        Map<UUID,Integer> guideCounts, Set<String> observed) {
        public State(Map<String, UUID> active, Map<String, Long> recovery, Set<String> openGates,
                     Map<UUID,Integer> guideCounts) {
            this(active, recovery, openGates, guideCounts, Set.of());
        }
        public State(Map<String, UUID> active, Map<String, Long> recovery, Set<String> openGates) {
            this(active, recovery, openGates, Map.of());
        }
        public static final State EMPTY = new State(Map.of(), Map.of(), Set.of());
        public State {
            active = Map.copyOf(active);
            recovery = Map.copyOf(recovery);
            openGates = Set.copyOf(openGates);
            guideCounts = Map.copyOf(guideCounts);
            observed = Set.copyOf(observed);
        }
    }

    private final Mode mode;
    private final Map<String, Rule> rules = new TreeMap<>();
    private final Map<String, Long> pending = new TreeMap<>();
    private final Map<String, UUID> active = new TreeMap<>();
    // Deadlines belong to the previous encounter, so eligibility uses the longest conflicting deadline.
    private final Map<String, Long> recovery = new TreeMap<>();
    // Non-singleton encounters are reconciled by their adapters instead of an anchor UUID.
    private final Set<String> observed = new TreeSet<>();
    private final Set<String> openGates = new TreeSet<>();
    private final Map<String, Long> counters = new TreeMap<>();
    private Map<UUID,Integer> guideCounts = Map.of();
    private int guideHigh;
    private final boolean guideEnabled;
    private long serial;

    public Schedule(Mode mode, Collection<Rule> entries, State saved) {
        this.mode = Objects.requireNonNull(mode);
        for (Rule r : entries) {
            if (rules.putIfAbsent(r.name(), r) != null) throw new IllegalArgumentException("Duplicate " + r.name());
        }
        guideEnabled = mode != Mode.OFF && rules.values().stream().anyMatch(r -> r.guideMessages() > 0);
        if (mode != Mode.ENFORCE) return;
        saved.active().forEach((id, uuid) -> { if (rules.containsKey(id)) active.put(id, uuid); });
        saved.recovery().forEach((id, tick) -> { if (rules.containsKey(id)) recovery.put(id, tick); });
        openGates.addAll(saved.openGates());
        for (String name : saved.observed()) if (rules.containsKey(name)) observed.add(name);
        // Preserve counts across profile changes even when no rule currently uses them.
        restoreGuide(saved.guideCounts());
    }

    private void restoreGuide(Map<UUID,Integer> counts) {
        guideCounts = Map.copyOf(counts);
        guideHigh = guideCounts.values().stream().mapToInt(Integer::intValue).max().orElse(0);
    }

    public boolean usesGuide() { return guideEnabled; }
    public int guideHigh() { return guideHigh; }

    public boolean guideSent(UUID player) {
        int count = guideCounts.getOrDefault(player, 0);
        return count < Integer.MAX_VALUE && setGuideCount(player, count + 1);
    }

    public boolean setGuideCount(UUID player, int count) {
        if (!guideEnabled || count < 0) return false;
        var changed = new HashMap<>(guideCounts);
        if (count == 0) changed.remove(player);
        else changed.put(player, count);
        restoreGuide(changed);
        return true;
    }

    public boolean gate(String name, boolean open) {
        if (mode == Mode.OFF || name.isBlank() || rules.values().stream().noneMatch(r -> name.equals(r.gate())))
            return false;
        if (open) openGates.add(name);
        else openGates.remove(name);
        return true;
    }

    /** Check a secondary effect without creating a reservation or extending a cooldown. */
    public Decision effect(String name, String effect, long now) {
        var d = evaluate(name, now);
        if (d.reason() != Reason.UNMANAGED) count(name + "." + effect, d.reason());
        return d;
    }

    public Decision request(String name, long now) {
        var d = evaluate(name, now);
        if (d.reason() == Reason.UNMANAGED) return d;
        count(name, d.reason());
        if (d.reason() != Reason.PERMITTED) return d;
        long ticket = ++serial;
        pending.put(name, ticket);
        return new Decision(Reason.PERMITTED, "", true, ticket);
    }

    // Audio can follow eligibility without making a request or counting a decision every tick.
    boolean holdAudio(String name, long now) {
        return mode == Mode.ENFORCE && !active.containsKey(name) && !pending.containsKey(name)
                && !evaluate(name, now).allow();
    }

    private Decision evaluate(String name, long now) {
        Rule rule = rules.get(name);
        if (mode == Mode.OFF || rule == null) return new Decision(Reason.UNMANAGED, "", true, 0);
        if (!rule.enabled()) return denied(Reason.DISABLED, name);
        if (!rule.gate().isEmpty() && !openGates.contains(rule.gate()))
            return denied(Reason.GATE_CLOSED, rule.gate());
        // World-wide rule, but one recipient must individually reach the threshold.
        if (guideHigh < rule.guideMessages())
            return denied(Reason.GUIDE_PENDING, Integer.toString(rule.guideMessages()));
        for (String id : pending.keySet())
            if (rule.conflicts(rules.get(id))) return denied(Reason.RESERVED, id);
        for (String id : active.keySet())
            if (rule.conflicts(rules.get(id))) return denied(Reason.ACTIVE, id);
        for (String id : observed)
            if (rule.conflicts(rules.get(id))) return denied(Reason.ACTIVE, id);
        for (var previous : recovery.entrySet())
            if (previous.getValue() > now && rule.conflicts(rules.get(previous.getKey())))
                return denied(Reason.COOLDOWN, previous.getKey());
        return new Decision(Reason.PERMITTED, "", true, 0);
    }

    private Decision denied(Reason reason, String blocker) {
        return new Decision(reason, blocker, mode == Mode.AUDIT, 0);
    }

    /** A stale callback cannot confirm a later attempt for the same encounter. */
    public boolean resolve(String name, long ticket, UUID liveEntity) {
        if (ticket == 0 || !pending.remove(name, ticket)) return false;
        if (liveEntity == null) count(name, Outcome.FAILED);
        else {
            active.put(name, liveEntity);
            count(name, Outcome.STARTED);
        }
        return true;
    }

    public void reconcile(long now, java.util.function.Predicate<UUID> present) {
        recovery.values().removeIf(deadline -> deadline <= now);
        active.entrySet().removeIf(item -> {
            if (present.test(item.getValue())) return false;
            finish(item.getKey(), now);
            return true;
        });
    }

    void retainObserved(Set<String> supported) {
        observed.retainAll(supported);
    }

    void observe(String name) {
        if (mode != Mode.OFF && rules.containsKey(name) && observed.add(name)) count(name, Outcome.STARTED);
    }

    void release(String name, long now) {
        if (observed.remove(name)) finish(name, now);
    }

    void pulse(String name, long now) {
        if (mode == Mode.OFF || !rules.containsKey(name)) return;
        count(name, Outcome.STARTED);
        finish(name, now);
    }

    private void finish(String name, long now) {
        int delay = rules.get(name).cooldownTicks();
        if (delay > 0) recovery.merge(name, now > Long.MAX_VALUE - delay ? Long.MAX_VALUE : now + delay, Math::max);
        count(name, Outcome.FINISHED);
    }

    enum Roll { PASSED, MISSED }
    void roll(String name, boolean passed) { count(name + ".roll", passed ? Roll.PASSED : Roll.MISSED); }

    private void count(String name, Enum<?> event) { counters.merge(name + "." + event, 1L, Long::sum); }
    public Map<String, Long> counts() { return Collections.unmodifiableMap(counters); }
    public State state() { return new State(active, recovery, openGates, guideCounts, observed); }
    public Mode mode() { return mode; }
}
