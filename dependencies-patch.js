// 修补依赖源码以使构建的依赖恢复正常工作
// 说明：npm ci / npm install 会覆盖 node_modules，改动后需重新执行 `node dependencies-patch.js`

const fs = require('node:fs')
const path = require('node:path')

const rootPath = path.join(__dirname, './')
const rntpJavaPath = path.join(rootPath, 'node_modules/react-native-track-player/android/src/main/java/com/guichaguri/trackplayer/service')

// 字符串替换类补丁：[文件路径, 原文本, 新文本, 幂等标记]
const patchs = [
  // LX 车机音效：向播放器注册音效处理器提供者（接口由本模块定义，宿主 App 实现）
  [path.join(rntpJavaPath, 'MusicManager.java'),
    'import com.guichaguri.trackplayer.service.player.LocalPlayback;',
    'import com.guichaguri.trackplayer.service.player.LocalPlayback;\nimport com.guichaguri.trackplayer.service.player.AudioEffectProvider;\nimport com.guichaguri.trackplayer.service.player.AudioEffectRenderersFactory;',
    'import com.guichaguri.trackplayer.service.player.AudioEffectProvider;'],
  [path.join(rntpJavaPath, 'MusicManager.java'),
    'public class MusicManager {\n\n    private final MusicService service;',
    'public class MusicManager {\n\n    // LX 车机音效：音效处理器提供者，由宿主 App 在启动时注册\n    public static AudioEffectProvider audioEffectProvider;\n\n    private final MusicService service;',
    'public static AudioEffectProvider audioEffectProvider;'],
  [path.join(rntpJavaPath, 'MusicManager.java'),
    'DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(service);',
    'DefaultRenderersFactory renderersFactory = audioEffectProvider != null\n                ? new AudioEffectRenderersFactory(service, audioEffectProvider.createAudioEffectProcessor())\n                : new DefaultRenderersFactory(service);',
    'audioEffectProvider.createAudioEffectProcessor()'],
]

// 新增文件类补丁：[文件路径, 文件内容]
const newFiles = [
  [path.join(rntpJavaPath, 'player/AudioEffectProvider.java'),
`package com.guichaguri.trackplayer.service.player;

import androidx.media3.common.audio.AudioProcessor;

/**
 * LX 车机音效：由宿主 App 实现并注册，播放器构建时向其索取
 * 要插入音频输出链的音效处理器。
 */
public interface AudioEffectProvider {
    AudioProcessor createAudioEffectProcessor();
}
`],
  [path.join(rntpJavaPath, 'player/AudioEffectRenderersFactory.java'),
`package com.guichaguri.trackplayer.service.player;

import android.content.Context;

import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;

/**
 * LX 车机音效：把音效处理器插入播放器的音频输出链。
 *
 * Media3 默认实现只设置了 enableFloatOutput / enableAudioTrackPlaybackParams，
 * 这里保持完全一致的行为，仅额外注入音效处理器。
 */
@UnstableApi
public class AudioEffectRenderersFactory extends DefaultRenderersFactory {

    private final AudioProcessor processor;

    public AudioEffectRenderersFactory(Context context, AudioProcessor processor) {
        super(context);
        this.processor = processor;
    }

    @Override
    protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput, boolean enableAudioTrackPlaybackParams) {
        DefaultAudioSink.Builder builder = new DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams);
        if (processor != null) {
            builder.setAudioProcessors(new AudioProcessor[] { processor });
        }
        return builder.build();
    }
}
`],
]

;(async() => {
  for (const [filePath, fromStr, toStr, marker] of patchs) {
    const shortPath = filePath.replace(rootPath, '')
    try {
      const file = (await fs.promises.readFile(filePath)).toString()
      // 已打过补丁则跳过，保证脚本可重复执行（npm ci / npm install 后多次运行不会重复插入）
      if (marker && file.includes(marker)) {
        console.log(`Skipped (already patched) ${shortPath}`)
        continue
      }
      if (!file.includes(fromStr)) {
        console.error(`Patch target not found in ${shortPath}, skipped`)
        continue
      }
      await fs.promises.writeFile(filePath, file.replace(fromStr, toStr))
      console.log(`Patched ${shortPath}`)
    } catch (err) {
      console.error(`Patch ${shortPath} failed: ${err.message}`)
    }
  }

  for (const [filePath, content] of newFiles) {
    const shortPath = filePath.replace(rootPath, '')
    try {
      await fs.promises.mkdir(path.dirname(filePath), { recursive: true })
      const exists = await fs.promises.readFile(filePath, 'utf8').catch(() => null)
      if (exists === content) {
        console.log(`Skipped (already exists) ${shortPath}`)
        continue
      }
      await fs.promises.writeFile(filePath, content)
      console.log(`Created ${shortPath}`)
    } catch (err) {
      console.error(`Create ${shortPath} failed: ${err.message}`)
    }
  }

  console.log('\nDependencies patch finished.\n')
})()
