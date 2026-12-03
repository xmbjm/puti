const test = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const vm = require('node:vm')
const ts = require('typescript')

function loadDiagnostics(now = () => 1000) {
  const source = fs.readFileSync(path.join(__dirname, '../src/core/player/playbackDiagnostics.ts'), 'utf8')
  const context = {
    exports: {},
    Date: class extends Date {
      static now() { return now() }
    },
  }
  vm.runInNewContext(ts.transpileModule(source, {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020, esModuleInterop: true },
  }).outputText, context)
  return context.exports
}

test('报告只保留固定事件/字段，未知字符串与媒体、凭据内容不会导出', () => {
  const api = loadDiagnostics()
  api.recordPlaybackDiagnostic('official_url', {
    source: 'wy', route: 'official', outcome: 'begin', quality: '320k',
  })
  api.recordPlaybackDiagnostic('url_resolve', {
    source: 'https://media.example/track?token=TOKEN_SECRET',
    route: 'Cookie: SESSION_SECRET',
    outcome: 'error',
    reason: 'Bearer AUTH_SECRET',
    title: 'PRIVATE_SONG_TITLE',
    songId: 'PRIVATE_SONG_ID',
    url: 'https://private.example/?sign=SIGNED_SECRET',
    cookie: 'COOKIE_SECRET',
    headers: { Authorization: 'AUTH_SECRET' },
  })
  const report = api.getPlaybackDiagnosticReport()
  const parsed = JSON.parse(report)
  assert.equal(parsed.automaticUpload, false)
  assert.equal(parsed.retention, 'in-memory only')
  assert.equal(parsed.events[0].source, 'wy')
  assert.equal(parsed.events[1].source, 'other')
  assert.equal(parsed.events[1].route, 'other')
  assert.equal(parsed.events[1].reason, 'other')
  for (const secret of ['TOKEN_SECRET', 'SESSION_SECRET', 'AUTH_SECRET', 'PRIVATE_SONG_TITLE', 'PRIVATE_SONG_ID', 'SIGNED_SECRET', 'COOKIE_SECRET', 'private.example']) {
    assert.equal(report.includes(secret), false, `report must not contain ${secret}`)
  }
  assert.equal(Object.hasOwn(parsed.events[1], 'title'), false)
  assert.equal(Object.hasOwn(parsed.events[1], 'songId'), false)
})

test('错误仅映射稳定分类；不会保留原始异常 message', () => {
  const api = loadDiagnostics()
  assert.equal(api.classifyPlaybackDiagnosticError({ code: 'MUSIC_API_NOT_CONFIGURED', message: 'token=SECRET' }), 'api_not_configured')
  assert.equal(api.classifyPlaybackDiagnosticError({ code: 'MUSIC_API_UNAVAILABLE', message: 'SECRET' }), 'api_unavailable')
  assert.equal(api.classifyPlaybackDiagnosticError(new Error('Network request failed: https://host/?sig=SECRET')), 'network')
  assert.equal(api.classifyPlaybackDiagnosticError(new Error('token=SECRET')), 'other')
  api.recordPlaybackDiagnostic('playback_error', { reason: api.classifyPlaybackDiagnosticError(new Error('token=SECRET')) })
  assert.equal(api.getPlaybackDiagnosticReport().includes('SECRET'), false)
})

test('事件记录有界为最近 60 条，时间只按相对毫秒且不倒退', () => {
  let time = 1000
  const api = loadDiagnostics(() => time)
  for (let index = 0; index < 75; index++) {
    time += 1
    api.recordPlaybackDiagnostic('native_state', { state: 'playing' })
  }
  time = 900
  api.recordPlaybackDiagnostic('native_state', { state: 'buffering' })
  const parsed = JSON.parse(api.getPlaybackDiagnosticReport())
  assert.equal(parsed.events.length, 60)
  assert.equal(parsed.events[0].state, 'playing')
  assert.equal(parsed.events.at(-1).state, 'buffering')
  for (let index = 1; index < parsed.events.length; index++) {
    assert.ok(parsed.events[index].elapsedMs >= parsed.events[index - 1].elapsedMs)
  }
  assert.equal(Object.hasOwn(parsed.events[0], 'wallTime'), false)
})

test('未知事件完全忽略，URL 阶段和 TrackPlayer 阶段可区分', () => {
  const api = loadDiagnostics()
  api.recordPlaybackDiagnostic('official_url', { source: 'tx', outcome: 'miss', quality: '128k' })
  api.recordPlaybackDiagnostic('track_submit', { source: 'tx', outcome: 'submitted', hasTrack: true })
  api.recordPlaybackDiagnostic('not-an-event', { source: 'wy', outcome: 'ok' })
  const parsed = JSON.parse(api.getPlaybackDiagnosticReport())
  assert.deepEqual(parsed.events.map(event => event.event), ['official_url', 'track_submit'])
  assert.equal(parsed.events[0].outcome, 'miss')
  assert.equal(parsed.events[1].hasTrack, true)
})
