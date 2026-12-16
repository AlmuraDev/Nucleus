/*
 * This file is part of Nucleus, licensed under the MIT License (MIT). See the LICENSE.txt file
 * at the root of this project for more details.
 */
package io.github.nucleuspowered.nucleus.core.scaffold.command.parameter;

import net.kyori.adventure.text.Component;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.command.CommandCompletion;
import org.spongepowered.api.command.exception.ArgumentParseException;
import org.spongepowered.api.command.parameter.ArgumentReader;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Reads a world from a command: either its full key ({@code terraincontrol:orilla}) or just its name ({@code orilla})
 * when exactly one of the candidate worlds has that name. Worlds live in different namespaces (minecraft, a world
 * generator's, ...), so a bare name was read as {@code minecraft:<name>} and most worlds could only be given by key.
 * A configured alias ({@link #setAliasSource}) also names its world.
 */
public final class WorldKeys {

    private static volatile Supplier<Map<String, String>> aliasSource = Collections::emptyMap;

    private WorldKeys() {
    }

    /**
     * Sets where world aliases come from: extra names, such as {@code dakara}, for worlds
     * ({@code minecraft:overworld}). Read each time, so a config reload applies straight away.
     */
    public static void setAliasSource(final Supplier<Map<String, String>> source) {
        WorldKeys.aliasSource = source == null ? Collections::emptyMap : source;
    }

    /**
     * The configured aliases, lower case, that name a valid world key.
     */
    public static Map<String, ResourceKey> aliases() {
        final Map<String, ResourceKey> result = new HashMap<>();
        for (final Map.Entry<String, String> entry : WorldKeys.aliasSource.get().entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getKey().isBlank()) {
                continue;
            }
            try {
                result.put(entry.getKey().trim().toLowerCase(Locale.ROOT), ResourceKey.resolve(entry.getValue().trim()));
            } catch (final RuntimeException ignored) {
                // Not a valid key; the alias is left out
            }
        }
        return result;
    }

    public static ResourceKey read(final ArgumentReader.Mutable reader, final Collection<ResourceKey> candidates,
            final Function<String, Component> notFound) throws ArgumentParseException {
        // Read the whole word: parseResourceKey() rejects a bare name ("Invalid ID") and any capital letter, so
        // "Dakara" or "Orilla" could not be typed
        final String typed = reader.parseUnquotedString().trim();
        final String name = typed.toLowerCase(Locale.ROOT);
        if (name.isEmpty()) {
            throw reader.createException(notFound.apply(typed));
        }

        if (name.contains(":")) {
            final ResourceKey parsed;
            try {
                parsed = ResourceKey.resolve(name);
            } catch (final RuntimeException ex) {
                throw reader.createException(notFound.apply(typed));
            }
            if (candidates.contains(parsed)) {
                return parsed;
            }
            throw reader.createException(notFound.apply(typed));
        }

        // An alias wins over a world's own name
        final ResourceKey aliased = WorldKeys.aliases().get(name);
        if (aliased != null) {
            if (candidates.contains(aliased)) {
                return aliased;
            }
            throw reader.createException(notFound.apply(typed));
        }

        final List<ResourceKey> matches = candidates.stream()
                .filter(key -> key.value().equalsIgnoreCase(name))
                .sorted()
                .collect(Collectors.toList());
        if (matches.size() == 1) {
            return matches.get(0);
        }
        if (matches.isEmpty()) {
            throw reader.createException(notFound.apply(typed));
        }
        throw reader.createException(Component.text("More than one world is called \"" + typed + "\": "
                + matches.stream().map(ResourceKey::asString).collect(Collectors.joining(", ")) + ". Give the full name."));
    }

    /**
     * Full keys, plus bare names for the worlds whose name is unique.
     */
    public static List<CommandCompletion> complete(final Collection<ResourceKey> candidates, final String input) {
        final String lowerInput = input.toLowerCase(Locale.ROOT);
        final Map<String, Long> nameCounts = candidates.stream()
                .collect(Collectors.groupingBy(ResourceKey::value, Collectors.counting()));
        final List<CommandCompletion> completions = candidates.stream()
                .filter(key -> nameCounts.get(key.value()) == 1 && key.value().startsWith(lowerInput))
                .map(key -> CommandCompletion.of(key.value()))
                .collect(Collectors.toList());
        WorldKeys.aliases().forEach((alias, key) -> {
            if (candidates.contains(key) && alias.startsWith(lowerInput)) {
                completions.add(CommandCompletion.of(alias));
            }
        });
        candidates.stream()
                .filter(key -> key.asString().startsWith(lowerInput))
                .map(key -> CommandCompletion.of(key.asString()))
                .forEach(completions::add);
        return completions;
    }
}
