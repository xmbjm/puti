export const MAX_USER_API_COUNT = 20

export const normalizeUserApiScript = (script: string): string => {
  return script.replace(/^\uFEFF/, '').replace(/\r\n?/g, '\n').trim()
}

/** A stable, non-cryptographic fingerprint used only to find likely duplicates. */
export const getUserApiScriptHash = (script: string): string => {
  const normalized = normalizeUserApiScript(script)
  let first = 0x811c9dc5
  let second = 0x9e3779b9
  for (let index = 0; index < normalized.length; index++) {
    const code = normalized.charCodeAt(index)
    first = Math.imul(first ^ code, 0x01000193)
    second = Math.imul(second ^ code, 0x85ebca6b)
  }
  return `${normalized.length}-${(first >>> 0).toString(16).padStart(8, '0')}${(second >>> 0).toString(16).padStart(8, '0')}`
}

export type UserApiImportDecision<T> =
  | { type: 'add' }
  | { type: 'duplicate-candidate', item: T }
  | { type: 'capacity' }

export const decideUserApiImport = <T extends { sourceHash?: string }>(items: readonly T[], hash: string): UserApiImportDecision<T> => {
  const duplicate = items.find(item => item.sourceHash === hash)
  if (duplicate) return { type: 'duplicate-candidate', item: duplicate }
  if (items.length >= MAX_USER_API_COUNT) return { type: 'capacity' }
  return { type: 'add' }
}

/** Runs async mutations in order and continues even when one operation fails. */
export const createSerializedTaskQueue = () => {
  let tail: Promise<void> = Promise.resolve()
  return async <T>(operation: () => Promise<T>): Promise<T> => {
    const next = tail.then(operation, operation)
    tail = next.then(() => undefined, () => undefined)
    return next
  }
}
