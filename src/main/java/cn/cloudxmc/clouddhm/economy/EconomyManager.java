package cn.cloudxmc.clouddhm.economy;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 经济适配管理器：统一注册、检测与查找各经济实现。
 */
public final class EconomyManager {

    private final CloudDHMPlugin plugin;
    private final Map<String, EconomyProvider> providers = new ConcurrentHashMap<>();

    public EconomyManager(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * 重新检测所有经济插件；缺失时输出中文提示。
     */
    public void detect() {
        providers.clear();
        register(new PlayerPointsProvider());
        register(new XConomyProvider());

        for (EconomyProvider provider : providers.values()) {
            if (provider.available()) {
                plugin.getLogger().info("已连接经济插件：" + provider.displayName());
            } else {
                plugin.getLogger().info("未检测到经济插件：" + provider.displayName() + "（相关功能暂不可用）");
            }
        }
    }

    private void register(EconomyProvider provider) {
        provider.detect();
        providers.put(provider.id(), provider);
    }

    /**
     * 按标识查找；未知标识返回 null。
     */
    public EconomyProvider get(String id) {
        if (id == null) {
            return null;
        }
        return providers.get(id.toLowerCase(Locale.ROOT));
    }

    /**
     * 所有已注册标识，用于指令补全。
     */
    public Collection<String> ids() {
        return new ArrayList<>(providers.keySet());
    }

    /**
     * 当前可用的经济标识列表。
     */
    public List<String> availableIds() {
        List<String> result = new ArrayList<>();
        for (EconomyProvider provider : providers.values()) {
            if (provider.available()) {
                result.add(provider.id());
            }
        }
        return result;
    }

    public boolean anyAvailable() {
        return providers.values().stream().anyMatch(EconomyProvider::available);
    }
}
