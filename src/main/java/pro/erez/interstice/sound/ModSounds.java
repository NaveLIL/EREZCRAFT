package pro.erez.interstice.sound;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import pro.erez.interstice.Interstice;

/**
 * Sound events for the atmospheric tide cycle in Interstice.
 */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, Interstice.ID);
    private static DeferredHolder<SoundEvent,SoundEvent> ghast(String name){return SOUNDS.register("upper_ghast."+name,()->SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Interstice.ID,"upper_ghast."+name)));}
    public static final DeferredHolder<SoundEvent,SoundEvent> GHAST_AMBIENT=ghast("ambient"),GHAST_HURT=ghast("hurt"),GHAST_DEATH=ghast("death"),GHAST_WARN=ghast("warn"),GHAST_SHOOT=ghast("shoot"),GHAST_SPLASH=ghast("splash");

    public static final DeferredHolder<SoundEvent, SoundEvent> TIDE_WARNING = SOUNDS.register("tide.warning",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Interstice.ID, "tide.warning")));

    public static final DeferredHolder<SoundEvent, SoundEvent> TIDE_SURGE = SOUNDS.register("tide.surge",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Interstice.ID, "tide.surge")));

    public static final DeferredHolder<SoundEvent, SoundEvent> SKAT_START = skat("start", 36);
    public static final DeferredHolder<SoundEvent, SoundEvent> SKAT_WAVE = skat("wave", 40);
    public static final DeferredHolder<SoundEvent, SoundEvent> SKAT_LATCH = skat("latch", 20);
    public static final DeferredHolder<SoundEvent, SoundEvent> SKAT_HORN = skat("horn", 64);
    public static final DeferredHolder<SoundEvent, SoundEvent> RIMACARIS_CLICK = SOUNDS.register("rimacaris.click",
            () -> SoundEvent.createFixedRangeEvent(ResourceLocation.fromNamespaceAndPath(Interstice.ID, "rimacaris.click"), 12));
    public static final DeferredHolder<SoundEvent, SoundEvent> VELORAJA_CALL = SOUNDS.register("veloraja.call",
            () -> SoundEvent.createFixedRangeEvent(ResourceLocation.fromNamespaceAndPath(Interstice.ID, "veloraja.call"), 44));

    private static DeferredHolder<SoundEvent, SoundEvent> skat(String key, int range) {
        String id = "skat." + key;
        return SOUNDS.register(id, () -> SoundEvent.createFixedRangeEvent(ResourceLocation.fromNamespaceAndPath(Interstice.ID, id), range));
    }

    private ModSounds() {}

    public static void register(IEventBus bus) {
        SOUNDS.register(bus);
    }
}
