package fr.runehollow.smp.villager;

import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Messages;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Villageois transportables, verrouillés par clan, avec échanges illimités. */
public final class VillagerModule {

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final ClanModule clans;
    private final Attempts attempts;
    private final NamespacedKey lock;
    private final NamespacedKey trades;
    private final NamespacedKey pausedUntil;

    public VillagerModule(HardcoreModule hardcore, EconomyModule economy, ClanModule clans) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.clans = clans;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.lock = new NamespacedKey(hardcore.plugin(), "villageois_clan");
        this.trades = new NamespacedKey(hardcore.plugin(), "villageois_echanges");
        this.pausedUntil = new NamespacedKey(hardcore.plugin(), "villageois_pause");
    }

    public void start() {
        VillagerItem item = new VillagerItem(this);
        VillagerListener listener = new VillagerListener(this, item, new VillagerMenu(this, item));
        plugin().getServer().getPluginManager().registerEvents(listener, plugin());
        plugin().getServer().getScheduler().runTaskTimer(plugin(), listener::lure, 20, 10);
    }

    // ─── Verrou ─────────────────────────────────────────────────────────

    /** Clan propriétaire, ou null. Un clan disparu ne verrouille plus rien. */
    Clan owner(Villager villager) {
        String id = villager.getPersistentDataContainer().get(lock, PersistentDataType.STRING);
        return id == null ? null : clans.registry().get(UUID.fromString(id)).orElse(null);
    }

    void setOwner(Villager villager, Clan clan) {
        if (clan == null) villager.getPersistentDataContainer().remove(lock);
        else villager.getPersistentDataContainer().set(lock, PersistentDataType.STRING, clan.id().toString());
    }

    Clan clanOf(Player player) {
        return clans.registry().of(player.getUniqueId()).orElse(null);
    }

    boolean allowed(Player player, Villager villager) {
        Clan owner = owner(villager);
        return owner == null || owner.member(player.getUniqueId()).isPresent();
    }

    // ─── Échanges illimités et pause ────────────────────────────────────

    /** Nombre d'échanges avant une pause. 0 = jamais de pause. */
    private int limit() {
        return Math.max(0, plugin().getConfig().getInt("villageois.echanges-avant-pause"));
    }

    private int done(Villager villager) {
        return villager.getPersistentDataContainer().getOrDefault(trades, PersistentDataType.INTEGER, 0);
    }

    /** Millisecondes de pause restantes, 0 s'il peut échanger. */
    long pause(Villager villager) {
        long end = villager.getPersistentDataContainer().getOrDefault(pausedUntil, PersistentDataType.LONG, 0L);
        return Math.max(0, end - System.currentTimeMillis());
    }

    /** Avant d'ouvrir l'échange : stock rempli pour toutes les offres, prix sans effet de la demande. */
    void refill(Villager villager) {
        int left = TradeLimit.left(done(villager), limit());
        List<MerchantRecipe> recipes = new ArrayList<>(villager.getRecipes());
        for (MerchantRecipe recipe : recipes) {
            recipe.setUses(0);
            recipe.setMaxUses(left);
            recipe.setDemand(0);
        }
        villager.setRecipes(recipes);
    }

    /** Compte un échange. true s'il déclenche la pause. */
    boolean traded(Villager villager) {
        // Un clic groupé peut encore finir ses échanges juste après le dernier autorisé.
        if (pause(villager) > 0) return false;
        int done = done(villager) + 1;
        boolean tired = TradeLimit.reached(done, limit());
        villager.getPersistentDataContainer().set(trades, PersistentDataType.INTEGER, tired ? 0 : done);
        if (tired) {
            long minutes = Math.max(0, plugin().getConfig().getLong("villageois.pause"));
            villager.getPersistentDataContainer().set(pausedUntil, PersistentDataType.LONG,
                    System.currentTimeMillis() + minutes * 60_000);
        }
        return tired;
    }

    // ─── Accès ──────────────────────────────────────────────────────────

    EconomyModule economy() {
        return economy;
    }

    Attempts attempts() {
        return attempts;
    }

    JavaPlugin plugin() {
        return hardcore.plugin();
    }

    Messages messages() {
        return hardcore.messages();
    }
}
