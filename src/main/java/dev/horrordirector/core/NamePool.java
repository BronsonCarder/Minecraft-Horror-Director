package dev.horrordirector.core;

import java.util.*;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/** Fictional cast supplied by the curator. No harvesting player history or changing mod configs. */
public record NamePool(String id, List<String> names) {
    public NamePool {
        names = List.copyOf(names);
        var seen = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (names.isEmpty()) throw new IllegalArgumentException("Empty name pool " + id);
        for (String name : names) {
            if (!name.matches("[a-zA-Z0-9_]{1,16}") || !seen.add(name))
                throw new IllegalArgumentException("Invalid or duplicate player name in pool " + id);
        }
    }

    static NamePool parse(String id, String value) {
        return new NamePool(id, Arrays.stream(value.split(",", -1)).map(String::strip).toList());
    }

    public String pick(RandomGenerator random, Predicate<String> inUse, String fallback) {
        var available = names.stream().filter(inUse.negate()).toList();
        return available.isEmpty() ? fallback : available.get(random.nextInt(available.size()));
    }
}
