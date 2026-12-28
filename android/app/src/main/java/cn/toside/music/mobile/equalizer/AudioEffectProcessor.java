package cn.toside.music.mobile.equalizer;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 车机自研音效：多段峰值均衡器（纯软件 DSP）。
 *
 * 车机系统自带的均衡器没有预设列表，因此这里不依赖系统 Equalizer，
 * 而是自己按频率锚点实现 5 段 peaking EQ，音效曲线由 App 侧下发。
 * 频段中心频率与主流 5 段 EQ 一致：60 / 230 / 910 / 3600 / 14000 Hz。
 *
 * 该处理器被插入 ExoPlayer 的音频处理链，任何异常都必须旁路而不是抛给
 * 上层——AudioProcessor 抛异常会导致整条播放链失败（表现为无法播放）。
 */
public class AudioEffectProcessor extends BaseAudioProcessor {

    public static final int BAND_COUNT = 5;
    public static final float[] BAND_FREQUENCIES = { 60f, 230f, 910f, 3600f, 14000f };
    private static final float[] BAND_Q = { 0.9f, 1.0f, 1.0f, 1.0f, 0.9f };
    private static final float MAX_GAIN_DB = 12f;

    // ===== 响度归一化（与所选音效无关，始终启用）=====
    // 对齐桌面端 MP3 音量统一工具（ffmpeg loudnorm=I=-14:TP=-1.0:LRA=7，EBU R128）的听感。
    // 实测该工具输出约 -13~-14dBFS RMS。要让实时链路达到同等响度，目标 RMS 取 0.32。
    // 关键：增益只由 RMS 决定（响度优先），峰值不再压制整体增益——
    // 旧版用 peakSafeGain=MAX_PEAK/peakEnv 取 min，峰值高的歌整首被压低，听感偏轻；
    // 现在改为「先按响度放大、再由 limiter 兜底」，与 loudnorm 的处理顺序一致。
    private static final float TARGET_RMS = 0.32f;
    private static final float MIN_GAIN = 0.45f;
    private static final float MAX_GAIN = 8.0f;
    // 包络跟随：信号变响时快（尽快压下来防破音），变轻时慢（避免 pumping 呼吸感）
    private static final float ENV_ATTACK = 0.12f;
    private static final float ENV_RELEASE = 0.008f;
    // 增益平滑非对称：降增益快（切到大声歌立即压下来），升增益慢（避免呼吸感）。
    private static final float GAIN_DOWN = 0.30f;
    private static final float GAIN_UP = 0.10f;
    // limiter 阈值前移：0.90 → 0.70，更早、更软地压住峰值，
    // 避免信号顶到满刻度硬削波；配合 tanh 在 [-1,1] 内平滑收敛。
    private static final float LIMITER_THRESHOLD = 0.70f;

    /** 当前生效的每段增益（dB） */
    private volatile float[] gains = new float[BAND_COUNT];
    /** biquad 系数：[band][b0, b1, b2, a1, a2] */
    private float[][] coefficients;
    /** 每声道每段的历史状态：[channel][band][x1, x2, y1, y2] */
    private float[][][] stateX;
    private float[][][] stateY;

    private int sampleRate;
    private int channelCount;
    private int bytesPerSample;
    /** 当前是否处于旁路状态（格式不支持或参数未知），旁路时数据原样透传 */
    private boolean bypass = true;

    /** 响度归一化：平滑后的短时 RMS 包络与当前增益 */
    private float loudnessEnv = TARGET_RMS;
    private float loudnessGain = 1f;
    /** 统一音量开关：默认开启；关闭后音频保持原歌曲音量（EQ 仍生效） */
    private volatile boolean loudnessNormalizeEnabled = true;

    public AudioEffectProcessor() {
        this.coefficients = new float[BAND_COUNT][5];
        for (int b = 0; b < BAND_COUNT; b++) {
            // 默认直通：b0=1，其余为 0
            this.coefficients[b][0] = 1f;
        }
    }

