package dev.horrordirector.core;

import java.util.*;
import java.util.function.Predicate;

/** Server-local adapters for readiness checks, event notifications and observed ongoing activity. */
public final class NativeEvents {
    private final Schedule schedule;
    private final Schedule.Rule weather, echo, hollow;
    private final Set<UUID> echoes = new HashSet<>();
    private final Set<UUID> ignoredEchoes = new HashSet<>();
    private final Set<UUID> readyHollow = new HashSet<>();
    private boolean raining;
    private boolean ignoreStorm;

    NativeEvents(Profile profile, Schedule schedule) {
        this.schedule = schedule;
        weather = profile.sources().get(Profile.WEATHER);
        echo = profile.sources().get(Profile.ECHO);
        hollow = profile.sources().get(Profile.HOLLOW);
        var supported = new HashSet<String>();
        if (weather != null) supported.add(weather.name());
        if (echo != null) supported.add(echo.name());
        schedule.retainObserved(supported);
    }

    public boolean usesHollow() { return hollow != null; }

    /** Called at the dry-to-wet boundary only. The native thunder timer must keep advancing. */
    public boolean stormDue(long now) {
        if (weather == null || raining) return true;
        var decision = schedule.effect(weather.name(), "due", now);
        ignoreStorm = decision.allow() && decision.reason() != Schedule.Reason.PERMITTED;
        return decision.allow();
    }

    /** Observe command starts and saved storms as well as automatic transitions. */
    public void storm(boolean active, long now) {
        if (weather == null) return;
        raining = active;
        if (active) {
            if (!ignoreStorm) schedule.observe(weather.name());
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
    public void echoRegistered(UUID player, UUID entity) {
        if (echo == null || ignoredEchoes.contains(player)) return;
        if (echoes.add(entity)) schedule.observe(echo.name());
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

    void endTick(long now, Predicate<UUID> present) {
        if (echo != null) {
            echoes.removeIf(id -> !present.test(id));
            if (echoes.isEmpty()) schedule.release(echo.name(), now);
            ignoredEchoes.clear();
        }
        // A saved signal without its native activity must not lock a world indefinitely.
        if (weather != null && !raining) schedule.release(weather.name(), now);
        readyHollow.clear();
    }

    String status() {
        return (weather == null ? "" : " | storm " + raining)
                + (echo == null ? "" : " | tracked echoes " + echoes.size())
                + (hollow == null ? "" : " | Hollow gate on");
    }
}
