package cn.cloudxmc.clouddhm.config;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 主配置读取与重载，统一封装取值与范围校验。
 */
public final class ConfigManager {

    private final CloudDHMPlugin plugin;
    private volatile Settings settings;

    public ConfigManager(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * 重载 config.yml 并生成不可变配置快照。
     */
    public void reload() {
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();

        List<String> triggers = new ArrayList<>();
        for (String raw : config.getStringList("redeem.triggers")) {
            if (raw != null && !raw.isBlank()) {
                triggers.add(raw.trim());
            }
        }
        if (triggers.isEmpty()) {
            triggers.add("兑换");
            triggers.add("cdk");
        }

        String defaultExpire = config.getString("redeem.default-expire", "7d");
        if (defaultExpire == null || defaultExpire.isBlank()) {
            defaultExpire = "7d";
        }
        int defaultMaxUses = clamp(config.getInt("redeem.default-max-uses", 1), 0, 100000);
        int codeLength = clamp(config.getInt("redeem.code-length", 6), 4, 10);
        int inputTimeout = clamp(config.getInt("redeem.input-timeout-seconds", 60), 10, 600);
        long cooldown = clamp(config.getLong("redeem.cooldown-millis", 3000L), 0L, 60000L);
        int maxFailed = clamp(config.getInt("redeem.max-failed-attempts", 5), 1, 100);
        int lockSeconds = clamp(config.getInt("redeem.lock-seconds", 60), 10, 3600);

        String storageFile = config.getString("storage.file", "codes.yml");
        if (storageFile == null || storageFile.isBlank()) {
            storageFile = "codes.yml";
        }
        if (!storageFile.endsWith(".yml")) {
            storageFile = storageFile + ".yml";
        }
        int autoSave = clamp(config.getInt("storage.auto-save-seconds", 60), 10, 3600);

        String databaseFile = config.getString("storage.database-file", "logs.db");
        if (databaseFile == null || databaseFile.isBlank()) {
            databaseFile = "logs.db";
        }

        String defaultEconomy = config.getString("economy.default-type", "playerpoints");
        if (defaultEconomy == null || defaultEconomy.isBlank()) {
            defaultEconomy = "playerpoints";
        }
        defaultEconomy = defaultEconomy.trim().toLowerCase(Locale.ROOT);

        settings = new Settings(
                List.copyOf(triggers),
                config.getBoolean("redeem.allow-direct-code", true),
                defaultExpire.trim(),
                defaultMaxUses,
                codeLength,
                inputTimeout,
                cooldown,
                maxFailed,
                lockSeconds,
                config.getBoolean("redeem.broadcast-success", true),
                config.getBoolean("redeem.broadcast-prompt", false),
                storageFile,
                config.getBoolean("storage.keep-used-codes", true),
                autoSave,
                databaseFile,
                defaultEconomy,
                config.getBoolean("economy.fail-closed", true)
        );
    }

    public Settings settings() {
        return settings;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * 配置快照；重载时整体替换，避免运行中读到半截配置。
     */
    public record Settings(
            List<String> triggers,
            boolean allowDirectCode,
            String defaultExpire,
            int defaultMaxUses,
            int codeLength,
            int inputTimeoutSeconds,
            long cooldownMillis,
            int maxFailedAttempts,
            int lockSeconds,
            boolean broadcastSuccess,
            boolean broadcastPrompt,
            String storageFile,
            boolean keepUsedCodes,
            int autoSaveSeconds,
            String databaseFile,
            String defaultEconomy,
            boolean failClosed
    ) {
    }
}
