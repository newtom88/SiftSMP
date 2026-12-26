package fr.runehollow.smp.world;

import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.entity.Entity;
import fr.runehollow.smp.job.JobModule;
import fr.runehollow.smp.job.Job;
import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Keys;
import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Animals;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Locale;

/** Spawners récupérables au toucher de soie, améliorables, et à acheter : les animaux pour tous, les autres selon les métiers. */
final class Spawners implements Listener {

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final JobModule jobs;
    private final Attempts attempts;
    private final NamespacedKey type;
    private final NamespacedKey level;
    /** Né d'une créature de spawner : morceau de cube de magma, zombie devenu noyé... */
    private final NamespacedKey born;

    Spawners(HardcoreModule hardcore, EconomyModule economy, JobModule jobs) {
        this.jobs = jobs;
        this.hardcore = hardcore;
        this.economy = economy;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.type = new NamespacedKey(hardcore.plugin(), "spawner_type");
        this.level = new NamespacedKey(hardcore.plugin(), "spawner_niveau");
        this.born = new NamespacedKey(hardcore.plugin(), "spawner_descendant");
    }

    // ─── XP des créatures ───────────────────────────────────────────────

    private boolean spawned(Entity mob) {
        return mob.getEntitySpawnReason() == CreatureSpawnEvent.SpawnReason.SPAWNER || mob.getPersistentDataContainer().has(born, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTransform(EntityTransformEvent event) {
        if (!spawned(event.getEntity())) return;
        for (Entity child : event.getTransformedEntities()) child.getPersistentDataContainer().set(born, PersistentDataType.BYTE, (byte) 1);
    }

    /** Après les piles, qui comptent l'XP de chaque créature. */
    @EventHandler(ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        if (event.getEntity() instanceof Player || event.getDroppedExp() <= 0 || !spawned(event.getEntity())) return;
        int percent = Math.clamp(hardcore.plugin().getConfig().getInt("spawners.exp"), 0, 100);
        event.setDroppedExp(share(event.getDroppedExp(), percent, ThreadLocalRandom.current().nextInt(100)));
    }

    /** Le reste est tiré au sort (0 à 99) : un animal à 1 ou 2 XP en donne encore de temps en temps. */
    static int share(int exp, int percent, int draw) {
        return exp * percent / 100 + (draw < exp * percent % 100 ? 1 : 0);
    }

    // ─── Objet ──────────────────────────────────────────────────────────

    private ItemStack item(EntityType mob, int rank) {
        ItemStack item = Menu.item(Material.SPAWNER, null, "Niveau " + rank + " / " + SpawnerLevel.MAX,
                "Se récupère avec Toucher de soie", needs(mob));
        ItemMeta meta = item.getItemMeta();
        Component name = Component.text("Spawner : ").append(Component.translatable(mob.translationKey()))
                .color(NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false);
        meta.customName(name);
        meta.getPersistentDataContainer().set(type, PersistentDataType.STRING, mob.name());
        meta.getPersistentDataContainer().set(level, PersistentDataType.INTEGER, rank);
        item.setItemMeta(meta);
        return item;
    }

    /** Ce que Minecraft demande autour du spawner pour cette créature. */
    private static String needs(EntityType mob) {
        return switch (mob) {
            case SQUID -> "Il lui faut de l'eau, près du niveau de la mer";
            case GLOW_SQUID -> "Il lui faut de l'eau profonde et de l'obscurité";
            case MAGMA_CUBE -> "Il lui faut seulement de la place";
            default -> animal(mob) ? "Il lui faut de l'herbe et de la lumière" : "Il lui faut de l'obscurité";
        };
    }

    private static boolean animal(EntityType mob) {
        return mob.getEntityClass() != null && Animals.class.isAssignableFrom(mob.getEntityClass());
    }

    private static EntityType mob(String name) {
        try {
            return EntityType.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 0 : spawner ordinaire du monde, jamais ramassé. */
    private int rank(CreatureSpawner spawner) {
        return spawner.getPersistentDataContainer().getOrDefault(level, PersistentDataType.INTEGER, 0);
    }

    private void write(CreatureSpawner spawner, EntityType mob, int rank) {
        SpawnerLevel speed = SpawnerLevel.of(rank);
        spawner.setSpawnedType(mob);
        // Le minimum d'abord ramené à 0 : l'ancien maximum pourrait être plus petit que le nouveau minimum.
        spawner.setMinSpawnDelay(0);
        spawner.setMaxSpawnDelay(speed.maxDelay());
        spawner.setMinSpawnDelay(speed.minDelay());
        spawner.setSpawnCount(speed.count());
        spawner.setMaxNearbyEntities(speed.nearby());
        spawner.setDelay(speed.minDelay());
        spawner.getPersistentDataContainer().set(level, PersistentDataType.INTEGER, rank);
        spawner.update(true, false);
    }

    // ─── Casser et poser ────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!(event.getBlock().getState() instanceof CreatureSpawner spawner)) return;
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        boolean silk = Tag.ITEMS_PICKAXES.isTagged(tool.getType()) && tool.containsEnchantment(Enchantment.SILK_TOUCH);
        EntityType mob = spawner.getSpawnedType();
        if (silk && mob != null) {
            event.setExpToDrop(0);
            event.setDropItems(false);
            event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation().add(0.5, 0.5, 0.5),
                    item(mob, Math.max(1, rank(spawner))));
        } else if (rank(spawner) > 0) {
            // Acheté ou déjà récupéré : on évite de le détruire par erreur.
            event.setCancelled(true);
            ActionBar.show(player, hardcore.messages().get("spawner-soie"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        ItemStack held = event.getItemInHand();
        if (held.getType() != Material.SPAWNER || !held.hasItemMeta()) return;
        var data = held.getItemMeta().getPersistentDataContainer();
        String name = data.get(type, PersistentDataType.STRING);
        EntityType mob = name == null ? null : mob(name);
        if (mob == null || !(event.getBlock().getState() instanceof CreatureSpawner spawner)) return;
        write(spawner, mob, data.getOrDefault(level, PersistentDataType.INTEGER, 1));
    }

    private boolean owned(Block block) {
        return block.getType() == Material.SPAWNER && block.getState(false) instanceof CreatureSpawner spawner && rank(spawner) > 0;
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::owned);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::owned);
    }

    // ─── Améliorer ──────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND || block == null
                || block.getType() != Material.SPAWNER || event.getPlayer().isSneaking()
                || event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) return;
        Player player = event.getPlayer();
        event.setCancelled(true);
        if (SpotFinder.forbidden(player, block.getLocation())) {
            ActionBar.show(player, hardcore.messages().get("claim-protege"));
            return;
        }
        hardcore.plugin().getServer().getScheduler().runTask(hardcore.plugin(), () -> upgradeMenu(player, block));
    }

    private void upgradeMenu(Player player, Block block) {
        if (!player.isOnline() || !(block.getState() instanceof CreatureSpawner spawner) || spawner.getSpawnedType() == null) return;
        int rank = Math.max(1, rank(spawner));
        Menu menu = new Menu(27, "Spawner");
        menu.set(11, item(spawner.getSpawnedType(), rank));
        if (rank >= SpawnerLevel.MAX) {
            menu.set(15, Menu.icon(Material.NETHER_STAR, "Niveau maximum"));
        } else {
            long price = price(rank);
            menu.set(15, Menu.icon(Material.ANVIL, "Passer au niveau " + (rank + 1), "Prix : " + economy.format(price),
                    "Environ " + SpawnerLevel.of(rank).perMinute() + " par minute",
                    "puis " + SpawnerLevel.of(rank + 1).perMinute() + " par minute"), p -> upgrade(p, block, rank, price));
        }
        menu.open(player);
    }

    private long price(int rank) {
        List<Long> prices = hardcore.plugin().getConfig().getLongList("spawners.ameliorations");
        return prices.isEmpty() ? 0 : Math.max(0, prices.get(Math.min(rank, prices.size()) - 1));
    }

    private void upgrade(Player player, Block block, int rank, long price) {
        if (block.getWorld() != player.getWorld() || block.getLocation().distanceSquared(player.getLocation()) > 100
                || !(block.getState() instanceof CreatureSpawner spawner) || Math.max(1, rank(spawner)) != rank
                || SpotFinder.forbidden(player, block.getLocation())) {
            player.closeInventory();
            return;
        }
        attempts.run(player, () -> {
            if (!economy.store().change(player.getUniqueId(), -price, "spawner niveau " + (rank + 1))) {
                player.sendMessage(hardcore.messages().get("pas-assez", "montant", economy.format(price)));
                return;
            }
            write(spawner, spawner.getSpawnedType(), rank + 1);
            player.sendMessage(hardcore.messages().get("spawner-ameliore", "niveau", rank + 1));
            upgradeMenu(player, block);
        });
    }

    // ─── Acheter ────────────────────────────────────────────────────────

    void shop(Player player) {
        Menu menu = new Menu(54, "Spawners");
        int slot = 10;
        for (String key : Keys.of(hardcore.plugin().getConfig(), "spawners.boutique")) {
            EntityType mob = mob(key);
            long price = hardcore.plugin().getConfig().getLong("spawners.boutique." + key);
            if (mob == null || !mob.isSpawnable() || price <= 0) {
                hardcore.plugin().getLogger().warning("config.yml, spawners.boutique : " + key + " invalide");
                continue;
            }
            if (slot == 17) slot = 19;
            if (slot > 25) break;
            ItemStack icon = item(mob, 1);
            ItemMeta meta = icon.getItemMeta();
            meta.lore(Menu.lines("Prix : " + economy.format(price), needs(mob),
                    "Une fois posé, clique dessus pour l'améliorer"));
            icon.setItemMeta(meta);
            menu.set(slot++, icon, p -> buy(p, mob, price));
        }
        slot = 28;
        for (String key : Keys.of(hardcore.plugin().getConfig(), "spawners.metiers")) {
            Unlock unlock = unlock(key);
            if (unlock == null) {
                hardcore.plugin().getLogger().warning("config.yml, spawners.metiers : " + key + " invalide");
                continue;
            }
            if (slot == 35) slot = 37;
            if (slot > 43) break;
            ItemStack icon = item(unlock.mob(), 1);
            ItemMeta meta = icon.getItemMeta();
            boolean ready = unlocked(player, unlock);
            meta.lore(Menu.lines("Prix : " + economy.format(unlock.price()), needs(unlock.mob()),
                    ready ? "Débloqué par ton métier !" : "Il faut être " + unlock.job().label() + " niveau " + unlock.level()));
            icon.setItemMeta(meta);
            menu.set(slot++, icon, p -> {
                if (unlocked(p, unlock)) buy(p, unlock.mob(), unlock.price());
                else p.sendMessage(hardcore.messages().get("metier-verrou", "metier", unlock.job().label(), "niveau", unlock.level()));
            });
        }
        menu.open(player);
    }

    private record Unlock(EntityType mob, Job job, int level, long price) {
    }

    /** null si la ligne de config.yml est mal remplie. */
    private Unlock unlock(String key) {
        var config = hardcore.plugin().getConfig();
        String path = "spawners.metiers." + key + ".";
        EntityType mob = mob(key);
        Job job = Job.parse(String.valueOf(config.getString(path + "metier"))).orElse(null);
        long price = config.getLong(path + "prix");
        return mob == null || !mob.isSpawnable() || job == null || price <= 0 ? null : new Unlock(mob, job, config.getInt(path + "niveau"), price);
    }

    private boolean unlocked(Player player, Unlock unlock) {
        return jobs.book().level(player.getUniqueId(), unlock.job()) >= unlock.level();
    }

    private void buy(Player player, EntityType mob, long price) {
        if (player.getInventory().firstEmpty() == -1) {
            player.sendMessage(hardcore.messages().get("inventaire-plein"));
            return;
        }
        attempts.run(player, () -> {
            if (!economy.store().change(player.getUniqueId(), -price, "achat spawner " + mob)) {
                player.sendMessage(hardcore.messages().get("pas-assez", "montant", economy.format(price)));
                return;
            }
            economy.give(player, item(mob, 1));
            player.sendMessage(hardcore.messages().get("spawner-achete", "montant", economy.format(price)));
        });
    }
}
