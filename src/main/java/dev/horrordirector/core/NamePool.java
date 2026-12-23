package dev.horrordirector.core;

import java.util.*;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/** The list is shared by its assignments. Selection uses the current save, never a global cache. */
public record NamePool(String id, List<String> names, Map<String,Window> windows) {
    public NamePool(String id, List<String> names) { this(id, names, Map.of()); }

    public NamePool {
        names = List.copyOf(names);
        windows = Map.copyOf(windows);
        var seen = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (names.isEmpty()) throw new IllegalArgumentException("Empty name pool " + id);
        for (String name : names) {
            if (!name.matches("[a-zA-Z0-9_]{1,16}") || !seen.add(name))
                throw new IllegalArgumentException("Invalid or duplicate player name in pool " + id);
        }
        for (String name : windows.keySet()) if (!names.contains(name))
            throw new IllegalArgumentException("Unknown member " + name + " in namePool." + id + ". Check spelling and case.");
    }

    public record Window(long fromDay, long untilDay, int guideMessages, long untilGuideMessages,
                         String gate, String untilGate) {
        static Window parse(String key, Map<String,String> fields) {
            for (String field : fields.keySet())
                if (!Set.of("fromDay","untilDay","guideMessages","untilGuideMessages","gate","untilGate").contains(field))
                    throw new IllegalArgumentException("Unknown setting " + key + "." + field);
            long day = Long.parseLong(fields.getOrDefault("fromDay","0"));
            long end = Long.parseLong(fields.getOrDefault("untilDay",Long.toString(Long.MAX_VALUE)));
            int guide = Integer.parseInt(fields.getOrDefault("guideMessages","0"));
            long last = fields.containsKey("untilGuideMessages") ? Integer.parseInt(fields.get("untilGuideMessages")) : Long.MAX_VALUE;
            String open = fields.containsKey("gate") ? Profile.valid(fields.get("gate")) : "";
            String close = fields.containsKey("untilGate") ? Profile.valid(fields.get("untilGate")) : "";
            if (day < 0 || day > Long.MAX_VALUE / 24000L || end <= day || guide < 0 || last <= guide
                    || (!open.isEmpty() && open.equals(close)))
                throw new IllegalArgumentException("Unreachable name conditions for " + key);
            return new Window(day,end,guide,last,open,close);
        }

        boolean usesGuide() { return guideMessages > 0 || untilGuideMessages != Long.MAX_VALUE; }

        String reason(long day, int guide, Set<String> gates) {
            if (day >= untilDay) return "retired at day " + untilDay;
            if (guide >= untilGuideMessages) return "retired at Guide " + untilGuideMessages;
            if (!untilGate.isEmpty() && gates.contains(untilGate)) return "retired while " + untilGate + " is open";
            if (day < fromDay) return "wait for day " + fromDay;
            if (guide < guideMessages) return "wait for Guide " + guideMessages;
            if (!gate.isEmpty() && !gates.contains(gate)) return "open gate " + gate;
            return "";
        }
    }

    static NamePool parse(String id, String value, Map<String,Map<String,String>> conditions) {
        var windows = new LinkedHashMap<String,Window>();
        conditions.forEach((name,fields) -> windows.put(name, Window.parse("namePool." + id + "." + name, fields)));
        return new NamePool(id, Arrays.stream(value.split(",", -1)).map(String::strip).toList(), windows);
    }

    String reason(String name, long now, int guide, Set<String> gates) {
        Window window = windows.get(name);
        return window == null ? "" : window.reason(Math.max(0, now) / 24_000L, guide, gates);
    }

    List<String> available(long now, int guide, Set<String> gates) {
        if (windows.isEmpty()) return names;
        return names.stream().filter(n -> reason(n,now,guide,gates).isEmpty()).toList();
    }

    public String pick(RandomGenerator random, Predicate<String> inUse, String fallback) {
        return pick(names, random, inUse, fallback);
    }

    public static String pick(List<String> eligible, RandomGenerator random, Predicate<String> inUse, String fallback) {
        var available = eligible.stream().filter(inUse.negate()).toList();
        return available.isEmpty() ? fallback : available.get(random.nextInt(available.size()));
    }
}
