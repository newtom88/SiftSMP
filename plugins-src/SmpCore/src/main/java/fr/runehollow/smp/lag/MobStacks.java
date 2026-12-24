package fr.runehollow.smp.lag;

import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.plugin.Plugin;
import org.bukkit.loot.LootTable;
import org.bukkit.loot.LootContext;
import org.bukkit.GameRule;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPickupItemEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Cow;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Pig;
import org.bukkit.entity.Rabbit;
import org.bukkit.entity.Sheep;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityEnterLoveModeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Empile les animaux adultes et les monstres de spawner identiques et proches : une seule entité, un nombre au-dessus.
 * Tuer la pile donne le butin, l'XP et les gains de métier de chacun. Accroupi, on n'en tue qu'un. Les monstres naturels ne sont jamais empilés.
 */
public final class MobStacks implements Listener {

    private static final Set<EntityType> ANIMALS = EnumSet.of(EntityType.COW, EntityType.PIG, EntityType.SHEEP, EntityType.CHICKEN, EntityType.RABBIT);
    private static final Set<EntityType> MONSTERS = EnumSet.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER,
            EntityType.CAVE_SPIDER, EntityType.BLAZE, EntityType.CREEPER, EntityType.SILVERFISH);
    private static final double RANGE = 3;

    private final LagModule module;
    private static final String DYING = "pile_morts";
    private final NamespacedKey size;
    /** Combien meurent d'un coup, pour les modules qui comptent les victimes. */
    private final NamespacedKey dying;

    MobStacks(LagModule module) {
        this.module = module;
        this.size = new NamespacedKey(module.plugin(), "pile");
        this.dying = new NamespacedKey(module.plugin(), DYING);
    }

    void start() {
        module.plugin().getServer().getScheduler().runTaskTimer(module.plugin(), this::merge, 100, 100);
    }

    private int maximum() {
        return Math.clamp(module.plugin().getConfig().getInt("empilement.maximum"), 1, 64);
    }

    int count(LivingEntity mob) {
        return mob.getPersistentDataContainer().getOrDefault(size, PersistentDataType.INTEGER, 1);
    }

    private void write(LivingEntity mob, int count) {
        if (count <= 1) {
            mob.getPersistentDataContainer().remove(size);
            mob.customName(null);
            mob.setCustomNameVisible(false);
            return;
        }
        mob.getPersistentDataContainer().set(size, PersistentDataType.INTEGER, count);
        mob.customName(Component.translatable(mob.getType().translationKey(), NamedTextColor.WHITE)
                .append(Component.text(" x" + count, NamedTextColor.GOLD)));
        mob.setCustomNameVisible(true);
    }

    // ─── Regrouper ──────────────────────────────────────────────────────

    private void merge() {
        if (!module.plugin().getConfig().getBoolean("empilement.actif")) return;
        int maximum = maximum();
        for (World world : module.plugin().getServer().getWorlds()) {
            Map<String, List<LivingEntity>> piles = new HashMap<>();
            for (Mob mob : world.getEntitiesByClass(Mob.class)) {
                String kind = kind(mob);
                if (kind == null) continue;
                List<LivingEntity> near = piles.computeIfAbsent(kind, k -> new ArrayList<>());
                LivingEntity pile = null;
                for (LivingEntity each : near) {
                    if (each.getLocation().distanceSquared(mob.getLocation()) <= RANGE * RANGE && count(each) + count(mob) <= maximum) {
                        pile = each;
                        break;
                    }
                }
                if (pile == null) {
                    near.add(mob);
                    continue;
                }
                // La santé la plus basse : une ferme qui affaiblit les monstres garde son intérêt.
                pile.setHealth(Math.max(1, Math.min(pile.getHealth(), mob.getHealth())));
                write(pile, count(pile) + count(mob));
                mob.remove();
            }
        }
    }

    /** Deux entités de même "sorte" peuvent s'empiler. null : jamais. */
    private String kind(Mob mob) {
        EntityType type = mob.getType();
        boolean pile = count(mob) > 1;
        if (mob.isDead() || !mob.isValid() || mob.isLeashed() || mob.isInsideVehicle() || !mob.getPassengers().isEmpty()
                || !pile && mob.customName() != null) return null;
        if (ANIMALS.contains(type)) {
            // Ni bébé, ni animal amoureux ou qui vient de se reproduire : l'élevage reste possible.
            if (!(mob instanceof Animals animal) || animal.getAge() != 0 || animal.isLoveMode()) return null;
            return type + variant(animal);
        }
        if (!MONSTERS.contains(type) || mob.getEntitySpawnReason() != CreatureSpawnEvent.SpawnReason.SPAWNER) return null;
        if (mob instanceof Ageable age && !age.isAdult()) return null;
        EntityEquipment worn = mob.getEquipment();
        for (ItemStack armor : worn.getArmorContents()) if (armor != null && !armor.isEmpty()) return null;
        ItemStack held = worn.getItemInMainHand();
        if (!held.isEmpty() && (held.getType() != Material.BOW || held.hasItemMeta())) return null;
        return type.name();
    }

    private static String variant(Animals animal) {
        return switch (animal) {
            case Sheep sheep -> sheep.getColor() + "/" + sheep.isSheared();
            case Cow cow -> cow.getVariant().getKey().toString();
            case Pig pig -> pig.getVariant().getKey() + "/" + pig.hasSaddle();
            case Chicken chicken -> chicken.getVariant().getKey().toString();
            case Rabbit rabbit -> rabbit.getRabbitType().name();
            default -> "";
        };
    }

    // ─── Séparer ────────────────────────────────────────────────────────

    /** Fait apparaître le reste de la pile, sans l'entité qui meurt ou change. */
    private void split(LivingEntity mob) {
        int left = count(mob) - 1;
        if (left <= 0) return;
        write(mob, 1);
        Location at = mob.getLocation();
        // La même origine : un monstre de spawner ne doit pas se mettre à rapporter de l'XP de métier.
        LivingEntity rest = (LivingEntity) mob.getWorld().spawn(at, mob.getType().getEntityClass().asSubclass(LivingEntity.class),
                mob.getEntitySpawnReason(), copy -> dress(mob, (LivingEntity) copy));
        if (rest.isValid()) write(rest, left);
    }

    private static void dress(LivingEntity from, LivingEntity to) {
        from.getPersistentDataContainer().copyTo(to.getPersistentDataContainer(), true);
        if (to instanceof Ageable age) age.setAdult();
        var life = from.getAttribute(Attribute.MAX_HEALTH);
        var copy = to.getAttribute(Attribute.MAX_HEALTH);
        if (life != null && copy != null) copy.setBaseValue(life.getBaseValue());
        if (to.getEquipment() != null && from.getEquipment() != null) {
            to.getEquipment().clear();
            // Seulement l'arc d'origine : un objet ramassé serait copié à chaque mort.
            ItemStack held = from.getEquipment().getItemInMainHand();
            if (held.getType() == Material.BOW && !held.hasItemMeta()) to.getEquipment().setItemInMainHand(held.clone());
        }
        if (from instanceof Sheep a && to instanceof Sheep b) {
            b.setColor(a.getColor());
            b.setSheared(a.isSheared());
        } else if (from instanceof Cow a && to instanceof Cow b) b.setVariant(a.getVariant());
        else if (from instanceof Pig a && to instanceof Pig b) b.setVariant(a.getVariant());
        else if (from instanceof Chicken a && to instanceof Chicken b) b.setVariant(a.getVariant());
        else if (from instanceof Rabbit a && to instanceof Rabbit b) b.setRabbitType(a.getRabbitType());
    }

    /** Une pile ne ramasse rien : l'objet appartiendrait à tous ses membres à la fois. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player) && count(event.getEntity()) > 1) event.setCancelled(true);
    }

    /** Un nom sur un mort remplit la console, et « tué par Zombie x5 » n'aurait pas de sens. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLastHit(EntityDamageEvent event) {
        if (event.getEntity() instanceof LivingEntity mob && count(mob) > 1 && event.getFinalDamage() >= mob.getHealth()) mob.customName(null);
    }

    /** Créatures tuées avec celle-ci, elle comprise. À lire pendant sa mort. */
    public static int deaths(Plugin plugin, LivingEntity mob) {
        return mob.getPersistentDataContainer().getOrDefault(new NamespacedKey(plugin, DYING), PersistentDataType.INTEGER, 1);
    }

    /** Avant les autres modules : le butin de toute la pile suit ensuite les mêmes règles que celui d'une seule créature. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDying(EntityDeathEvent event) {
        LivingEntity mob = event.getEntity();
        int count = count(mob);
        if (count <= 1) return;
        Player killer = mob.getKiller();
        boolean one = killer != null && killer.isSneaking() || !module.plugin().getConfig().getBoolean("empilement.mort-groupee");
        mob.getPersistentDataContainer().set(dying, PersistentDataType.INTEGER, one ? 1 : count);
        if (one) return;
        event.setDroppedExp(event.getDroppedExp() * count);
        LootTable table = mob instanceof Mob each ? each.getLootTable() : null;
        // Rien pour une mort sans butin (gamerule).
        if (table == null || !Boolean.TRUE.equals(mob.getWorld().getGameRuleValue(GameRule.DO_MOB_LOOT))) return;
        // La table de butin seulement : ce que la créature portait ne se multiplie pas.
        LootContext context = new LootContext.Builder(mob.getLocation()).lootedEntity(mob).killer(killer).build();
        for (int i = 1; i < count; i++) {
            for (ItemStack loot : table.populateLoot(ThreadLocalRandom.current(), context)) add(event.getDrops(), loot);
        }
    }

    /** Complète un tas du même objet plutôt que de semer des dizaines d'objets au sol. */
    private static void add(List<ItemStack> drops, ItemStack loot) {
        for (ItemStack drop : drops) {
            if (!drop.isSimilar(loot) || drop.getAmount() + loot.getAmount() > drop.getMaxStackSize()) continue;
            drop.setAmount(drop.getAmount() + loot.getAmount());
            return;
        }
        drops.add(loot);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        if (deaths(module.plugin(), event.getEntity()) == 1) split(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        if (event.getEntity() instanceof LivingEntity mob) split(mob);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTransform(EntityTransformEvent event) {
        if (event.getEntity() instanceof LivingEntity mob) split(mob);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLove(EntityEnterLoveModeEvent event) {
        split(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShear(PlayerShearEntityEvent event) {
        if (event.getEntity() instanceof LivingEntity mob) split(mob);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLeash(PlayerLeashEntityEvent event) {
        if (event.getEntity() instanceof LivingEntity mob) split(mob);
    }

    /** Étiquette : on nomme un animal, pas la pile. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onName(PlayerInteractEntityEvent event) {
        if (event.getRightClicked() instanceof LivingEntity mob && count(mob) > 1
                && event.getPlayer().getInventory().getItem(event.getHand()).getType() == Material.NAME_TAG) split(mob);
    }
}
