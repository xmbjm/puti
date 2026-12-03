const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const test = require('node:test')
const vm = require('node:vm')
const ts = require('typescript')

const root = path.resolve(__dirname, '..')
const read = relative => fs.readFileSync(path.join(root, relative), 'utf8')
const transpileCommonJs = source => ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020, esModuleInterop: true },
}).outputText

const loadModule = (source, requireModule, extra = {}) => {
  const module = { exports: {} }
  const context = { module, exports: module.exports, require: requireModule, ...extra }
  vm.runInNewContext(transpileCommonJs(source), context)
  return module.exports
}

const loadApiSource = (selectedSource, userApis = {}) => {
  const settingState = { setting: { 'common.apiSource': selectedSource } }
  const apiSource = loadModule(read('src/utils/musicSdk/api-source.js'), (name) => {
    if (name === './api-source-info') return { __esModule: true, default: [] }
    if (name === '@/store/setting/state') return { __esModule: true, default: settingState }
    throw new Error(`Unexpected dependency: ${name}`)
  }, { global: { lx: { apis: userApis } } })
  return apiSource.apis
}

const loadPlaybackErrors = () => loadModule(read('src/core/player/playbackError.ts'), () => {
  throw new Error('Unexpected dependency')
})

const loadOfficialPlayback = responses => {
  const calls = []
  const official = loadModule(read('src/core/music/official.ts'), name => {
    if (name === '@/utils/playbackPolicy') return { neteasePlaybackQuality: () => '128k' }
    if (name === '@/utils/request') return {
      httpFetch(url, options) {
        calls.push({ url, options })
        const body = responses.shift()
        if (body === undefined) throw new Error('No mocked official response remains')
        return { promise: Promise.resolve({ body }) }
      },
    }
    if (name === '@/utils/musicSdk/wy/utils/crypto') return { weapi: params => params }
    if (name === '@/core/musicAccount/cookies') return {
      getProviderCookies: async() => ({}),
      isQQLoginCookieValid: () => false,
      isNeteaseLoginCookieValid: () => false,
      buildCookieHeader: () => '',
    }
    if (name === '@/core/musicAccount/qqCredentials') return { getQQRequestComm: () => null }
    if (name === '@/core/player/playbackDiagnostics') return { recordPlaybackDiagnostic: () => {} }
    throw new Error(`Unexpected dependency: ${name}`)
  })
  return { getOfficialMusicUrl: official.getOfficialMusicUrl, calls }
}

const loadPactPersistence = saveData => {
  const settingState = { setting: { 'common.isAgreePact': false } }
  const settingActions = {
    updateSetting(patch) {
      Object.assign(settingState.setting, patch)
    },
  }
  const common = loadModule(read('src/core/common.ts'), name => {
    if (name === '@/store/setting/action') return { __esModule: true, default: settingActions }
    if (name === '@/store/setting/state') return { __esModule: true, default: settingState }
    if (name === '@/config/constant') return { storageDataPrefix: { setting: 'setting' } }
    if (name === '@/plugins/storage') return { saveData }
    if (name === '@/utils/common') return { throttle: fn => fn }
    return { __esModule: true, default: {} }
  })
  return { acceptPact: common.acceptPact, settingState }
}

test('music module keeps the first explicit license acceptance gate', () => {
  const init = read('src/core/init/index.ts')
  const pact = read('src/navigation/components/PactModal.tsx')
  const player = read('src/core/player/player.ts')
  assert.doesNotMatch(init, /cheatTip/)
  assert.doesNotMatch(pact, /Alert\.alert|checkUpdate/)
  assert.match(pact, /common\.isAgreePact/)
  assert.match(pact, /initDeeplink/)
  assert.doesNotMatch(player, /checkNotificationPermission|checkIgnoringBatteryOptimization/)
})

