package fr.runehollow.smp.look;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.zip.ZipFile;

import static org.junit.Assert.*;

public class PackFontTest {
    @Test public void everyIconIsInTheJavaFont() throws Exception {
        Properties file = new Properties();
        try (var in = PackFontTest.class.getResourceAsStream("/pack.properties")) {
            file.load(in);
        }
        String url = file.getProperty("url");
        Path pack = Path.of("..", "..", "packs", url.substring(url.lastIndexOf('/') + 1));
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            var entry = zip.getEntry("assets/minecraft/font/default.json");
            String font = new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8);
            for (Glyph glyph : Glyph.values()) assertTrue(glyph.name(), font.indexOf(glyph.code()) >= 0);
            for (char code : new char[]{PackFont.SPACE_BACK, PackFont.MENU_BACK, PackFont.LOGO_TITLE, PackFont.LOGO_TAB, PackFont.SOUL_BAR,
                    PackFont.SOUL_BAR + PackFont.SOUL_STEPS, PackFont.MENU + 3, PackFont.MENU + 6}) {
                assertTrue(Integer.toHexString(code), font.indexOf(code) >= 0);
            }
        }
        assertTrue(Files.exists(Path.of("..", "..", "config", "server-icon.png")));
    }

    @Test public void theGaugeIsHonestAtBothEnds() {
        assertEquals(0, PackFont.step(0, 1000, 60));
        assertEquals("une âme se voit", 1, PackFont.step(1, 1000, 60));
        assertEquals("presque plein n'est pas plein", 59, PackFont.step(999, 1000, 60));
        assertEquals(60, PackFont.step(1000, 1000, 60));
        assertEquals("\uE244\uE244\uE242\uE240\uE240\uE240\uE240\uE240\uE240\uE240", PackFont.segments(250, 1000));
        assertEquals("\uE245".repeat(10), PackFont.segments(1000, 1000));
    }
}
