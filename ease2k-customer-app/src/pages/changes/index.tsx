import { Button, Text, View } from '@tarojs/components'
import { changes } from '../../changes'
import { goBack } from '../../components/checkout-data'
import './index.css'

// 使用随包生成的顾客端记录，打烊或未登录时也无需请求菜单接口。
export default function ChangesPage() {
  return (
    <View className="shell order-page ui-main changes-page">
      <View className="order-header">
        <Button className="quiet control" onClick={() => goBack()}>
          返回菜单
        </Button>
        <View className="ui-h1">更新日志</View>
      </View>
      {changes.map(({ date, items }) => (
        <View className="changes-day" key={date}>
          <View className="changes-date">{date}</View>
          {items.map(({ kind, tone, text }) => (
            <View className="changes-row" key={text}>
              <Text className={'changes-tag ' + tone}>{kind}</Text>
              <Text>{text}</Text>
            </View>
          ))}
        </View>
      ))}
    </View>
  )
}
