package dev.clayfolk.folk;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.mini.MiniContent;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.advancements.triggers.SimpleCriterionTrigger;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/** What a player has seen of the clay people and done with them, each by a short name. The advancements ask for it. */
public final class Found extends SimpleCriterionTrigger<Found.Instance> {
    /** The advancement file names what it is about. */
    public record Instance(Optional<Holder<LootItemCondition>> player, String what) implements SimpleCriterionTrigger.SimpleInstance {
        static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                LootItemCondition.CODEC.optionalFieldOf("player").forGetter(Instance::player),
                Codec.STRING.fieldOf("what").forGetter(Instance::what)).apply(i, Instance::new));
    }

    private static final Found TRIGGER = new Found();
    private static final AttachmentType<Set<String>> SEEN = AttachmentRegistry.create(MiniContent.id("found"),
            b -> b.persistent(Codec.STRING.listOf().xmap(Set::copyOf, List::copyOf)).copyOnDeath());

    private Found() {}

    public static void register() {
        Registry.register(BuiltInRegistries.TRIGGER_TYPES, MiniContent.id("found"), TRIGGER);
    }

    @Override
    public Codec<Instance> codec() {
        return Instance.CODEC;
    }

    public static boolean has(ServerPlayer p, String what) {
        return p.getAttachedOrElse(SEEN, Set.of()).contains(what);
    }

    /** Remembers it for good. */
    public static void mark(ServerPlayer p, String what) {
        if (p.isSpectator() || has(p, what)) return;
        Set<String> all = new HashSet<>(p.getAttachedOrElse(SEEN, Set.of()));
        all.add(what);
        p.setAttached(SEEN, Set.copyOf(all));
        NotebookItem.scribble(p);
        tell(p, what);
    }

    /** For advancements that came with a newer version, about something this player has long seen. */
    public static void joined(ServerPlayer p) {
        p.getAttachedOrElse(SEEN, Set.<String>of()).forEach(what -> tell(p, what));
    }

    private static void tell(ServerPlayer p, String what) {
        TRIGGER.trigger(p, i -> i.what.equals(what));
    }
}
