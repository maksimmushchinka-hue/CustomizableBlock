package dev.modelblocks;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

/** /modelblocks <reload|list|pack> */
public final class ModelBlocksCommand implements CommandExecutor, TabCompleter {

    private final ModelBlocksPlugin plugin;

    public ModelBlocksCommand(ModelBlocksPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "reload" -> {
                plugin.reloadAll();
                sender.sendMessage(Component.text("Модели перечитаны, ресурспак пересобран и отправлен игрокам. Моделей: "
                        + plugin.getModels().size(), NamedTextColor.GREEN));
            }
            case "list" -> sender.sendMessage(Component.text("Модели (" + plugin.getModels().size() + "): "
                    + String.join(", ", plugin.getModels()), NamedTextColor.AQUA));
            case "pack" -> {
                for (Player p : Bukkit.getOnlinePlayers()) plugin.sendPack(p);
                sender.sendMessage(Component.text("Ресурспак отправлен всем игрокам онлайн.", NamedTextColor.GREEN));
            }
            default -> sender.sendMessage(Component.text("Использование: /" + label + " <reload|list|pack>", NamedTextColor.YELLOW));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (args.length == 1) {
            String cur = args[0].toLowerCase(Locale.ROOT);
            return List.of("reload", "list", "pack").stream().filter(s -> s.startsWith(cur)).toList();
        }
        return List.of();
    }
}
