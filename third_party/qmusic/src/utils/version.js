const managedMessage = 'Q-music is bundled with WebHTV. Update WebHTV to update the music module.'

export const getVersionInfo = async() => ({
  version: 'bundled',
  desc: managedMessage,
  history: [],
})

export const downloadNewVersion = async() => {
  throw new Error(managedMessage)
}

export const updateApp = async() => {
  throw new Error(managedMessage)
}
