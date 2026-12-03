// 固定版本原生依赖的兼容补丁，安装依赖及本地构建前执行，避免只修改 node_modules。
const fs = require('node:fs')
const path = require('node:path')

function patch(relative, before, after) {
  const file = path.join(__dirname, '..', 'node_modules', relative)
  const source = fs.readFileSync(file, 'utf8')
  const normalized = source.replace(/\r\n/g, '\n')
  if (normalized.includes(after)) return
  const candidates = Array.isArray(before) ? before : [before]
  const matchingBefore = candidates.find(candidate => normalized.includes(candidate))
  if (!matchingBefore) throw new Error(`原生依赖已变化，请重新检查补丁：${relative}`)
  const result = normalized.replace(matchingBefore, after)
  fs.writeFileSync(file, source.includes('\r\n') ? result.replace(/\n/g, '\r\n') : result)
}

// 系统再次 startService 时不能重建 MusicManager，否则旧播放实例与绑定对象脱节。
patch('react-native-track-player/android/src/main/java/com/guichaguri/trackplayer/service/MusicService.java',
  '        manager = new MusicManager(this);\n        handler = new Handler();',
  '        if (manager == null) {\n            manager = new MusicManager(this);\n            handler = new Handler();\n        }')

const metadataManager = 'react-native-track-player/android/src/main/java/com/guichaguri/trackplayer/service/metadata/MetadataManager.java'
// target 31+ 必须声明 PendingIntent 的可变性；打开播放器不需要可变 Intent。
patch(metadataManager,
  'PendingIntent.getActivity(context, 0, openApp, PendingIntent.FLAG_CANCEL_CURRENT)',
  'PendingIntent.getActivity(context, 0, openApp, PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE)')

// 同时支持播放/暂停时声明切换语义，供系统媒体卡及耳机按键使用。
patch(metadataManager,
  '        pb.setActions(actions);',
  '        long sessionActions = actions;\n' +
  '        if ((actions & PlaybackStateCompat.ACTION_PLAY) != 0 && (actions & PlaybackStateCompat.ACTION_PAUSE) != 0) {\n' +
  '            sessionActions |= PlaybackStateCompat.ACTION_PLAY_PAUSE;\n' +
  '        }\n' +
  '        pb.setActions(sessionActions);')

// 暂停状态的预加载在播放器内叫 CONNECTING；系统媒体卡会把它当成播放中。
// 媒体会话单独归一为 PAUSED，并停止进度外推，保留 JS 的加载事件语义。
patch(metadataManager,
  '        pb.setState(playback.getState(), playback.getPosition(), playback.getRate());',
  '        int sessionState = playback.getState();\n' +
  '        if (sessionState == PlaybackStateCompat.STATE_CONNECTING) sessionState = PlaybackStateCompat.STATE_PAUSED;\n' +
  '        float sessionSpeed = sessionState == PlaybackStateCompat.STATE_PLAYING ? playback.getRate() : 0f;\n' +
  '        pb.setState(sessionState, playback.getPosition(), sessionSpeed);')

// 曲目信息可能跨桥延迟到达，通知按钮必须取原生此刻的状态，不采用旧 JS 快照。
patch(metadataManager,
  '        updatePlayback(isPlaying);',
  '        updatePlayback(Utils.isPlaying(playback.getState()));')

// R8 8.13 strips YAnimator's class Signature even when the class and Signature
// attribute are kept. Resolve its declared View type explicitly instead of
// casting Class to ParameterizedType; fail clearly for any other missing case.
const propertyAnimatorCreator = 'react-native-navigation/lib/android/app/src/main/java/com/reactnativenavigation/views/element/animators/PropertyAnimatorCreator.kt'
patch(propertyAnimatorCreator,
  '        get() = (javaClass.genericSuperclass as ParameterizedType).actualTypeArguments[0] as Class<T>',
  '        get() {\n' +
  '            val genericSuperclass = javaClass.genericSuperclass\n' +
  '            if (genericSuperclass is ParameterizedType) {\n' +
  '                return genericSuperclass.actualTypeArguments[0] as Class<T>\n' +
  '            }\n' +
  '            if (javaClass == YAnimator::class.java) return View::class.java as Class<T>\n' +
  '            throw IllegalStateException("Missing generic superclass Signature for ${javaClass.name}")\n' +
  '        }')

