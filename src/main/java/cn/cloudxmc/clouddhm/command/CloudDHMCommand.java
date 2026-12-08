package cn.cloudxmc.clouddhm.command;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.command.sub.CreateSubCommand;
import cn.cloudxmc.clouddhm.command.sub.DeleteSubCommand;
import cn.cloudxmc.clouddhm.command.sub.HelpSubCommand;
import cn.cloudxmc.clouddhm.command.sub.InfoSubCommand;
import cn.cloudxmc.clouddhm.command.sub.ListSubCommand;
import cn.cloudxmc.clouddhm.command.sub.LogsSubCommand;
import cn.cloudxmc.clouddhm.command.sub.ReloadSubCommand;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 主指令分发器；具体逻辑位于各子指令类。
 */
public final class CloudDHMCommand implements CommandExecutor {

    private final CloudDHMPlugin plugin;
    private final Map<String, SubCommand> subCommands = new LinkedHashMap<>();
    private final SubCommand helpCommand;

    public CloudDHMCommand(CloudDHMPlugin plugin) {
        this.plugin = plugin;
        this.helpCommand = new HelpSubCommand(plugin);
        register(new CreateSubCommand(plugin));
        register(new ListSubCommand(plugin));
        register(new InfoSubCommand(plugin));
        register(new LogsSubCommand(plugin));
        register(new DeleteSubCommand(plugin));
        register(new ReloadSubCommand(plugin));
        register(helpCommand);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("clouddhm.admin")) {
            plugin.messages().send(sender, "no-permission", Map.of());
            return true;
        }
        if (args.length == 0) {
            return helpCommand.execute(sender, new String[0]);
        }
        SubCommand sub = subCommands.get(args[0].toLowerCase(Locale.ROOT));
        if (sub == null) {
            return helpCommand.execute(sender, new String[0]);
        }
        return sub.execute(sender, Arrays.copyOfRange(args, 1, args.length));
    }

    private void register(SubCommand subCommand) {
        subCommands.put(subCommand.name().toLowerCase(Locale.ROOT), subCommand);
    }

    public SubCommand get(String name) {
        if (name == null) {
            return null;
        }
        return subCommands.get(name.toLowerCase(Locale.ROOT));
    }

    public Collection<SubCommand> all() {
        return subCommands.values();
    }
}
