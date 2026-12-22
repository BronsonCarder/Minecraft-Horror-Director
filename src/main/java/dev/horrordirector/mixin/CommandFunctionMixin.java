package dev.horrordirector.mixin;

import dev.horrordirector.fabric.HorrorDirector;
import net.minecraft.command.CommandExecutionContext;
import net.minecraft.command.CommandFunctionAction;
import net.minecraft.command.Frame;
import net.minecraft.command.ReturnValueConsumer;
import net.minecraft.server.command.AbstractServerCommandSource;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.function.Procedure;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Let native ending vetoes at normal priority run first.
@Mixin(value = CommandFunctionAction.class, priority = 900)
abstract class CommandFunctionMixin {
    @Shadow @Final private Procedure<?> function;
    @Shadow @Final private ReturnValueConsumer returnValueConsumer;

    @Inject(method = "execute(Lnet/minecraft/server/command/AbstractServerCommandSource;Lnet/minecraft/command/CommandExecutionContext;Lnet/minecraft/command/Frame;)V",
            at = @At("HEAD"), cancellable = true)
    private void hd$beforeFunction(AbstractServerCommandSource<?> source, CommandExecutionContext<?> context,
                                    Frame frame, CallbackInfo ci) {
        if (source instanceof ServerCommandSource command &&
                !HorrorDirector.allowFunction(command.getServer(),function.id())) {
            returnValueConsumer.onFailure();
            ci.cancel();
        }
    }
}
