package baubles.mixin.early.forge;

import baubles.util.ICapabilityModifiable;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.capabilities.CapabilityDispatcher;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ForgeEventFactory.class, remap = false)
public class MixinEventFactory {

    @Inject(method = "gatherCapabilities(Lnet/minecraft/item/ItemStack;Lnet/minecraftforge/common/capabilities/ICapabilityProvider;)Lnet/minecraftforge/common/capabilities/CapabilityDispatcher;", at = @At("RETURN"))
    private static void redirectBaubleCap(ItemStack stack, ICapabilityProvider parent, CallbackInfoReturnable<CapabilityDispatcher> cir) {
        CapabilityDispatcher caps = cir.getReturnValue();
        // Guard the cast: if the companion MixinCapability ever fails to apply
        // (for example on a launcher that rewrote CapabilityDispatcher), an
        // unguarded cast crashes every launch with ClassCastException instead
        // of just skipping the bauble patch.
        if (caps != null && ((Object) caps) instanceof ICapabilityModifiable) {
            ((ICapabilityModifiable) (Object) caps).patch(stack);
        }
    }
}
