package dev.clayfolk.mixin;

import dev.clayfolk.under.Armour;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets armour of grog take its part off a blast or a fall, as the game has no other place to ask. */
@Mixin(LivingEntity.class)
abstract class GrogArmourMixin {
    @Inject(method = "getDamageAfterMagicAbsorb", at = @At("RETURN"), cancellable = true)
    private void clayfolk$grog(DamageSource source, float harm, CallbackInfoReturnable<Float> info) {
        float left = info.getReturnValue();
        float eased = Armour.eased((LivingEntity) (Object) this, source, left);
        if (eased != left) info.setReturnValue(eased);
    }
}
