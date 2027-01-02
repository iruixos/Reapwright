package com.iruixos.reapwright.hearthkeeper;

import org.bukkit.Material;

import java.util.List;

sealed interface CookingPot {
    enum Damaged implements CookingPot { INSTANCE }

    record Ingredients(List<Material> items) implements CookingPot {
        public Ingredients {
            items = List.copyOf(items);
            if (items.isEmpty() || items.size() > 256
                    || HearthRecipe.counts(items).values().stream().anyMatch(n -> n > 64))
                throw new IllegalArgumentException("Invalid ingredient counts");
        }
    }

    /** A batch retains its original result even if the administrator changes the recipe. */
    record Batch(String name, Material bowlItem, int seconds, int servings) implements CookingPot {
        public Batch {
            if (name == null || name.isBlank() || bowlItem == null || !HearthRecipe.BOWLS.contains(bowlItem)
                    || seconds < 0 || seconds > 86_400 || servings < 1 || servings > 64)
                throw new IllegalArgumentException("Invalid stored meal");
        }

        static Batch start(HearthRecipe recipe) {
            return new Batch(recipe.name(), recipe.bowlItem(), recipe.seconds(), recipe.servings());
        }

        boolean ready() { return seconds == 0; }
        Batch simmer() { return new Batch(name, bowlItem, Math.max(0, seconds - 1), servings); }
        CookingPot serve() {
            if (!ready()) throw new IllegalStateException("This batch is still cooking");
            return servings == 1 ? null : new Batch(name, bowlItem, 0, servings - 1);
        }
    }
}
