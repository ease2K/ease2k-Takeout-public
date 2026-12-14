import { View, Button, Text } from '@tarojs/components'
import { useSignals } from '@preact/signals-react/runtime'
import { formatPrice } from './menu'
import { adjustQuantity, refreshingCart } from './order-state'
import type { CartLine } from './order-state'

// 编辑模式下通过购物袋队列串行修改数量。
export default function CartLines({ lines, editable }: { lines: CartLine[]; editable?: boolean }) {
  useSignals()

  return (
    <View className="cart-lines" aria-label="已选菜品">
      {lines.map((line) => (
        <View className="cart-line" key={line.key}>
          <View className="row-container">
            <Text className="ui-strong">{line.name}</Text>
            {line.displayFlavor || line.drink || line.options.length ? (
              <View className="cart-options ui-p">
                {line.displayFlavor || line.drink || line.options.map((option) => option.value).join('、')}
              </View>
            ) : null}
            <Text className="cart-unit">¥{formatPrice(line.unitPrice)}</Text>
          </View>
          {editable ? (
            <View className="quantity">
              <Button
                className="control"
                disabled={refreshingCart.value}
                aria-label={'减少' + line.name}
                onClick={() => adjustQuantity(line.key, -1)}
              >
                −
              </Button>
              <Text aria-label={'数量 ' + line.quantity}>{line.quantity}</Text>
              <Button
                className="control"
                disabled={refreshingCart.value}
                aria-label={'增加' + line.name}
                onClick={() => adjustQuantity(line.key, 1)}
              >
                +
              </Button>
            </View>
          ) : (
            <Text className="cart-unit">× {line.quantity}</Text>
          )}
        </View>
      ))}
    </View>
  )
}
