package android.widget;
import android.content.Context;
public class SeekBar extends android.view.View {
    public SeekBar(Context context) { super(context); }
    public void setMax(int max) { throw new RuntimeException(); }
    public void setProgress(int progress) { throw new RuntimeException(); }
    public int getProgress() { throw new RuntimeException(); }
    public void setOnSeekBarChangeListener(OnSeekBarChangeListener l) { throw new RuntimeException(); }
    public interface OnSeekBarChangeListener {
        void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser);
        void onStartTrackingTouch(SeekBar seekBar);
        void onStopTrackingTouch(SeekBar seekBar);
    }
}
