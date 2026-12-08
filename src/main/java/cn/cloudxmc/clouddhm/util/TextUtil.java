package cn.cloudxmc.clouddhm.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * 文本工具：统一使用 MiniMessage 解析，禁止业务代码硬编码颜色字符。
 */
public final class TextUtil {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private TextUtil() {
    }

    /**
     * 将 MiniMessage 文本解析为组件。
     */
    public static Component parse(String text) {
        if (text == null) {
            return Component.empty();
        }
        return MINI_MESSAGE.deserialize(text);
    }

    /**
     * 将组件转换为纯文本，用于聊天内容判断。
     */
    public static String plain(Component component) {
        if (component == null) {
            return "";
        }
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
