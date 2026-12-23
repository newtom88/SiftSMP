package fr.runehollow.smp.race;

import fr.runehollow.smp.util.Hidden;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;

/** Quelques particules propres à chaque race. Rien quand le joueur se cache : elles trahiraient sa position. */
final class RaceAura {

    private final RaceModule module;
    private final NamespacedKey off;

    RaceAura(RaceModule module) {
        this.module = module;
        this.off = new NamespacedKey(module.plugin(), "sans_effets");
    }

    void start() {
        module.plugin().getServer().getScheduler().runTaskTimer(module.plugin(), this::tick, 40, 10);
    }

    boolean shown(Player player) {
        return !player.getPersistentDataContainer().has(off, PersistentDataType.BYTE);
    }

    void toggle(Player player) {
        if (shown(player)) player.getPersistentDataContainer().set(off, PersistentDataType.BYTE, (byte) 1);
        else player.getPersistentDataContainer().remove(off);
        player.sendMessage(module.messages().get(shown(player) ? "race-effets-actifs" : "race-effets-caches"));
    }

    private void tick() {
        if (!module.plugin().getConfig().getBoolean("races.effets")) return;
        for (Player player : module.plugin().getServer().getOnlinePlayers()) {
            Race race = module.race(player);
            if (race == null || player.isDead() || player.isSneaking() || Hidden.is(player) || !shown(player)
                    || player.getGameMode() == GameMode.SPECTATOR || player.hasPotionEffect(PotionEffectType.INVISIBILITY)) continue;
            Location at = player.getLocation();
            boolean moving = player.isSprinting() || player.isGliding();
            switch (race) {
                case HUMAIN -> {
                    if (moving) show(at.add(0, 0.1, 0), Particle.CRIT, 2, 0.2);
                }
                case CREEPER -> show(at.add(0, 0.3, 0), Particle.SMOKE, moving ? 3 : 1, 0.25);
                case ZOMBIE -> {
                    if (Race.isNight(player.getWorld().getTime())) show(at.add(0, 1, 0), Particle.MYCELIUM, 4, 0.4);
                }
                case ENDER -> show(at.add(0, 1, 0), Particle.PORTAL, 4, 0.35);
                case BLAZE -> show(at.add(0, 0.6, 0), Particle.SMALL_FLAME, moving ? 3 : 1, 0.3);
                case PHANTOM -> {
                    if (moving) show(at.add(0, 0.5, 0), Particle.CLOUD, 2, 0.2);
                }
            }
        }
    }

    private static void show(Location at, Particle particle, int count, double spread) {
        at.getWorld().spawnParticle(particle, at, count, spread, spread, spread, 0.01);
    }
}
