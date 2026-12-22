package fr.runehollow.smp.hardcore;

import java.util.List;

public interface SoulStore extends AutoCloseable {
    List<Soul> loadAll() throws Exception;

    void save(Soul soul) throws Exception;
}
