package fr.runehollow.smp.look;

import fr.runehollow.smp.job.CustomItem;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Properties;
import java.util.zip.ZipFile;

import static org.junit.Assert.*;

/** Échoue si on ajoute un objet sans relancer textures/fabrique.py. */
public class PackTest {

    private static final Path ROOT = Path.of("..", "..");

    @Test public void javaPackMatchesThePlugin() throws Exception {
        Properties file = new Properties();
        try (var in = PackTest.class.getResourceAsStream("/pack.properties")) {
            file.load(in);
        }
        String url = file.getProperty("url");
        Path pack = ROOT.resolve("packs").resolve(url.substring(url.lastIndexOf('/') + 1));
        byte[] hash = MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(pack));
        assertEquals(file.getProperty("sha1"), HexFormat.of().formatHex(hash));

        try (ZipFile zip = new ZipFile(pack.toFile())) {
            for (CustomItem item : CustomItem.values()) {
                assertNotNull(item.key(), zip.getEntry("assets/siftsmp/textures/item/" + item.key() + ".png"));
                var base = zip.getEntry("assets/minecraft/items/" + item.base().toLowerCase() + ".json");
                String json = new String(zip.getInputStream(base).readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(item.key(), json.contains("\"when\": \"" + item.key() + "\""));
            }
        }
    }

    @Test public void bedrockKnowsEveryItem() throws Exception {
        String json = Files.readString(ROOT.resolve("config/plugins/Geyser-Spigot/custom_mappings/siftsmp.json"));
        for (CustomItem item : CustomItem.values()) {
            assertTrue(item.key(), json.contains("\"siftsmp:" + item.key() + "\""));
        }
        assertTrue(json.contains("\"siftsmp:totem_ame\""));
    }
}
