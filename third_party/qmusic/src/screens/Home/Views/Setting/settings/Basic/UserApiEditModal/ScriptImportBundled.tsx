import { forwardRef, useImperativeHandle, useRef, useState } from 'react'
import { View } from 'react-native'
import ConfirmAlert, { type ConfirmAlertType } from '@/components/common/ConfirmAlert'
import CheckBox from '@/components/common/CheckBox'
import Text from '@/components/common/Text'
import { useI18n } from '@/lang'
import { createStyle } from '@/utils/tools'
import { bundledUserApiScripts } from '@/resources/bundledUserApiScripts'
import { handleImportScript } from './action'

export interface ScriptImportBundledType {
  show: () => void
}

export default forwardRef<ScriptImportBundledType, {}>((props, ref) => {
  const t = useI18n()
  const alertRef = useRef<ConfirmAlertType>(null)
  const [visible, setVisible] = useState(false)
  const [selectedKey, setSelectedKey] = useState('')
  const [busy, setBusy] = useState(false)

  const show = () => {
    setSelectedKey('')
    setVisible(true)
    requestAnimationFrame(() => alertRef.current?.setVisible(true))
  }
  useImperativeHandle(ref, () => ({ show }))

  const handleHide = () => {
    setBusy(false)
    setSelectedKey('')
  }

  const handleImport = async() => {
    if (busy) return
    const selected = bundledUserApiScripts.find(item => item.key === selectedKey)
    if (!selected) return
    setBusy(true)
    const imported = await handleImportScript(selected.script)
    setBusy(false)
    if (imported) alertRef.current?.setVisible(false)
  }

  return visible
    ? <ConfirmAlert
        ref={alertRef}
        title={t('user_api_btn_import_bundled')}
        onHide={handleHide}
        onConfirm={handleImport}
        cancelText={t('cancel')}
        confirmText={busy ? t('user_api_btn_import_online_input_loading') : t('user_api_btn_import_online_input_confirm')}
        disabledConfirm={busy || !selectedKey}
      >
        <View style={styles.content}>
          <Text size={12} style={styles.hint}>{t('user_api_bundled_import_hint')}</Text>
          {bundledUserApiScripts.map(item => (
            <View key={item.key} style={styles.sourceItem}>
              <CheckBox
                check={selectedKey === item.key}
                need
                label={`${item.name} · ${item.version}`}
                onChange={() => { setSelectedKey(item.key) }}
                size={0.9}
              />
              {item.description ? <Text size={12} style={styles.description}>{item.description}</Text> : null}
            </View>
          ))}
          {!bundledUserApiScripts.length ? <Text size={13}>{t('user_api_bundled_import_empty')}</Text> : null}
        </View>
      </ConfirmAlert>
    : null
})

const styles = createStyle({
  content: {
    flexDirection: 'column',
    gap: 8,
  },
  hint: {
    lineHeight: 18,
    marginBottom: 4,
  },
  sourceItem: {
    flexDirection: 'column',
    paddingVertical: 6,
  },
  description: {
    marginLeft: 30,
    marginTop: 2,
    lineHeight: 18,
  },
})
