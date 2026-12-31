package tool.commend;

import tool.service.myAccessibilityService;

/**
 * 条件判断：逻辑层（tool.logic.condition）只依赖本接口，不关心具体怎么判断；
 * 新增判断方式时实现本接口即可，文字判断见 tool.commend.hasText。
 */
public interface judge {
    /**
     * 判断条件是否成立；读取屏幕内容，需在主线程调用
     *
     * @param service 已连接的无障碍服务，可为 null
     * @return 条件成立返回 true
     */
    boolean evaluate(myAccessibilityService service);
}