// RN 0.73's included build ships an older KGP. Align it with the host's
// Gradle 8.14 / AGP 8.13 / KGP 2.4 toolchain.
patch('@react-native/gradle-plugin/gradle/libs.versions.toml', ['agp = "8.1.1"', 'agp = "9.2.1"'], 'agp = "8.13.2"')
patch('@react-native/gradle-plugin/gradle/libs.versions.toml', ['kotlin = "1.8.0"', 'kotlin = "1.9.24"'], 'kotlin = "2.4.20"')
patch('@react-native/gradle-plugin/settings.gradle.kts',
  'plugins { id("org.gradle.toolchains.foojay-resolver-convention").version("0.5.0") }',
  'plugins { id("org.gradle.toolchains.foojay-resolver-convention").version("1.0.0") }')
patch('@react-native/gradle-plugin/build.gradle.kts',
  [
    'tasks.withType<KotlinCompile>().configureEach {\n' +
    '  kotlinOptions {\n' +
    '    apiVersion = "1.5"\n' +
    '    // See comment above on JDK 11 support\n' +
    '    jvmTarget = "11"\n' +
    '    allWarningsAsErrors = true\n' +
    '  }\n' +
    '}',
    'tasks.withType<KotlinCompile>().configureEach {\n' +
    '  kotlinOptions {\n' +
    '    apiVersion = "1.5"\n' +
    '    // See comment above on JDK 11 support\n' +
    '    jvmTarget = "11"\n' +
    '    allWarningsAsErrors = false // Q-music: Gradle 8.11 compatibility\n' +
    '  }\n' +
    '}',
    'tasks.withType<KotlinCompile>().configureEach {\n' +
    '  kotlinOptions {\n' +
    '    apiVersion = "1.5"\n' +
    '    // See comment above on JDK 11 support\n' +
    '    jvmTarget = "11"\n' +
    '    allWarningsAsErrors = false // Q-music: keep RN plugin warnings non-fatal\n' +
    '  }\n' +
    '}'
  ],
  'tasks.withType<KotlinCompile>().configureEach {\n' +
  '  compilerOptions {\n' +
  '    apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.fromVersion("2.0"))\n' +
  '    // See comment above on JDK 11 support\n' +
  '    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget("11"))\n' +
  '    allWarningsAsErrors.set(false) // Q-music: keep RN plugin warnings non-fatal\n' +
  '  }\n' +
  '}')

// AGP 8.13's raw AndroidComponentsExtension class token leaves the finalizeDsl
// lambda receiver as Any in this older RN plugin. Cast to its public DSL contract.
const reactPlugin = '@react-native/gradle-plugin/src/main/kotlin/com/facebook/react/ReactPlugin.kt'
const agpUtils = '@react-native/gradle-plugin/src/main/kotlin/com/facebook/react/utils/AgpConfiguratorUtils.kt'
const jdkUtils = '@react-native/gradle-plugin/src/main/kotlin/com/facebook/react/utils/JdkConfiguratorUtils.kt'
const ndkUtils = '@react-native/gradle-plugin/src/main/kotlin/com/facebook/react/utils/NdkConfiguratorUtils.kt'
for (const file of [reactPlugin, agpUtils, jdkUtils, ndkUtils]) {
  patch(file,
    'import com.android.build.api.variant.AndroidComponentsExtension\n',
    'import com.android.build.api.variant.AndroidComponentsExtension\nimport com.android.build.api.dsl.CommonExtension\n')
}
patch(reactPlugin,
  'project.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { ext ->\n' +
  '      ext.sourceSets.getByName("main").java.srcDir',
  'project.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { rawExt ->\n' +
  '      val ext = rawExt as CommonExtension<*, *, *, *, *, *>\n' +
  '      ext.sourceSets.getByName("main").java.srcDir')
