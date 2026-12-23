package dev.horrordirector.fabric;

import dev.horrordirector.core.Schedule;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.world.PersistentState;

/** One save per Minecraft server, stored in the overworld. */
final class DirectorState extends PersistentState {
    static final Type<DirectorState> TYPE = new Type<>(DirectorState::new, DirectorState::read, null);
    private Schedule.State current = Schedule.State.EMPTY;

    private Map<String,String> ruleNames = Map.of();
    Schedule.State snapshot(Map<String,String> next) { return current.remap(ruleNames,next); }
    Schedule.State snapshot() { return current; }
    void update(Schedule.State state) { update(state,ruleNames); }
    void update(Schedule.State state, Map<String,String> names) {
        if (!state.equals(current) || !names.equals(ruleNames)) {
            ruleNames = Map.copyOf(names);
            current = state;
            markDirty();
        }
    }

    private static DirectorState read(NbtCompound nbt, RegistryWrapper.WrapperLookup registry) {
        var live = new HashMap<String,UUID>();
        var deadlines = new HashMap<String,Long>();
        NbtCompound active = nbt.getCompound("active");
        for (String name : active.getKeys()) {
            if (active.containsUuid(name)) live.put(name, active.getUuid(name));
        }
        NbtCompound recovery = nbt.getCompound("recovery");
        for (String name : recovery.getKeys()) deadlines.put(name, recovery.getLong(name));
        NbtCompound flags = nbt.getCompound("gates");
        var open = new HashSet<String>();
        for (String name : flags.getKeys()) if (flags.getBoolean(name)) open.add(name);
        var counts = new HashMap<UUID,Integer>();
        NbtCompound guide = nbt.getCompound("guideCounts");
        for (String key : guide.getKeys()) {
            int value = guide.getInt(key);
            if (value <= 0) continue;
            try {
                UUID id = UUID.fromString(key);
                if (id.toString().equals(key)) counts.put(id, value);
            } catch (IllegalArgumentException ignored) {
                // Skip a damaged key and keep the rest of the save.
            }
        }
        var observed = new HashSet<String>();
        var signals = nbt.getCompound("observed");
        for (String name : signals.getKeys()) if (signals.getBoolean(name)) observed.add(name);
        var state = new DirectorState();
        var names = new TreeMap<String,String>();
        var bindings = nbt.getCompound("sources");
        for (String key : bindings.getKeys()) {
            String name = bindings.getString(key);
            if (!name.isBlank()) names.put(key,name);
        }
        state.ruleNames = Map.copyOf(names);
        state.current = new Schedule.State(live, deadlines, open, counts, observed);
        return state;
    }

    @Override public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registry) {
        var active = new NbtCompound();
        current.active().forEach(active::putUuid);
        var recovery = new NbtCompound();
        current.recovery().forEach(recovery::putLong);
        var flags = new NbtCompound();
        current.openGates().forEach(key -> flags.putBoolean(key, true));
        var guide = new NbtCompound();
        current.guideCounts().forEach((player, count) -> guide.putInt(player.toString(), count));
        var signals = new NbtCompound();
        current.observed().forEach(name -> signals.putBoolean(name, true));
        var bindings = new NbtCompound();
        ruleNames.forEach(bindings::putString);
        nbt.put("sources",bindings);
        nbt.put("observed", signals);
        nbt.put("guideCounts", guide);
        nbt.put("active", active);
        nbt.put("recovery", recovery);
        nbt.put("gates", flags);
        return nbt;
    }
}
