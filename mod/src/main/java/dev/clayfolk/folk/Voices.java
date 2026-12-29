package dev.clayfolk.folk;

import dev.clayfolk.mini.MiniContent;
import net.minecraft.sounds.SoundEvent;

/**
 * The sounds that the server plays. They are not registered, as only {@code sounds.json} has to know
 * them: every one is a mix of the game's own sounds. The rest are made up by each client, see Murmur.
 */
public final class Voices {
    public static final SoundEvent GREET = of("voice.greet"), AFRAID = of("voice.afraid"), STEP = of("giant.step"), TOLL = of("wonder.toll");

    private Voices() {}

    private static SoundEvent of(String name) {
        return SoundEvent.createVariableRangeEvent(MiniContent.id(name));
    }
}
