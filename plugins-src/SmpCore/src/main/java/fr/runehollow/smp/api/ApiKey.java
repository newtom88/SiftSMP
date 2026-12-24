package fr.runehollow.smp.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

/** Clé d'accès de l'API, gardée dans un fichier à part : config.yml peut finir dans un dépôt public. */
final class ApiKey {

    private final Path file;
    private volatile byte[] key;

    ApiKey(Path file) throws IOException {
        this.file = file;
        String saved = Files.exists(file) ? Files.readString(file).strip() : "";
        // Trop courte, elle se devinerait.
        if (saved.length() < 32) renew();
        else key = saved.getBytes(StandardCharsets.UTF_8);
    }

    void renew() throws IOException {
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        String fresh = HexFormat.of().formatHex(random);
        if (!Files.exists(file)) Files.createFile(file);
        // Fermé aux autres comptes de la machine avant d'y écrire quoi que ce soit.
        if (Files.getFileStore(file).supportsFileAttributeView("posix")) {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        }
        Files.writeString(file, fresh + System.lineSeparator());
        key = fresh.getBytes(StandardCharsets.UTF_8);
    }

    /** Durée de comparaison constante : elle n'apprend rien sur la clé. "header" : "Bearer <clé>". */
    boolean accepts(String header) {
        return header != null && header.startsWith("Bearer ")
                && MessageDigest.isEqual(key, header.substring(7).strip().getBytes(StandardCharsets.UTF_8));
    }
}
