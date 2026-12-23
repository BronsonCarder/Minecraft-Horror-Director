package dev.horrordirector.compat;

import dev.horrordirector.core.NamePool;
import java.lang.reflect.Method;
import java.util.*;

/** Per-server overlay on the list read at natural spawn. Never modifies the mod's shared cache. */
public final class FriendRoster {
    private static final System.Logger LOG = System.getLogger("HorrorDirector");
    private final Method name;
    private final Map<String,Object> defaults = new LinkedHashMap<>();
    private boolean failed;

    private FriendRoster(NamePool pool) throws ReflectiveOperationException {
        Class<?> type = Class.forName("com.mrbysco.distantfriends.PlayerData");
        var constructor = type.getConstructor(String.class);
        name = type.getMethod("name");
        for (String id : pool.names()) defaults.put(id.toLowerCase(Locale.ROOT), constructor.newInstance(id));
    }

    public static FriendRoster create(NamePool pool) {
        if (pool == null) return null;
        try {
            return new FriendRoster(pool);
        } catch (ReflectiveOperationException | LinkageError ex) {
            LOG.log(System.Logger.Level.WARNING, "Distant Friends names unavailable. Using native profiles.", ex);
            return null;
        }
    }

    public List<?> overlay(List<?> nativeList, List<String> eligible) {
        if (failed) return nativeList;
        var choices = new LinkedHashMap<String,Object>();
        for (String id : eligible) {
            String key = id.toLowerCase(Locale.ROOT);
            choices.put(key, defaults.get(key));
        }
        try {
            // Reuse matching entries so curator-supplied textures survive. Read on each
            // spawn because Distant Friends can refresh the same list in place.
            for (Object entry : nativeList) {
                if (entry == null) continue;
                String id = (String)name.invoke(entry);
                if (id != null) choices.replace(id.toLowerCase(Locale.ROOT), entry);
            }
            return List.copyOf(choices.values());
        } catch (ReflectiveOperationException | IllegalArgumentException ex) {
            failed = true;
            LOG.log(System.Logger.Level.WARNING, "Unexpected Distant Friends data. Using native profiles.", ex);
            return nativeList;
        }
    }
}