    /**
     * 设置每段增益（dB）。可在播放过程中随时调用，立即生效。
     */
    public void setGains(float[] newGains) {
        float[] g = new float[BAND_COUNT];
        for (int i = 0; i < BAND_COUNT; i++) {
            float v = (newGains != null && i < newGains.length) ? newGains[i] : 0f;
            if (Float.isNaN(v) || Float.isInfinite(v)) v = 0f;
            g[i] = Math.max(-MAX_GAIN_DB, Math.min(MAX_GAIN_DB, v));
        }
        this.gains = g;
        recomputeCoefficients();
    }

    public float[] getGains() {
        return gains.clone();
    }

    public boolean isFlat() {
        for (float g : gains) {
            if (Math.abs(g) > 0.01f) return false;
        }
        return true;
    }

    /**
     * 开关统一音量（响度归一化），播放中可随时调用，立即生效。
     * 从关切到开时重置包络/增益，避免沿用关闭期间的陈旧状态导致音量突变。
     */
    public void setLoudnessNormalize(boolean enabled) {
        if (loudnessNormalizeEnabled == enabled) return;
        loudnessNormalizeEnabled = enabled;
        if (enabled) {
            loudnessEnv = TARGET_RMS;
            loudnessGain = 1f;
        }
    }

    public boolean isLoudnessNormalizeEnabled() {
        return loudnessNormalizeEnabled;
    }

    private void recomputeCoefficients() {
        if (sampleRate <= 0) return;
        boolean flat = isFlat();
        for (int b = 0; b < BAND_COUNT; b++) {
            if (flat) {
                coefficients[b][0] = 1f;
                coefficients[b][1] = 0f;
                coefficients[b][2] = 0f;
                coefficients[b][3] = 0f;
                coefficients[b][4] = 0f;
                continue;
            }
            double gain = gains[b];
            // 频率不能超过 Nyquist，否则滤波器会失真
            double f0 = Math.min(BAND_FREQUENCIES[b], sampleRate * 0.45);
            double a = Math.pow(10.0, gain / 40.0);
            double omega = 2.0 * Math.PI * f0 / sampleRate;
            double sinOmega = Math.sin(omega);
            double cosOmega = Math.cos(omega);
            double alpha = sinOmega / (2.0 * BAND_Q[b]);
            double b0 = 1.0 + alpha * a;
            double b1 = -2.0 * cosOmega;
            double b2 = 1.0 - alpha * a;
            double a0 = 1.0 + alpha / a;
            double a1 = -2.0 * cosOmega;
            double a2 = 1.0 - alpha / a;
            coefficients[b][0] = (float) (b0 / a0);
            coefficients[b][1] = (float) (b1 / a0);
            coefficients[b][2] = (float) (b2 / a0);
            coefficients[b][3] = (float) (a1 / a0);
            coefficients[b][4] = (float) (a2 / a0);
        }
    }

    private void initState() {
        stateX = new float[channelCount][BAND_COUNT][2];
        stateY = new float[channelCount][BAND_COUNT][2];
    }

