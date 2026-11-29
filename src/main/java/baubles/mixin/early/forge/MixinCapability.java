package baubles.mixin.early.forge;

import baubles.api.BaublesWrapper;
import baubles.api.IBauble;
import baubles.api.cap.BaublesCapabilities;
import baubles.api.cap.BaublesCapabilityProvider;
import baubles.api.registries.ItemData;
import baubles.lib.util.ItemQuery;
import baubles.util.ICapabilityModifiable;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.capabilities.CapabilityDispatcher;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.lang.reflect.Field;

/**
 * Registers bauble providers on capability dispatchers.
 *
 * <p>Two dispatcher layouts exist in the wild:</p>
 * <ul>
 *   <li>Vanilla Forge (and older CatServer builds) keep a plain
 *       {@code ICapabilityProvider[] caps}.</li>
 *   <li>Current CatServer rewrote {@link CapabilityDispatcher} around a private
 *       {@code FastCapability[] fastCapabilities} array whose entries hold the
 *       live provider in a public {@code cap} field. On that layout the original
 *       {@code @Shadow caps} failed to apply ("@Shadow field caps was not
 *       located in the target class"), the {@link ICapabilityModifiable}
 *       interface was never merged in, and the dispatcher cast in
 *       {@code MixinEventFactory} crashed every launch with
 *       {@code ClassCastException: CapabilityDispatcher cannot be cast to
 *       baubles.util.ICapabilityModifiable}.</li>
 * </ul>
 *
 * <p>Because the {@code caps} field only exists on one of the two layouts, a
 * typed {@code @Shadow} can never apply to both. This mixin therefore uses no
 * shadow at all: both provider stores are accessed through reflection with the
 * {@link Field} handles resolved once and cached. The CatServer path replaces
 * only the entry's {@code cap} field, leaving its {@code writer} pointing at
 * the original provider so NBT serialization is untouched (slightly better
 * than the vanilla path, where the whole slot is swapped out).</p>
 */
@Mixin(value = CapabilityDispatcher.class, remap = false)
public abstract class MixinCapability implements ICapabilityModifiable {

    @Unique
    private static Field baubles$capsField;
    @Unique
    private static Field baubles$fastField;
    @Unique
    private static Field baubles$fastCapField;
    @Unique
    private static boolean baubles$resolved;

    @Override
    public void patch(ItemStack stack) {
        if (BaublesCapabilities.CAPABILITY_ITEM_BAUBLE == null) return;
        baubles$resolveFields();
        if (baubles$capsField != null) {
            this.baubles$patchVanilla(stack);
        }
        if (baubles$fastField != null) {
            this.baubles$patchCatServer(stack);
        }
    }

    /**
     * Vanilla Forge layout: {@code private final ICapabilityProvider[] caps}.
     * Only the array element is swapped, so the (final) field itself is only
     * ever read.
     */
    @Unique
    private void baubles$patchVanilla(ItemStack stack) {
        try {
            ICapabilityProvider[] caps = (ICapabilityProvider[]) baubles$capsField.get(this);
            if (caps == null) return;
            for (int i = 0, j = caps.length; i < j; i++) {
                ICapabilityProvider replacement = this.baubles$wrap(stack, caps[i]);
                if (replacement != null) {
                    caps[i] = replacement;
                    break;
                }
            }
        } catch (Throwable ignored) {
            // Unexpected dispatcher layout — leave capabilities untouched.
        }
    }

    /**
     * CatServer layout: {@code private final FastCapability[] fastCapabilities}
     * with the live provider in each entry's public {@code cap} field. The
     * entry's {@code writer} keeps referencing the original provider, so NBT
     * serialization of the wrapped capability is preserved.
     */
    @Unique
    private void baubles$patchCatServer(ItemStack stack) {
        try {
            Object[] entries = (Object[]) baubles$fastField.get(this);
            if (entries == null) return;
            for (Object entry : entries) {
                if (entry == null) continue;
                ICapabilityProvider provider =
                        (ICapabilityProvider) baubles$fastCapField.get(entry);
                ICapabilityProvider replacement = this.baubles$wrap(stack, provider);
                if (replacement != null) {
                    baubles$fastCapField.set(entry, replacement);
                    break;
                }
            }
        } catch (Throwable ignored) {
            // Unexpected dispatcher layout — leave capabilities untouched.
        }
    }

    /**
     * Shared decision logic from the original implementation: wrap the first
     * provider exposing the bauble capability (unless it is already a
     * wrapper), registering the item as a bauble on the way.
     */
    @Unique
    private ICapabilityProvider baubles$wrap(ItemStack stack, ICapabilityProvider provider) {
        if (provider == null) return null;
        if (!provider.hasCapability(BaublesCapabilities.CAPABILITY_ITEM_BAUBLE, null)) return null;
        IBauble bauble = provider.getCapability(BaublesCapabilities.CAPABILITY_ITEM_BAUBLE, null);
        if (bauble == null || bauble instanceof BaublesWrapper) return null;
        ItemQuery query = ItemQuery.of(stack);
        if (!ItemData.isBauble(query)) {
            ItemData.registerBauble(query, bauble);
        }
        return new BaublesCapabilityProvider(stack, provider);
    }

    /**
     * Resolves the provider-store fields of whatever
     * {@code CapabilityDispatcher} the runtime ships. Both lookups are cached;
     * a missing field simply leaves the corresponding handle null.
     */
    @Unique
    private static void baubles$resolveFields() {
        if (baubles$resolved) return;
        baubles$resolved = true;

        try {
            baubles$capsField = CapabilityDispatcher.class.getDeclaredField("caps");
            baubles$capsField.setAccessible(true);
        } catch (Throwable ignored) {
            // CatServer rewrote the class; no plain caps array.
        }
        try {
            baubles$fastField = CapabilityDispatcher.class.getDeclaredField("fastCapabilities");
            baubles$fastField.setAccessible(true);
            baubles$fastCapField = baubles$fastField.getType().getComponentType()
                    .getDeclaredField("cap");
            baubles$fastCapField.setAccessible(true);
        } catch (Throwable ignored) {
            // Vanilla Forge has no FastCapability array.
            baubles$fastField = null;
            baubles$fastCapField = null;
        }
    }
}
