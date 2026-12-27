package net.serlith.sakurabans.core.configuration;

import io.leangen.geantyref.GenericTypeReflector;
import org.geysermc.configurate.yaml.NodeStyle;
import org.geysermc.configurate.yaml.YamlConfigurationLoader;
import org.jspecify.annotations.Nullable;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.FieldData;
import org.spongepowered.configurate.objectmapping.ObjectMapper;
import org.spongepowered.configurate.serialize.SerializationException;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class ModelFiles {

    // How the fork keeps a blank line in a comment it read with BlankLineStyle.KEEP.
    private static final char BLANK_LINE = 0;
    private static final String LINE_SEPARATOR = "\n";

    private ModelFiles() {
    }

    static void writeIfMissing(final Path file, final Class<?> model) throws IOException {
        if (Files.exists(file)) {
            return;
        }
        Files.createDirectories(file.toAbsolutePath().getParent());
        final YamlConfigurationLoader loader = ConfigFiles.loader(file);
        loader.save(defaults(loader, model, ConfigFiles.header(file.getFileName().toString())));
    }

    /** The dotted keys of the model that the tree lacks. */
    static List<String> missing(final ConfigurationNode root, final Class<?> model)
            throws SerializationException {
        final List<String> missing = new ArrayList<>();
        walk(root, defaults(ConfigFiles.builder().build(), model, null), model, "", false,
                missing);
        return List.copyOf(missing);
    }

    /**
     * Adds the keys of the model the tree lacks, with their values and comments, and gives the
     * keys it has the model's comment where they have none. Returns the dotted keys added.
     */
    static List<String> complete(final CommentedConfigurationNode root, final Class<?> model)
            throws SerializationException {
        final YamlConfigurationLoader loader = ConfigFiles.builder().build();
        final List<String> added = new ArrayList<>();
        walk(root, defaults(loader, model, null), model, "", true, added);
        return List.copyOf(added);
    }

    /** The model's defaults with their comments, a blank line before each group and comment. */
    static CommentedConfigurationNode defaults(final YamlConfigurationLoader loader,
            final Class<?> model, final @Nullable String header) throws SerializationException {
        final CommentedConfigurationNode root =
                CommentedConfigurationNode.root(loader.defaultOptions().header(header));
        root.set(model, mapper(model).load(BasicConfigurationNode.root(root.options())));
        space(root);
        return root;
    }

    /** A key whose default is empty (null) is never written, so it is never missing. */
    private static void walk(final ConfigurationNode node,
            final CommentedConfigurationNode defaults, final Type model, final String path,
            final boolean apply, final List<String> found) {
        for (final FieldData<?, ?> field : mapper(model).fields()) {
            final ConfigurationNode child = field.resolveNode(node);
            if (child == null) {
                continue;
            }
            final String childPath = path.isEmpty() ? String.valueOf(child.key())
                    : path + "." + child.key();
            final CommentedConfigurationNode fallback =
                    (CommentedConfigurationNode) field.resolveNode(defaults);
            if (fallback == null || fallback.virtual()) {
                continue;
            }
            if (child.virtual()) {
                found.add(childPath);
                if (apply) {
                    child.from(fallback);
                    spaceAdded((CommentedConfigurationNode) child);
                }
                continue;
            }
            if (apply) {
                commentIfAbsent((CommentedConfigurationNode) child, fallback.comment());
            }
            final Type type = field.resolvedType().getType();
            if (GenericTypeReflector.erase(type).isAnnotationPresent(ConfigSerializable.class)
                    && child.isMap()) {
                walk(child, fallback, type, childPath, apply, found);
            }
        }
    }

    /** A comment made of blank lines only is none: the comment goes below those lines. */
    private static void commentIfAbsent(final CommentedConfigurationNode node,
            final @Nullable String comment) {
        if (comment == null) {
            return;
        }
        final String existing = node.comment();
        if (existing == null) {
            node.comment(comment);
        } else if (existing.chars().allMatch(c -> c == BLANK_LINE || c == '\n')) {
            node.comment(existing + LINE_SEPARATOR + comment);
        }
    }

    /** A list of single values goes on one line. */
    private static void space(final CommentedConfigurationNode node) {
        boolean first = true;
        for (final CommentedConfigurationNode child : node.childrenMap().values()) {
            if (!first && (node.parent() == null || child.comment() != null)) {
                child.hint(YamlConfigurationLoader.BLANK_LINE_STYLE_OVERRIDE, 1);
            }
            first = false;
            if (child.isMap()) {
                space(child);
            } else if (child.isList() && child.childrenList().stream()
                    .noneMatch(item -> item.isMap() || item.isList())) {
                child.hint(YamlConfigurationLoader.NODE_STYLE, NodeStyle.FLOW);
            }
        }
    }

    /** An added key goes last in its section; a blank line parts it from what is above. */
    private static void spaceAdded(final CommentedConfigurationNode node) {
        final CommentedConfigurationNode parent = node.parent();
        final boolean alone = parent == null || parent.childrenMap().size() <= 1;
        final boolean spaced = !alone && (parent.parent() == null || node.comment() != null);
        node.hint(YamlConfigurationLoader.BLANK_LINE_STYLE_OVERRIDE, spaced ? 1 : null);
    }

    private static ObjectMapper<?> mapper(final Type model) {
        try {
            return ObjectMapper.factory().get(model);
        } catch (final SerializationException e) {
            throw new IllegalStateException("not a configuration model: " + model, e);
        }
    }
}
