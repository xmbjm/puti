import { importUserApi } from '@/core/userApi'
import { readFile } from '@/utils/fs'
import { log } from '@/utils/log'
import { toast } from '@/utils/tools'


export const handleImportScript = async(script: string): Promise<boolean> => {
  try {
    const result = await importUserApi(script)
    toast(global.i18n.t(result.added ? 'user_api_import_success_tip' : 'user_api_import_duplicate_tip'))
    return true
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error)
    log.error(error instanceof Error ? error.stack ?? message : message)
    toast(global.i18n.t('user_api_import_failed_tip', { message }), 'long')
    return false
  }
}

export const handleImportLocalFile = (path: string) => {
  // toast(global.i18n.t('setting_backup_part_import_list_tip_unzip'))
  void readFile(path).then(async script => {
    if (typeof script !== 'string' || !script.trim()) throw new Error('Read file failed')
    void handleImportScript(script)
  }).catch((error: unknown) => {
    const message = error instanceof Error ? error.message : String(error)
    toast(global.i18n.t('user_api_import_failed_tip', { message }), 'long')
  })
}
