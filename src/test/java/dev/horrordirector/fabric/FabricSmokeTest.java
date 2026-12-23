package dev.horrordirector.fabric;

import dev.horrordirector.core.Schedule;
import dev.horrordirector.compat.OptionalMods;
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

    @Test void curatorCommandTree() {
        var dispatcher = new com.mojang.brigadier.CommandDispatcher<net.minecraft.server.command.ServerCommandSource>();
        HorrorDirector.registerCommands(dispatcher);
        for (var path : List.of("validate","reload","status","history","history count","history rule rule",
                "history rule rule count","explain rule","guide set player count","gate name close")) {
            var node = dispatcher.findNode(Arrays.asList(("horrordirector " + path).split(" ")));
            assertNotNull(node,path);
            assertNotNull(node.getCommand(),path);
        }
    }

    @Test void resumeBySourceAfterReload() {
        var state = new DirectorState();
        var id = new UUID(7,9);
        state.update(new Schedule.State(Map.of("fog",id),Map.of("friend",600L),Set.of("release"),
                Map.of(id,4),Set.of("storm")),Map.of("fog.sightings","fog","weather.storm","storm","natural:a:b","friend"));
        var tag = state.writeNbt(new NbtCompound(),null);
        var restored = DirectorState.TYPE.deserializer().apply(tag,null);
        var next = restored.snapshot(Map.of("fog.sightings","new_fog","weather.storm","rain","natural:c:d","friend"));
        assertEquals(Map.of("new_fog",id),next.active());
        assertEquals(Set.of("rain"),next.observed());
        assertTrue(next.recovery().isEmpty());
        assertEquals(4,next.guideCounts().get(id));
        assertTrue(next.openGates().contains("release"));
    }

    @Test void functionHookApplies() {
        assertHandler(CommandFunctionAction.class, "hd$beforeFunction");
    }

    @Test void naturalSpawnHookApplies() {
        assertHandler(SpawnHelper.class, "hd$natural");
    }

    @Test void missingOptionalMods() {
        var plugin = new OptionalMods();
        assertFalse(plugin.shouldApplyMixin("test", "test.GuideVoiceMixin"));
        assertFalse(plugin.shouldApplyMixin("test", "test.WhiteEndermanMixin"));
        for (String name : List.of("WeatherMixin","EchoDirectorMixin","EchoAudioMixin","HollowGateMixin","WhispererMixin",
                "CavePacketMixin","CaveSoundMixin","ServerHorrorMixin","FriendNamesMixin","ImpostorNameMixin"))
            assertFalse(plugin.shouldApplyMixin("test", "test." + name));
        assertTrue(plugin.shouldApplyMixin("test", "test.NaturalSpawnMixin"));
    }

    @Test void legacyAndDamagedCounts() {
        var tag = new NbtCompound();
        var flags = new NbtCompound();
        flags.putBoolean("guide_ready", true);
        tag.put("gates", flags);
        var legacy = DirectorState.TYPE.deserializer().apply(tag, null).snapshot();
        assertEquals(Set.of("guide_ready"), legacy.openGates());
        assertTrue(legacy.guideCounts().isEmpty());
        assertTrue(legacy.observed().isEmpty());
        var counts = new NbtCompound();
        var id = new UUID(3,4);
        counts.putInt(id.toString(), 2);
        counts.putInt("bad", 99);
        counts.putInt("1-2-3-4-5", 99);
        counts.putInt(new UUID(1,2).toString(), -1);
        tag.put("guideCounts", counts);
        assertEquals(Map.of(id,2), DirectorState.TYPE.deserializer().apply(tag, null).snapshot().guideCounts());
    }

    @Test void savedStateRoundTrip() {
        var state = new DirectorState();
        var input = new Schedule.State(Map.of("fog", new UUID(7,9)),
                Map.of("friend",4_294_967_301L),Set.of("guide_ready"), Map.of(new UUID(3,4),2, new UUID(4,5),3),
                Set.of("storm","echo"));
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
