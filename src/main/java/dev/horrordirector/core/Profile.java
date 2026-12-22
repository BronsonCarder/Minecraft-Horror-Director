package dev.horrordirector.core;

import java.util.*;
import java.util.regex.Pattern;

/** One flat, UTF-8 key=value file per pack. No implicit management of installed mods. */
public record Profile(Schedule.Mode mode, Map<String, Schedule.Rule> sources, boolean includeFogEffects,
                      boolean includeCaveEffects) {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_-]{0,47}");
    private static final Set<String> FIELDS = Set.of("source", "groups", "cooldownTicks", "enabled", "gate", "guideMessages", "includeEffects");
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

    private static final Set<String> NAMED = Set.of(FOG, WHITE, WEATHER, ECHO, HOLLOW, VISITORS, SCARES, CAVE);

    public Profile {
        sources = Map.copyOf(sources);
    }

    public static Profile parse(List<String> lines) {
        var byName = new TreeMap<String, Map<String,String>>();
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
                mode = Schedule.Mode.valueOf(value.toUpperCase(Locale.ROOT));
                continue;
            }
            String[] parts = key.split("\\.", -1);
            if (parts.length != 2 || !FIELDS.contains(parts[1]))
                throw new IllegalArgumentException("Unknown setting " + key);
            var fields = byName.computeIfAbsent(valid(parts[0]), ignored -> new HashMap<>());
            if (fields.putIfAbsent(parts[1], value) != null) throw new IllegalArgumentException("Duplicate " + key);
        }
        var sources = new LinkedHashMap<String,Schedule.Rule>();
        boolean effects = false, caveEffects = false;
        for (var entry : byName.entrySet()) {
            String name = entry.getKey();
            var fields = entry.getValue();
            String source = fields.getOrDefault("source", "");
            if (!NAMED.contains(source) && !source.matches("natural:[a-z0-9_.-]+:[a-z0-9_./-]+"))
                throw new IllegalArgumentException("Missing or invalid source for " + name);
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
        return new Profile(mode == null ? Schedule.Mode.OFF : mode, sources, effects, caveEffects);
    }

    private static String valid(String value) {
        if (!NAME.matcher(value).matches()) throw new IllegalArgumentException("Invalid name '" + value + "'");
        return value;
    }
}