    @Override
    protected AudioProcessor.AudioFormat onConfigure(AudioProcessor.AudioFormat inputAudioFormat) {
        try {
            this.bytesPerSample = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
                ? 4
                : (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ? 2 : 0);
            this.sampleRate = inputAudioFormat.sampleRate;
            this.channelCount = inputAudioFormat.channelCount;
            // 采样率 / 声道数未知（播放器探测阶段）或编码不支持时，走旁路原样透传。
            // 重要：这里绝不能返回 AudioFormat.NOT_SET —— 那会让 sink 的格式协商失败，
            // ExoPlayer 选不出音轨，表现为「完全无法播放」。
            this.bypass = (this.bytesPerSample <= 0) || (this.sampleRate <= 0) || (this.channelCount <= 0);
            if (!this.bypass) {
                recomputeCoefficients();
                initState();
            }
            return inputAudioFormat;
        } catch (Throwable e) {
            this.bypass = true;
            return inputAudioFormat;
        }
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int size = inputBuffer.remaining();
        if (bypass || !isActive() || size < bytesPerSample || stateX == null) {
            // 原样透传：即使音效不可用也绝不能影响播放
            try {
                ByteBuffer out = replaceOutputBuffer(size);
                out.order(ByteOrder.nativeOrder());
                inputBuffer.order(ByteOrder.nativeOrder());
                out.put(inputBuffer);
                out.flip();
            } catch (Throwable e) {
                replaceOutputBuffer(0);
            }
            return;
        }
        try {
            ByteBuffer out = replaceOutputBuffer(size);
            out.order(ByteOrder.nativeOrder());
            inputBuffer.order(ByteOrder.nativeOrder());
            if (bytesPerSample == 2) {
                // 注意：ByteBuffer.get(short[]) 是 Java 9 才有的 API，Android 21 上不存在，
                // 必须逐个读取，否则老车机会直接 NoSuchMethodError。
                short[] data = new short[size / 2];
                for (int i = 0; i < data.length; i++) data[i] = inputBuffer.getShort();
                float[] samples = new float[data.length];
                for (int i = 0; i < data.length; i++) samples[i] = data[i] / 32768f;
                processSamples(samples);
                for (int i = 0; i < data.length; i++) {
                    float v = samples[i];
                    if (v > 1f) v = 1f;
                    else if (v < -1f) v = -1f;
                    data[i] = (short) (v * 32767f);
                }
                for (int i = 0; i < data.length; i++) out.putShort(data[i]);
            } else {
                float[] data = new float[size / 4];
                inputBuffer.asFloatBuffer().get(data);
                processSamples(data);
                for (int i = 0; i < data.length; i++) out.putFloat(data[i]);
            }
            // 必须 flip：Media3 的处理链按 remaining() 读取输出，
            // 不 flip 会导致 position == limit，播放端拿到空缓冲（静音）
            out.flip();
        } catch (Throwable e) {
            // 处理失败时原样透传，保证不影响播放
            replaceOutputBuffer(0);
        }
    }

    /**
     * 对整段采样做多段串联 biquad 处理，随后做响度归一化。
     * EQ 与响度归一化都在同一遍内完成，避免多分配缓冲。
     */
    private void processSamples(float[] samples) {
        int frames = samples.length / channelCount;
        float sumSquare = 0f;
        for (int f = 0; f < frames; f++) {
            int base = f * channelCount;
            for (int ch = 0; ch < channelCount; ch++) {
                int idx = base + ch;
                float x = samples[idx];
                for (int b = 0; b < BAND_COUNT; b++) {
                    float[] c = coefficients[b];
                    float[] sx = stateX[ch][b];
                    float[] sy = stateY[ch][b];
                    float y = c[0] * x + c[1] * sx[0] + c[2] * sx[1] - c[3] * sy[0] - c[4] * sy[1];
                    sx[1] = sx[0];
                    sx[0] = x;
                    sy[1] = sy[0];
                    sy[0] = y;
                    x = y;
                }
                samples[idx] = x;
                sumSquare += x * x;
            }
        }
        applyLoudnessNormalization(samples, frames * channelCount, sumSquare);
    }

