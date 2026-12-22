package tfar.whiteenderman;

import java.util.function.Supplier;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;

/** Synthetic target for the field access injection only. */
public final class WhiteEnderman {
    private static final Supplier<Boolean> WHITE_ENDERMAN = () -> true;
    public static boolean onEntityJoinLevel(Entity original, World world, boolean loaded) {
        return !loaded && WHITE_ENDERMAN.get();
    }
}
