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

    Schedule.State snapshot() { return current; }
    void update(Schedule.State state) {
        if (!state.equals(current)) {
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
        var state = new DirectorState();
        state.current = new Schedule.State(live, deadlines, open);
        return state;
    }

    @Override public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registry) {
        var active = new NbtCompound();
        current.active().forEach(active::putUuid);
        var recovery = new NbtCompound();
        current.recovery().forEach(recovery::putLong);
        var flags = new NbtCompound();
        current.openGates().forEach(key -> flags.putBoolean(key, true));
        nbt.put("active", active);
        nbt.put("recovery", recovery);
        nbt.put("gates", flags);
        return nbt;
    }
}
