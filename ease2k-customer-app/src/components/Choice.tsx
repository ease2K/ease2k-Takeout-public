import { Picker, View } from '@tarojs/components'

interface ChoiceProps {
  value: string
  options: readonly (readonly unknown[])[]
  disabled?: boolean
  fallback?: string
  onChange: (value: string) => void
}

// 以业务编码保存值，地区选项更新后仍能展示旧地址名称。
export default function Choice({ value, options, onChange, disabled, fallback }: ChoiceProps) {
  const index = options.findIndex((option) => option[0] === value)
  const labels = options.map((option) => String(option[1]))
  return (
    <Picker
      mode="selector"
      disabled={disabled || !options.length}
      range={labels}
      value={Math.max(index, 0)}
      onChange={(event) => {
        const option = options[Number(event.detail.value)]
        if (option) onChange(String(option[0]))
      }}
    >
      <View className="order-input">{labels[index] || fallback || '请选择'}</View>
    </Picker>
  )
}
