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
    // 【方案 A：整曲固定增益，2026-12-29 改】
    // 旧版按每个音频 buffer 的实时 RMS 做 AGC（逐帧 push/pull），
    // 与桌面端已用 ffmpeg loudnorm=I=-14:TP=-1.0:LRA=7 统一过的 MP3 叠加后，
    // 会把保留下来的乐句动态反向补偿，表现为播放中忽高忽低 / pumping。
    // 现在改为：切歌后仅在前若干秒估算一次整曲平均 RMS，收敛出固定增益并锁定，
    // 播放中不再随乐句改变增益；只在切歌 / seek / 开关切换时重新估算。
    // 目标 RMS = 0.20（-14.0dBFS），与 loudnorm 的 -14 LUFS 输出对齐，
    // 已物理统一过的本地 MP3 固定增益接近 1.0，几乎不再介入。
    private static final float TARGET_RMS = 0.20f;
    private static final float MIN_GAIN = 0.45f;
    private static final float MAX_GAIN = 8.0f;
    // 估算窗口：累计有效声音满 8 秒即锁定（覆盖前奏+主歌，估算更接近整曲均值）；
    // 若整首开头极弱，总时长满 12 秒强制锁定
    private static final float ESTIMATE_ACTIVE_SECONDS = 8.0f;
    private static final float ESTIMATE_MAX_SECONDS = 12.0f;
    // 估算阶段增益收敛系数（按 buffer 计，平缓趋近整曲均值，不随乐句起伏）
    private static final float GAIN_CONVERGE = 0.05f;
    // 噪声门：低于 -66dBFS 的静音 / 底噪不参与整曲平均，避免把增益抬得过高
    private static final float NOISE_GATE_RMS = 0.0005f;
    // tanh 软限幅阈值：只兜峰值，不参与增益决策，避免硬削波爆音
    private static final float LIMITER_THRESHOLD = 0.75f;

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

    /** 方案 A：整曲固定增益状态 */
    private float loudnessGain = 1f;
    private boolean gainLocked = false;
    private float estimateSumSquare = 0f;
    private long estimateSamples = 0;
    private float estimateElapsedSeconds = 0f;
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
        if (enabled) resetLoudnessEstimate();
    }

    private void resetLoudnessEstimate() {
        loudnessGain = 1f;
        gainLocked = false;
        estimateSumSquare = 0f;
        estimateSamples = 0;
        estimateElapsedSeconds = 0f;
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
                resetLoudnessEstimate();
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
     * 方案 A：整曲固定增益 + 软限幅。
     *
     * 目标：不同歌曲的整曲响度对齐到 TARGET_RMS（0.20 ≈ -14dBFS，
     * 与桌面端 ffmpeg loudnorm=I=-14:TP=-1.0:LRA=7 一致），避免切歌忽大忽小，
     * 同时绝不在播放过程中随乐句推拉音量。
     *
     * 做法：
     *  1) 切歌 / seek 后进入估算阶段：累计有效声音（高于噪声门）的平方和与采样数，
     *     用整曲前 8 秒的平均 RMS 算出一次期望增益，平滑收敛；
     *  2) 有效声音满 8 秒（或总时长满 12 秒兜底）后立即锁定增益，
     *     之后整首歌都用这同一个增益，只由 tanh 软限幅兜住偶发峰值；
     *  3) 已用 mp3_normalizer 统一过的文件平均 RMS 接近 0.20，
     *     增益约等于 1.0，乐句动态被原样保留，不再产生「呼吸感 / pumping」。
     *
     * 由 loudnessNormalizeEnabled 控制（默认开，用户可在「播放设置 → 统一音量」关闭）；
     * 关闭时直接返回，音频只经过 EQ，保持原歌曲音量。
     */
    private void applyLoudnessNormalization(float[] samples, int count, float sumSquare) {
        // 关闭统一音量时直接返回：此时 samples 只经过 EQ，音量完全按歌曲原始响度播放
        if (!loudnessNormalizeEnabled || count <= 0 || sampleRate <= 0 || channelCount <= 0) return;
        float rms = (float) Math.sqrt(sumSquare / count);
        estimateElapsedSeconds += (count / (float) channelCount) / sampleRate;

        if (!gainLocked) {
            // 低于噪声门的静音 / 底噪不参与整曲平均，避免增益被拉高
            if (rms > NOISE_GATE_RMS) {
                estimateSumSquare += sumSquare;
                estimateSamples += count;
            }
            if (estimateSamples > 0) {
                float avgRms = (float) Math.sqrt(estimateSumSquare / estimateSamples);
                if (avgRms > NOISE_GATE_RMS) {
                    float desired = TARGET_RMS / avgRms;
                    if (desired < MIN_GAIN) desired = MIN_GAIN;
                    else if (desired > MAX_GAIN) desired = MAX_GAIN;
                    loudnessGain += (desired - loudnessGain) * GAIN_CONVERGE;
                }
            }
            float activeSeconds = estimateSamples / (float) (channelCount * sampleRate);
            // 估算完成：锁定增益，播放中不再随乐句变化
            if (activeSeconds >= ESTIMATE_ACTIVE_SECONDS || estimateElapsedSeconds >= ESTIMATE_MAX_SECONDS) {
                gainLocked = true;
            }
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
        // 切歌 / seek 时重新估算整曲固定增益：否则上一首（比如很安静的歌）留下的高增益
        // 会在新歌（响度大）开头继续生效，表现为前 1~2 秒特别响再慢慢降下来。
        resetLoudnessEstimate();
    }
}
