package cn.cloudxmc.clouddhm.manager;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.model.ClaimResult;
import cn.cloudxmc.clouddhm.model.RedeemCode;
import cn.cloudxmc.clouddhm.model.RedeemLog;
import cn.cloudxmc.clouddhm.util.SchedulerUtil;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 兑换码业务管理器。
 * 兑换码以 codes.yml 存放，内存表使用 ConcurrentHashMap，支持并发读写。
 */
public final class RedeemManager {

    private final CloudDHMPlugin plugin;
    private final Map<String, RedeemCode> codes = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final ReentrantLock saveLock = new ReentrantLock();
    private volatile boolean loaded;
    private File dataFile;

    public RedeemManager(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * 从 codes.yml 加载兑换码；仅在启动与重载时执行。
     */
    public synchronized void load() {
        saveLock.lock();
        try {
            String fileName = plugin.config().settings().storageFile();
            dataFile = new File(plugin.getDataFolder(), fileName);
            if (dataFile.getParentFile() != null && !dataFile.getParentFile().exists() && !dataFile.getParentFile().mkdirs()) {
                plugin.getLogger().warning("无法创建数据目录：" + dataFile.getParentFile().getAbsolutePath());
            }

            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(dataFile);
            Map<String, RedeemCode> loadedCodes = new ConcurrentHashMap<>();
            ConfigurationSection root = yaml.getConfigurationSection("codes");
            if (root != null) {
                for (String key : root.getKeys(false)) {
                    ConfigurationSection section = root.getConfigurationSection(key);
                    if (section == null) {
                        continue;
                    }
                    String normalizedKey = normalize(key);
                    int maxUses = Math.max(0, section.getInt("max-uses", 1));
                    int usedCount = section.getInt("used-count", section.getBoolean("used", false) ? 1 : 0);
                    Set<String> usedPlayers = new LinkedHashSet<>();
                    for (String uuid : section.getStringList("used-players")) {
                        if (uuid != null && !uuid.isBlank()) {
                            usedPlayers.add(uuid.trim());
                        }
                    }
                    Set<String> usedNames = new LinkedHashSet<>();
                    for (String name : section.getStringList("used-names")) {
                        String normalizedName = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
                        if (!normalizedName.isEmpty()) {
                            usedNames.add(normalizedName);
                        }
                    }
                    String legacyName = section.getString("used-by", "");
                    if (legacyName != null && !legacyName.isBlank()) {
                        // 旧版只有 used-by 名称，没有 UUID；迁移成名称防护，避免同名重复领取。
                        usedNames.add(legacyName.trim().toLowerCase(Locale.ROOT));
                    }
                    Set<String> usedIps = new LinkedHashSet<>();
                    for (String ip : section.getStringList("used-ips")) {
                        if (ip != null && !ip.isBlank()) {
                            usedIps.add(ip.trim());
                        }
                    }
                    usedCount = Math.max(usedCount,
                            Math.max(usedPlayers.size(), Math.max(usedNames.size(), usedIps.size())));
                    if (maxUses > 0 && usedCount > maxUses) {
                        usedCount = maxUses;
                    }
                    loadedCodes.put(normalizedKey, new RedeemCode(
                            normalizedKey,
                            section.getString("economy", "playerpoints").toLowerCase(Locale.ROOT),
                            section.getDouble("amount", 0.0D),
                            section.getString("created-by", "unknown"),
                            section.getLong("created-at", 0L),
                            section.getLong("expires-at", 0L),
                            maxUses,
                            usedCount,
                            usedPlayers,
                            usedNames,
                            usedIps,
                            section.getString("used-by", ""),
                            section.getLong("used-at", 0L)
                    ));
                }
            }
            codes.clear();
            codes.putAll(loadedCodes);
            loaded = true;
            plugin.getLogger().info("已加载 " + codes.size() + " 个兑换码。");
        } finally {
            saveLock.unlock();
        }
    }

    /**
     * 同步保存，供关服与自动保存任务调用；文件 IO 不发生在 Region 线程。
     */
    public void saveNow() {
        saveLock.lock();
        try {
            if (dataFile == null) {
                return;
            }
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.options().setHeader(List.of(
                    "CloudDHM 兑换码数据",
                    "请勿手动修改格式；max-uses 为 0 表示不限人数",
                    "used-count 为已领取人数，used-players 为已领取玩家 UUID"
            ));
            for (RedeemCode code : codes.values()) {
                String path = "codes." + code.code();
                yaml.set(path + ".economy", code.economy());
                yaml.set(path + ".amount", code.amount());
                yaml.set(path + ".created-by", code.createdBy());
                yaml.set(path + ".created-at", code.createdAt());
                yaml.set(path + ".expires-at", code.expiresAt());
                yaml.set(path + ".max-uses", code.maxUses());
                yaml.set(path + ".used-count", code.usedCount());
                yaml.set(path + ".used-players", List.copyOf(code.usedPlayers()));
                yaml.set(path + ".used-names", List.copyOf(code.usedNames()));
                yaml.set(path + ".used-ips", List.copyOf(code.usedIps()));
                yaml.set(path + ".used", code.exhausted());
                yaml.set(path + ".used-by", code.lastUsedBy());
                yaml.set(path + ".used-at", code.lastUsedAt());
            }
            yaml.save(dataFile);
        } catch (IOException exception) {
            plugin.getLogger().severe("保存兑换码数据失败：" + exception.getMessage());
        } finally {
            saveLock.unlock();
        }
    }

    /**
     * 异步保存，避免阻塞调用线程。
     */
    public void saveAsync() {
        SchedulerUtil.runAsync(plugin, this::saveNow);
    }

    /**
     * 创建指定数量的随机兑换码；maxUses 为 0 表示不限人数。
     */
    public List<RedeemCode> create(String economy, double amount, int count, String creator,
                                   long expiresAt, int maxUses) {
        List<RedeemCode> result = new ArrayList<>(count);
        long now = System.currentTimeMillis();
        int uses = Math.max(0, maxUses);
        for (int index = 0; index < count; index++) {
            String code = generateUniqueCode();
            RedeemCode redeemCode = new RedeemCode(code, economy, amount, creator, now, expiresAt,
                    uses, 0, Set.of(), Set.of(), Set.of(), "", 0L);
            codes.put(code, redeemCode);
            result.add(redeemCode);
        }
        saveAsync();
        return result;
    }

    /**
     * 创建自定义兑换码；已存在返回 null。maxUses 为 0 表示不限人数。
     */
    public RedeemCode createCustom(String economy, double amount, String code, String creator,
                                   long expiresAt, int maxUses) {
        String normalized = normalize(code.trim());
        if (normalized.isEmpty()) {
            return null;
        }
        RedeemCode redeemCode = new RedeemCode(normalized, economy, amount, creator,
                System.currentTimeMillis(), expiresAt, Math.max(0, maxUses), 0,
                Set.of(), Set.of(), Set.of(), "", 0L);
        if (codes.putIfAbsent(normalized, redeemCode) != null) {
            return null;
        }
        saveAsync();
        return redeemCode;
    }

    /**
     * 判断自定义兑换码是否已存在。
     */
    public boolean exists(String code) {
        return codes.containsKey(normalize(code));
    }

    /**
     * 原子领取：校验过期、同一玩家重复领取与剩余人数，并立即占用一次。
     * 返回 SUCCESS 时调用方负责发放奖励；发放失败必须调用 rollback 回滚。
     */
    public ClaimResult claim(String code, UUID playerId, String playerName, String ip) {
        String normalized = normalize(code);
        long now = System.currentTimeMillis();
        AtomicReference<ClaimResult> result = new AtomicReference<>(
                new ClaimResult(ClaimResult.Status.NOT_FOUND, null));
        codes.compute(normalized, (key, current) -> {
            if (current == null) {
                return null;
            }
            if (current.expired()) {
                result.set(new ClaimResult(ClaimResult.Status.EXPIRED, current));
                return current;
            }
            if (current.usedBy(playerId) || current.usedByName(playerName)) {
                result.set(new ClaimResult(ClaimResult.Status.ALREADY_USED, current));
                return current;
            }
            if (current.usedByIp(ip)) {
                result.set(new ClaimResult(ClaimResult.Status.IP_USED, current));
                return current;
            }
            if (current.exhausted()) {
                result.set(new ClaimResult(ClaimResult.Status.EXHAUSTED, current));
                return current;
            }
            RedeemCode updated = current.withUse(playerName, playerId, ip, now);
            result.set(new ClaimResult(ClaimResult.Status.SUCCESS, updated));
            return updated;
        });
        ClaimResult outcome = result.get();
        if (outcome.success()) {
            saveAsync();
        }
        return outcome;
    }

    /**
     * 发放失败时回滚本次领取；不会影响其他玩家已占用的次数。
     */
    public void rollback(RedeemCode code, UUID playerId, String playerName, String ip) {
        if (code == null || playerId == null) {
            return;
        }
        codes.computeIfPresent(code.code(), (key, current) -> current.withoutUse(playerId, playerName, ip));
        saveAsync();
    }

    /**
     * 发放成功后收尾；配置为不保留已用完兑换码时将其移除。
     */
    public void finish(RedeemCode code) {
        if (code == null) {
            return;
        }
        if (!plugin.config().settings().keepUsedCodes() && code.exhausted()) {
            codes.remove(code.code(), code);
            saveAsync();
        }
    }

    /**
     * 查询兑换码（包含已使用）。
     */
    public RedeemCode find(String code) {
        return codes.get(normalize(code));
    }

    /**
     * 删除兑换码。
     */
    public boolean delete(String code) {
        boolean removed = codes.remove(normalize(code)) != null;
        if (removed) {
            saveAsync();
        }
        return removed;
    }

    /**
     * 按状态筛选并排序。
     */
    public List<RedeemCode> list(String filter) {
        String normalized = filter == null ? "all" : filter.toLowerCase(Locale.ROOT);
        return codes.values().stream()
                .filter(code -> switch (normalized) {
                    case "used" -> code.exhausted();
                    case "unused" -> !code.exhausted();
                    case "expired" -> !code.exhausted() && code.expired();
                    default -> true;
                })
                .sorted(Comparator.comparingLong(RedeemCode::createdAt).reversed())
                .toList();
    }

    public int size() {
        return codes.size();
    }

    /**
     * 用领取日志补全旧版兑换码缺失的 UUID、玩家名与 IP 防护。
     * 旧版 codes.yml 只有 used-by，没有这些字段；日志存在时可自动迁移。
     */
    public void migrateFromLogs(RedeemLogDao dao) {
        if (dao == null || !dao.available()) {
            return;
        }
        boolean changed = false;
        for (String key : List.copyOf(codes.keySet())) {
            RedeemCode snapshot = codes.get(key);
            if (snapshot == null || !needsMigration(snapshot)) {
                continue;
            }
            List<RedeemLog> logs = dao.findByCode(key);
            if (logs.isEmpty()) {
                continue;
            }
            boolean[] updated = {false};
            codes.computeIfPresent(key, (currentKey, current) -> {
                if (!needsMigration(current)) {
                    return current;
                }
                Set<String> players = new LinkedHashSet<>(current.usedPlayers());
                Set<String> names = new LinkedHashSet<>(current.usedNames());
                Set<String> ips = new LinkedHashSet<>(current.usedIps());
                String lastBy = current.lastUsedBy();
                long lastAt = current.lastUsedAt();
                for (RedeemLog log : logs) {
                    if (log.playerUuid() != null) {
                        players.add(log.playerUuid().toString());
                    }
                    if (log.playerName() != null && !log.playerName().isBlank()) {
                        names.add(log.playerName().trim().toLowerCase(Locale.ROOT));
                    }
                    if (log.ip() != null && !log.ip().isBlank()) {
                        ips.add(log.ip().trim());
                    }
                    if (lastBy == null || lastBy.isBlank()) {
                        lastBy = log.playerName();
                        lastAt = log.redeemedAt();
                    }
                }
                int usedCount = Math.max(current.usedCount(),
                        Math.max(players.size(), Math.max(names.size(), ips.size())));
                if (current.maxUses() > 0 && usedCount > current.maxUses()) {
                    usedCount = current.maxUses();
                }
                updated[0] = true;
                return new RedeemCode(current.code(), current.economy(), current.amount(),
                        current.createdBy(), current.createdAt(), current.expiresAt(), current.maxUses(),
                        usedCount, players, names, ips, lastBy, lastAt);
            });
            changed |= updated[0];
        }
        if (changed) {
            saveAsync();
        }
    }

    private boolean needsMigration(RedeemCode code) {
        return code.usedCount() > 0
                && (code.usedPlayers().size() < code.usedCount()
                || code.usedNames().size() < code.usedCount()
                || code.usedIps().size() < code.usedCount());
    }

    public boolean isLoaded() {
        return loaded;
    }

    /**
     * 自定义码统一大写，玩家输入不区分大小写。
     */
    private String normalize(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * 生成不与现有数据冲突的随机数字码；首位非 0，便于玩家输入。
     */
    private String generateUniqueCode() {
        int length = Math.max(4, Math.min(10, plugin.config().settings().codeLength()));
        for (int attempt = 0; attempt < 1000; attempt++) {
            StringBuilder builder = new StringBuilder(length);
            builder.append(1 + random.nextInt(9));
            for (int index = 1; index < length; index++) {
                builder.append(random.nextInt(10));
            }
            String code = builder.toString();
            if (!codes.containsKey(code)) {
                return code;
            }
        }
        throw new IllegalStateException("无法生成唯一兑换码，请检查配置的位数是否过小。");
    }
}
