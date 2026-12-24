package fr.runehollow.smp.api;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.*;

public class ApiTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static HttpResponse<String> call(int port, String method, String path, String key) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (key != null) request.header("Authorization", "Bearer " + key);
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    @Test public void onlyTheKeyOpens() throws Exception {
        Path file = folder.getRoot().toPath().resolve("api-cle.txt");
        ApiKey key = new ApiKey(file);
        String text = Files.readString(file).strip();
        assertEquals(64, text.length());
        assertTrue("gardée au redémarrage", new ApiKey(file).accepts("Bearer " + text));
        ApiServer server = new ApiServer("127.0.0.1", 0, key, new ApiServer.Source() {
            @Override public String json(String name) {
                return name.equals("serveur") ? "{}" : null;
            }

            @Override public byte[] tile(String world, int x, int z) {
                return world.equals("overworld") && x == -1 && z == 2 ? new byte[]{1} : null;
            }
        });
        try {
            int port = server.port();
            assertEquals(401, call(port, "GET", "/api/serveur", null).statusCode());
            assertEquals(401, call(port, "GET", "/api/serveur", text.substring(1)).statusCode());
            assertEquals(401, call(port, "GET", "/api/serveur?cle=" + text, null).statusCode());
            assertEquals(200, call(port, "GET", "/api/serveur", text).statusCode());
            assertEquals(405, call(port, "POST", "/api/serveur", text).statusCode());
            assertEquals(404, call(port, "GET", "/api/inconnu", text).statusCode());
            assertEquals(200, call(port, "GET", "/api/carte/overworld/-1/2.png", text).statusCode());
            assertEquals(404, call(port, "GET", "/api/carte/overworld/0/0.png", text).statusCode());
            assertEquals(404, call(port, "GET", "/api/carte/../../api-cle.txt", text).statusCode());
            key.renew();
            assertEquals("l'ancienne clé ne marche plus", 401, call(port, "GET", "/api/serveur", text).statusCode());
        } finally {
            server.stop();
        }
    }

    @Test public void mapStopsAtTheBorder() {
        assertTrue(MapTiles.inside(0, 0, 10_000));
        assertTrue(MapTiles.inside(19, -20, 10_000));
        assertFalse(MapTiles.inside(20, 0, 10_000));
        assertFalse(MapTiles.inside(0, -21, 10_000));
        assertEquals(0xFFFFFF, MapTiles.shade(0xF0F0F0, 2));
        assertEquals(0x080808, MapTiles.shade(0x101010, 0.5));
    }
}
