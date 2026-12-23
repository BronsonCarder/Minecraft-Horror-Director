package dev.horrordirector.core;

import java.util.*;

/** Bounded in-memory trace. Adjacent identical readiness checks share a row. */
final class EventHistory {
    static final int CAPACITY = 128;
    private record Entry(long first, long last, String rule, String detail, long repeats) {
        String display() {
            return "Tick " + first + (repeats == 1 ? "" : "–" + last + " (x" + repeats + ")")
                    + " | " + rule + " " + detail;
        }
    }

    private final Deque<Entry> rows = new ArrayDeque<>(CAPACITY);

    void copyFrom(EventHistory prior) { rows.addAll(prior.rows); }

    void record(long now, String rule, String detail, boolean group) {
        Entry last = rows.peekLast();
        if (group && last != null && last.rule.equals(rule) && last.detail.equals(detail)
                && now >= last.last && now - last.last <= 20) {
            rows.removeLast();
            rows.addLast(new Entry(last.first,now,rule,detail,last.repeats + 1));
            return;
        }
        if (rows.size() == CAPACITY) rows.removeFirst();
        rows.addLast(new Entry(now,now,rule,detail,1));
    }

    List<String> latest(String rule, int limit) {
        var lines = new ArrayList<String>();
        var it = rows.descendingIterator();
        while (it.hasNext() && lines.size() < limit) {
            var row = it.next();
            if (rule.isEmpty() || row.rule.equals(rule)) lines.add(row.display());
        }
        return List.copyOf(lines);
    }
}
