const test = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const ts = require('typescript')

const policyPath = path.join(__dirname, '../src/utils/userApiImportPolicy.ts')
const policySource = fs.readFileSync(policyPath, 'utf8')
const transpiled = ts.transpileModule(policySource, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
}).outputText
const policyExports = {}
new Function('exports', transpiled)(policyExports)

const {
  MAX_USER_API_COUNT,
  normalizeUserApiScript,
  getUserApiScriptHash,
  decideUserApiImport,
  createSerializedTaskQueue,
} = policyExports

test('normalizes BOM and line endings before comparing scripts', () => {
  assert.equal(normalizeUserApiScript('\uFEFF/* header */\r\nconst x = 1;\r\n'), '/* header */\nconst x = 1;')
  assert.equal(
    getUserApiScriptHash('\uFEFF/* header */\r\nconst x = 1;\r\n'),
    getUserApiScriptHash('/* header */\nconst x = 1;'),
  )
})

test('script fingerprints remain content-sensitive', () => {
  assert.notEqual(getUserApiScriptHash('/* header */\nconst x = 1;'), getUserApiScriptHash('/* header */\nconst x = 2;'))
})

test('duplicate candidates are checked before the capacity limit', () => {
  const sources = Array.from({ length: MAX_USER_API_COUNT }, (_, index) => ({ id: String(index), sourceHash: `hash-${index}` }))
  assert.equal(decideUserApiImport(sources, 'hash-3').type, 'duplicate-candidate')
  assert.equal(decideUserApiImport(sources, 'another-hash').type, 'capacity')
  assert.equal(decideUserApiImport(sources.slice(0, MAX_USER_API_COUNT - 1), 'new-hash').type, 'add')
})

test('serialized imports do not overlap and continue after rejection', async() => {
  const queue = createSerializedTaskQueue()
  const events = []
  const delay = ms => new Promise(resolve => setTimeout(resolve, ms))
  const first = queue(async() => {
    events.push('first:start')
    await delay(15)
    events.push('first:end')
    return 1
  })
  const second = queue(async() => {
    events.push('second:start')
    await delay(1)
    events.push('second:end')
    return 2
  })
  assert.deepEqual(await Promise.all([first, second]), [1, 2])
  assert.deepEqual(events, ['first:start', 'first:end', 'second:start', 'second:end'])

  await assert.rejects(queue(async() => { throw new Error('expected test error') }), /expected test error/)
  assert.equal(await queue(async() => 'recovered'), 'recovered')
})

test('the durable importer uses the shared policy and validates exact-capacity boundaries', () => {
  const dataSource = fs.readFileSync(path.join(__dirname, '../src/utils/data.ts'), 'utf8')
  assert.match(dataSource, /decideUserApiImport\(userApis, sourceHash\)/)
  assert.match(dataSource, /userApis\.length >= MAX_USER_API_COUNT/)
  assert.match(dataSource, /normalizeUserApiScript\(existingScript\) === normalizedScript/)
})

test('built-in imports are manual and never change primary or backup selection', () => {
  const buttonSource = fs.readFileSync(path.join(__dirname, '../src/screens/Home/Views/Setting/settings/Basic/UserApiEditModal/ImportBtn.tsx'), 'utf8')
  const coreSource = fs.readFileSync(path.join(__dirname, '../src/core/userApi.ts'), 'utf8')
  const chooserSource = fs.readFileSync(path.join(__dirname, '../src/screens/Home/Views/Setting/settings/Basic/UserApiEditModal/ScriptImportBundled.tsx'), 'utf8')
  assert.match(buttonSource, /state\.list\.length >= 20/)
  assert.match(buttonSource, /ScriptImportBundled/)
  assert.match(coreSource, /if \(result\.added\) action\.addUserApi\(result\.info\)/)
  assert.match(chooserSource, /handleImportScript\(selected\.script\)/)
  assert.doesNotMatch(chooserSource, /setUserApi\(|common\.apiSource|common\.apiBackupSources/)
})