    /**
     * 响度归一化 + 软限幅（响度优先，对齐桌面端 ffmpeg loudnorm=I=-14 的听感）。
     *
     * 目标：不同歌曲响度对齐到 TARGET_RMS 附近（约 -13~-14dBFS，与 MP3 音量统一工具一致），
     * 切歌不忽大忽小；峰值不参与增益决策，只在最后一步由 limiter 兜底压在 [-1,1] 内。
     * 由 loudnessNormalizeEnabled 控制（默认开，用户可在「播放设置 → 统一音量」关闭）；
     * 关闭时直接返回，音频只经过 EQ，保持原歌曲音量。
     *
     * 做法：
     *  1) RMS 包络经 attack/release 非对称平滑，得到 目标增益 = TARGET_RMS / rmsEnv；
     *  2) clamp 到 [MIN_GAIN, MAX_GAIN] 后对增益本身再做一次平滑，避免「呼吸感」；
     *  3) 应用增益后由 tanh 软限幅兜底，把超过阈值（0.70）的峰值平滑压在 [-1,1]。
     *
     * 与旧版的区别：旧版额外算「峰值安全增益 = MAX_PEAK/peakEnv」并取 min，
     * 峰值高的歌整首被压低、听感偏轻；现在响度优先，峰值交给 limiter，
     * 这样动态大的歌也能拉到目标响度，同时不削波。
     *
     * 注意：这里对静音段（RMS≈0）保持当前增益不变，避免静音后突然把微弱噪声拉到很大。
     */
    private void applyLoudnessNormalization(float[] samples, int count, float sumSquare) {
        // 关闭统一音量时直接返回：此时 samples 只经过 EQ，音量完全按歌曲原始响度播放
        if (!loudnessNormalizeEnabled || count <= 0) return;
        float rms = (float) Math.sqrt(sumSquare / count);

        // 只在有有效信号时更新包络，静音/极弱段维持原增益
        if (rms > 1e-5f) {
            float coef = rms > loudnessEnv ? ENV_ATTACK : ENV_RELEASE;
            loudnessEnv += (rms - loudnessEnv) * coef;
            if (loudnessEnv < 1e-5f) loudnessEnv = 1e-5f;

            // 响度优先：增益只由 RMS 决定，不再被峰值天花板压低。
            // 峰值不再限制增益，交给下方 tanh limiter 兜底（阈值 0.70，提前软压）。
            float desired = TARGET_RMS / loudnessEnv;
            if (desired < MIN_GAIN) desired = MIN_GAIN;
            else if (desired > MAX_GAIN) desired = MAX_GAIN;
            float gainCoef = desired < loudnessGain ? GAIN_DOWN : GAIN_UP;
            loudnessGain += (desired - loudnessGain) * gainCoef;
            if (Float.isNaN(loudnessGain) || Float.isInfinite(loudnessGain)) loudnessGain = 1f;
        }

        for (int i = 0; i < count; i++) {
            float v = samples[i] * loudnessGain;
            // tanh 软限幅：小信号近似线性，接近 ±1 时平滑压缩，避免硬削波的爆音
            if (v > LIMITER_THRESHOLD) {
                v = LIMITER_THRESHOLD + (1f - LIMITER_THRESHOLD) * (float) Math.tanh((v - LIMITER_THRESHOLD) / (1f - LIMITER_THRESHOLD));
            } else if (v < -LIMITER_THRESHOLD) {
                v = -LIMITER_THRESHOLD + (1f - LIMITER_THRESHOLD) * (float) Math.tanh((v + LIMITER_THRESHOLD) / (1f - LIMITER_THRESHOLD));
            }
            if (v > 1f) v = 1f;
            else if (v < -1f) v = -1f;
            samples[i] = v;
        }
    }

    @Override
    protected void onFlush() {
        if (stateX != null) {
            for (int ch = 0; ch < stateX.length; ch++) {
                for (int b = 0; b < BAND_COUNT; b++) {
                    stateX[ch][b][0] = 0f;
                    stateX[ch][b][1] = 0f;
                    stateY[ch][b][0] = 0f;
                    stateY[ch][b][1] = 0f;
                }
            }
        }
        // 切歌 / seek 时重置响度状态：否则上一首（比如很安静的歌）留下的高增益
        // 会在新歌（响度大）开头继续生效，表现为前 1~2 秒特别响再慢慢降下来。
        loudnessEnv = TARGET_RMS;
        loudnessGain = 1f;
    }
}
