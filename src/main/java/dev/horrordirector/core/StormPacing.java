package dev.horrordirector.core;

import java.util.*;

/** Percent of eligible automatic dry-to-wet transitions, by elapsed Overworld game days. */
public final class StormPacing {
    public static final StormPacing NATIVE = parse("0:100");
    private static final long DAY = 24_000L;
    private final NavigableMap<Long,Integer> steps;

    private StormPacing(NavigableMap<Long,Integer> steps) {
        this.steps = Collections.unmodifiableNavigableMap(steps);
    }

    public static StormPacing parse(String text) {
        var steps = new TreeMap<Long,Integer>();
        for (String pair : text.split(",", -1)) {
            var fields = pair.strip().split(":", -1);
            if (fields.length != 2) throw new IllegalArgumentException("Expected day:percent in chanceByDay");
            long day = Long.parseLong(fields[0].strip());
            int chance = Integer.parseInt(fields[1].strip());
            if (day > Long.MAX_VALUE / DAY || (steps.isEmpty() ? day != 0 : day <= steps.lastKey()))
                throw new IllegalArgumentException("chanceByDay must start at day 0 with increasing days");
            if (chance < 0 || chance > 100)
                throw new IllegalArgumentException("Storm percentage must be between 0 and 100");
            steps.put(day, chance);
        }
        return new StormPacing(steps);
    }

    boolean neverStarts() { return steps.values().stream().allMatch(chance -> chance == 0); }

    public int percent(long now) { return steps.floorEntry(Math.max(0, now) / DAY).getValue(); }

    public String status(long now) {
        long day = Math.max(0, now) / DAY;
        var next = steps.higherEntry(day);
        return "day " + day + ", " + percent(now) + "% of eligible attempts"
                + (next == null ? "" : ", next " + next.getValue() + "% at day " + next.getKey());
    }
}
