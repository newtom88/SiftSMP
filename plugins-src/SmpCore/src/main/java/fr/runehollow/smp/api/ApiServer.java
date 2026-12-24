package fr.runehollow.smp.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Petit serveur web. Il ne touche jamais au monde : il sert des textes et des images déjà prêts. */
final class ApiServer {

    interface Source {

        /** null si cette adresse n'existe pas. */
        String json(String name);

        /** null tant que l'image n'est pas dessinée. */
        byte[] tile(String world, int x, int z) throws IOException;
    }

    private static final Pattern TILE = Pattern.compile("/api/carte/([a-z]{1,20})/(-?\\d{1,4})/(-?\\d{1,4})\\.png");

    private final ApiKey key;
    private final Source source;
    private final HttpServer server;
    private final ExecutorService workers = Executors.newFixedThreadPool(4, Thread.ofPlatform().daemon().name("SmpCore-api-", 1).factory());

    ApiServer(String address, int port, ApiKey key, Source source) throws IOException {
        this.key = key;
        this.source = source;
        server = HttpServer.create(new InetSocketAddress(address, port), 32);
        server.setExecutor(workers);
        server.createContext("/", this::answer);
        server.start();
    }

    int port() {
        return server.getAddress().getPort();
    }

    void stop() {
        server.stop(0);
        workers.shutdownNow();
    }

    private void answer(HttpExchange call) throws IOException {
        try (call) {
            if (!key.accepts(call.getRequestHeaders().getFirst("Authorization"))) {
                error(call, 401, "Clé absente ou fausse");
                return;
            }
            if (!call.getRequestMethod().equals("GET")) {
                error(call, 405, "Lecture seule");
                return;
            }
            String path = call.getRequestURI().getPath();
            Matcher tile = TILE.matcher(path);
            if (tile.matches()) {
                byte[] image = source.tile(tile.group(1), Integer.parseInt(tile.group(2)), Integer.parseInt(tile.group(3)));
                if (image == null) error(call, 404, "Pas encore dessiné");
                else send(call, 200, "image/png", image);
                return;
            }
            String json = path.startsWith("/api/") ? source.json(path.substring(5)) : null;
            if (json == null) error(call, 404, "Adresse inconnue");
            else send(call, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void error(HttpExchange call, int code, String text) throws IOException {
        send(call, code, "application/json; charset=utf-8", ("{\"erreur\":\"" + text + "\"}").getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange call, int code, String type, byte[] body) throws IOException {
        call.getResponseHeaders().set("Content-Type", type);
        call.getResponseHeaders().set("Cache-Control", "no-store");
        call.sendResponseHeaders(code, body.length);
        call.getResponseBody().write(body);
    }
}
