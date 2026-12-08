package cn.cloudxmc.clouddhm.util;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.TimeUnit;

/**
 * Folia 调度统一入口。
 * 业务代码不得直接调用 legacy BukkitScheduler，统一经过本类路由。
 */
public final class SchedulerUtil {

    private static Boolean folia;

    private SchedulerUtil() {
    }

    /**
     * 一次性检测当前服务端是否为 Folia，并缓存结果。
     * 禁止在业务代码里反复反射判断。
     */
    public static boolean isFolia() {
        if (folia != null) {
            return folia;
        }
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            folia = Boolean.TRUE;
        } catch (ClassNotFoundException ignored) {
            folia = Boolean.FALSE;
        }
        return folia;
    }

    /**
     * 在实体所属 Region 执行任务；Folia 下至少延迟 1 tick。
     */
    public static void runAtEntity(Plugin plugin, Entity entity, Runnable task) {
        if (entity == null || !entity.isValid()) {
            return;
        }
        if (isFolia()) {
            entity.getScheduler().run(plugin, ignored -> task.run(), null);
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    /**
     * 在指定坐标所属 Region 执行任务；Folia 下至少延迟 1 tick。
     */
    public static void runAtRegion(Plugin plugin, Location location, Runnable task) {
        if (location == null || location.getWorld() == null) {
            return;
        }
        if (isFolia()) {
            Bukkit.getRegionScheduler().run(plugin, location, ignored -> task.run());
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    /**
     * 在全局线程执行任务。
     */
    public static void runGlobal(Plugin plugin, Runnable task) {
        if (isFolia()) {
            Bukkit.getGlobalRegionScheduler().run(plugin, ignored -> task.run());
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    /**
     * 在异步线程执行任务；禁止在此访问 live 实体状态。
     */
    public static void runAsync(Plugin plugin, Runnable task) {
        if (isFolia()) {
            Bukkit.getAsyncScheduler().runNow(plugin, ignored -> task.run());
        } else {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
        }
    }

    /**
     * 以固定周期异步执行任务，用于自动保存等后台工作。
     */
    public static void runAsyncTimerSeconds(Plugin plugin, Runnable task, long delaySeconds, long periodSeconds) {
        long period = Math.max(1L, periodSeconds);
        if (isFolia()) {
            Bukkit.getAsyncScheduler().runAtFixedRate(plugin, ignored -> task.run(),
                    Math.max(0L, delaySeconds), period, TimeUnit.SECONDS);
        } else {
            Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, task,
                    Math.max(0L, delaySeconds) * 20L, period * 20L);
        }
    }

    /**
     * 统一传送入口；Folia 下必须使用 teleportAsync。
     */
    public static void teleport(Entity entity, Location location) {
        entity.teleportAsync(location);
    }
}
