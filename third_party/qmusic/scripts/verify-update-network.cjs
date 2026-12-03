const test = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const vm = require('node:vm')
const ts = require('typescript')

function load(file) {
  const context = { exports: {}, console, setTimeout, clearTimeout, require: id => { throw new Error(`Unexpected dependency: ${id}`) } }
  const source = fs.readFileSync(path.join(__dirname, '..', file), 'utf8')
  vm.runInNewContext(ts.transpileModule(source, {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020, esModuleInterop: true },
  }).outputText, context)
  return context.exports
}

const version = load('src/utils/version.js')
const managedMessage = 'Q-music is bundled with WebHTV. Update WebHTV to update the music module.'

test('bundled music reports the host-managed version instead of a standalone release', async() => {
  const info = await version.getVersionInfo()
  assert.equal(info.version, 'bundled')
  assert.equal(info.desc, managedMessage)
  assert.deepEqual(Array.from(info.history), [])
})

test('standalone update and APK installation entry points are disabled', async() => {
  await assert.rejects(version.downloadNewVersion('0.4.10'), error => error.message === managedMessage)
  await assert.rejects(version.updateApp(), error => error.message === managedMessage)
})

test('music startup no longer runs an independent update check', () => {
  const bootstrap = fs.readFileSync(path.join(__dirname, '..', 'src/core/init/index.ts'), 'utf8')
  assert.doesNotMatch(bootstrap, /getUpdateVersion|downloadNewVersion|updateApp|checkUpdateVersion/)
})

test('version settings explain that music updates with WebHTV', () => {
  const screen = fs.readFileSync(path.join(__dirname, '..', 'src/screens/Home/Views/Setting/settings/Version.tsx'), 'utf8')
  assert.match(screen, /随 WebHTV 主程序更新/)
  assert.match(screen, /不会下载或安装独立音乐 APK/)
})

test('native installApk bridge rejects standalone APK installation', () => {
  const module = fs.readFileSync(path.join(__dirname, '..', '..', '..', 'qmusic-native/src/main/java/cn/toside/music/mobile/utils/UtilsModule.java'), 'utf8')
  assert.match(module, /public void installApk\([^)]*\)[\s\S]*?promise\.reject\("HOST_MANAGED_UPDATES"/)
})
