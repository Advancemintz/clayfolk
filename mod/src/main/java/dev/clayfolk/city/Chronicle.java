package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

/** What the clay people remember of their history. A library copies it into a book. */
final class Chronicle {
    /** Something that happened. {@code what} ends the name of a text, and the names in it follow. */
    record Entry(long day, String what, List<String> names) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("day").forGetter(Entry::day), Codec.STRING.fieldOf("what").forGetter(Entry::what),
                Codec.STRING.listOf().fieldOf("names").forGetter(Entry::names)).apply(i, Entry::new));
    }

    private static final int MOST = 300, PAGE = 3, PAGES = 40;

    private Chronicle() {}

    static void add(List<Entry> all, Entry e) {
        all.add(e);
        if (all.size() > MOST) all.removeFirst();
    }

    /** A copy to take along, with the latest first. */
    static ItemStack copy(String city, List<Entry> all) {
        List<Filterable<Component>> pages = new ArrayList<>();
        pages.add(Filterable.passThrough(Component.translatable("chronicle.clayfolk.title", city)));
        for (int i = all.size(); i > 0 && pages.size() < PAGES; i -= PAGE) {
            MutableComponent page = Component.empty();
            for (int k = i - 1; k >= Math.max(0, i - PAGE); k--) {
                Entry e = all.get(k);
                page.append(Component.translatable("chronicle.clayfolk.day", e.day)).append("\n")
                        .append(Component.translatable("chronicle.clayfolk." + e.what, e.names.toArray())).append("\n\n");
            }
            pages.add(Filterable.passThrough(page));
        }
        if (all.isEmpty()) pages.add(Filterable.passThrough(Component.translatable("chronicle.clayfolk.nothing")));
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Chronicle of " + city), city, 0, pages, true));
        return book;
    }
}
