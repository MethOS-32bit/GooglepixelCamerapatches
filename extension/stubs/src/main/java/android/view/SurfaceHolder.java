package android.view;
public interface SurfaceHolder {
    Surface getSurface();
    android.graphics.Rect getSurfaceFrame();
    void addCallback(Callback callback);
    void setFixedSize(int width, int height);
    interface Callback {
        void surfaceCreated(SurfaceHolder holder);
        void surfaceChanged(SurfaceHolder holder, int format, int width, int height);
        void surfaceDestroyed(SurfaceHolder holder);
    }
}
