package cn.toside.music.mobile.equalizer;

import androidx.annotation.NonNull;

import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContextBaseJavaModule;
import com.facebook.react.bridge.ReactMethod;
import com.facebook.react.bridge.ReadableArray;
import com.facebook.react.bridge.WritableArray;
import com.facebook.react.bridge.WritableMap;

public class AudioEffectModule extends ReactContextBaseJavaModule {

    public AudioEffectModule(ReactApplicationContext reactContext) {
        super(reactContext);
    }

    @NonNull
    @Override
    public String getName() {
        return "AudioEffectModule";
    }

    /**
     * 下发每段增益（dB），数组长度 5，对应 60/230/910/3600/14000 Hz。
     */
    @ReactMethod
    public void setGains(ReadableArray gains, Promise promise) {
        try {
            float[] arr = new float[AudioEffectProcessor.BAND_COUNT];
            if (gains != null) {
                int len = Math.min(gains.size(), arr.length);
                for (int i = 0; i < len; i++) {
                    double v = gains.getDouble(i);
                    arr[i] = (float) v;
                }
            }
            AudioEffectManager.getInstance().setGains(arr);
            promise.resolve(null);
        } catch (Throwable e) {
            promise.reject("AUDIO_EFFECT_SET_GAINS_FAILED", e);
        }
    }

    /**
     * 开关「统一音量」（响度归一化）。播放中切换立即生效。
     */
    @ReactMethod
    public void setLoudnessNormalize(boolean enabled, Promise promise) {
        try {
            AudioEffectManager.getInstance().setLoudnessNormalize(enabled);
            promise.resolve(null);
        } catch (Throwable e) {
            promise.reject("AUDIO_EFFECT_SET_LOUDNESS_FAILED", e);
        }
    }

    /**
     * 获取当前生效的增益与频段信息。
     */
    @ReactMethod
    public void getInfo(Promise promise) {
        try {
            float[] current = AudioEffectManager.getInstance().getGains();
            WritableArray gains = Arguments.createArray();
            WritableArray freqs = Arguments.createArray();
            for (int i = 0; i < AudioEffectProcessor.BAND_COUNT; i++) {
                gains.pushDouble(current[i]);
                freqs.pushDouble(AudioEffectProcessor.BAND_FREQUENCIES[i]);
            }
            WritableMap info = Arguments.createMap();
            info.putArray("gains", gains);
            info.putArray("bandFrequencies", freqs);
            info.putBoolean("active", !AudioEffectManager.getInstance().isFlat());
            info.putBoolean("loudnessNormalize", AudioEffectManager.getInstance().isLoudnessNormalizeEnabled());
            promise.resolve(info);
        } catch (Throwable e) {
            promise.reject("AUDIO_EFFECT_GET_INFO_FAILED", e);
        }
    }

    /**
     * 恢复为直通（关闭音效）。
     */
    @ReactMethod
    public void reset(Promise promise) {
        try {
            AudioEffectManager.getInstance().setGains(new float[AudioEffectProcessor.BAND_COUNT]);
            promise.resolve(null);
        } catch (Throwable e) {
            promise.reject("AUDIO_EFFECT_RESET_FAILED", e);
        }
    }
}
