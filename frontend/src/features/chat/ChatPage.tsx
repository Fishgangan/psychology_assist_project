import { useCallback, useEffect, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { deleteSession, listMessages, listSessions, startSession } from '../../api/sessions'
import { streamChat } from '../../api/sse'
import { useAuthStore } from '../../stores/auth'
import type { ChatMessage, SessionItem } from '../../types/api'
import Composer from './Composer'
import MessageList from './MessageList'
import SessionSidebar from './SessionSidebar'

const toMessage = (error: unknown): string => (error instanceof Error ? error.message : '操作失败')

export default function ChatPage() {
  const { sessionId } = useParams<{ sessionId: string }>()
  const navigate = useNavigate()
  const user = useAuthStore((state) => state.user)
  const clearAuth = useAuthStore((state) => state.clear)

  const [sessions, setSessions] = useState<SessionItem[]>([])
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [input, setInput] = useState('')
  const [draft, setDraft] = useState('')
  const [streaming, setStreaming] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const abortRef = useRef<(() => void) | null>(null)
  // 记录当前 messages 属于哪个会话：新建会话后紧接着 navigate，避免 effect 把刚插进去的消息又覆盖掉
  const loadedForRef = useRef<string | null>(null)

  const refreshSessions = useCallback(async (): Promise<void> => {
    try {
      const data = await listSessions()
      setSessions(data.sessions)
    } catch (err) {
      setError(toMessage(err))
    }
  }, [])

  useEffect(() => {
    void refreshSessions()
  }, [refreshSessions])

  // 切换会话时重新拉历史消息；同一会话不重复拉
  useEffect(() => {
    if (!sessionId) {
      loadedForRef.current = null
      setMessages([])
      return
    }
    if (loadedForRef.current === sessionId) {
      return
    }
    loadedForRef.current = sessionId
    let alive = true
    listMessages(sessionId)
      .then((data) => {
        if (alive) setMessages(data.messages)
      })
      .catch((err) => {
        if (alive) setError(toMessage(err))
      })
    return () => {
      alive = false
    }
  }, [sessionId])

  // 离开页面时断开流
  useEffect(() => () => abortRef.current?.(), [])

  const send = async (): Promise<void> => {
    const text = input.trim()
    if (!text || streaming) return

    setInput('')
    setError(null)

    let targetId = sessionId
    try {
      if (!targetId) {
        // 新会话：后端会把第一句话存成第一条消息，随后用同一句发起流式请求（不会重复落库）
        // 标题用第一句自动生成，比默认的"AI助手 - 时间"好认
        const title = text.replace(/\s+/g, ' ').trim().slice(0, 20)
        const created = await startSession(text, title)
        targetId = created.sessionId
        // 先把 "已加载" 标记打上，navigate 触发的 effect 就不会再拉一次、覆盖本地消息
        loadedForRef.current = targetId
        setMessages([{ senderType: 1, content: text }])
        navigate(`/chat/${targetId}`, { replace: true })
        void refreshSessions()
      } else {
        setMessages((prev) => [...prev, { senderType: 1, content: text }])
      }
    } catch (err) {
      setError(toMessage(err))
      return
    }

    setStreaming(true)
    setDraft('')
    let buffer = ''

    abortRef.current = streamChat(targetId, text, {
      onDelta: (delta) => {
        buffer += delta
        setDraft(buffer)
      },
      onDone: () => {
        setStreaming(false)
        if (buffer) {
          setMessages((prev) => [...prev, { senderType: 2, content: buffer }])
        }
        setDraft('')
        void refreshSessions()
      },
      onError: (err) => {
        setStreaming(false)
        setError(err.message)
        if (buffer) {
          setMessages((prev) => [...prev, { senderType: 2, content: buffer }])
        }
        setDraft('')
      },
    })
  }

  const startNewChat = (): void => {
    abortRef.current?.()
    loadedForRef.current = null
    setMessages([])
    setDraft('')
    setInput('')
    setStreaming(false)
    navigate('/chat')
  }

  const removeSession = async (id: string): Promise<void> => {
    try {
      await deleteSession(id)
      if (id === sessionId) {
        startNewChat()
      }
      void refreshSessions()
    } catch (err) {
      setError(toMessage(err))
    }
  }

  return (
    <div className="flex h-screen bg-slate-50">
      <SessionSidebar
        sessions={sessions}
        activeId={sessionId ?? null}
        onNew={startNewChat}
        onSelect={(id) => navigate(`/chat/${id}`)}
        onDelete={removeSession}
      />

      <main className="flex min-w-0 flex-1 flex-col">
        <header className="flex items-center justify-between border-b border-slate-200 bg-white px-6 py-3">
          <div>
            <h2 className="text-sm font-medium text-slate-700">
              {sessionId ? sessions.find((item) => item.sessionId === sessionId)?.sessionTitle ?? '对话' : '新的对话'}
            </h2>
            <p className="text-xs text-slate-400">你说的每一句都会被认真对待</p>
          </div>
          <div className="flex items-center gap-3 text-sm text-slate-500">
            <span>{user?.nickname || user?.username}</span>
            <button
              type="button"
              className="rounded-lg border border-slate-200 px-3 py-1 hover:border-slate-300"
              onClick={() => {
                clearAuth()
                navigate('/login', { replace: true })
              }}
            >
              退出
            </button>
          </div>
        </header>

        {error && (
          <div className="mx-6 mt-3 rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-600">{error}</div>
        )}

        <MessageList messages={messages} draft={draft} streaming={streaming} />
        <Composer value={input} onChange={setInput} onSubmit={send} disabled={streaming} />
      </main>
    </div>
  )
}
