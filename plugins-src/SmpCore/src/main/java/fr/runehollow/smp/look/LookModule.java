package fr.runehollow.smp.look;

import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.hardcore.SoulTotem;
import fr.runehollow.smp.job.CustomItem;
import fr.runehollow.smp.job.JobModule;
import io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.resource.ResourcePackStatus;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Textures des objets maison. Bedrock reçoit les siennes par Geyser. */
public final class LookModule implements Listener {

    private final JavaPlugin plugin;
    private final HardcoreModule hardcore;
    private final JobModule jobs;
    private ResourcePackInfo pack;

    public LookModule(HardcoreModule hardcore, JobModule jobs) {
        this.plugin = hardcore.plugin();
        this.hardcore = hardcore;
        this.jobs = jobs;
    }

    public void start() throws IOException {
        Properties file = new Properties();
        try (InputStream in = plugin.getResource("pack.properties")) {
            if (in == null) throw new IOException("pack.properties absent du plugin");
            file.load(in);
        }
        String hash = file.getProperty("sha1");
        pack = ResourcePackInfo.resourcePackInfo(UUID.nameUUIDFromBytes(hash.getBytes(StandardCharsets.UTF_8)),
                URI.create(file.getProperty("url")), hash);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /**
     * Avant l'entrée dans le monde : en hardcore, on ne charge pas des textures pendant qu'un monstre frappe.
     * Le joueur peut refuser, ou GitHub être lent : il entre quand même, avec les textures de Minecraft.
     */
    @EventHandler
    public void onConfigure(AsyncPlayerConnectionConfigureEvent event) {
        if (!plugin.getConfig().getBoolean("textures.java")) return;
        UUID id = event.getConnection().getProfile().getId();
        // Floodgate : les identifiants Bedrock commencent par des zéros.
        if (id == null || PackFont.bedrock(id)) return;
        CompletableFuture<Void> done = new CompletableFuture<>();
        event.getConnection().getAudience().sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(pack).required(false).replace(true)
                .prompt(hardcore.messages().get("textures-demande"))
                .callback((pack, status, audience) -> {
                    if (status.intermediate()) return;
                    PackFont.loaded(id, status == ResourcePackStatus.SUCCESSFULLY_LOADED);
                    done.complete(null);
                }).build());
        done.completeOnTimeout(null, 40, TimeUnit.SECONDS).join();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        PackFont.loaded(event.getPlayer().getUniqueId(), false);
    }

    // ─── Objets fabriqués avant les textures ────────────────────────────

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refresh(event.getPlayer().getInventory());
    }

    @EventHandler
    public void onOpen(InventoryOpenEvent event) {
        refresh(event.getInventory());
    }

    private void refresh(Inventory inventory) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.isEmpty() || !item.hasItemMeta()) continue;
            String texture = texture(item);
            if (texture == null) continue;
            ItemMeta meta = item.getItemMeta();
            if (!Looks.apply(meta, texture)) continue;
            item.setItemMeta(meta);
            inventory.setItem(slot, item);
        }
    }

    private String texture(ItemStack item) {
        if (hardcore.totem().is(item)) return SoulTotem.TEXTURE;
        CustomItem custom = jobs.identify(item);
        return custom == null ? null : custom.key();
    }
}
