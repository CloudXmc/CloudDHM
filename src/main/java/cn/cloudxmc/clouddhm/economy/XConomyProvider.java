package cn.cloudxmc.clouddhm.economy;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * XConomy 适配：通过反射调用 XConomyAPI#changePlayerBalance 系列方法。
 */
public final class XConomyProvider implements EconomyProvider {

    private static final String PLUGIN_NAME = "XConomy";
    private static final String API_CLASS = "me.yic.xconomy.api.XConomyAPI";

    private Object api;
    private Method changeMethod;
    private boolean available;

    @Override
    public String id() {
        return "xconomy";
    }

    @Override
    public String displayName() {
        return "XConomy 金币";
    }

    @Override
    public void detect() {
        available = false;
        api = null;
        changeMethod = null;

        Plugin plugin = Bukkit.getPluginManager().getPlugin(PLUGIN_NAME);
        if (plugin == null || !plugin.isEnabled()) {
            return;
        }
        try {
            Object apiObject = null;
            try {
                apiObject = plugin.getClass().getMethod("getAPI").invoke(plugin);
            } catch (NoSuchMethodException ignored) {
                // 部分版本不提供 getAPI，改用服务注册表
            }
            if (apiObject == null) {
                apiObject = lookupService();
            }
            if (apiObject == null) {
                return;
            }
            Method method = findChangeMethod(apiObject.getClass());
            if (method == null) {
                return;
            }
            api = apiObject;
            changeMethod = method;
            available = true;
        } catch (Throwable throwable) {
            Bukkit.getLogger().warning("[CloudDHM] 连接 XConomy 失败：" + throwable.getMessage());
        }
    }

    @Override
    public boolean available() {
        return available;
    }

    @Override
    public boolean give(UUID uniqueId, String playerName, double amount) throws Exception {
        if (!available || amount <= 0) {
            return false;
        }
        Object[] arguments = buildArguments(changeMethod.getParameterTypes(), uniqueId, playerName, amount);
        if (arguments == null) {
            return false;
        }
        Object result = changeMethod.invoke(api, arguments);
        return !(result instanceof Boolean) || (Boolean) result;
    }

    /**
     * 兼容不同版本的服务注册。
     */
    private Object lookupService() {
        try {
            Class<?> apiClass = Class.forName(API_CLASS);
            RegisteredServiceProvider<?> registration = Bukkit.getServicesManager().getRegistration(apiClass);
            if (registration != null) {
                return registration.getProvider();
            }
        } catch (ClassNotFoundException ignored) {
            // 未安装对应 API 类
        }
        return null;
    }

    /**
     * 优先选择 (UUID, String, BigDecimal, Boolean) 四参方法。
     */
    private Method findChangeMethod(Class<?> type) {
        Method fallback = null;
        for (Method method : type.getMethods()) {
            if (!method.getName().equals("changePlayerBalance")) {
                continue;
            }
            Class<?>[] types = method.getParameterTypes();
            if (types.length == 4
                    && types[0] == UUID.class
                    && types[1] == String.class
                    && types[2] == BigDecimal.class
                    && isBoolean(types[3])) {
                return method;
            }
            if (fallback == null) {
                fallback = method;
            }
        }
        return fallback;
    }

    /**
     * 按参数类型构造实参；遇到无法识别的类型返回 null。
     */
    private Object[] buildArguments(Class<?>[] types, UUID uniqueId, String playerName, double amount) {
        Object[] arguments = new Object[types.length];
        for (int index = 0; index < types.length; index++) {
            Class<?> type = types[index];
            if (type == UUID.class) {
                arguments[index] = uniqueId;
            } else if (type == String.class) {
                arguments[index] = playerName;
            } else if (type == BigDecimal.class) {
                arguments[index] = BigDecimal.valueOf(amount);
            } else if (type == double.class || type == Double.class) {
                arguments[index] = amount;
            } else if (type == float.class || type == Float.class) {
                arguments[index] = (float) amount;
            } else if (type == long.class || type == Long.class) {
                arguments[index] = Math.round(amount);
            } else if (type == int.class || type == Integer.class) {
                arguments[index] = (int) Math.round(amount);
            } else if (isBoolean(type)) {
                arguments[index] = Boolean.TRUE;
            } else {
                return null;
            }
        }
        return arguments;
    }

    private boolean isBoolean(Class<?> type) {
        return type == boolean.class || type == Boolean.class;
    }
}
