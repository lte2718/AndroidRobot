package tool.logic;

/**
 * 循环逻辑：将逻辑体重复执行 times 次
 */
public class loop extends logic {
    private int times;

    // 以循环次数构造循环逻辑
    public loop(int times){
        this.times = times;
    }
    // 获取循环次数
    public int getTimes(){
        return times;
    }
    // 修改循环次数
    public void setTimes(int times){
        this.times = times;
    }
}
