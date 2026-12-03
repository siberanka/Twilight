package com.siberanka.twilight.source;

import org.bukkit.inventory.Recipe;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class RecipeReadingTest {
    public static final class Holder {
        public Object id() { return "ResourceKey[minecraft:recipe / incendium:broken_comparator]"; }
    }

    /** Like the server's RecipeIterator: the holder being converted stays in a field when conversion throws. */
    public static final class ServerLikeIterator implements Iterator<Recipe> {
        private Holder currentRecipe;
        private boolean done;
        @Override public boolean hasNext() { return !done; }
        @Override public Recipe next() {
            done = true;
            currentRecipe = new Holder();
            throw new IllegalArgumentException("Recipe cannot have an empty result.");
        }
    }

    @Test void aRecipeWithoutAResultIsNamedOnceAndReportedAsExpectedContent() {
        Set<String> notices = new LinkedHashSet<>();
        BukkitItemCollector.collectRecipes(ServerLikeIterator::new, new HashMap<>(), notices);
        assertEquals(1, notices.size());
        String notice = notices.iterator().next();
        assertTrue(notice.startsWith(BukkitItemCollector.INFO), "expected content is not a warning: " + notice);
        assertTrue(notice.contains("incendium:broken_comparator"), notice);
        assertTrue(notice.contains("Recipe cannot have an empty result."), notice);
    }

    @Test void anIteratorWithoutHolderInformationStillReportsTheCount() {
        Iterator<Recipe> plain = new Iterator<>() {
            boolean done;
            @Override public boolean hasNext() { return !done; }
            @Override public Recipe next() { done = true; throw new IllegalArgumentException("bad"); }
        };
        Set<String> notices = new LinkedHashSet<>();
        BukkitItemCollector.collectRecipes(() -> plain, new HashMap<>(), notices);
        assertTrue(notices.iterator().next().contains("1 recipe(s) skipped"));
    }

    @Test void anUnavailableIteratorIsAWarning() {
        Set<String> notices = new LinkedHashSet<>();
        BukkitItemCollector.collectRecipes(() -> { throw new IllegalStateException("no server"); }, new HashMap<>(), notices);
        assertTrue(notices.iterator().next().startsWith("recipes could not be read"));
    }
}
