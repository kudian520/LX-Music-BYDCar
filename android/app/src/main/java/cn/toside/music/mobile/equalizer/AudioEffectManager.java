package cn.toside.music.mobile.equalizer;

import androidx.media3.common.audio.AudioProcessor;

import com.guichaguri.trackplayer.service.player.AudioEffectProvider;

/**
 * 音效管理器：持有全局唯一的处理器实例。
 *
 * 处理器在 App 启动时即创建，并通过 AudioEffectProvider 注册给播放器，
 * 因此 JS 侧随时下发增益都能立即生效，无需重建播放器。
 */
public class AudioEffectManager implements AudioEffectProvider {

    private static volatile AudioEffectManager instance;

    private final AudioEffectProcessor processor = new AudioEffectProcessor();

    private AudioEffectManager() {}

    public static AudioEffectManager getInstance() {
        if (instance == null) {
            synchronized (AudioEffectManager.class) {
                if (instance == null) instance = new AudioEffectManager();
            }
        }
        return instance;
    }

    /**
     * 播放器构建音频链时回调，返回要插入的音效处理器。
     */
    @Override
    public AudioProcessor createAudioEffectProcessor() {
        return processor;
    }

    public AudioEffectProcessor getProcessor() {
        return processor;
    }

    public void setGains(float[] gains) {
        processor.setGains(gains);
    }

    public float[] getGains() {
        return processor.getGains();
    }

    public boolean isFlat() {
        return processor.isFlat();
    }

    public void setLoudnessNormalize(boolean enabled) {
        processor.setLoudnessNormalize(enabled);
    }

    public boolean isLoudnessNormalizeEnabled() {
        return processor.isLoudnessNormalizeEnabled();
    }
}
