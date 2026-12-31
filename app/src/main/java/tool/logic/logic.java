package tool.logic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import tool.commend.commend;

/**
 * 逻辑节点基类：循环体、条件成立后执行的步骤都保存在这里
 * 继承 commend，因此逻辑节点本身也可以作为一步操作嵌套在其它逻辑体中
 */
public class logic extends commend {
    protected final List<commend> steps = new ArrayList<>();

    // 向逻辑体内添加一步操作
    public void add(commend step){
        if (step != null) {
            steps.add(step);
        }
    }
    // 获取逻辑体（只读）
    public List<commend> getSteps(){
        return Collections.unmodifiableList(steps);
    }
    // 获取逻辑体内的步骤数
    public int size(){
        return steps.size();
    }
    // 清空逻辑体内的全部步骤
    public void clear(){
        steps.clear();
    }
}
