package android.hardware;

public final class HardwareBuffer implements AutoCloseable {
    public int getWidth() { throw new RuntimeException(); }
    public int getHeight() { throw new RuntimeException(); }
    public int getFormat() { throw new RuntimeException(); }
    public long getUsage() { throw new RuntimeException(); }
    public boolean isClosed() { throw new RuntimeException(); }
    public void close() { throw new RuntimeException(); }
}
