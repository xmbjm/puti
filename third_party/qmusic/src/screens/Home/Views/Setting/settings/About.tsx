import { memo } from 'react'
import { Platform, StyleSheet } from 'react-native'

import Section from '../components/Section'
import { useI18n } from '@/lang'
import Button from '@/components/common/Button'
import Text from '@/components/common/Text'
import { getPlaybackDiagnosticReport } from '@/core/player/playbackDiagnostics'
import { clipboardWriteText, toast } from '@/utils/tools'

export default memo(() => {
  const t = useI18n()
  const copyPlaybackDiagnostics = () => {
    clipboardWriteText(getPlaybackDiagnosticReport())
    // Android 13+ shows its own clipboard confirmation; avoid duplicating it.
    if (Platform.OS === 'android' && Number(Platform.Version) <= 32) {
      toast(t('setting_about_playback_diagnostics_copied'))
    }
  }

  return (
    <Section title={t('setting_about')}>
      <Text style={styles.description}>{t('setting_about_description')}</Text>
      <Text style={styles.diagnosticsHint}>{t('setting_about_playback_diagnostics_hint')}</Text>
      <Button
        accessibilityLabel={t('setting_about_playback_diagnostics_copy')}
        onPress={copyPlaybackDiagnostics}
        style={styles.copyButton}
      >
        <Text style={styles.copyLabel}>{t('setting_about_playback_diagnostics_copy')}</Text>
      </Button>
    </Section>
  )
})

const styles = StyleSheet.create({
  description: {
    marginHorizontal: 15,
    marginBottom: 12,
    fontSize: 14,
    lineHeight: 20,
  },
  diagnosticsHint: {
    marginHorizontal: 15,
    marginBottom: 10,
    fontSize: 13,
    lineHeight: 19,
  },
  copyButton: {
    marginHorizontal: 15,
    marginBottom: 12,
    minHeight: 44,
    justifyContent: 'center',
    alignItems: 'center',
    paddingHorizontal: 12,
    borderWidth: StyleSheet.hairlineWidth,
  },
  copyLabel: {
    fontSize: 14,
  },
})
