import { View } from 'react-native'

import Btn from './Btn'
import { navigations } from '@/navigation'
import commonState from '@/store/common/state'
import { useCommentCount } from '@/screens/Comment/useCommentCount'
import CommentBadge from '@/screens/Comment/CommentBadge'


export default () => {
  const { countText } = useCommentCount()
  const handleShowCommentScreen = () => {
    navigations.pushCommentScreen(commonState.componentIds.playDetail!)
  }

  return (
    <View style={{ alignItems: 'center', justifyContent: 'center' }}>
      <Btn icon="comment" onPress={handleShowCommentScreen} />
      <CommentBadge countText={countText} />
    </View>
  )
}
