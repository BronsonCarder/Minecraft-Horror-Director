package dev.horrordirector.core;

import java.util.*;

/** Server-thread scheduler. A request occupies its groups until the adapter reports the outcome. */
public final class Schedule {
    public enum Mode { OFF, AUDIT, ENFORCE }
    public enum Reason { UNMANAGED, PERMITTED, DISABLED, GATE_CLOSED, RESERVED, ACTIVE, COOLDOWN }
    public enum Outcome { STARTED, FAILED, FINISHED }

    public record Rule(String name, Set<String> groups, int cooldownTicks, boolean enabled, String gate) {
        public Rule {
            groups = Set.copyOf(groups);
            if (name.isBlank() || cooldownTicks < 0 || gate == null) throw new IllegalArgumentException("Invalid rule");
        }
        boolean conflicts(Rule other) {
            return name.equals(other.name) || !Collections.disjoint(groups, other.groups);
        }
    }

    public record Decision(Reason reason, String blocker, boolean allow, long ticket) {}
    public record State(Map<String, UUID> active, Map<String, Long> recovery, Set<String> openGates) {
        public static final State EMPTY = new State(Map.of(), Map.of(), Set.of());
        public State {
            active = Map.copyOf(active);
            recovery = Map.copyOf(recovery);
            openGates = Set.copyOf(openGates);
        }
    }

    private final Mode mode;
    private final Map<String, Rule> rules = new TreeMap<>();
    private final Map<String, Long> pending = new TreeMap<>();
    private final Map<String, UUID> active = new TreeMap<>();
    // Deadlines belong to the previous encounter, so eligibility uses the longest conflicting deadline.
    private final Map<String, Long> recovery = new TreeMap<>();
    private final Set<String> openGates = new TreeSet<>();
    private final Map<String, Long> counters = new TreeMap<>();
    private long serial;

    public Schedule(Mode mode, Collection<Rule> entries, State saved) {
        this.mode = Objects.requireNonNull(mode);
        for (Rule r : entries) {
            if (rules.putIfAbsent(r.name(), r) != null) throw new IllegalArgumentException("Duplicate " + r.name());
        }
        if (mode == Mode.OFF) return;
        saved.active().forEach((id, uuid) -> { if (rules.containsKey(id)) active.put(id, uuid); });
        saved.recovery().forEach((id, tick) -> { if (rules.containsKey(id)) recovery.put(id, tick); });
        openGates.addAll(saved.openGates());
    }

    public boolean gate(String name, boolean open) {
        if (mode == Mode.OFF || name.isBlank() || rules.values().stream().noneMatch(r -> name.equals(r.gate())))
            return false;
        if (open) openGates.add(name);
        else openGates.remove(name);
        return true;
    }

    public Decision request(String name, long now) {
        Rule rule = rules.get(name);
        if (mode == Mode.OFF || rule == null) return new Decision(Reason.UNMANAGED, "", true, 0);
        if (!rule.enabled()) return deny(rule, Reason.DISABLED, name);
        if (!rule.gate().isEmpty() && !openGates.contains(rule.gate()))
            return deny(rule, Reason.GATE_CLOSED, rule.gate());
        for (String id : pending.keySet())
            if (rule.conflicts(rules.get(id))) return deny(rule, Reason.RESERVED, id);
        for (String id : active.keySet())
            if (rule.conflicts(rules.get(id))) return deny(rule, Reason.ACTIVE, id);
        for (var previous : recovery.entrySet())
            if (previous.getValue() > now && rule.conflicts(rules.get(previous.getKey())))
                return deny(rule, Reason.COOLDOWN, previous.getKey());
        long ticket = ++serial;
        pending.put(name, ticket);
        count(name, Reason.PERMITTED);
        return new Decision(Reason.PERMITTED, "", true, ticket);
    }

    private Decision deny(Rule rule, Reason reason, String blocker) {
        count(rule.name(), reason);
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
            String name = item.getKey();
            int delay = rules.get(name).cooldownTicks();
            if (delay > 0) recovery.put(name, now > Long.MAX_VALUE - delay ? Long.MAX_VALUE : now + delay);
            count(name, Outcome.FINISHED);
            return true;
        });
    }

    private void count(String name, Enum<?> event) { counters.merge(name + "." + event, 1L, Long::sum); }
    public Map<String, Long> counts() { return Collections.unmodifiableMap(counters); }
    public State state() { return new State(active, recovery, openGates); }
    public Mode mode() { return mode; }
}
