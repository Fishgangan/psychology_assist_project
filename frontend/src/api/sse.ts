import { fetchEventSource } from '@microsoft/fetch-event-source'
import { API_BASE, ApiError, tokenStorage } from './http'
import type { ApiResult, MessageSource } from '../types/api'

export interface ChatStreamHandlers {
  onDelta: (text: string) => void
  onDone: () => void
  onError: (error: Error) => void
  // 引用溯源：正文结束后、done 之前到达
  onSources?: (sources: MessageSource[]) => void
}

/**
 * 后端的流式接口是 POST + JSON body，原生 EventSource 只支持 GET，
 * 所以用 fetch-event-source：它支持 POST、自定义头、随时 abort。
 */
export function streamChat(
  sessionId: string,
  userMessage: string,
  handlers: ChatStreamHandlers,
  options?: { regenerate?: boolean },
): () => void {
  const controller = new AbortController()
  const token = tokenStorage.get()
  let finished = false
  // 只有收到服务端的 done 事件才算正常结束；连接被关但没收到 done，说明流被中断
  let receivedDone = false

  const finish = (): void => {
    if (finished) return
    finished = true
    handlers.onDone()
  }

  const fail = (message: string): void => {
    if (finished) return
    finished = true
    handlers.onError(new Error(message))
  }

  fetchEventSource(`${API_BASE}/api/psychological-chat/stream`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify({ sessionId, userMessage, regenerate: options?.regenerate ?? false }),
    signal: controller.signal,
    openWhenHidden: true,
    async onopen(response) {
      if (response.ok) return
      throw new ApiError(String(response.status), `连接失败（${response.status}）`)
    },
    onmessage(event) {
      // sources 在 done 之前到达，单独交给上层暂存
      if (event.event === 'sources') {
        if (!event.data) return
        const sources = JSON.parse(event.data) as ApiResult<MessageSource[]>
        if (sources.code === '200' && sources.data) {
          handlers.onSources?.(sources.data)
        }
        return
      }
      if (event.event === 'done') {
        receivedDone = true
        finish()
        return
      }
      if (!event.data) return
      const result = JSON.parse(event.data) as ApiResult<{ content?: string }>
      if (result.code !== '200') {
        fail(result.msg || '生成失败')
        return
      }
      if (result.data?.content) {
        handlers.onDelta(result.data.content)
      }
    },
    onclose() {
      // 断网时浏览器走的是 onclose 而不是 onerror，不能当成正常完成
      if (receivedDone) {
        finish()
      } else {
        fail('连接中断，回复可能不完整')
      }
    },
    onerror(error) {
      throw error
    },
  }).catch((error: unknown) => {
    if (controller.signal.aborted) return
    fail(error instanceof Error ? error.message : '流式连接中断')
  })

  return () => controller.abort()
}
