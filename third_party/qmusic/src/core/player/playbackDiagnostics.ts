export const MAX_PLAYBACK_DIAGNOSTIC_EVENTS = 60

const eventNames = new Set([
  'url_resolve',
  'official_url',
  'track_submit',
  'native_state',
  'native_error',
  'track_changed',
  'playback_error',
])
const sources = new Set(['wy', 'tx', 'kg', 'kw', 'mg', 'bd', 'xm', 'bi', 'local', 'other'])
const routes = new Set(['official', 'configured_api', 'user_api', 'other'])
const outcomes = new Set(['begin', 'ok', 'miss', 'error', 'cached', 'submitted', 'other'])
const qualities = new Set(['128k', '192k', '320k', 'flac', 'flac24bit', 'ape', 'wav', 'other'])
const reasons = new Set([
  'api_not_configured',
  'api_unavailable',
  'source_init_failed',
  'source_unsupported',
  'empty_url',
  'login_required',
  'restricted',
  'rate_limited',
  'network',
  'request_failed',
  'native_playback_error',
  'other',
])
const states = new Set(['none', 'ready', 'playing', 'paused', 'stopped', 'buffering', 'connecting', 'other'])

export type PlaybackDiagnosticEvent = 'url_resolve' | 'official_url' | 'track_submit' | 'native_state' | 'native_error' | 'track_changed' | 'playback_error'
export type PlaybackDiagnosticSource = 'wy' | 'tx' | 'kg' | 'kw' | 'mg' | 'bd' | 'xm' | 'bi' | 'local' | 'other'
export type PlaybackDiagnosticReason = 'api_not_configured' | 'api_unavailable' | 'source_init_failed' | 'source_unsupported' | 'empty_url' | 'login_required' | 'restricted' | 'rate_limited' | 'network' | 'request_failed' | 'native_playback_error' | 'other'

interface PlaybackDiagnosticInput {
  source?: unknown
  route?: unknown
  outcome?: unknown
  quality?: unknown
  reason?: unknown
  state?: unknown
  apiConfigured?: unknown
  backupConfigured?: unknown
  hasTrack?: unknown
}

interface PlaybackDiagnosticRecord {
  elapsedMs: number
  event: PlaybackDiagnosticEvent
  source?: string
  route?: string
  outcome?: string
  quality?: string
  reason?: string
  state?: string
  apiConfigured?: boolean
  backupConfigured?: boolean
  hasTrack?: boolean
}

const records: PlaybackDiagnosticRecord[] = []
const startedAt = Date.now()
let lastElapsedMs = 0

const safeEnum = (value: unknown, allowed: Set<string>): string | undefined => {
  if (value == null) return undefined
  return typeof value === 'string' && allowed.has(value) ? value : 'other'
}

/** Record only a closed set of enums and booleans. Unknown strings are never retained. */
export const recordPlaybackDiagnostic = (event: PlaybackDiagnosticEvent | string, input: PlaybackDiagnosticInput = {}) => {
  if (typeof event !== 'string' || !eventNames.has(event)) return
  const raw = input && typeof input === 'object' ? input as Record<string, unknown> : {}
  const elapsedMs = Math.max(lastElapsedMs, Math.max(0, Math.round(Date.now() - startedAt)))
  lastElapsedMs = elapsedMs
  const record: PlaybackDiagnosticRecord = { elapsedMs, event: event as PlaybackDiagnosticEvent }
  const source = safeEnum(raw.source, sources)
  const route = safeEnum(raw.route, routes)
  const outcome = safeEnum(raw.outcome, outcomes)
  const quality = safeEnum(raw.quality, qualities)
  const reason = safeEnum(raw.reason, reasons)
  const state = safeEnum(raw.state, states)
  if (source) record.source = source
  if (route) record.route = route
  if (outcome) record.outcome = outcome
  if (quality) record.quality = quality
  if (reason) record.reason = reason
  if (state) record.state = state
  if (typeof raw.apiConfigured === 'boolean') record.apiConfigured = raw.apiConfigured
  if (typeof raw.backupConfigured === 'boolean') record.backupConfigured = raw.backupConfigured
  if (typeof raw.hasTrack === 'boolean') record.hasTrack = raw.hasTrack
  records.push(record)
  if (records.length > MAX_PLAYBACK_DIAGNOSTIC_EVENTS) records.splice(0, records.length - MAX_PLAYBACK_DIAGNOSTIC_EVENTS)
}

/** Map known failures to stable labels without ever retaining an error message or stack. */
export const classifyPlaybackDiagnosticError = (error: unknown): PlaybackDiagnosticReason => {
  if (!error || typeof error !== 'object') return 'other'
  const candidate = error as { code?: unknown, message?: unknown }
  if (candidate.code === 'MUSIC_API_NOT_CONFIGURED') return 'api_not_configured'
  if (candidate.code === 'MUSIC_API_UNAVAILABLE') return 'api_unavailable'
  const message = typeof candidate.message === 'string' ? candidate.message.trim().toLowerCase() : ''
  if (message === 'source init failed') return 'source_init_failed'
  if (message === 'source not supported by current api') return 'source_unsupported'
  if (message === 'empty music url') return 'empty_url'
  if (message === 'login_required') return 'login_required'
  if (message === 'restricted') return 'restricted'
  if (message === 'too many requests') return 'rate_limited'
  if (/network|timeout|timed out/.test(message)) return 'network'
  return 'other'
}

/** The report is generated only after an explicit user action and contains no media identity or URL. */
export const getPlaybackDiagnosticReport = () => JSON.stringify({
  schemaVersion: 1,
  title: 'Q-music playback diagnostic',
  retention: 'in-memory only',
  automaticUpload: false,
  privacy: 'No song title or ID, URL, host, path, query, account, cookie, header, token, device identifier, error message or stack is recorded.',
  events: records.map(record => ({ ...record })),
}, null, 2)
