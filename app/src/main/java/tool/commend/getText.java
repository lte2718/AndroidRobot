package tool.commend;

public class getText extends commend{
    float startX, startY, endX, endY;
    // 以屏幕坐标指定读取区域：起止点顺序任意，取值时会统一成矩形
    public getText(float startX, float startY, float endX, float endY){
        this.startX = startX;
        this.startY = startY;
        this.endX = endX;
        this.endY = endY;
    }
    // 获取区域起点的 x 坐标
    public float getStartX() {
        return startX;
    }
    // 获取区域起点的 y 坐标
    public float getStartY() {
        return startY;
    }
    // 获取区域终点的 x 坐标
    public float getEndX() {
        return endX;
    }
    // 获取区域终点的 y 坐标
    public float getEndY() {
        return endY;
    }
}
