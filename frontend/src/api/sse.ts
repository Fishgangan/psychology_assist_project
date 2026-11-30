import { fetchEventSource } from '@microsoft/fetch-event-source'
import { API_BASE, ApiError, tokenStorage } from './http'
import type { ApiResult } from '../types/api'

export interface ChatStreamHandlers {
  onDelta: (text: string) => void
  onDone: () => void
  onError: (error: Error) => void
}

/**
 * 后端的流式接口是 POST + JSON body，原生 EventSource 只支持 GET，
 * 所以用 fetch-event-source：它支持 POST、自定义头、随时 abort。
 */
export function streamChat(
  sessionId: string,
  userMessage: string,
  handlers: ChatStreamHandlers,
): () => void {
  const controller = new AbortController()
  const token = tokenStorage.get()
  let finished = false

  const finish = (): void => {
    if (finished) return
    finished = true
    handlers.onDone()
  }

  fetchEventSource(`${API_BASE}/api/psychological-chat/stream`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify({ sessionId, userMessage }),
    signal: controller.signal,
    openWhenHidden: true,
    async onopen(response) {
      if (response.ok) return
      throw new ApiError(String(response.status), `连接失败（${response.status}）`)
    },
    onmessage(event) {
      if (event.event === 'done') {
        finish()
        return
      }
      if (!event.data) return
      const result = JSON.parse(event.data) as ApiResult<{ content?: string }>
      if (result.code !== '200') {
        handlers.onError(new ApiError(result.code, result.msg || '生成失败'))
        return
      }
      if (result.data?.content) {
        handlers.onDelta(result.data.content)
      }
    },
    onclose() {
      finish()
    },
    onerror(error) {
      throw error
    },
  }).catch((error: unknown) => {
    if (controller.signal.aborted) return
    handlers.onError(error instanceof Error ? error : new Error('流式连接中断'))
  })

  return () => controller.abort()
}
