package dev.horrordirector.core;

import java.util.*;
import java.util.function.Function;

/** Read-only checks shared by startup, validation and the staged live reload. */
public record ConfigReview(Profile active, Map<String,String> skipped, List<String> warnings) {
    public static ConfigReview inspect(List<String> lines, Function<String,String> unavailable,
                                       boolean friends, boolean guide, boolean live) {
        var profile = Profile.parse(lines);
        var warnings = new ArrayList<String>();
        var skipped = new TreeMap<String,String>();
        var sources = new HashMap<>(profile.sources());
        var defined = new TreeSet<String>();
        boolean explicitMode = false;
        for (String line : lines) {
            int eq = line.indexOf('=');
            if (eq < 1) continue;
            String key = line.substring(0,eq).strip();
            if (key.equals("mode")) explicitMode = true;
            String prefix = "namePool.";
            if (key.startsWith(prefix) && key.indexOf('.',prefix.length()) < 0) defined.add(key.substring(prefix.length()));
        }
        if (!explicitMode && live) throw new IllegalArgumentException("Set mode explicitly. Use mode=off to disable.");
        if (!explicitMode) warnings.add("No mode setting. Scheduling is off.");
        profile.namePools().values().forEach(pool -> defined.remove(pool.id()));
        for (String id : defined) warnings.add("Unused name pool " + id);
        for (var item : new TreeMap<>(profile.sources()).entrySet()) {
            String id = item.getKey();
            var rule = item.getValue();
            String missing = unavailable.apply(id);
            if (missing != null) {
                skipped.put(rule.name(),missing);
                warnings.add(rule.name() + " skipped. " + missing);
                sources.remove(id);
                continue;
            }
            if (!rule.enabled()) warnings.add(rule.name() + " is disabled. New attempts will be denied in enforce mode.");
            if (id.equals(Profile.WEATHER) && profile.stormPacing().neverStarts())
                warnings.add(rule.name() + " has zero chance at every stage. Only manual storms can start.");
            if (id.equals(Profile.FRIEND) && !friends && profile.namePools().containsKey(id))
                warnings.add(rule.name() + " needs Distant Friends 0.9.5 for name selection. Natural scheduling remains available.");
        }
        var active = profile.withSources(sources,friends);
        if (active.mode() != Schedule.Mode.OFF && sources.isEmpty()) {
            if (live) throw new IllegalArgumentException("No available encounter rules. "
                    + String.join(" ",warnings) + " Use mode=off to disable.");
            warnings.add("No available encounter rules.");
        }
        if (active.usesGuide() && !guide)
            warnings.add("Automatic Guide progress needs Ancient Builders 0.5.2-dev in single player. "
                    + "Use /horrordirector guide set to seed counts.");
        new TreeMap<>(active.namePools()).forEach((id,pool) -> {
            var rule = sources.get(id);
            if (pool.windows().size() == pool.names().size())
                warnings.add(rule.name() + " has no unconditional name. Check for empty stages with /horrordirector explain " + rule.name());
            pool.windows().forEach((name,window) -> {
                if (rule.guideMessages() >= window.untilGuideMessages()
                        || (!rule.gate().isEmpty() && rule.gate().equals(window.untilGate())))
                    warnings.add(rule.name() + " cannot select " + name + " on a scheduled start. "
                            + "The rule requires a condition that retires this name.");
            });
        });
        return new ConfigReview(active,Map.copyOf(skipped),List.copyOf(warnings));
    }

    public boolean running() { return active.mode() != Schedule.Mode.OFF && !active.sources().isEmpty(); }

    public String summary() {
        return active.mode() + " | " + active.sources().size() + " available rules | " + skipped.size()
                + " skipped | " + warnings.size() + " warnings";
    }
}
