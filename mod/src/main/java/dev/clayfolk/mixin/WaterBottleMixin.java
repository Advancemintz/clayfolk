package dev.clayfolk.mixin;

import dev.clayfolk.under.Crazing;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.PotionTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.item.alchemy.PotionContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the baked when a bottle of water breaks near them. The game only tells those that water hurts or that burn. */
@Mixin(AbstractThrownPotion.class)
abstract class WaterBottleMixin {
    @Inject(method = "affectEntitiesAround", at = @At("HEAD"))
    private void clayfolk$water(ServerLevel level, PotionContents potion, CallbackInfo info) {
        if (potion.is(PotionTags.EXTINGUISHES_ENTITIES)) Crazing.splashed(level, (Entity) (Object) this);
    }
}
