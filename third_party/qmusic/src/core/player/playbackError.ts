const NON_RETRYABLE_SOURCE_ERRORS = new Set([
  'MUSIC_API_NOT_CONFIGURED',
  'MUSIC_API_UNAVAILABLE',
])

const getErrorCode = (error: unknown) => {
  if (!error || typeof error !== 'object' || !('code' in error)) return ''
  const code = (error as { code?: unknown }).code
  return typeof code === 'string' ? code : ''
}

export const shouldRetryMusicPlaybackError = (error: unknown) => !NON_RETRYABLE_SOURCE_ERRORS.has(getErrorCode(error))

export const getMusicPlaybackErrorMessage = (error: unknown, translate: (key: string) => string) => {
  switch (getErrorCode(error)) {
    case 'MUSIC_API_NOT_CONFIGURED': return translate('player_api_source_missing')
    case 'MUSIC_API_UNAVAILABLE': return translate('player_api_source_unavailable')
    default: return error instanceof Error && error.message ? error.message : translate('player__error')
  }
}
