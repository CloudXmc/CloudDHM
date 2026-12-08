package cn.cloudxmc.clouddhm.economy;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * PlayerPoints 适配：通过反射调用 PlayerPointsAPI#give(UUID, int)。
 */
public final class PlayerPointsProvider implements EconomyProvider {

    private static final String PLUGIN_NAME = "PlayerPoints";
    private static final String API_CLASS = "org.black_ixx.playerpoints.PlayerPointsAPI";

    private Method giveMethod;
    private Object api;
    private boolean available;

    @Override
    public String id() {
        return "playerpoints";
    }

    @Override
    public String displayName() {
        return "PlayerPoints 点券";
    }

    @Override
    public void detect() {
        available = false;
        api = null;
        giveMethod = null;

        Plugin plugin = Bukkit.getPluginManager().getPlugin(PLUGIN_NAME);
        if (plugin == null || !plugin.isEnabled()) {
            return;
        }
        try {
            Object apiObject = plugin.getClass().getMethod("getAPI").invoke(plugin);
            if (apiObject == null) {
                return;
            }
            Method method;
            try {
                Class<?> apiClass = Class.forName(API_CLASS);
                method = apiClass.getMethod("give", UUID.class, int.class);
            } catch (ClassNotFoundException ignored) {
                method = apiObject.getClass().getMethod("give", UUID.class, int.class);
            }
            api = apiObject;
            giveMethod = method;
            available = true;
        } catch (Throwable throwable) {
            Bukkit.getLogger().warning("[CloudDHM] 连接 PlayerPoints 失败：" + throwable.getMessage());
        }
    }

    @Override
    public boolean available() {
        return available;
    }

    @Override
    public boolean give(UUID uniqueId, String playerName, double amount) throws Exception {
        if (!available) {
            return false;
        }
        int points = (int) Math.round(amount);
        if (points <= 0) {
            return false;
        }
        Object result = giveMethod.invoke(api, uniqueId, points);
        return !(result instanceof Boolean) || (Boolean) result;
    }
}
