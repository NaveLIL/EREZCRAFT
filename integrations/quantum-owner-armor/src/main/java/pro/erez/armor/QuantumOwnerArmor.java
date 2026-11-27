package pro.erez.armor;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

@Mod(value = QuantumOwnerArmor.ID, dist = Dist.DEDICATED_SERVER)
public final class QuantumOwnerArmor {
    public static final String ID = "erez_quantum_owner_armor";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String OWNER_FILE = "erez_quantum_owner.uuid";
    private static final CompoundTag MARKER = new CompoundTag();
    private static final ResourceLocation HELMET = armor("helmet");
    private static final ResourceLocation CHESTPLATE = armor("chestplate");
    private static final ResourceLocation LEGGINGS = armor("leggings");
    private static final ResourceLocation BOOTS = armor("boots");
    private static final ResourceKey<DamageType> NTM_RADIATION = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("hbm", "radiation"));
    private static final ResourceKey<DamageType> MEKANISM_RADIATION = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("mekanism", "radiation"));
    private static final ResourceKey<MobEffect> NTM_RADIATION_EFFECT = ResourceKey.create(
            Registries.MOB_EFFECT, ResourceLocation.fromNamespaceAndPath("hbm", "radiation"));
    private static volatile UUID owner;

    static {
        MARKER.putString("erez_owner_kit", "quantum_emperor_v1");
    }

    public QuantumOwnerArmor() {
        NeoForge.EVENT_BUS.addListener(QuantumOwnerArmor::loadOwner);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> owner = null);
        NeoForge.EVENT_BUS.addListener(QuantumOwnerArmor::blockRadiationDamage);
        NeoForge.EVENT_BUS.addListener(QuantumOwnerArmor::blockRadiationEffect);
    }

    private static void loadOwner(ServerStartingEvent event) {
        owner = null;
        var config = event.getServer().getWorldPath(LevelResource.ROOT).resolve(OWNER_FILE);
        if (!Files.isRegularFile(config, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            if (Files.size(config) > 64) throw new IllegalArgumentException("Unexpected owner file size");
            String entry = Files.readString(config).strip();
            UUID id = UUID.fromString(entry);
            if (!id.toString().equalsIgnoreCase(entry)) throw new IllegalArgumentException("Invalid owner UUID");
            owner = id;
        } catch (IOException | IllegalArgumentException error) {
            LOGGER.warn("Unable to read the quantum armor owner file", error);
        }
    }

    public static boolean protects(Entity entity) {
        UUID id = owner;
        return id != null && entity instanceof ServerPlayer player && !player.isFakePlayer() && id.equals(player.getUUID())
                && matches(player, EquipmentSlot.HEAD, HELMET)
                && matches(player, EquipmentSlot.CHEST, CHESTPLATE)
                && matches(player, EquipmentSlot.LEGS, LEGGINGS)
                && matches(player, EquipmentSlot.FEET, BOOTS);
    }

    private static boolean matches(ServerPlayer player, EquipmentSlot slot, ResourceLocation type) {
        var stack = player.getItemBySlot(slot);
        var data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(type) && data.matchedBy(MARKER);
    }

    private static ResourceLocation armor(String piece) {
        return ResourceLocation.fromNamespaceAndPath("modern_industrialization", "quantum_" + piece);
    }

    private static void blockRadiationDamage(LivingIncomingDamageEvent event) {
        var source = event.getSource();
        if ((source.is(NTM_RADIATION) || source.is(MEKANISM_RADIATION)) && protects(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static void blockRadiationEffect(MobEffectEvent.Applicable event) {
        if (event.getEffectInstance().getEffect().is(NTM_RADIATION_EFFECT) && protects(event.getEntity())) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }
}
