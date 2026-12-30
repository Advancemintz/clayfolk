package dev.clayfolk.test.mixin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestBatch;
import net.minecraft.gametest.framework.GameTestBatchFactory;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Runs the tests in the same order every time: those of the usual environment first, then the others by name. The
 * game groups them by environment in a map that has no order, so a test that needs the world to itself (after the
 * King, where the fire is out) ran before the others in one run and after them in the next. The tests of the cities
 * go by the time of day at which the run began, and failed when something had run before them.
 */
@Mixin(GameTestBatchFactory.class)
abstract class BatchOrderMixin {
    @Inject(method = "divideIntoBatches", at = @At("RETURN"), cancellable = true)
    private static void clayfolk$inOrder(CallbackInfoReturnable<List<GameTestBatch>> info) {
        info.setReturnValue(sorted(info.getReturnValue()));
    }

    @Inject(method = "fromGameTestInfo(I)Lnet/minecraft/gametest/framework/GameTestRunner$GameTestBatcher;", at = @At("RETURN"), cancellable = true)
    private static void clayfolk$batcherInOrder(CallbackInfoReturnable<GameTestRunner.GameTestBatcher> info) {
        GameTestRunner.GameTestBatcher theirs = info.getReturnValue();
        info.setReturnValue(infos -> sorted(theirs.batch(infos)));
    }

    private static List<GameTestBatch> sorted(Collection<GameTestBatch> batches) {
        List<GameTestBatch> out = new ArrayList<>(batches);
        // The sort keeps the order within one environment, which is the order of its batches.
        out.sort(Comparator.comparing((GameTestBatch b) -> name(b.environment())).thenComparing(b -> b.dimension().identifier().toString()).thenComparingInt(GameTestBatch::index));
        return out;
    }

    /** The usual environment before every other, and those by name. */
    private static String name(Holder<TestEnvironmentDefinition<?>> environment) {
        String id = environment.unwrapKey().map(k -> k.identifier().toString()).orElse("~");
        return id.equals("minecraft:default") ? "" : id;
    }
}
