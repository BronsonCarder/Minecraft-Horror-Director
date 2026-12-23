package dev.horrordirector.core;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/** Server-local adapters for readiness checks, event notifications and observed ongoing activity. */
public final class NativeEvents {
    private final Schedule schedule;
    private final Schedule.Rule weather, echo, hollow;
    private final StormPacing pacing;
    private final Set<UUID> echoes = new HashSet<>();
    private final Set<UUID> ignoredEchoes = new HashSet<>();
    private final Set<UUID> readyHollow = new HashSet<>();
    private final Map<String, Schedule.Rule> serverRules = new HashMap<>();
    private final Set<String> admitted = new HashSet<>();
    private final Map<String, BooleanSupplier> ongoing = new HashMap<>();
    private boolean raining;
    private boolean ignoreStorm;

    NativeEvents(Profile profile, Schedule schedule) {
        this.schedule = schedule;
        pacing = profile.stormPacing();
        weather = profile.sources().get(Profile.WEATHER);
        echo = profile.sources().get(Profile.ECHO);
        hollow = profile.sources().get(Profile.HOLLOW);
        var supported = new HashSet<String>();
        if (weather != null) supported.add(weather.name());
        if (echo != null) supported.add(echo.name());
        for (String source : List.of(Profile.VISITORS, Profile.SCARES)) {
            var rule = profile.sources().get(source);
            if (rule == null) continue;
            serverRules.put(source, rule);
            supported.add(rule.name());
        }
        schedule.retainObserved(supported);
    }

    // Only live, source-matched activity survives a same-mode reload. The end-of-tick
    // boundary has already settled attempts, readiness checks and confirmations.
    void resume(NativeEvents prior) {
        if (weather != null && prior.weather != null) {
            raining = prior.raining;
            ignoreStorm = prior.ignoreStorm;
        }
        if (echo != null && prior.echo != null) echoes.addAll(prior.echoes);
        serverRules.forEach((source,rule) -> {
            var old = prior.serverRules.get(source);
            if (old == null) return;
            var live = prior.ongoing.get(old.name());
            if (live != null) ongoing.put(rule.name(),live);
        });
    }

    public boolean usesHollow() { return hollow != null; }

    // The native tick decrements positive timers before checking for zero. Starting
    // from zero instead selects a fresh dry interval and leaves the thunder clock alone.
    public enum StormStart {
        ALLOW(1), HOLD(2), SKIP(0);
        public final int timer;
        StormStart(int timer) { this.timer = timer; }
    }

    /** Roll once, only after hard gates and conflicts have cleared. */
    public StormStart stormDue(long now, IntSupplier roll100) {
        if (weather == null || raining) return StormStart.ALLOW;
        var decision = schedule.effect(weather.name(), "due", now);
        ignoreStorm = false;
        if (decision.reason() != Schedule.Reason.PERMITTED) {
            ignoreStorm = decision.allow();
            return decision.allow() ? StormStart.ALLOW : StormStart.HOLD;
        }
        int chance = pacing.percent(now);
        boolean passed = chance == 100 || (chance != 0 && roll100.getAsInt() < chance);
        schedule.roll(weather.name(), passed, now);
        if (passed) return StormStart.ALLOW;
        ignoreStorm = schedule.mode() == Schedule.Mode.AUDIT;
        return ignoreStorm ? StormStart.ALLOW : StormStart.SKIP;
    }

    /** Observe command starts and saved storms as well as automatic transitions. */
    public void storm(boolean active, long now) {
        if (weather == null) return;
        raining = active;
        if (active) {
            if (!ignoreStorm) schedule.observe(weather.name(), now);
        } else {
            ignoreStorm = false;
            schedule.release(weather.name(), now);
        }
    }

    public boolean echoReady(UUID player, long now) {
        if (echo == null) return true;
        var decision = schedule.effect(echo.name(), "ready", now);
        if (decision.reason() == Schedule.Reason.PERMITTED) ignoredEchoes.remove(player);
        else ignoredEchoes.add(player);
        return decision.allow();
    }

    // Register every member of a native event. A contradiction can have two simultaneous echoes.
    public void echoRegistered(UUID player, UUID entity, long now) {
        if (echo == null || ignoredEchoes.contains(player)) return;
        if (echoes.add(entity)) schedule.observe(echo.name(), now);
    }

    public void echoAudio(UUID player, long now) {
        if (echo != null && !ignoredEchoes.contains(player)) schedule.pulse(echo.name(), now);
    }

    /** A ready result can precede a failed chance roll or failed placement. Never reserve here. */
    public boolean hollowReady(UUID player, long now) {
        if (hollow == null) return true;
        var decision = schedule.effect(hollow.name(), "ready", now);
        if (decision.reason() == Schedule.Reason.PERMITTED) readyHollow.add(player);
        else readyHollow.remove(player);
        return decision.allow();
    }

    public void hollowFired(UUID player, long now) {
        // Whisperer can signal both note and fire for the same check.
        if (hollow != null && readyHollow.remove(player)) schedule.pulse(hollow.name(), now);
    }

    // Native methods are synchronous. A torch or lightning scare can itself spawn a
    // visitor, so keep the two results separate and admit that nested call independently.
    boolean noJoinNames(String pool, long now) {
        // Audit still lets the native join through. Its callback must not acquire the group.
        admitted.remove(Profile.VISITORS);
        return schedule.noJoinNames(serverRules.get(Profile.VISITORS).name(),pool,now);
    }

    public boolean serverReady(String source, String action, long now) {
        var rule = serverRules.get(source);
        if (rule == null) return true;
        var d = schedule.effect(rule.name(), action, now);
        if (d.reason() == Schedule.Reason.PERMITTED) admitted.add(source);
        else admitted.remove(source);
        return d.allow();
    }

    public void serverStarted(String source, BooleanSupplier present, long now) {
        if (!admitted.remove(source)) return;
        String name = serverRules.get(source).name();
        if (present == null) {
            schedule.pulse(name, now);
        } else if (present.getAsBoolean()) {
            ongoing.put(name, present);
            schedule.observe(name, now);
        }
    }

    void endTick(long now, Predicate<UUID> present) {
        admitted.clear();
        for (var rule : serverRules.values()) {
            var live = ongoing.get(rule.name());
            if (live != null && live.getAsBoolean()) continue;
            ongoing.remove(rule.name());
            schedule.release(rule.name(), now);
        }
        if (echo != null) {
            echoes.removeIf(id -> !present.test(id));
            if (echoes.isEmpty()) schedule.release(echo.name(), now);
            ignoredEchoes.clear();
        }
        // A saved signal without its native activity must not lock a world indefinitely.
        if (weather != null && !raining) schedule.release(weather.name(), now);
        readyHollow.clear();
    }

    String status(long now) {
        return (weather == null ? "" : " | storm " + raining + " (" + pacing.status(now) + ")")
                + (echo == null ? "" : " | tracked echoes " + echoes.size())
                + (hollow == null ? "" : " | Hollow gate on")
                + (serverRules.isEmpty() ? "" : " | Server-Side Horror " + new TreeSet<>(serverRules.keySet()));
    }
}
