package dev.horrordirector.core;

import java.util.*;
import java.util.regex.Pattern;

/** One flat, UTF-8 key=value file per pack. No implicit management of installed mods. */
public record Profile(Schedule.Mode mode, Map<String, Schedule.Rule> sources, boolean includeFogEffects,
                      boolean includeCaveEffects, StormPacing stormPacing, Map<String,NamePool> namePools) {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_-]{0,47}");
    private static final Set<String> FIELDS = Set.of("source", "groups", "cooldownTicks", "enabled", "gate", "guideMessages",
            "includeEffects", "chanceByDay", "namePool");
    public static final String FOG = "fog.sightings";
    public static final String WEATHER = "weather.storm";
    public static final String ECHO = "echo.events";
    public static final String HOLLOW = "hollow.events";
    public static final String VISITORS = "serversidehorror.visitors";
    public static final String SCARES = "serversidehorror.effects";
    public static final String CAVE = "claustrophobia.events";
    public static final String WHITE = "whiteenderman.conversion";
    public static final String WHITE_TYPE = "whiteenderman:white_enderman";
    public static final String NATURAL = "natural:";

    public static final String FRIEND = NATURAL + "distantfriends:friend";

    private static final Set<String> NAMED = Set.of(FOG, WHITE, WEATHER, ECHO, HOLLOW, VISITORS, SCARES, CAVE);

    public Profile {
        sources = Map.copyOf(sources);
        namePools = Map.copyOf(namePools);
    }

    public Profile withSources(Map<String,Schedule.Rule> active, boolean friendNamesSupported) {
        var pools = new HashMap<>(namePools);
        pools.keySet().retainAll(active.keySet());
        if (!friendNamesSupported) pools.remove(FRIEND);
        return new Profile(mode, active, includeFogEffects, includeCaveEffects, stormPacing, pools);
    }

    public static Profile parse(List<String> lines) {
        var byName = new TreeMap<String, Map<String,String>>();
        var pools = new HashMap<String,NamePool>();
        var definitions = new LinkedHashMap<String,String>();
        var windows = new LinkedHashMap<String,Map<String,Map<String,String>>>();
        Schedule.Mode mode = null;
        int lineNo = 0;
        for (String raw : lines) {
            ++lineNo;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) throw new IllegalArgumentException("Expected key=value on line " + lineNo);
            String key = line.substring(0,eq).strip();
            String value = line.substring(eq+1).strip();
            if (key.equals("mode")) {
                if (mode != null) throw new IllegalArgumentException("Duplicate mode");
                try {
                    mode = Schedule.Mode.valueOf(value.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException("Line " + lineNo + " expects mode=off, audit or enforce");
                }
                continue;
            }
            if (key.startsWith("namePool.")) {
                String[] path = key.split("\\.", -1);
                String id = valid(path[1]);
                if (path.length == 2) {
                    if (definitions.putIfAbsent(id,value) != null)
                        throw new IllegalArgumentException("Duplicate name pool " + id);
                } else if (path.length == 4) {
                    if (Set.of("fromDay","untilDay","guideMessages","untilGuideMessages").contains(path[3]))
                        number(key,value,lineNo,path[3].endsWith("Day") ? Long.MAX_VALUE / 24000L : Integer.MAX_VALUE);
                    var fields = windows.computeIfAbsent(id,k -> new LinkedHashMap<>())
                            .computeIfAbsent(path[2],k -> new LinkedHashMap<>());
                    if (fields.putIfAbsent(path[3],value) != null)
                        throw new IllegalArgumentException("Duplicate " + key);
                } else throw new IllegalArgumentException("Unknown setting " + key + " on line " + lineNo);
                continue;
            }
            String[] parts = key.split("\\.", -1);
            if (parts.length != 2 || !FIELDS.contains(parts[1]))
                throw new IllegalArgumentException("Unknown setting " + key + " on line " + lineNo);
            if (parts[1].equals("cooldownTicks") || parts[1].equals("guideMessages"))
                number(key,value,lineNo,Integer.MAX_VALUE);
            var fields = byName.computeIfAbsent(valid(parts[0]), ignored -> new HashMap<>());
            if (fields.putIfAbsent(parts[1], value) != null) throw new IllegalArgumentException("Duplicate " + key);
        }
        for (String id : windows.keySet()) if (!definitions.containsKey(id))
            throw new IllegalArgumentException("Unknown name pool " + id);
        definitions.forEach((id,value) -> pools.put(id,NamePool.parse(id,value,windows.getOrDefault(id,Map.of()))));
        var sources = new LinkedHashMap<String,Schedule.Rule>();
        boolean effects = false, caveEffects = false;
        var pacing = StormPacing.NATIVE;
        var assigned = new HashMap<String,NamePool>();
        for (var entry : byName.entrySet()) {
            String name = entry.getKey();
            var fields = entry.getValue();
            String source = fields.getOrDefault("source", "");
            if (!NAMED.contains(source) && !source.matches("natural:[a-z0-9_.-]+:[a-z0-9_./-]+"))
                throw new IllegalArgumentException("Missing or invalid source for " + name);
            if (fields.containsKey("chanceByDay")) {
                if (!source.equals(WEATHER)) throw new IllegalArgumentException("chanceByDay requires weather.storm");
                pacing = StormPacing.parse(fields.get("chanceByDay"));
            }
            if (fields.containsKey("namePool")) {
                if (!source.equals(VISITORS) && !source.equals(FRIEND) && !source.equals(HOLLOW))
                    throw new IllegalArgumentException("Unsupported namePool for " + name);
                var pool = pools.get(fields.get("namePool"));
                if (pool == null) throw new IllegalArgumentException("Unknown namePool for " + name);
                assigned.put(source, pool);
            }
            if (fields.containsKey("includeEffects")) {
                String option = fields.get("includeEffects");
                if ((!source.equals(FOG) && !source.equals(CAVE)) || (!option.equals("true") && !option.equals("false")))
                    throw new IllegalArgumentException("Invalid includeEffects for " + name);
                if (source.equals(FOG)) effects = Boolean.parseBoolean(option);
                else caveEffects = Boolean.parseBoolean(option);
            }
            var groups = new HashSet<String>();
            if (fields.containsKey("groups"))
                for (String group : fields.get("groups").split(",", -1)) groups.add(valid(group.strip()));
            String enabled = fields.getOrDefault("enabled", "true");
            if (!enabled.equals("true") && !enabled.equals("false"))
                throw new IllegalArgumentException("Invalid enabled flag for " + name);
            String gate = fields.containsKey("gate") ? valid(fields.get("gate")) : "";
            var rule = new Schedule.Rule(name, groups, Integer.parseInt(fields.getOrDefault("cooldownTicks","0")),
                    Boolean.parseBoolean(enabled), gate, Integer.parseInt(fields.getOrDefault("guideMessages","0")));
            if (sources.putIfAbsent(source, rule) != null)
                throw new IllegalArgumentException("Duplicate source " + source);
        }
        return new Profile(mode == null ? Schedule.Mode.OFF : mode, sources, effects, caveEffects, pacing, assigned);
    }

    public boolean usesGuide() {
        return sources.values().stream().anyMatch(r -> r.guideMessages() > 0) ||
                namePools.values().stream().flatMap(p -> p.windows().values().stream()).anyMatch(NamePool.Window::usesGuide);
    }

    public Set<String> gates() {
        var result = new TreeSet<String>();
        sources.values().forEach(r -> result.add(r.gate()));
        namePools.values().forEach(p -> p.windows().values().forEach(w -> {
            result.add(w.gate());
            result.add(w.untilGate());
        }));
        result.remove("");
        return Set.copyOf(result);
    }

    public Map<String,String> ruleNames() {
        var names = new TreeMap<String,String>();
        sources.forEach((id,r) -> names.put(id,r.name()));
        return Map.copyOf(names);
    }

    private static void number(String key, String value, int line, long max) {
        try {
            long n = Long.parseLong(value);
            if (n >= 0 && n <= max) return;
        } catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException("Line " + line + " expects " + key + " between 0 and " + max);
    }

    static String valid(String value) {
        if (!NAME.matcher(value).matches()) throw new IllegalArgumentException("Invalid name '" + value + "'");
        return value;
    }
}