test('software update page and modal are absent from visible settings and navigation', () => {
  const overview = read('src/screens/Home/Views/Setting/Overview.tsx')
  const settings = read('src/screens/Home/Views/Setting/Main.tsx')
  const search = read('src/screens/Home/Views/Setting/searchItems.ts')
  const registered = read('src/navigation/registerScreens.tsx')
  const screenNames = read('src/navigation/screenNames.ts')
  const navigationUtils = read('src/navigation/utils.ts')
  assert.doesNotMatch(overview, /\['version'|\bversion\b/)
  assert.doesNotMatch(settings, /\bversion\b|Version/)
  assert.doesNotMatch(search, /setting_version|section: 'version'/)
  assert.doesNotMatch(registered, /VERSION_MODAL|VersionModal/)
  assert.doesNotMatch(screenNames, /VERSION_MODAL/)
  assert.doesNotMatch(navigationUtils, /showVersionModal|VERSION_MODAL/)
})

test('about page is titled 关于 and contains only the short Q-music integration statement', () => {
  const about = read('src/screens/Home/Views/Setting/settings/About.tsx')
  const translations = JSON.parse(read('src/lang/zh-cn.json'))
  assert.match(about, /setting_about_description/)
  assert.equal(translations.setting_about, '关于')
  assert.match(translations.setting_about_description, /Q-music 开源项目/)
})

test('empty provider configuration has a stable, non-retryable error', () => {
  const apis = loadApiSource('')
  assert.throws(() => apis('wy'), error => error.code === 'MUSIC_API_NOT_CONFIGURED')
  const playbackErrors = loadPlaybackErrors()
  const missing = Object.assign(new Error('MUSIC_API_NOT_CONFIGURED'), { code: 'MUSIC_API_NOT_CONFIGURED' })
  assert.equal(playbackErrors.shouldRetryMusicPlaybackError(missing), false)
  assert.equal(playbackErrors.getMusicPlaybackErrorMessage(missing, key => key), 'player_api_source_missing')
})

test('unavailable configured provider is actionable; a valid user provider still resolves', () => {
  const apisMissing = loadApiSource('user_api_custom')
  assert.throws(() => apisMissing('wy'), error => error.code === 'MUSIC_API_UNAVAILABLE')
  const provider = { getMusicUrl: () => Promise.resolve('url') }
  const apisPresent = loadApiSource('user_api_custom', { wy: provider })
  assert.equal(apisPresent('wy'), provider)
  const playbackErrors = loadPlaybackErrors()
  const unavailable = Object.assign(new Error('MUSIC_API_UNAVAILABLE'), { code: 'MUSIC_API_UNAVAILABLE' })
  assert.equal(playbackErrors.shouldRetryMusicPlaybackError(unavailable), false)
  assert.equal(playbackErrors.getMusicPlaybackErrorMessage(unavailable, key => key), 'player_api_source_unavailable')
  assert.equal(playbackErrors.shouldRetryMusicPlaybackError(new Error('network timeout')), true)
})

test('license acceptance waits for durable save and rolls state back on failure', async() => {
  let finishSave
  let savedAgreement = null
  const pendingSave = new Promise(resolve => { finishSave = resolve })
  const env = loadPactPersistence((_prefix, setting) => {
    savedAgreement = setting['common.isAgreePact']
    return pendingSave
  })

  let finished = false
  const acceptance = env.acceptPact().then(() => { finished = true })
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(savedAgreement, true)
  assert.equal(env.settingState.setting['common.isAgreePact'], true)
  assert.equal(finished, false)

  finishSave()
  await acceptance
  assert.equal(finished, true)

  const failed = loadPactPersistence(() => Promise.reject(new Error('disk failure')))
  await assert.rejects(failed.acceptPact(), /disk failure/)
  assert.equal(failed.settingState.setting['common.isAgreePact'], false)

  const pact = read('src/navigation/components/PactModal.tsx')
  assert.ok(pact.indexOf('await acceptPact()') < pact.indexOf('await Navigation.dismissOverlay'))
  assert.match(pact, /保存失败，协议尚未生效/)
})

test('QQ official URL route turns a vkey response into a playable URL', async() => {
  const env = loadOfficialPlayback([{
    url: {
      code: 0,
      data: {
        sip: ['https://qq.example/'],
        midurlinfo: [{ filename: 'M500mid-1.mp3', purl: 'M500mid-1.mp3' }],
      },
    },
  }])
  const result = await env.getOfficialMusicUrl({ source: 'tx', id: 'tx-1', meta: { songId: 'song-1', strMediaMid: 'mid-1' } }, '128k')
  assert.equal(env.calls.length, 1)
  assert.equal(env.calls[0].url, 'https://u.y.qq.com/cgi-bin/musicu.fcg')
  assert.equal(result.url, 'https://qq.example/M500mid-1.mp3')
  assert.equal(result.quality, '128k')
})

test('NetEase official URL route turns a player response into a playable URL', async() => {
  const env = loadOfficialPlayback([{
    code: 200,
    data: [{ code: 200, url: 'https://netease.example/song.mp3', level: 'standard', br: 128000 }],
  }])
  const result = await env.getOfficialMusicUrl({ source: 'wy', id: 'wy-1', meta: { songId: '12345' } }, '128k')
  assert.equal(env.calls.length, 1)
  assert.equal(env.calls[0].url, 'https://music.163.com/weapi/song/enhance/player/url/v1')
  assert.equal(env.calls[0].options.form.level, 'standard')
  assert.equal(result.url, 'https://netease.example/song.mp3')
  assert.equal(result.quality, '128k')
})

test('discovery/search lists and leaderboard lists enter the shared online playback path', () => {
  const onlineList = read('src/components/OnlineList/List.tsx')
  const onlineActions = read('src/components/OnlineList/listAction.ts')
  const leaderboardList = read('src/screens/Home/Views/Leaderboard/MusicList.tsx')
  const leaderboardActions = read('src/screens/Home/Views/Leaderboard/listAction.ts')
  const onlineMusic = read('src/core/music/online.ts')
  assert.match(onlineList, /onPlayList\(index\)/)
  assert.match(onlineList, /handlePlay\(currentList\[index\], currentList\)/)
  assert.match(onlineActions, /playFromPage\('online_selection'/)
  assert.match(leaderboardList, /handlePlay\(listDetailInfo\.id, listDetailInfo\.list, index\)/)
  assert.match(leaderboardActions, /playList\(LIST_IDS\.TEMP, index\)/)
  assert.match(onlineMusic, /handleGetOnlineMusicUrl/)
})
