package cn.cloudxmc.clouddhm.manager;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.model.RedeemLog;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 领取日志 SQLite 数据访问层。
 * 兑换码本身保存在 codes.yml，本类只负责领取历史数据。
 */
public final class RedeemLogDao {

    private final CloudDHMPlugin plugin;
    private final File databaseFile;
    private final ReentrantLock lock = new ReentrantLock();
    private Connection connection;
    private boolean available;

    public RedeemLogDao(CloudDHMPlugin plugin, File databaseFile) {
        this.plugin = plugin;
        this.databaseFile = databaseFile;
    }

    /**
     * 初始化驱动与表结构；失败时只禁用日志功能，不影响兑换码本身。
     */
    public boolean init() {
        lock.lock();
        try {
            Class.forName("org.sqlite.JDBC");
            if (databaseFile.getParentFile() != null && !databaseFile.getParentFile().exists()) {
                databaseFile.getParentFile().mkdirs();
            }
            connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.getAbsolutePath());
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS redeem_logs (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            player_name TEXT NOT NULL,
                            player_uuid TEXT NOT NULL,
                            ip TEXT NOT NULL,
                            code TEXT NOT NULL,
                            economy TEXT NOT NULL,
                            amount REAL NOT NULL,
                            redeemed_at INTEGER NOT NULL
                        )
                        """);
                statement.executeUpdate("CREATE INDEX IF NOT EXISTS idx_redeem_ip ON redeem_logs(ip)");
                statement.executeUpdate("CREATE INDEX IF NOT EXISTS idx_redeem_player ON redeem_logs(player_name)");
            }
            available = true;
            return true;
        } catch (Throwable throwable) {
            available = false;
            plugin.getLogger().severe("领取日志数据库初始化失败：" + throwable.getMessage());
            plugin.getLogger().severe("兑换码功能仍可使用，但日志查询暂不可用。");
            return false;
        } finally {
            lock.unlock();
        }
    }

    public boolean available() {
        return available;
    }

    /**
     * 写入一条领取日志。
     */
    public boolean insert(RedeemLog log) {
        if (!available) {
            return false;
        }
        lock.lock();
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO redeem_logs
                (player_name, player_uuid, ip, code, economy, amount, redeemed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setString(1, log.playerName());
            statement.setString(2, log.playerUuid().toString());
            statement.setString(3, log.ip());
            statement.setString(4, log.code());
            statement.setString(5, log.economy());
            statement.setDouble(6, log.amount());
            statement.setLong(7, log.redeemedAt());
            statement.executeUpdate();
            return true;
        } catch (SQLException exception) {
            plugin.getLogger().warning("写入领取日志失败：" + exception.getMessage());
            return false;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 分页查询；player 与 ip 只能二选一，null 表示查询全部。
     */
    public Page query(String playerName, String ip, int page, int pageSize) {
        if (!available) {
            return new Page(0, List.of());
        }
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(50, pageSize));
        String where = "";
        List<Object> parameters = new ArrayList<>();
        if (playerName != null && !playerName.isBlank()) {
            where = " WHERE player_name = ? COLLATE NOCASE";
            parameters.add(playerName);
        } else if (ip != null && !ip.isBlank()) {
            where = " WHERE ip = ?";
            parameters.add(ip);
        }

        lock.lock();
        try {
            int total = count(where, parameters);
            List<RedeemLog> entries = new ArrayList<>(safeSize);
            String sql = "SELECT * FROM redeem_logs" + where + " ORDER BY id DESC LIMIT ? OFFSET ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                int index = 1;
                for (Object parameter : parameters) {
                    statement.setObject(index++, parameter);
                }
                statement.setInt(index++, safeSize);
                statement.setInt(index, (safePage - 1) * safeSize);
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        entries.add(new RedeemLog(
                                result.getLong("id"),
                                result.getString("player_name"),
                                parseUuid(result.getString("player_uuid")),
                                result.getString("ip"),
                                result.getString("code"),
                                result.getString("economy"),
                                result.getDouble("amount"),
                                result.getLong("redeemed_at")
                        ));
                    }
                }
            }
            return new Page(total, entries);
        } catch (SQLException exception) {
            plugin.getLogger().warning("查询领取日志失败：" + exception.getMessage());
            return new Page(0, List.of());
        } finally {
            lock.unlock();
        }
    }

    /**
     * 查询某个兑换码的历史领取记录；用于把旧版 used-by 补全为 UUID/IP 防护。
     */
    public List<RedeemLog> findByCode(String code) {
        if (!available || code == null || code.isBlank()) {
            return List.of();
        }
        lock.lock();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT * FROM redeem_logs WHERE code = ? ORDER BY id ASC")) {
            statement.setString(1, code);
            List<RedeemLog> entries = new ArrayList<>();
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    entries.add(new RedeemLog(
                            result.getLong("id"),
                            result.getString("player_name"),
                            parseUuid(result.getString("player_uuid")),
                            result.getString("ip"),
                            result.getString("code"),
                            result.getString("economy"),
                            result.getDouble("amount"),
                            result.getLong("redeemed_at")
                    ));
                }
            }
            return entries;
        } catch (SQLException exception) {
            plugin.getLogger().warning("查询兑换码领取记录失败：" + exception.getMessage());
            return List.of();
        } finally {
            lock.unlock();
        }
    }

    /**
     * 关闭数据库连接。
     */
    public void close() {
        lock.lock();
        try {
            if (connection != null) {
                connection.close();
                connection = null;
            }
        } catch (SQLException exception) {
            plugin.getLogger().warning("关闭领取日志数据库失败：" + exception.getMessage());
        } finally {
            available = false;
            lock.unlock();
        }
    }

    private UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private int count(String where, List<Object> parameters) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM redeem_logs" + where)) {
            int index = 1;
            for (Object parameter : parameters) {
                statement.setObject(index++, parameter);
            }
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt(1) : 0;
            }
        }
    }

    /**
     * 分页结果。
     */
    public record Page(int total, List<RedeemLog> entries) {
    }
}

