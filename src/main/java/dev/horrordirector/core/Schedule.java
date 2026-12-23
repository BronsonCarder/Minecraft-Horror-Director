package dev.horrordirector.core;

import java.util.*;

/** Server-thread scheduler. A request occupies its groups until the adapter reports the outcome. */
public final class Schedule {
    public enum Mode { OFF, AUDIT, ENFORCE }
    public enum Reason { UNMANAGED, PERMITTED, DISABLED, GATE_CLOSED, GUIDE_PENDING, NO_NAMES, RESERVED, ACTIVE, COOLDOWN }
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

        /** Carry state by source, even if the curator has renamed or swapped rule names. */
        public State remap(Map<String,String> previous, Map<String,String> next) {
            if (previous.isEmpty() || previous.equals(next)) return this;
            var live = new HashMap<String,UUID>();
            var deadlines = new HashMap<String,Long>();
            var signals = new HashSet<String>();
            next.forEach((source,to) -> {
                String from = previous.get(source);
                if (from == null) return;
                if (active.containsKey(from)) live.put(to,active.get(from));
                if (recovery.containsKey(from)) deadlines.put(to,recovery.get(from));
                if (observed.contains(from)) signals.add(to);
            });
            return new State(live,deadlines,openGates,guideCounts,signals);
        }
    }

    private final Mode mode;
    private final Map<String, Rule> rules = new TreeMap<>();
    private record Pending(long ticket, long tick) {}
    private final Map<String, Pending> pending = new TreeMap<>();
    private final Set<String> gates = new HashSet<>();
    private final EventHistory history = new EventHistory();
    private NamePool friendPool;
    private String friendRule;
    private final Map<String, UUID> active = new TreeMap<>();
    // Deadlines belong to the previous encounter, so eligibility uses the longest conflicting deadline.
    private final Map<String, Long> recovery = new TreeMap<>();
    // Non-singleton encounters are reconciled by their adapters instead of an anchor UUID.
    private final Set<String> observed = new TreeSet<>();
    private final Set<String> openGates = new TreeSet<>();
    private final Map<String, Long> counters = new TreeMap<>();
    private Map<UUID,Integer> guideCounts = Map.of();
    private int guideHigh;
    private boolean guideEnabled;
    private long serial;

    Schedule(Profile profile, State saved) {
        this(profile.mode(),profile.sources().values(),saved);
        guideEnabled = mode != Mode.OFF && profile.usesGuide();
        gates.addAll(profile.gates());
        friendPool = profile.namePools().get(Profile.FRIEND);
        if (friendPool != null) friendRule = profile.sources().get(Profile.FRIEND).name();
    }

    public Schedule(Mode mode, Collection<Rule> entries, State saved) {
        this.mode = Objects.requireNonNull(mode);
        for (Rule r : entries) {
            if (!r.gate().isEmpty()) gates.add(r.gate());
            if (rules.putIfAbsent(r.name(), r) != null) throw new IllegalArgumentException("Duplicate " + r.name());
        }
        guideEnabled = mode != Mode.OFF && rules.values().stream().anyMatch(r -> r.guideMessages() > 0);
        if (mode == Mode.ENFORCE) restore(saved);
    }

    void resume(Schedule previous, State state) {
        if (mode != previous.mode || !previous.pending.isEmpty())
            throw new IllegalStateException("Only reload between ticks in the same mode");
        restore(state);
        serial = previous.serial;
        counters.putAll(previous.counters);
        history.copyFrom(previous.history);
    }

    private void restore(State saved) {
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
        if (mode == Mode.OFF || !gates.contains(name))
            return false;
        if (open) openGates.add(name);
        else openGates.remove(name);
        return true;
    }

    /** Check a secondary effect without creating a reservation or extending a cooldown. */
    public Decision effect(String name, String effect, long now) {
        var d = evaluate(name, now);
        if (d.reason() != Reason.UNMANAGED) {
            count(name + "." + effect, d.reason());
            trace(name,effect,now,d);
        }
        return d;
    }

    boolean noJoinNames(String rule, String pool, long now) {
        var decision = denied(Reason.NO_NAMES,pool);
        count(rule + ".addFakeJoiner",decision.reason());
        trace(rule,"addFakeJoiner",now,decision);
        return decision.allow();
    }

    private void trace(String name, String path, long now, Decision d) {
        String action = d.reason() == Reason.PERMITTED ? "PERMITTED"
                : mode == Mode.AUDIT ? "WOULD DENY" : "DENIED";
        String reason = d.reason() == Reason.PERMITTED ? "" : " " + d.reason() + " " + d.blocker();
        history.record(now,name,(path.isEmpty() ? "" : path + " ") + action + reason,true);
    }

    public Decision request(String name, long now) { return request(name,"",now); }

    Decision request(String name, String kind, long now) {
        var d = evaluate(name, now);
        if (d.reason() == Reason.UNMANAGED) return d;
        count(name, d.reason());
        trace(name,kind,now,d);
        if (d.reason() != Reason.PERMITTED) return d;
        long ticket = ++serial;
        pending.put(name, new Pending(ticket,now));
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
        if (name.equals(friendRule) && names(friendPool,now).isEmpty())
            return denied(Reason.NO_NAMES,friendPool.id());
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
        var attempt = pending.get(name);
        if (ticket == 0 || attempt == null || attempt.ticket() != ticket) return false;
        pending.remove(name);
        if (liveEntity == null) outcome(name,Outcome.FAILED,attempt.tick());
        else {
            active.put(name, liveEntity);
            outcome(name,Outcome.STARTED,attempt.tick());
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

    void observe(String name, long now) {
        if (mode != Mode.OFF && rules.containsKey(name) && observed.add(name)) outcome(name, Outcome.STARTED, now);
    }

    void release(String name, long now) {
        if (observed.remove(name)) finish(name, now);
    }

    void pulse(String name, long now) {
        if (mode == Mode.OFF || !rules.containsKey(name)) return;
        outcome(name, Outcome.STARTED, now);
        finish(name, now);
    }

    private void finish(String name, long now) {
        int delay = rules.get(name).cooldownTicks();
        if (delay > 0) recovery.merge(name, now > Long.MAX_VALUE - delay ? Long.MAX_VALUE : now + delay, Math::max);
        outcome(name, Outcome.FINISHED, now);
    }

    enum Roll { PASSED, MISSED }
    void roll(String name, boolean passed, long now) {
        var result = passed ? Roll.PASSED : Roll.MISSED;
        count(name + ".roll", result);
        history.record(now,name,"storm roll " + result,false);
    }

    private void outcome(String name, Outcome event, long now) {
        count(name,event);
        String until = event == Outcome.FINISHED && recovery.containsKey(name) ? " recovery until tick " + recovery.get(name) : "";
        history.record(now,name,event + until,false);
    }

    List<String> history(String name, int count) { return history.latest(name,count); }
    List<String> names(NamePool pool, long now) { return pool.available(now,guideHigh,openGates); }
    String nameReason(NamePool pool, String name, long now) { return pool.reason(name,now,guideHigh,openGates); }

    /** A read-only report of all blockers, including concurrent conditions behind the first denial. */
    List<String> explain(String name, long now) {
        Rule rule = rules.get(name);
        if (rule == null || mode == Mode.OFF) return List.of(name + " is unmanaged");
        var lines = new ArrayList<String>();
        var d = evaluate(name,now);
        lines.add(name + " | " + mode + " | " + (d.reason() == Reason.PERMITTED ? "eligible for a native attempt"
                : (mode == Mode.AUDIT ? "would block " : "blocked ") + d.reason()));
        if (!rule.enabled()) lines.add("Disabled. Set " + name + ".enabled=true");
        if (!rule.gate().isEmpty() && !openGates.contains(rule.gate()))
            lines.add("Closed gate. Use /horrordirector gate " + rule.gate() + " open");
        if (guideHigh < rule.guideMessages())
            lines.add("Guide " + guideHigh + "/" + rule.guideMessages() + " for the most advanced player");
        if (name.equals(friendRule) && names(friendPool,now).isEmpty())
            lines.add("No eligible names in " + friendPool.id());
        for (String id : pending.keySet()) if (rule.conflicts(rules.get(id)))
            lines.add(id + " has a pending attempt until tick end");
        var busy = new TreeSet<>(active.keySet());
        busy.addAll(observed);
        for (String id : busy) if (rule.conflicts(rules.get(id)))
            lines.add(id + " is active. Wait for it to finish and recover");
        recovery.forEach((id,until) -> {
            if (until > now && rule.conflicts(rules.get(id)))
                lines.add(id + " recovery ends at tick " + until + " (" + (until-now) + " ticks left)");
        });
        return lines;
    }

    private void count(String name, Enum<?> event) { counters.merge(name + "." + event, 1L, Long::sum); }
    public Map<String, Long> counts() { return Collections.unmodifiableMap(counters); }
    public State state() { return new State(active, recovery, openGates, guideCounts, observed); }
    public Mode mode() { return mode; }
}
