package dev.horrordirector.fabric;

import dev.horrordirector.core.Schedule;
import java.util.*;
import net.minecraft.command.CommandFunctionAction;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.SpawnHelper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Run through Fabric Loader so these assertions examine transformed Minecraft classes. */
final class FabricSmokeTest {
    private static void assertHandler(Class<?> target, String suffix) {
        assertTrue(Arrays.stream(target.getDeclaredMethods()).anyMatch(m -> m.getName().contains(suffix)),
                () -> "Missing injected handler " + suffix + " in " + target.getName());
    }

    @Test void functionHookApplies() {
        assertHandler(CommandFunctionAction.class, "hd$beforeFunction");
    }

    @Test void naturalSpawnHookApplies() {
        assertHandler(SpawnHelper.class, "hd$natural");
    }

    @Test void savedStateRoundTrip() {
        var state = new DirectorState();
        var input = new Schedule.State(Map.of("fog", new UUID(7,9)),
                Map.of("friend",4_294_967_301L),Set.of("guide_ready"));
        state.update(input);
        assertTrue(state.isDirty());
        var tag = state.writeNbt(new NbtCompound(), null);
        var restored = DirectorState.TYPE.deserializer().apply(tag, null);
        assertEquals(input,restored.snapshot());
        restored.update(input);
        assertFalse(restored.isDirty());
        restored.update(Schedule.State.EMPTY);
        assertTrue(restored.isDirty());
        assertEquals(Schedule.State.EMPTY,DirectorState.TYPE.deserializer().apply(
                restored.writeNbt(new NbtCompound(),null), null).snapshot());
    }
}
