package com.minecolonies.core.client.model;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.Assert.assertTrue;

/**
 * Every parent and texture that MineColonies' model files name exists: in this mod, or in the game or a dependency on the test classpath.
 */
public class ModelReferencesTest
{
    private static final Path[] ROOTS = {Paths.get("src/main/resources"), Paths.get("src/datagen/generated/minecolonies")};

    @Test
    public void everyModelParentAndTextureExists() throws IOException
    {
        assertTrue("the game's own models are not on the test classpath", exists("minecraft:block/cube_all", "models", ".json"));

        final Set<String> sprites = atlasSprites();
        final List<String> missing = new ArrayList<>();
        int models = 0;
        for (final Path root : ROOTS)
        {
            final Path dir = root.resolve("assets/minecolonies/models");
            if (!Files.isDirectory(dir))
            {
                continue;
            }
            try (Stream<Path> files = Files.walk(dir))
            {
                for (final Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".json"))::iterator)
                {
                    models++;
                    final JsonObject model = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                    if (model.has("parent"))
                    {
                        final String parent = withNamespace(model.get("parent").getAsString());
                        if (!parent.startsWith("minecraft:builtin/") && !exists(parent, "models", ".json"))
                        {
                            missing.add(file.getFileName() + ": parent " + parent);
                        }
                    }
                    if (model.has("textures"))
                    {
                        for (final Map.Entry<String, JsonElement> entry : model.getAsJsonObject("textures").entrySet())
                        {
                            final JsonElement value = entry.getValue();
                            final String texture = value.isJsonObject() ? value.getAsJsonObject().get("sprite").getAsString() : value.getAsString();
                            if (!texture.startsWith("#") && !sprites.contains(withNamespace(texture)) && !exists(withNamespace(texture), "textures", ".png"))
                            {
                                missing.add(file.getFileName() + ": texture " + texture);
                            }
                        }
                    }
                }
            }
        }
        assertTrue("no model files found", models > 100);
        assertTrue("model files name things that do not exist: " + missing, missing.isEmpty());
    }

    /** The sprites that the block atlas makes from a file with another name. */
    private static Set<String> atlasSprites() throws IOException
    {
        final Set<String> sprites = new HashSet<>();
        final String atlas = Files.readString(Paths.get("src/main/resources/assets/minecraft/atlases/blocks.json"));
        for (final JsonElement source : JsonParser.parseString(atlas).getAsJsonObject().getAsJsonArray("sources"))
        {
            final JsonObject object = source.getAsJsonObject();
            if (object.has("sprite") && exists(withNamespace(object.get("resource").getAsString()), "textures", ".png"))
            {
                sprites.add(withNamespace(object.get("sprite").getAsString()));
            }
        }
        return sprites;
    }

    private static String withNamespace(final String id)
    {
        return id.contains(":") ? id : "minecraft:" + id;
    }

    private static boolean exists(final String id, final String kind, final String extension)
    {
        final int colon = id.indexOf(':');
        final String path = "assets/" + id.substring(0, colon) + "/" + kind + "/" + id.substring(colon + 1) + extension;
        for (final Path root : ROOTS)
        {
            if (Files.isRegularFile(root.resolve(path)))
            {
                return true;
            }
        }
        return ModelReferencesTest.class.getClassLoader().getResource(path) != null;
    }
}
