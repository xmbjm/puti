import { memo } from 'react'
import { StyleSheet, View } from 'react-native'

import Section from '../components/Section'
import SubTitle from '../components/SubTitle'
import { useI18n } from '@/lang'
import Text from '@/components/common/Text'

export default memo(() => {
  const t = useI18n()

  return (
    <Section title={t('setting_version')}>
      <SubTitle title="音乐模块随 WebHTV 主程序更新">
        <View style={styles.desc}>
          <Text size={14}>Q-music 已作为内置功能与 WebHTV 合并。</Text>
          <Text size={14}>更新 WebHTV 即可同步更新音乐功能；此处不会下载或安装独立音乐 APK。</Text>
        </View>
      </SubTitle>
    </Section>
  )
})

const styles = StyleSheet.create({
  desc: {
    marginBottom: 8,
  },
})
