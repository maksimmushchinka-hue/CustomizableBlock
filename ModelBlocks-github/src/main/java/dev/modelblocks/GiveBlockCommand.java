package dev.modelblocks;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /giveblock <модель> <блок> [игрок] [количество] */
public final class GiveBlockCommand implements CommandExecutor, TabCompleter {

    private final ModelBlocksPlugin plugin;

    public GiveBlockCommand(ModelBlocksPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("Использование: /" + label + " <модель> <блок> [игрок] [количество]", NamedTextColor.YELLOW));
            return true;
        }

        String model = args[0].toLowerCase(Locale.ROOT);
        if (!plugin.hasModel(model)) {
            sender.sendMessage(Component.text("Модель '" + model + "' не найдена. Доступные: "
                    + (plugin.getModels().isEmpty() ? "(нет)" : String.join(", ", plugin.getModels())), NamedTextColor.RED));
            return true;
        }

        Material base = Material.matchMaterial(args[1]);
        if (base == null || !ModelBlocksPlugin.isValidBase(base)) {
            sender.sendMessage(Component.text("'" + args[1] + "' нельзя использовать как основу. Нужен обычный твёрдый блок "
                    + "(например barrier, stone, glass).", NamedTextColor.RED));
            return true;
        }

        Player target;
        if (args.length >= 3) {
            target = Bukkit.getPlayerExact(args[2]);
            if (target == null) {
                sender.sendMessage(Component.text("Игрок '" + args[2] + "' не в сети.", NamedTextColor.RED));
                return true;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            sender.sendMessage(Component.text("Из консоли укажите игрока.", NamedTextColor.RED));
            return true;
        }

        int amount = 1;
        if (args.length >= 4) {
            try {
                amount = Integer.parseInt(args[3]);
            } catch (NumberFormatException ex) {
                sender.sendMessage(Component.text("Количество должно быть числом.", NamedTextColor.RED));
                return true;
            }
            amount = Math.max(1, Math.min(amount, base.getMaxStackSize()));
        }

        ItemStack stack = plugin.createItem(model, base, amount);
        Map<Integer, ItemStack> left = target.getInventory().addItem(stack);
        for (ItemStack rest : left.values()) {
            target.getWorld().dropItemNaturally(target.getLocation(), rest);
        }
        sender.sendMessage(Component.text("Выдано: " + amount + "× " + model + " (основа: "
                + base.getKey().getKey() + ") → " + target.getName(), NamedTextColor.GREEN));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        String cur = args[args.length - 1].toLowerCase(Locale.ROOT);
        switch (args.length) {
            case 1 -> plugin.getModels().stream().filter(s -> s.startsWith(cur)).forEach(out::add);
            case 2 -> {
                for (Material m : Material.values()) {
                    if (!ModelBlocksPlugin.isValidBase(m)) continue;
                    String key = m.getKey().getKey();
                    if (key.startsWith(cur)) out.add(key);
                }
            }
            case 3 -> Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(cur)).forEach(out::add);
            default -> { }
        }
        return out;
    }
}
