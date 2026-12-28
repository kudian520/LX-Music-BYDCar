import { memo } from 'react'
import { StyleSheet, View } from 'react-native'

import Text from '@/components/common/Text'
import { useTheme } from '@/store/theme/hook'

/** 评论按钮右上角的评论数角标：无底色、主题灰色小字（对齐 2.0 v1.10.1） */
export default memo(({ countText }: { countText: string }) => {
  const theme = useTheme()
  if (!countText) return null
  return (
    <View style={styles.badge} pointerEvents="none">
      <Text size={9} color={theme['c-550']} style={styles.badgeText}>{countText}</Text>
    </View>
  )
})

const styles = StyleSheet.create({
  badge: {
    position: 'absolute',
    top: 2,
    right: -2,
  },
  badgeText: {
    includeFontPadding: false,
  },
})
