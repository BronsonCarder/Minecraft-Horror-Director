package dev.horrordirector.audio;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/** All resource lookups happen on reload. Playback just switches a cache key. */
public final class Routes<K> {
    public enum Mode {
        BASE, MUSIC, AMBIANCE, BOTH, NIGHT;

        public Mode at(long time) {
            if (this != NIGHT) return this;
            long tick = Math.floorMod(time, 24000L);
            return tick >= 13000 && tick < 23000 ? BOTH : BASE;
        }
    }

    private record Choice<K>(K base, K music, K ambiance) {}
    private final Map<K, Choice<K>> choices;
    private final int missing;

    private Routes(Map<K, Choice<K>> choices, int missing) {
        this.choices = Map.copyOf(choices);
        this.missing = missing;
    }

    public static <K> Routes<K> empty() { return new Routes<>(Map.of(), 0); }
    public int size() { return choices.size(); }
    public int missing() { return missing; }

    public K select(K id, Mode resolved) {
        if (resolved == Mode.BOTH) return id;
        Choice<K> choice = choices.get(id);
        if (choice == null) return id;
        return switch (resolved) {
            case BASE -> choice.base();
            case MUSIC -> choice.music();
            case AMBIANCE -> choice.ambiance();
            default -> id;
        };
    }

    /** Input stack order follows ResourceManager.getAllResources (low to high).
     * Aliases are staged separately and only written to the caller's reload-local map.
     */
    public static <K,R> Routes<K> index(Map<K,R> files, Predicate<K> inScope,
            Function<K,List<R>> stack, Function<R,String> pack, String music, String ambiance,
            java.util.function.BiFunction<K,Integer,K> alias) {
        if (music.isBlank() && ambiance.isBlank()) return empty();
        if (!music.isBlank() && music.equals(ambiance))
            throw new IllegalArgumentException("Music and ambiance pack IDs must differ");
        Map<K,Choice<K>> choices = new HashMap<>();
        Map<K,R> additions = new HashMap<>();
        int missing = 0;
        for (var file : files.entrySet()) {
            K id = file.getKey();
            if (!inScope.test(id)) continue;
            String winner = pack.apply(file.getValue());
            if (winner.isBlank() || !(winner.equals(music) || winner.equals(ambiance))) continue;
            List<R> layers = stack.apply(id);
            if (layers.isEmpty() || !winner.equals(pack.apply(layers.getLast()))) {
                missing++;
                continue;
            }
            // Find the highest unmanaged layer. Never bypass a higher unrelated pack.
            int base = -1;
            for (int i = layers.size() - 2; i >= 0; --i) {
                String name = pack.apply(layers.get(i));
                if (!name.equals(music) && !name.equals(ambiance)) { base = i; break; }
            }
            if (base < 0) { missing++; continue; }
            K plain = alias.apply(id, base);
            if (files.containsKey(plain) || additions.containsKey(plain)) { missing++; continue; }
            Map<K,R> local = new HashMap<>();
            local.put(plain, layers.get(base));
            K onlyMusic = plain, onlyAmbiance = plain;
            boolean collision = false;
            for (int i = base + 1; i < layers.size(); ++i) {
                boolean top = i == layers.size() - 1;
                K variant = top ? id : alias.apply(id, i);
                if (!top) {
                    if (files.containsKey(variant) || additions.containsKey(variant)
                            || local.putIfAbsent(variant, layers.get(i)) != null) {
                        collision = true;
                        break;
                    }
                }
                if (pack.apply(layers.get(i)).equals(music)) onlyMusic = variant;
                else onlyAmbiance = variant;
            }
            if (collision) { missing++; continue; }
            choices.put(id, new Choice<>(plain, onlyMusic, onlyAmbiance));
            additions.putAll(local);
        }
        files.putAll(additions);
        return new Routes<>(choices, missing);
    }
}
