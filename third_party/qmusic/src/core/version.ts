import versionActions from '@/store/version/action'
import { type InitState } from '@/store/version/state'
import { saveIgnoreVersion } from '@/utils/data'

// Q-music is embedded in WebHTV. Updates are distributed only with the host APK.
// Keep these exports for upstream components, but never check, download, or install a Q-music APK.
export const showModal = () => {}
export const hideModal = (_componentId: string) => {}
export const checkUpdate = async() => {}
export const downloadUpdate = () => {}
export const installUpdate = async() => {}

export const setIgnoreVersion = (version: InitState['ignoreVersion']) => {
  versionActions.setIgnoreVersion(version)
  saveIgnoreVersion(version)
}
