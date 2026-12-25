package android.media;
public final class MediaCodecInfo {
    public boolean isEncoder() { throw new RuntimeException(); }
    public String[] getSupportedTypes() { throw new RuntimeException(); }
    public CodecCapabilities getCapabilitiesForType(String type) { throw new RuntimeException(); }
    public static final class CodecCapabilities {
        public VideoCapabilities getVideoCapabilities() { throw new RuntimeException(); }
    }
    public static final class VideoCapabilities {
        public android.util.Range<Integer> getBitrateRange() { throw new RuntimeException(); }
    }
}
