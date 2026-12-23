package fr.runehollow.smp.world;

import java.util.ArrayList;
import org.bukkit.Material;
import org.bukkit.entity.Enderman;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.event.entity.EntityPickupItemEvent;
import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.race.Race;
import fr.runehollow.smp.teleport.SpotFinder;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Certaines nuits : monstres plus forts et plus nombreux, butin et XP multipliés, impossible de dormir. */
final class BloodMoon implements Listener {

    private final HardcoreModule hardcore;
    private final NamespacedKey marked;
    private final BossBar bar;
    private boolean night;
    private boolean active;
    private int normalLimit;

    BloodMoon(HardcoreModule hardcore) {
        this.hardcore = hardcore;
        this.marked = new NamespacedKey(hardcore.plugin(), "lune_de_sang");
        this.bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS,
                Set.of(BossBar.Flag.DARKEN_SCREEN, BossBar.Flag.CREATE_WORLD_FOG));
        World world = world();
        // Un redémarrage en pleine nuit ne relance pas le tirage.
        night = world != null && Race.isNight(world.getTime());
    }

    private static World world() {
        return SpotFinder.world(World.Environment.NORMAL);
    }

    boolean active() {
        return active;
    }

    private int percent(String key) {
        return Math.max(0, hardcore.plugin().getConfig().getInt("lune-de-sang." + key));
    }

    /** Appelé chaque seconde. */
    void tick() {
        World world = world();
        if (world == null) return;
        boolean now = Race.isNight(world.getTime());
        if (now && !night && !world.getPlayers().isEmpty()
                && ThreadLocalRandom.current().nextInt(100) < percent("chance")) begin();
        if (!now && active) end();
        night = now;
        if (!active) return;
        for (Player player : hardcore.plugin().getServer().getOnlinePlayers()) {
            if (player.getWorld().equals(world)) player.showBossBar(bar);
            else player.hideBossBar(bar);
        }
    }

    /** Retourne false s'il fait jour ou si elle est déjà là. */
    boolean begin() {
        World world = world();
        if (active || world == null || !Race.isNight(world.getTime())) return false;
        active = true;
        bar.name(hardcore.messages().get("lune-barre"));
        normalLimit = world.getSpawnLimit(SpawnCategory.MONSTER);
        world.setSpawnLimit(SpawnCategory.MONSTER, normalLimit * (100 + percent("monstres")) / 100);
        Title title = Title.title(hardcore.messages().get("lune-titre"), hardcore.messages().get("lune-sous-titre"));
        for (Player player : hardcore.plugin().getServer().getOnlinePlayers()) {
            player.sendMessage(hardcore.messages().get("lune-debut"));
            if (!player.getWorld().equals(world)) continue;
            player.showTitle(title);
            player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.6f, 0.6f);
        }
        return true;
    }

    void end() {
        if (!active) return;
        active = false;
        World world = world();
        if (world != null) world.setSpawnLimit(SpawnCategory.MONSTER, normalLimit);
        for (Player player : hardcore.plugin().getServer().getOnlinePlayers()) {
            player.hideBossBar(bar);
            player.sendMessage(hardcore.messages().get("lune-fin"));
        }
    }

    /** Seulement les apparitions naturelles : les fermes à spawner ne profitent pas du butin. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (!active || event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL
                || !(event.getEntity() instanceof Enemy) || !event.getEntity().getWorld().equals(world())) return;
        LivingEntity monster = event.getEntity();
        monster.getPersistentDataContainer().set(marked, PersistentDataType.BYTE, (byte) 1);
        boost(monster, Attribute.MAX_HEALTH, percent("vie"));
        boost(monster, Attribute.ATTACK_DAMAGE, percent("degats"));
        AttributeInstance health = monster.getAttribute(Attribute.MAX_HEALTH);
        if (health != null) monster.setHealth(health.getValue());
    }

    private static void boost(LivingEntity entity, Attribute attribute, int percent) {
        AttributeInstance value = entity.getAttribute(attribute);
        if (value != null) value.setBaseValue(value.getBaseValue() * (100 + percent) / 100);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity monster = event.getEntity();
        if (monster.getKiller() == null || !monster.getPersistentDataContainer().has(marked, PersistentDataType.BYTE)) return;
        int times = Math.clamp(hardcore.plugin().getConfig().getInt("lune-de-sang.butin"), 1, 10);
        event.setDroppedExp(event.getDroppedExp() * times);
        List<ItemStack> carried = carried(monster);
        for (ItemStack drop : List.copyOf(event.getDrops())) {
            // Une arme ou une armure portée ne se multiplie pas.
            if (drop.getMaxStackSize() == 1 || carried.stream().anyMatch(drop::isSimilar)) continue;
            for (int i = 1; i < times; i++) event.getDrops().add(drop.clone());
        }
    }

    /** Ce qu'il portait n'est pas du butin : le multiplier copierait les objets des joueurs. */
    private static List<ItemStack> carried(LivingEntity monster) {
        List<ItemStack> found = new ArrayList<>();
        EntityEquipment worn = monster.getEquipment();
        if (worn != null) {
            found.add(worn.getItemInMainHand());
            found.add(worn.getItemInOffHand());
            for (ItemStack armor : worn.getArmorContents()) if (armor != null) found.add(armor);
        }
        if (monster instanceof Enderman enderman && enderman.getCarriedBlock() != null) {
            Material block = enderman.getCarriedBlock().getMaterial();
            if (block.isItem()) found.add(new ItemStack(block));
        }
        found.removeIf(ItemStack::isEmpty);
        return found;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity().getPersistentDataContainer().has(marked, PersistentDataType.BYTE)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBed(PlayerBedEnterEvent event) {
        if (!active || event.getBedEnterResult() != PlayerBedEnterEvent.BedEnterResult.OK) return;
        event.setCancelled(true);
        ActionBar.show(event.getPlayer(), hardcore.messages().get("lune-lit"));
    }
}
