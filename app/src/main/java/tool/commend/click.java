package tool.commend;

public class click extends commend{
    public float x,y;
    // 随机范围：大于 0 时，每次执行在 [坐标, 坐标+范围) 内取值
    private final float xOffset,yOffset;
    // 精确点击：不带随机范围
    public click(float x, float y) {
        this(x, y, 0f, 0f);
    }
    // 带随机范围的点击：x、y 每次执行在 [坐标, 坐标+范围) 内取值
    public click(float x, float y, float xOffset, float yOffset) {
        this.x=x;
        this.y=y;
        this.xOffset=xOffset;
        this.yOffset=yOffset;
    }
    // 获取点击的 x 坐标
    public float getX(){
       return x;
    }
    // 获取点击的 y 坐标
    public float getY(){
        return y;
    }
    // 获取 x 方向的随机范围
    public float getXOffset(){
        return xOffset;
    }
    // 获取 y 方向的随机范围
    public float getYOffset(){
        return yOffset;
    }
    // 按执行时的屏幕尺寸求本次坐标；带随机范围时重新取值，超出屏幕时收拢到屏幕内
    public click resolve(int screenWidth, int screenHeight){
        return new click(clamp(random.nextFloat(x, xOffset), screenWidth),
                clamp(random.nextFloat(y, yOffset), screenHeight));
    }
    // 坐标限制在 [0, 屏幕边长-1] 内，避免点到屏幕外
    private static float clamp(float value, int max){
        return Math.max(0f, Math.min(value, max - 1));
    }
}
