package tool.commend;

import android.util.Log;

import tool.service.myAccessibilityService;

/**
 * 文字判断：读取指定区域内的文字（或直接使用已有文字），按匹配模式判断关键字是否存在。
 * 匹配模式常量与匹配逻辑都集中在这里，条件逻辑不再直接依赖文字判断。
 */
public class hasText extends commend implements judge {
    // 匹配模式：严格匹配，整段文字或任意一行与关键字完全相等
    public static final byte MATCH_EXACT = 0;
    // 匹配模式：包含匹配，文本中任意位置包含关键字即可
    public static final byte MATCH_CONTAINS = 1;

    private final getText region; // 文字读取区域；为 null 时直接判断 input
    private final String key;     // 要查找的关键字
    private final String input;   // 已获取的文字，region 为 null 时使用
    private final byte type;      // 匹配模式：MATCH_EXACT / MATCH_CONTAINS

    // 读取区域文字后判断
    public hasText(getText region, String key, byte type) {
        this(region, key, null, type);
    }

    // 直接判断已有文字
    public hasText(String key, String input, byte type) {
        this(null, key, input, type);
    }

    // 统一构造：区域与已有文字二选一，另一个传 null
    private hasText(getText region, String key, String input, byte type) {
        this.region = region;
        this.key = key;
        this.input = input;
        this.type = type;
    }

    // 获取文字读取区域，没有区域时为 null
    public getText getRegion() {
        return region;
    }

    // 获取要查找的关键字
    public String getKey() {
        return key;
    }

    // 获取已传入的文字，没有时为 null
    public String getInput() {
        return input;
    }

    // 获取匹配模式
    public byte getType() {
        return type;
    }

    // 读取区域文字（没有区域时使用已有文字），再按匹配模式判断
    @Override
    public boolean evaluate(myAccessibilityService service) {
        String text = input;
        if (region != null) {
            text = service == null ? ""
                    : service.getText(region.getStartX(), region.getStartY(),
                    region.getEndX(), region.getEndY());
        }
        return match(key, text, type);
    }

    /**
     * 判断获取到的文字中是否存在关键字
     *
     * key   要查找的关键字
     * input 待匹配的文字，通常是 getText 的返回值
     * type  匹配模式：MATCH_EXACT（严格匹配）或 MATCH_CONTAINS（包含匹配）
     * @return 匹配成功返回 true；参数为空或不支持的匹配模式返回 false
     */
    public static boolean match(String key, String input, byte type) {
        if (key == null || key.isEmpty() || input == null || input.isEmpty()) {
            return false;
        }
        switch (type) {
            case MATCH_EXACT:
                // 整段文字与关键字完全相等，或任意一行与关键字完全相等
                if (input.equals(key)) {
                    return true;
                }
                for (String line : input.split("\n")) {
                    if (line.trim().equals(key)) {
                        return true;
                    }
                }
                return false;
            case MATCH_CONTAINS:
                // 整段文字任意位置包含关键字即可
                return input.contains(key);
            default:
                Log.d("AE", "hasText:不支持的匹配模式" + type);
                return false;
        }
    }
}
