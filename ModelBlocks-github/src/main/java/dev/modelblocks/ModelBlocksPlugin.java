package dev.modelblocks;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

public final class ModelBlocksPlugin extends JavaPlugin implements Listener {

    private static final UUID PACK_ID = UUID.fromString("5b1c1f0e-6f4e-4a52-9a7e-2d0f6b3c9e11");

    private NamespacedKey modelKey;
    private final PackServer packServer = new PackServer();

    private volatile Set<String> models = Collections.emptySet();
    private volatile byte[] packHash;
    private volatile String packUrl;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        modelKey = new NamespacedKey(this, "model");

        // Примеры при первом запуске
        Path models = getDataFolder().toPath().resolve("models");
        if (!Files.exists(models)) {
            saveResource("models/example_cube.json", false);
            saveResource("textures/example.png", false);
        }

        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(new BlockListener(this), this);

        GiveBlockCommand give = new GiveBlockCommand(this);
        getCommand("giveblock").setExecutor(give);
        getCommand("giveblock").setTabCompleter(give);
        ModelBlocksCommand admin = new ModelBlocksCommand(this);
        getCommand("modelblocks").setExecutor(admin);
        getCommand("modelblocks").setTabCompleter(admin);

        reloadAll();
    }

    @Override
    public void onDisable() {
        packServer.stop();
    }

    // ------------------------------------------------------------------ pack

    /** Перечитывает config, пересобирает ресурспак и заново отправляет его онлайн-игрокам. */
    public void reloadAll() {
        reloadConfig();
        Path dir = getDataFolder().toPath();
        try {
            Files.createDirectories(dir.resolve("models"));
            Files.createDirectories(dir.resolve("textures"));
            PackBuilder.Result result = PackBuilder.build(dir.resolve("models"), dir.resolve("textures"), getLogger());
            this.models = result.models();
            this.packHash = result.sha1();
            Files.write(dir.resolve("resourcepack.zip"), result.zip());
            getLogger().info("Загружено моделей: " + result.models().size() + " " + result.models());

            packUrl = null;
            if (getConfig().getBoolean("resource-pack.enabled", true)) {
                String custom = getConfig().getString("resource-pack.url", "");
                if (custom != null && !custom.isBlank()) {
                    packUrl = custom.trim();
                    packServer.stop();
                } else {
                    int port = getConfig().getInt("resource-pack.port", 8163);
                    packServer.setData(result.zip());
                    packServer.start(port);
                    String host = getConfig().getString("resource-pack.host", "");
                    if (host == null || host.isBlank()) host = Bukkit.getIp();
                    if (host == null || host.isBlank()) {
                        getLogger().warning("Не задан resource-pack.host в config.yml — игроки не смогут скачать ресурспак!");
                        host = "localhost";
                    }
                    packUrl = "http://" + host.trim() + ":" + port + "/pack.zip?h=" + PackBuilder.hex(result.sha1());
                }
                getLogger().info("Ресурспак: " + packUrl);
            } else {
                packServer.stop();
            }
        } catch (IOException ex) {
            getLogger().severe("Не удалось собрать ресурспак: " + ex);
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) sendPack(p);
    }

    public void sendPack(Player p) {
        if (packUrl == null || packHash == null) return;
        String promptRaw = getConfig().getString("resource-pack.prompt", "");
        String prompt = (promptRaw == null || promptRaw.isBlank()) ? null : promptRaw.replace('&', '\u00a7');
        p.setResourcePack(PACK_ID, packUrl, packHash, prompt, getConfig().getBoolean("resource-pack.force", false));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline()) sendPack(p);
        }, 10L);
    }

    // ---------------------------------------------------------------- models

    public Set<String> getModels() {
        return new TreeSet<>(models);
    }

    public boolean hasModel(String name) {
        return models.contains(name);
    }

    /** Блок можно использовать как основу: полный, твёрдый, не интерактивный, без гравитации. */
    public static boolean isValidBase(Material m) {
        return !m.isLegacy() && m.isBlock() && m.isItem() && m.isSolid() && !m.hasGravity() && !m.isInteractable();
    }

    /** Предмет-блок с моделью. Название модели хранится в PDC предмета. */
    public ItemStack createItem(String model, Material base, int amount) {
        ItemStack stack = new ItemStack(base, amount);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(NamespacedKey.fromString(PackBuilder.NS + ":" + model));
        meta.itemName(Component.text(model));
        meta.getPersistentDataContainer().set(modelKey, PersistentDataType.STRING, model);
        stack.setItemMeta(meta);
        return stack;
    }

    /** Название модели из предмета (или null, если это обычный предмет). */
    public String getModelOf(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(modelKey, PersistentDataType.STRING);
    }

    // ---------------------------------------------------------------- blocks

    /** Создаёт ItemDisplay с моделью поверх поставленного блока. */
    public void spawnDisplay(Block block, String model, Player placer) {
        Location loc = block.getLocation().add(0.5, 0.5, 0.5);
        if (getConfig().getBoolean("display.rotate-on-place", false) && placer != null) {
            float snapped = Math.round(placer.getLocation().getYaw() / 90f) * 90f;
            loc.setYaw(snapped + 180f + (float) getConfig().getDouble("display.rotation-offset", 0));
        } else {
            loc.setYaw((float) getConfig().getDouble("display.rotation-offset", 0));
        }
        loc.setPitch(0f);

        ItemStack shown = createItem(model, block.getType(), 1);
        boolean fullbright = getConfig().getBoolean("display.fullbright", true);
        float viewRange = (float) getConfig().getDouble("display.view-range", 2.0);

        block.getWorld().spawn(loc, ItemDisplay.class, d -> {
            d.setItemStack(shown);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setViewRange(viewRange);
            if (fullbright) d.setBrightness(new Display.Brightness(15, 15));
            d.setPersistent(true);
            d.setInvulnerable(true);
            d.getPersistentDataContainer().set(modelKey, PersistentDataType.STRING, model);
        });
    }

    /** Ищет ItemDisplay кастомного блока в этой позиции. */
    public ItemDisplay findDisplay(Block block) {
        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        for (Entity e : block.getWorld().getNearbyEntities(center, 0.5, 0.5, 0.5, en -> en instanceof ItemDisplay)) {
            PersistentDataContainer pdc = e.getPersistentDataContainer();
            if (!pdc.has(modelKey, PersistentDataType.STRING)) continue;
            Location l = e.getLocation();
            if (l.getBlockX() == block.getX() && l.getBlockY() == block.getY() && l.getBlockZ() == block.getZ()) {
                return (ItemDisplay) e;
            }
        }
        return null;
    }

    public String modelOf(Entity display) {
        return display.getPersistentDataContainer().get(modelKey, PersistentDataType.STRING);
    }

    /** Полностью убирает кастомный блок (модель + сам блок), опционально выбрасывая предмет. */
    public void destroy(Block block, ItemDisplay display, boolean drop) {
        String model = modelOf(display);
        Material base = block.getType();
        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        display.remove();
        block.setType(Material.AIR);
        if (drop && model != null) {
            block.getWorld().dropItemNaturally(center, createItem(model, base, 1));
        }
    }
}
