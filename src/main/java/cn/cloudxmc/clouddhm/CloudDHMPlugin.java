package cn.cloudxmc.clouddhm;

import cn.cloudxmc.clouddhm.command.CloudDHMCommand;
import cn.cloudxmc.clouddhm.command.CloudDHMTabCompleter;
import cn.cloudxmc.clouddhm.config.ConfigManager;
import cn.cloudxmc.clouddhm.config.MessageManager;
import cn.cloudxmc.clouddhm.economy.EconomyManager;
import cn.cloudxmc.clouddhm.listener.ChatRedeemListener;
import cn.cloudxmc.clouddhm.manager.CooldownManager;
import cn.cloudxmc.clouddhm.manager.RedeemLogDao;
import cn.cloudxmc.clouddhm.manager.RedeemManager;
import cn.cloudxmc.clouddhm.util.SchedulerUtil;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

/**
 * CloudDHM 主类：只负责装配各层组件与生命周期管理。
 */
public final class CloudDHMPlugin extends JavaPlugin {

    private static CloudDHMPlugin instance;

    private ConfigManager configManager;
    private MessageManager messageManager;
    private EconomyManager economyManager;
    private RedeemManager redeemManager;
    private RedeemLogDao redeemLogDao;
    private CooldownManager cooldownManager;

    private volatile long lastAutoSave = System.currentTimeMillis();

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        configManager = new ConfigManager(this);
        configManager.reload();

        messageManager = new MessageManager(this);
        messageManager.load();

        economyManager = new EconomyManager(this);
        economyManager.detect();

        redeemManager = new RedeemManager(this);
        redeemManager.load();

        redeemLogDao = new RedeemLogDao(this, new File(getDataFolder(), configManager.settings().databaseFile()));
        redeemLogDao.init();
        redeemManager.migrateFromLogs(redeemLogDao);

        cooldownManager = new CooldownManager();

        registerCommand();
        getServer().getPluginManager().registerEvents(new ChatRedeemListener(this), this);

        // 每 60 秒检查一次，按配置的间隔异步保存并清理过期冷却记录。
        SchedulerUtil.runAsyncTimerSeconds(this, this::autoSaveTick, 60L, 60L);

        getLogger().info("CloudDHM 已启用，当前可用经济："
                + (economyManager.availableIds().isEmpty() ? "无" : String.join(", ", economyManager.availableIds())));
    }

    @Override
    public void onDisable() {
        if (redeemManager != null) {
            redeemManager.saveNow();
        }
        if (redeemLogDao != null) {
            redeemLogDao.close();
        }
    }

    /**
     * 重载配置、消息、经济适配、兑换码数据与日志数据库。
     */
    public void reloadAll() {
        configManager.reload();
        messageManager.reload();
        economyManager.detect();
        redeemManager.load();

        if (redeemLogDao != null) {
            redeemLogDao.close();
        }
        redeemLogDao = new RedeemLogDao(this, new File(getDataFolder(), configManager.settings().databaseFile()));
        redeemLogDao.init();
        redeemManager.migrateFromLogs(redeemLogDao);
        lastAutoSave = System.currentTimeMillis();
    }

    private void autoSaveTick() {
        long interval = configManager.settings().autoSaveSeconds() * 1000L;
        long now = System.currentTimeMillis();
        if (now - lastAutoSave >= interval) {
            lastAutoSave = now;
            redeemManager.saveNow();
        }
        cooldownManager.cleanup();
    }

    private void registerCommand() {
        PluginCommand command = getCommand("clouddhm");
        if (command == null) {
            getLogger().severe("未找到 clouddhm 指令定义，请检查 plugin.yml。");
            return;
        }
        CloudDHMCommand executor = new CloudDHMCommand(this);
        command.setExecutor(executor);
        command.setTabCompleter(new CloudDHMTabCompleter(executor));
    }

    public static CloudDHMPlugin getInstance() {
        return instance;
    }

    public ConfigManager config() {
        return configManager;
    }

    public MessageManager messages() {
        return messageManager;
    }

    public EconomyManager economy() {
        return economyManager;
    }

    public RedeemManager redeem() {
        return redeemManager;
    }

    public RedeemLogDao redeemLogs() {
        return redeemLogDao;
    }

    public CooldownManager cooldowns() {
        return cooldownManager;
    }
}