patch(agpUtils,
  'project.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { ext ->\n' +
  '            ext.buildFeatures.buildConfig = true',
  'project.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { rawExt ->\n' +
  '            val ext = rawExt as CommonExtension<*, *, *, *, *, *>\n' +
  '            ext.buildFeatures.buildConfig = true')
patch(agpUtils,
  'subproject.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { ext ->\n' +
  '          ext.buildFeatures.buildConfig = true',
  'subproject.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { rawExt ->\n' +
  '          val ext = rawExt as CommonExtension<*, *, *, *, *, *>\n' +
  '          ext.buildFeatures.buildConfig = true')
patch(agpUtils,
  'project.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { ext ->\n' +
  '            ext.defaultConfig.resValue',
  'project.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { rawExt ->\n' +
  '            val ext = rawExt as CommonExtension<*, *, *, *, *, *>\n' +
  '            ext.defaultConfig.resValue')
patch(agpUtils,
  'subproject.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { ext ->\n' +
  '          if (ext.namespace == null) {',
  'subproject.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { rawExt ->\n' +
  '          val ext = rawExt as CommonExtension<*, *, *, *, *, *>\n' +
  '          if (ext.namespace == null) {')
patch(jdkUtils,
  'project.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { ext\n' +
  '              ->\n' +
  '              ext.compileOptions.sourceCompatibility',
  'project.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { rawExt\n' +
  '              ->\n' +
  '              val ext = rawExt as CommonExtension<*, *, *, *, *, *>\n' +
  '              ext.compileOptions.sourceCompatibility')
patch(ndkUtils,
  'project.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { ext ->\n' +
  '        if (!project.isNewArchEnabled(extension)) {',
  'project.extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { rawExt ->\n' +
  '        val ext = rawExt as CommonExtension<*, *, *, *, *, *>\n' +
  '        if (!project.isNewArchEnabled(extension)) {')
patch('@react-native/gradle-plugin/build.gradle.kts',
  'implementation(libs.kotlin.gradle.plugin)',
  'compileOnly(libs.kotlin.gradle.plugin)')
patch(jdkUtils,
  'import org.jetbrains.kotlin.gradle.dsl.KotlinTopLevelExtension',
  '// Resolve the Kotlin extension reflectively to avoid leaking KGP into host plugin resolution.')
patch(jdkUtils,
  '      project.pluginManager.withPlugin("org.jetbrains.kotlin.android") {\n' +
  '        project.extensions.getByType(KotlinTopLevelExtension::class.java).jvmToolchain(17)\n' +
  '      }\n' +
  '      project.pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {\n' +
  '        project.extensions.getByType(KotlinTopLevelExtension::class.java).jvmToolchain(17)\n' +
  '      }',
  '      project.pluginManager.withPlugin("org.jetbrains.kotlin.android") {\n' +
  '        configureKotlinToolchain(project)\n' +
  '      }\n' +
  '      project.pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {\n' +
  '        configureKotlinToolchain(project)\n' +
  '      }')
patch(jdkUtils,
  '    }\n  }\n}',
  '    }\n  }\n\n' +
  '  private fun configureKotlinToolchain(project: Project) {\n' +
  '    val kotlinExtension = project.extensions.findByName("kotlin") ?: return\n' +
  '    val toolchainMethod = kotlinExtension.javaClass.methods.firstOrNull { method ->\n' +
  '      method.name == "jvmToolchain" &&\n' +
  '          method.parameterCount == 1 && method.parameterTypes[0] == Integer.TYPE\n' +
  '    } ?: return\n' +
  '    toolchainMethod.invoke(kotlinExtension, 17)\n' +
  '  }\n}')

// The host repository is the Gradle root, while the RN app/package.json is vendored below it.
// Keep the original standalone layout working when this package is built outside the host repo.
patch('@react-native-community/cli-platform-android/native_modules.gradle',
  'def projectRoot = rootProject.projectDir',
  'def projectRoot = new File(rootProject.projectDir, "third_party/qmusic")\n' +
  'if (!new File(projectRoot, "package.json").isFile()) projectRoot = rootProject.projectDir.parentFile')
