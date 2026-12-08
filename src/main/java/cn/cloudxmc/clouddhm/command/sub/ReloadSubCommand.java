package cn.cloudxmc.clouddhm.command.sub;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.command.SubCommand;
import cn.cloudxmc.clouddhm.util.SchedulerUtil;
import org.bukkit.command.CommandSender;

import java.util.Map;

/**
 * reload 子指令：重载配置、消息、经济适配与兑换码数据。
 * 文件读取放到异步线程，避免占用 Region 线程。
 */
public final class ReloadSubCommand implements SubCommand {

    private final CloudDHMPlugin plugin;

    public ReloadSubCommand(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "reload";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        SchedulerUtil.runAsync(plugin, () -> {
            try {
                plugin.reloadAll();
                plugin.messages().send(sender, "reload-success", Map.of());
            } catch (Throwable throwable) {
                plugin.messages().send(sender, "reload-failed", Map.of(
                        "reason", throwable.getMessage() == null
                                ? throwable.getClass().getSimpleName()
                                : throwable.getMessage()
                ));
            }
        });
        return true;
    }
}
