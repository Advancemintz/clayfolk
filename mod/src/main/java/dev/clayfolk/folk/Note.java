package dev.clayfolk.folk;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.city.Faction;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;

/**
 * A few broken words from someone who has learned to read a giant's hands.
 *
 * @param writer who wrote it
 * @param city where the writer is from
 */
public record Note(String writer, int faction, int city, List<Line> lines) {
    /** One thing it says, by the end of the name of a text, and which cities that is about. */
    public record Line(String say, List<String> names) {
        static final Codec<Line> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("say").forGetter(Line::say),
                Codec.STRING.listOf().optionalFieldOf("names", List.of()).forGetter(Line::names)).apply(i, Line::new));

        public Component text() {
            return Component.translatable("note.clayfolk." + say, names.toArray());
        }
    }

    public static final Note BLANK = new Note("?", 0, -1, List.of());
    private static final int MOST = 8;
    public static final Codec<Note> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("writer").forGetter(Note::writer), Codec.INT.fieldOf("faction").forGetter(Note::faction),
            Codec.INT.fieldOf("city").forGetter(Note::city), Line.CODEC.listOf().fieldOf("lines").forGetter(Note::lines)).apply(i, Note::new));
    public static final StreamCodec<FriendlyByteBuf, Note> STREAM_CODEC = StreamCodec.of((b, n) -> {
        b.writeUtf(n.writer);
        b.writeInt(n.faction);
        b.writeInt(n.city);
        int lines = Math.min(MOST, n.lines.size());
        b.writeByte(lines);
        for (Line l : n.lines.subList(0, lines)) {
            int names = Math.min(MOST, l.names.size());
            b.writeUtf(l.say);
            b.writeByte(names);
            for (String s : l.names.subList(0, names)) b.writeUtf(s);
        }
    }, b -> {
        String writer = b.readUtf();
        int faction = b.readInt(), city = b.readInt();
        List<Line> lines = new ArrayList<>();
        for (int n = Math.clamp(b.readByte(), 0, MOST); n > 0; n--) {
            String say = b.readUtf();
            List<String> names = new ArrayList<>();
            for (int k = Math.clamp(b.readByte(), 0, MOST); k > 0; k--) names.add(b.readUtf());
            lines.add(new Line(say, List.copyOf(names)));
        }
        return new Note(writer, faction, city, List.copyOf(lines));
    });

    /** Where the writer is from. */
    public String home() {
        return city < 0 ? "?" : Faction.of(faction).cityName(city);
    }
}
