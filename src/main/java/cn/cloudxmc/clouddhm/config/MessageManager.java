package cn.cloudxmc.clouddhm.config;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.util.SchedulerUtil;
import cn.cloudxmc.clouddhm.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 消息读取与发送，统一走 MiniMessage，禁止业务代码硬编码文本。
 */
public final class MessageManager {

    private static final String PREFIX_TAG = "<prefix>";

    private final CloudDHMPlugin plugin;
    private FileConfiguration messages;
    private String prefix = "";

    public MessageManager(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * 加载 messages.yml；文件不存在时释放内置默认文件。
     */
    public void load() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        YamlConfiguration userConfig = YamlConfiguration.loadConfiguration(file);
        // 升级插件时把内置新消息作为默认值合并，不覆盖用户已修改的内容。
        try (InputStream stream = plugin.getResource("messages.yml")) {
            if (stream != null) {
                YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(stream, StandardCharsets.UTF_8));
                userConfig.setDefaults(defaults);
                mergeHelpList(userConfig, defaults);
            }
        } catch (IOException exception) {
            plugin.getLogger().warning("读取内置消息默认值失败：" + exception.getMessage());
        }
        messages = userConfig;
        prefix = messages.getString("prefix", "");
    }

    /**
     * 旧版 messages.yml 的 help 列表不会自动补全新增行，这里按内容去重后合并。
     */
    private void mergeHelpList(YamlConfiguration userConfig, YamlConfiguration defaults) {
        List<String> userHelp = new ArrayList<>(userConfig.getStringList("help"));
        List<String> defaultHelp = defaults.getStringList("help");
        if (defaultHelp.isEmpty()) {
            return;
        }
        // 1.2.0 起 create 支持有效期、list 支持 expired；去掉旧版同类帮助行，避免升级后重复。
        boolean changed = userHelp.removeIf(this::isOutdatedHelpLine);
        for (String line : defaultHelp) {
            if (!userHelp.contains(line)) {
                userHelp.add(line);
                changed = true;
            }
        }
        if (changed) {
            userConfig.set("help", userHelp);
        }
    }

    private boolean isOutdatedHelpLine(String line) {
        if (line.contains("/clouddhm create")) {
            return !line.contains("[使用人数]");
        }
        if (line.contains("/clouddhm list")) {
            return !line.contains("expired");
        }
        return false;
    }

    /**
     * 重载消息文件。
     */
    public void reload() {
        load();
    }

    /**
     * 读取单条消息并解析为组件。
     */
    public Component get(String key, Map<String, String> placeholders) {
        String raw = messages.getString(key);
        if (raw == null) {
            raw = "<red>缺少消息节点: " + key + "</red>";
        }
        return TextUtil.parse(apply(raw, placeholders));
    }

    /**
     * 读取消息列表并解析为组件列表。
     */
    public List<Component> getList(String key, Map<String, String> placeholders) {
        List<String> rawList = messages.getStringList(key);
        if (rawList.isEmpty()) {
            return Collections.singletonList(get(key, placeholders));
        }
        List<Component> result = new ArrayList<>(rawList.size());
        for (String raw : rawList) {
            result.add(TextUtil.parse(apply(raw, placeholders)));
        }
        return result;
    }

    /**
     * 向指令发送者发送消息；玩家会在其所属 Region 线程收到。
     */
    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        Component component = get(key, placeholders);
        sendComponent(sender, component);
    }

    /**
     * 发送已解析的组件。
     */
    public void sendComponent(CommandSender sender, Component component) {
        if (sender instanceof Player player) {
            SchedulerUtil.runAtEntity(plugin, player, () -> player.sendMessage(component));
        } else {
            sender.sendMessage(component);
        }
    }

    /**
     * 向指令发送者发送多行消息。
     */
    public void sendList(CommandSender sender, String key, Map<String, String> placeholders) {
        for (Component component : getList(key, placeholders)) {
            sendComponent(sender, component);
        }
    }

    /**
     * 全服广播；逐个玩家回到各自 Region 线程发送。
     */
    public void broadcast(String key, Map<String, String> placeholders) {
        Component component = get(key, placeholders);
        SchedulerUtil.runGlobal(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                SchedulerUtil.runAtEntity(plugin, player, () -> player.sendMessage(component));
            }
        });
    }

    private String apply(String raw, Map<String, String> placeholders) {
        String text = raw;
        if (text.startsWith(PREFIX_TAG)) {
            text = prefix + text.substring(PREFIX_TAG.length());
        }
        if (placeholders != null) {
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                text = text.replace("{" + entry.getKey() + "}", entry.getValue());
            }
        }
        return text;
    }
}
