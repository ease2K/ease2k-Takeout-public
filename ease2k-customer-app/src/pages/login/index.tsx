import Taro from '@tarojs/taro'
import { View, Button, Input } from '@tarojs/components'
import { useSignals } from '@preact/signals-react/runtime'
import { useSignal } from '@preact/signals-react'
import { useEffect, useRef } from 'react'
import {
  CustomerApiError,
  errorMessage,
  redeemPairing,
  setCustomerSession,
  startPairing,
} from '../../api/customer'
import { goBack } from '../../components/checkout-data'
import { wechat } from '../../api/platform'
import { approvePairing } from '../../api/customer'

// 网页生成配对码，微信端由用户输入并确认。
export default function LoginPage() {
  useSignals()

  const code = useSignal('')
  const creating = useSignal(false)
  const waiting = useSignal(false)
  const error = useSignal('')
  const timer = useRef<ReturnType<typeof setTimeout>>()
  const revision = useRef(0)

  async function createCode() {
    const currentRevision = ++revision.current
    clearTimeout(timer.current)
    creating.value = true
    waiting.value = false
    code.value = ''
    error.value = ''
    try {
      const challenge = await startPairing()
      if (currentRevision !== revision.current) return
      code.value = challenge.code
      waiting.value = true
      const expiresAt = Date.now() + challenge.expiresIn * 1000

      async function poll() {
        if (currentRevision !== revision.current) return
        if (Date.now() >= expiresAt) {
          waiting.value = false
          error.value = '配对码已过期，请重新生成。'
          return
        }
        try {
          const session = await redeemPairing(challenge.code, challenge.proof)
          if (currentRevision !== revision.current) return
          error.value = ''
          if (session) {
            waiting.value = false
            setCustomerSession(session)
            goBack()
            return
          }
        } catch (reason) {
          if (currentRevision !== revision.current) return
          error.value = errorMessage(reason)
          if (reason instanceof CustomerApiError) {
            waiting.value = false
            return
          }
        }
        timer.current = setTimeout(poll, 2500)
      }

      timer.current = setTimeout(poll, 1500)
    } catch (reason) {
      if (currentRevision === revision.current) error.value = errorMessage(reason)
    } finally {
      if (currentRevision === revision.current) creating.value = false
    }
  }

  // 配对凭证仅在网页内轮询，小程序必须由用户确认登录。
  useEffect(() => {
    if (!wechat) void createCode()
    return () => {
      revision.current++
      clearTimeout(timer.current)
    }
  }, [])
  async function approve() {
    if (creating.value) return
    const input = code.value.trim().toUpperCase()
    if (!/^[A-HJ-NP-Z2-9]{8}$/.test(input)) {
      error.value = '请输入有效的 8 位配对码'
      return
    }
    creating.value = true
    error.value = ''
    try {
      const result = await Taro.showModal({
        title: '登录网页版',
        content: '确认让显示 ' + input + ' 的网页使用当前微信账号？',
      })
      if (!result.confirm) return
      await approvePairing(input)
      await Taro.showModal({ title: '登录已确认', content: '请返回网页继续操作。', showCancel: false })
      goBack()
    } catch (reason) {
      error.value = errorMessage(reason)
    } finally {
      creating.value = false
    }
  }

  return (
    <View className="shell order-page ui-main">
      <View className="order-header">
        <Button className="quiet control" onClick={() => goBack()}>
          返回
        </Button>
        <View className="ui-h1">{wechat ? '登录网页版' : '同步小程序账号'}</View>
      </View>
      {wechat ? (
        <View className="order-panel pair-panel">
          <Input
            className="order-input"
            placeholder="输入自己网页上的 8 位配对码"
            maxlength={8}
            value={code.value}
            onInput={(event) => {
              code.value = event.detail.value
            }}
          ></Input>
          {error.value ? <View className="order-error ui-p">{error.value}</View> : null}
          <Button className="primary control" disabled={creating.value} onClick={approve}>
            确认登录
          </Button>
        </View>
      ) : (
        <View className="order-panel pair-panel">
          <View className="ui-p">打开小程序，在「更多 → 登录网页版」中输入以下配对码。</View>
          {code.value ? (
            <View className="pair-code ui-p" aria-label="配对码">
              {code.value}
            </View>
          ) : null}
          {waiting.value ? (
            <View className="order-note ui-p" role="status">
              等待小程序确认，配对码 5 分钟有效。
            </View>
          ) : null}
          {error.value ? (
            <View className="order-error ui-p" role="alert">
              {error.value}
            </View>
          ) : null}
          <Button className="quiet control" disabled={creating.value} onClick={createCode}>
            {creating.value ? '正在生成…' : '重新生成配对码'}
          </Button>
        </View>
      )}
    </View>
  )
}
