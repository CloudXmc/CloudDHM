package cn.cloudxmc.clouddhm.util;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 时间展示工具。
 */
public final class TimeUtil {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter SECONDS_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern DURATION_PATTERN = Pattern.compile("^(\\d+)([smhdw])?$");
    private static final long MAX_DURATION_MILLIS = 365L * 86_400_000L;

    private TimeUtil() {
    }

    /**
     * 将时间戳格式化为本地时间；0 或负数显示“无”。
     */
    public static String format(long millis) {
        if (millis <= 0L) {
            return "无";
        }
        return FORMATTER.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }

    /**
     * 有效期展示；0 表示永久有效，其余格式化为本地时间。
     */
    public static String formatExpire(long millis) {
        if (millis <= 0L) {
            return "永久";
        }
        return format(millis);
    }

    /**
     * 解析有效期文本；返回 -1 表示格式错误，0 表示永久。
     * 支持 30s、30m、12h、7d、1w；纯数字按分钟处理。
     */
    public static long parseDurationMillis(String text) {
        if (text == null) {
            return -1L;
        }
        String value = text.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            return -1L;
        }
        if (value.equals("0") || value.equals("-1") || value.equals("永久")
                || value.equals("permanent") || value.equals("never")) {
            return 0L;
        }
        Matcher matcher = DURATION_PATTERN.matcher(value);
        if (!matcher.matches()) {
            return -1L;
        }
        long number;
        try {
            number = Long.parseLong(matcher.group(1));
        } catch (NumberFormatException exception) {
            return -1L;
        }
        String unit = matcher.group(2) == null ? "m" : matcher.group(2);
        long unitMillis = switch (unit) {
            case "s" -> 1000L;
            case "m" -> 60_000L;
            case "h" -> 3_600_000L;
            case "d" -> 86_400_000L;
            case "w" -> 604_800_000L;
            default -> -1L;
        };
        if (unitMillis <= 0L || number > MAX_DURATION_MILLIS / unitMillis) {
            return -1L;
        }
        return number * unitMillis;
    }

    /**
     * 精确到秒的格式化，用于领取日志。
     */
    public static String formatSeconds(long millis) {
        if (millis <= 0L) {
            return "无";
        }
        return SECONDS_FORMATTER.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }
}
