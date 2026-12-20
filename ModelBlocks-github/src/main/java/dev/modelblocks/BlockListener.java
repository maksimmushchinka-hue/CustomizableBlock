package dev.modelblocks;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Iterator;
import java.util.List;

public final class BlockListener implements Listener {

    private final ModelBlocksPlugin plugin;

    public BlockListener(ModelBlocksPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        String model = plugin.getModelOf(e.getItemInHand());
        if (model == null) return;
        plugin.spawnDisplay(e.getBlockPlaced(), model, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block block = e.getBlock();
        ItemDisplay display = plugin.findDisplay(block);
        if (display == null) return;

        String model = plugin.modelOf(display);
        Player player = e.getPlayer();
        display.remove();
        e.setDropItems(false); // вместо ванильного дропа (stone и т.п.) выдаём свой предмет

        if (model != null && player.getGameMode() != GameMode.CREATIVE) {
            ItemStack tool = player.getInventory().getItemInMainHand();
            BlockData data = block.getBlockData();
            if (!data.requiresCorrectToolForDrops() || block.isPreferredTool(tool)) {
                Location center = block.getLocation().add(0.5, 0.5, 0.5);
                block.getWorld().dropItemNaturally(center, plugin.createItem(model, block.getType(), 1));
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        handleExplosion(e.blockList());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        handleExplosion(e.blockList());
    }

    private void handleExplosion(List<Block> blocks) {
        Iterator<Block> it = blocks.iterator();
        while (it.hasNext()) {
            Block b = it.next();
            ItemDisplay d = plugin.findDisplay(b);
            if (d == null) continue;
            it.remove(); // чтобы не выпал ванильный блок
            plugin.destroy(b, d, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        ItemDisplay d = plugin.findDisplay(e.getBlock());
        if (d != null) d.remove();
    }

    @EventHandler(ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent e) {
        if (anyCustom(e.getBlocks())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent e) {
        if (anyCustom(e.getBlocks())) e.setCancelled(true);
    }

    private boolean anyCustom(List<Block> blocks) {
        for (Block b : blocks) {
            if (plugin.findDisplay(b) != null) return true;
        }
        return false;
    }

    /** Эндермены, иссушители и т.п. не должны ломать кастомные блоки. */
    @EventHandler(ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent e) {
        if (plugin.findDisplay(e.getBlock()) != null) e.setCancelled(true);
    }
}
