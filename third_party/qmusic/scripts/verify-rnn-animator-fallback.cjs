const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const test = require('node:test')

const creatorPath = path.join(
  __dirname,
  '..',
  'node_modules',
  'react-native-navigation',
  'lib',
  'android',
  'app',
  'src',
  'main',
  'java',
  'com',
  'reactnativenavigation',
  'views',
  'element',
  'animators',
  'PropertyAnimatorCreator.kt'
)

test('RNN animator reflection safely handles the stripped YAnimator signature', () => {
  const source = fs.readFileSync(creatorPath, 'utf8')

  assert.match(source, /val genericSuperclass = javaClass\.genericSuperclass/)
  assert.match(source, /genericSuperclass is ParameterizedType/)
  assert.match(source, /javaClass == YAnimator::class\.java\) return View::class\.java as Class<T>/)
  assert.match(source, /throw IllegalStateException\("Missing generic superclass Signature/)
  assert.doesNotMatch(source, /javaClass\.genericSuperclass as ParameterizedType/)
})
